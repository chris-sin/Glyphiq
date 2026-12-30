package com.oxkrish.glyphiq.ringtone

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The player of steps 2–3: the ringtone's own audio through a [ClipPlayer], calling [show] as the
 * playhead moves so the lights follow the sound. Main thread only; failures go to [onError] (a
 * message for the user) and the log.
 */
class LightsPlayback internal constructor(
    private val scope: CoroutineScope,
    private val focus: PreviewFocus,
    private val onError: (String) -> Unit,
    /** Show the lights at this time; `force` redraws even when the frame is unchanged. */
    private val show: (ms: Double, force: Boolean) -> Unit,
) {
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableDoubleStateOf(0.0)
        private set
    var durationMs by mutableDoubleStateOf(0.0)
        private set
    /** Start again from the top when the clip ends. */
    var loop by mutableStateOf(false)

    private var player: ClipPlayer? = null
    private var ticker: Job? = null

    /** Replaces the player; [length] is the clip's length unless the file says otherwise. */
    internal fun attach(p: ClipPlayer, length: Double = p.durationMs) {
        player?.release()
        player = p
        durationMs = length
        positionMs = 0.0
    }

    /** Drops the player (the length stays until the next one). */
    internal fun release() {
        pause()
        player?.release()
        player = null
        positionMs = 0.0
    }

    fun toggle() = if (playing) pause() else play()

    fun play() {
        val p = player ?: return
        if (!focus.take(::pause)) return onError(BUSY_AUDIO)
        if (!guarded("start") { p.play() }) return pause()
        playing = true
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && playing) {
                if (p.finished) {
                    if (loop) {
                        val again = try {
                            p.seek(0.0)
                            p.play() // no-op if seek already restarted it
                            true
                        } catch (e: CodecException) {
                            Log.e(TAG, "Playback loop failed", e)
                            false
                        }
                        if (again && !p.finished) continue
                    }
                    pause()
                    seek(0.0)
                    break
                }
                positionMs = p.positionMs
                show(positionMs, false)
                delay(4)
            }
        }
    }

    fun pause() {
        player?.pause()
        playing = false
        ticker?.cancel()
        focus.letGo()
    }

    fun stop() {
        pause()
        seek(0.0)
    }

    fun seek(ms: Double) {
        val target = ms.coerceIn(0.0, durationMs.coerceAtLeast(0.0))
        if (!guarded("seek") { player?.seek(target) }) pause()
        positionMs = target
        show(target, true)
    }

    /** Runs a player call; on failure logs it, tells the user and returns false. */
    private inline fun guarded(what: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CodecException) {
        Log.e(TAG, "Playback $what failed", e)
        onError(e.message ?: "Playback failed.")
        false
    }

    private companion object {
        const val TAG = "RingtoneComposer"
    }
}
