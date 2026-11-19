package com.oxkrish.glyphiq.glyph

import android.content.Context
import android.os.Build
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.scene.GlyphOutput

/**
 * The phone's real Glyph hardware, as seen from our foreground app. One implementation per Nothing
 * SDK family: [NothingMatrixBackend] for matrix phones today; a strip backend (GlyphManager) can be
 * added for Phone (3a) without touching scenes or UI.
 */
interface GlyphBackend : GlyphOutput {
    /** Profile of the connected phone, or null while connecting / when unavailable. */
    val profile: DeviceProfile?

    /** Raw SDK value sent for full brightness (core 255). Starts at the profile's value; the calibration slider changes it. */
    var fullScale: Int

    /** Connects to the system Glyph service. [onReady] runs on the main thread. */
    fun connect(onReady: (DeviceProfile) -> Unit, onError: (String) -> Unit)

    /** Sends raw SDK values with no scaling. Calibration only. */
    fun showRaw(values: IntArray)

    /** Stops showing app content on the Glyph surface. */
    fun clear()

    fun release()
}

object GlyphBackends {

    /** True on any Nothing phone; the backend then works out which model (see DeviceProfiles.byCodename). */
    val isNothingPhone: Boolean
        get() = Build.MANUFACTURER.equals("Nothing", ignoreCase = true)

    /**
     * Picks the backend for this phone, or null when the phone has no supported Glyph surface
     * (emulator, other brands). The app then runs in preview-only mode.
     */
    fun create(context: Context): GlyphBackend? {
        if (!isNothingPhone) return null
        // Known phone: pick by its surface. Future: is ZoneSurface -> NothingStripBackend (Phone (3a), ...)
        // Unknown Nothing phone: try the matrix SDK, which reports its matrix size or fails cleanly.
        return NothingMatrixBackend(context.applicationContext)
    }
}
