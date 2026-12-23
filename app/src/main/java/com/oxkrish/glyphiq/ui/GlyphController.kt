package com.oxkrish.glyphiq.ui

import androidx.compose.runtime.compositionLocalOf
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphOutput
import com.glyphiq.core.scenes.Scenes
import com.oxkrish.glyphiq.glyph.GlyphBackend
import com.oxkrish.glyphiq.glyph.GlyphBackends
import com.oxkrish.glyphiq.glyph.SceneRunner
import com.oxkrish.glyphiq.glyph.ThisPhone

/** Status text where the Glyph Matrix isn't available. */
const val NEEDS_PHONE = "Needs a Nothing Phone (3) or Phone (4a) Pro"

/**
 * The matrix the app draws for ([GlyphController.matrix]), for pieces deep in a screen that draw
 * previews or offer effects (only those that read on it).
 */
val LocalMatrix = compositionLocalOf { DeviceProfiles.default.surface as MatrixSurface }

sealed interface DeviceStatus {
    data object PreviewOnly : DeviceStatus
    data object Connecting : DeviceStatus
    data class Connected(val profile: DeviceProfile) : DeviceStatus
    data class Failed(val reason: String) : DeviceStatus
}

/**
 * Connects to the Glyph Matrix, plays the home screen's idle animation ([HERO_SCENE]) into the
 * on-screen preview, and lets screens drive the matrix ([handOver]/[showRaw]). When mirroring, the
 * preview's frames go to the hardware too.
 */
class GlyphController(context: Context) {

    private val backend: GlyphBackend? = GlyphBackends.create(context)

    var status by mutableStateOf<DeviceStatus>(if (backend == null) DeviceStatus.PreviewOnly else DeviceStatus.Connecting)
        private set
    /** This phone's profile: known from its codename at once (else the Phone (3)), confirmed on connecting. */
    private var phone by mutableStateOf(ThisPhone.real)

    /**
     * A phone to preview as instead (Developer options, in memory only): every preview, picker and
     * light page then draws at its size. Nothing is sent to a matrix of another size.
     */
    var simulated by mutableStateOf<DeviceProfile?>(null)
        private set

    fun simulate(other: DeviceProfile?) {
        simulated = other?.takeIf { it != phone }
        ThisPhone.simulated = simulated
        if (simulated != null) setMirroring(false)
        restart()
    }

    /** The matrix the app draws for: the simulated phone, else this one. */
    val profile: DeviceProfile get() = simulated ?: phone

    var frame by mutableStateOf(GlyphFrame.blank(profile.surface))
        private set
    var mirror by mutableStateOf(false)
        private set

    /** Raw value sent to the SDK for full brightness; see [applyFullScale]. */
    var fullScale by mutableStateOf(DeviceProfiles.default.hardwareMaxBrightness)
        private set

    /** True while the live visualizer runs: it owns the matrix, so app screens only preview. */
    var liveOwnsMatrix by mutableStateOf(false)
        private set

    val connected: Boolean get() = status is DeviceStatus.Connected
    val canMirror: Boolean get() = connected && !liveOwnsMatrix && simulated == null

    /** The matrix this phone has (every supported phone has one). */
    val matrix: MatrixSurface get() = profile.surface as MatrixSurface

    private var runner: SceneRunner? = null
    private var active = false

    /** True while another screen (the ringtone composer) drives the Glyphs: scenes stay stopped. */
    private var handedOver = false

    private val output = GlyphOutput { f ->
        frame = f
        if (mirror) backend?.show(f)
    }

    init {
        ThisPhone.simulated = null
        backend?.connect(
            onReady = { p ->
                status = DeviceStatus.Connected(p)
                phone = p
                fullScale = p.hardwareMaxBrightness
                restart()
            },
            onError = { status = DeviceStatus.Failed(it) },
        )
    }

    fun onLiveVisualizer(running: Boolean) {
        liveOwnsMatrix = running
        if (running) mirror = false
    }

    fun setMirroring(on: Boolean) {
        mirror = on && canMirror
        if (mirror) backend?.show(frame) else backend?.clear()
    }

    /** Calibration: change what "full brightness" means in raw SDK units and resend the current frame. */
    fun applyFullScale(value: Int) {
        fullScale = value.coerceIn(1, GlyphBrightness.CALIBRATION_MAX)
        backend?.fullScale = fullScale
        if (mirror) backend?.show(frame)
    }

    /** Stops scenes so another screen can drive the Glyphs with [showRaw]. */
    fun handOver() {
        handedOver = true
        runner?.stop()
        backend?.clear()
    }

    /** Ends [handOver] and resumes the selected scene. */
    fun takeBack() {
        handedOver = false
        backend?.clear()
        restart()
    }

    /** Raw SDK values (0..4095 = ringtone scale), no scaling. Ignored when no matrix is connected. */
    fun showRaw(values: IntArray) {
        if (canMirror) backend?.showRaw(values)
    }

    fun clearGlyphs() {
        backend?.clear()
    }

    fun onStart() {
        active = true
        restart()
    }

    /** Nothing only allows foreground apps to drive the Glyphs: stop when we leave the screen. */
    fun onStop() {
        active = false
        runner?.stop()
        backend?.clear()
    }

    fun release() {
        onStop()
        backend?.release()
    }

    private fun restart() {
        runner?.stop()
        if (!active || handedOver) return
        runner = SceneRunner(Scenes.create(HERO_SCENE), profile.surface, output).also { it.start() }
    }

    private companion object {
        /** The breathing dot shown on the home screen's matrix. */
        const val HERO_SCENE = "pulse"
    }
}
