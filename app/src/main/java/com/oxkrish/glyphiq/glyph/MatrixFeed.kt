package com.oxkrish.glyphiq.glyph

import android.content.Context
import android.os.Handler
import android.util.Log
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.MatrixSurface
import com.nothing.ketchum.GlyphMatrixManager

/**
 * A trigger light (plugged in, a notification...) playing on top of everything else for a few
 * seconds. Other feeds and the app's own frames pause while [active]; [generation] goes up when
 * one ends, so they resend their frame.
 */
object MatrixOverlay {
    @Volatile
    var active = false
        private set

    @Volatile
    var generation = 0
        private set

    fun begin() {
        active = true
    }

    fun end() {
        active = false
        generation++
    }
}

/**
 * Raw frames (0..4095) from a background service to the app matrix, shared by every mode that
 * runs with the app closed (live visualizer, animations).
 *
 * - Connects through the shared [MatrixConnection] and reconnects with backoff (1 s → 30 s).
 * - [send] skips frames equal to the last one sent.
 * - [release] hands the matrix back with `closeAppMatrix()` (an empty frame wouldn't: AOD and
 *   other content stay hidden).
 *
 * Every call and callback runs on [handler]'s thread.
 */
class MatrixFeed(
    private val context: Context,
    private val owner: String,
    private val handler: Handler,
    private val onReady: (MatrixSurface) -> Unit,
    private val onProblem: (String) -> Unit,
    /** True for the trigger lights, which cover every other feed while they play ([MatrixOverlay]). */
    private val overlay: Boolean = false,
) {
    private var overlaySeen = MatrixOverlay.generation

    private var connection: MatrixConnection? = null
    private var matrix: GlyphMatrixManager? = null
    private var profile: DeviceProfile? = null
    private var open = false
    private val retry = Backoff()
    private var lastSent: IntArray? = null
    private val drops = FrameDropLog(owner)

    /** The matrix to draw for: this phone's, or a smaller simulated phone's ([ThisPhone.drawsFor]). */
    val surface: MatrixSurface? get() = profile?.let { ThisPhone.drawsFor(it).surface as? MatrixSurface }
    private var drawnFor = ThisPhone.generation

    /** Something is on the matrix (sent since the last [release]). */
    private var shown = false

    fun connect() {
        open = true
        connection?.close(turnOff = false)
        connection = MatrixConnection(
            context.applicationContext, owner = owner,
            onReady = { gm, profile -> handler.post { ready(gm, profile) } },
            onError = { message -> handler.post { lost(message) } },
        ).also { it.open() }
    }

    /** Sends [row] unless it equals the last frame sent; true if it went out. */
    fun send(row: IntArray): Boolean {
        val gm = matrix ?: return false
        // A phone simulated or no longer: draw at its size from the next frame.
        if (drawnFor != ThisPhone.generation) profile?.let { ready(gm, it) }
        if (!overlay) {
            if (MatrixOverlay.active) return false
            // A trigger light was on top: send the next frame even if it equals the last one.
            if (overlaySeen != MatrixOverlay.generation) {
                overlaySeen = MatrixOverlay.generation
                lastSent = null
            }
        }
        if (lastSent?.contentEquals(row) == true) return false
        return try {
            gm.showApp(profile, row)
            lastSent = row
            shown = true
            true
        } catch (e: Exception) {
            drops.dropped(e)
            false
        }
    }

    /** Hands the matrix back to the system. Safe to call repeatedly. */
    fun release() {
        lastSent = null
        if (!shown) return
        shown = false
        runCatching { matrix?.closeApp(profile) }.onFailure { Log.w(TAG, "$owner: closeAppMatrix failed", it) }
    }

    /** [release], then disconnects for good. */
    fun close() {
        release()
        open = false
        connection?.close(turnOff = false)
        connection = null
        matrix = null
    }

    private fun ready(gm: GlyphMatrixManager, profile: DeviceProfile) {
        if (!open) return
        matrix = gm
        this.profile = profile
        drawnFor = ThisPhone.generation
        retry.reset()
        surface?.let(onReady)
    }

    private fun lost(message: String) {
        if (!open) return
        matrix = null
        shown = false
        lastSent = null
        onProblem("Glyph service: $message. Reconnecting…")
        handler.postDelayed({ if (open) connect() }, retry.next())
    }

    private companion object {
        const val TAG = "MatrixFeed"
    }
}

/** Retry delays that double from [minMs] up to [maxMs] while something keeps failing. */
internal class Backoff(private val minMs: Long = 1_000L, private val maxMs: Long = 30_000L) {
    private var delayMs = minMs

    /** The delay to wait now; the next one is twice as long. */
    fun next(): Long = delayMs.also { delayMs = (it * 2).coerceAtMost(maxMs) }

    fun reset() {
        delayMs = minMs
    }
}
