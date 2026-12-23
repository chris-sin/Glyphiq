package com.oxkrish.glyphiq.glyph

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import java.util.concurrent.atomic.AtomicReference
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.nothing.ketchum.GlyphMatrixFrame
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphMatrixObject

/**
 * Draws from our foreground app onto a Glyph Matrix (Phone (3), Phone (4a) Pro).
 * Uses setAppMatrixFrame, which Nothing requires for app (non-toy) content on the Phone (3)
 * (system 20250801+); see [usesAppMatrix] for the Phone (4a) Pro.
 * Glyph Toys have priority: if the user presses the Glyph Button, the toy carousel takes over.
 */
class NothingMatrixBackend(private val context: Context) : GlyphBackend {

    @Volatile
    private var connection: MatrixConnection? = null
    private val drops = FrameDropLog("app")

    /**
     * setAppMatrixFrame is a binder call: made from the UI thread it costs a frame now and then, so
     * frames go to one background thread. Only the newest waiting frame is sent (latest wins).
     */
    private val pending = AtomicReference<IntArray?>(null)
    private val sendLatest = Runnable { pending.getAndSet(null)?.let(::sendNow) }

    @Volatile
    override var profile: DeviceProfile? = null
        private set

    /** Set from the detected profile, then by the calibration slider (`GlyphController.applyFullScale`, which keeps it in range). */
    override var fullScale: Int = DeviceProfile.MAX_BRIGHTNESS

    override fun connect(onReady: (DeviceProfile) -> Unit, onError: (String) -> Unit) {
        connection?.close(turnOff = false)
        connection = MatrixConnection(
            context, owner = "app",
            onReady = { _, detected ->
                fullScale = detected.hardwareMaxBrightness
                profile = detected
                logSdkFullScale(context, detected)
                onReady(detected)
            },
            onError = { message ->
                profile = null
                onError(message)
            },
        ).also { it.open() }
    }

    override fun show(frame: GlyphFrame) = send(frame.toHardware(fullScale))

    override fun showRaw(values: IntArray) = send(values)

    private fun send(values: IntArray) {
        if (MatrixOwners.appBlocked) return
        val surface = profile?.surface ?: return
        if (values.size != surface.channelCount) {
            Log.e(GLYPH_TAG, "Refusing frame of ${values.size} values for ${surface.channelCount} channels")
            return
        }
        // A copy: callers may reuse their array for the next frame.
        if (pending.getAndSet(values.copyOf()) == null) Sender.handler.post(sendLatest)
    }

    private fun sendNow(values: IntArray) {
        if (MatrixOwners.appBlocked) return
        val gm = connection?.manager ?: return
        try {
            gm.showApp(profile, values)
        } catch (e: Exception) {
            drops.dropped(e)
        }
    }

    override fun clear() {
        // A background mode shares our app's matrix: closing it here would blank it.
        if (MatrixOwners.appBlocked) return
        val gm = connection?.manager ?: return
        pending.set(null)
        // On the sender thread, so it lands after any frame still on its way.
        Sender.handler.post { closeNow(gm) }
    }

    private fun closeNow(gm: GlyphMatrixManager) {
        if (MatrixOwners.appBlocked) return
        try {
            gm.closeApp(profile)
        } catch (e: Exception) {
            Log.w(GLYPH_TAG, "closeAppMatrix failed", e)
        }
    }

    override fun release() {
        clear()
        val old = connection
        connection = null
        profile = null
        // Close the handle only after the sender thread has done its last call with it.
        if (old != null) Sender.handler.post { Handler(Looper.getMainLooper()).post { old.close(turnOff = false) } }
    }
}

/** The one background thread that talks to the Glyph service for app frames. */
private object Sender {
    val handler: Handler by lazy {
        Handler(HandlerThread("GlyphSend").apply { start() }.looper)
    }
}

/**
 * Asks the SDK what raw value it uses for full brightness: renders a full-white image at object
 * brightness 255 through the official GlyphMatrixFrame.render() and logs the largest value.
 * Public API only. Compare the result with GlyphBrightness.SDK_MAX.
 */
internal fun logSdkFullScale(context: Context, profile: DeviceProfile) {
    val surface = profile.surface as? MatrixSurface ?: return
    try {
        val white = Bitmap.createBitmap(surface.size, surface.size, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(Color.WHITE) }
        val obj = GlyphMatrixObject.Builder()
            .setImageSource(white)
            .setBrightness(255)
            .setPosition(0, 0)
            .build()
        val raw = GlyphMatrixFrame.Builder().addTop(obj).build(context).render()
        val max = raw.maxOrNull() ?: 0
        Log.i(GLYPH_TAG, "SDK render() full scale = $max (object brightness 255; expected ${GlyphBrightness.SDK_MAX})")
        if (max != GlyphBrightness.SDK_MAX) Log.w(GLYPH_TAG, "SDK full scale differs from GlyphBrightness.SDK_MAX")
    } catch (e: Exception) {
        Log.w(GLYPH_TAG, "Could not probe SDK full scale", e)
    }
}
