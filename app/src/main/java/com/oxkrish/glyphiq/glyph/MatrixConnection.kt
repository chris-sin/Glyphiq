package com.oxkrish.glyphiq.glyph

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixClaims
import com.glyphiq.core.device.MatrixSurface
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager

internal const val GLYPH_TAG = "GlyphMatrix"

/** SDK device target for each matrix profile we support. */
internal fun DeviceProfile.matrixSdkTarget(): String? = when (id) {
    DeviceProfiles.PHONE_3.id -> Glyph.DEVICE_23112
    DeviceProfiles.PHONE_4A_PRO.id -> Glyph.DEVICE_25111p
    else -> null
}

/** Whether this phone has a Glyph Matrix the app can light (a Phone (3) or a Phone (4a) Pro). */
internal fun isSupportedPhone(): Boolean = detectMatrixProfile() != null

/**
 * This phone's profile from its codename alone (no Glyph service needed), for drawing previews at
 * the right size from the first frame; null on other phones.
 */
internal fun codenameProfile(): DeviceProfile? = DeviceProfiles.byCodename(Build.DEVICE)?.takeIf { it.matrixSdkTarget() != null }

/** The phone the app draws for, process-wide: this one (by codename, else the Phone (3)), or the one Developer options simulate. */
object ThisPhone {
    val real: DeviceProfile = codenameProfile() ?: DeviceProfiles.default

    /** Set by Developer options' "Simulate phone" (in memory only); bumps [generation]. */
    @Volatile
    var simulated: DeviceProfile? = null
        set(value) {
            field = value
            generation++
        }

    /** Goes up on every change of [simulated], so running lights redraw at the new size. */
    @Volatile
    var generation = 0
        private set

    /**
     * What to draw for on [hardware]: a simulated phone whose matrix fits inside it (shown in the
     * middle, LED for LED, by [fit]), else [hardware] itself.
     */
    fun drawsFor(hardware: DeviceProfile): DeviceProfile =
        simulated?.takeIf { hardware.holds(it) } ?: hardware

    val profile: DeviceProfile get() = simulated ?: real
    val matrix: MatrixSurface get() = profile.surface as MatrixSurface
}

/**
 * The codename a ringtone for this profile names in its COMPOSER tag ("v1-<codename> Glyph
 * Composer"): this phone's own when it is that phone, else the profile's (a ringtone made on
 * another phone, or while simulating one, is for the profile's phone).
 */
internal fun DeviceProfile.composerDevice(): String =
    Build.DEVICE.takeIf { d -> codenames.any { it.equals(d, ignoreCase = true) } } ?: codenames.first()

/**
 * Whether app content goes through setAppMatrixFrame/closeAppMatrix (the Phone (3), system
 * 20250801+). On the Phone (4a) Pro, apps that light the matrix report that setAppMatrixFrame
 * shows nothing and use setMatrixFrame, as toys do, turning it off to let go: we follow them.
 * **Unverified on a real Phone (4a) Pro.**
 */
internal val DeviceProfile.usesAppMatrix: Boolean get() = id != DeviceProfiles.PHONE_4A_PRO.id

/** Shows app content (raw values) the way [profile] takes it. */
internal fun GlyphMatrixManager.showApp(profile: DeviceProfile?, values: IntArray) {
    val v = profile?.matrixFit(values) ?: return
    if (!profile.usesAppMatrix) setMatrixFrame(v) else setAppMatrixFrame(v)
}

/** A toy's frame, drawn for this phone or a smaller simulated one ([ThisPhone.drawsFor]). */
internal fun GlyphMatrixManager.showToy(profile: DeviceProfile, values: IntArray) {
    setMatrixFrame(profile.matrixFit(values) ?: return)
}

/** Lights drawn for [other] fit on this phone's matrix, LED for LED. */
internal fun DeviceProfile.holds(other: DeviceProfile): Boolean {
    val own = surface as? MatrixSurface ?: return false
    return (other.surface as? MatrixSurface)?.let { own.holds(it.size) } == true
}

/** [values] ready for this phone's matrix: as they are, or a smaller phone's centred ([MatrixSurface.fit]); null if they can't be. */
internal fun DeviceProfile.matrixFit(values: IntArray): IntArray? = (surface as? MatrixSurface)?.fit(values)

/** The app content on the matrix now: hold a claim before [showApp], end it with [letGoApp]. */
internal val appClaims = MatrixClaims()

/** [who]'s app content is over: the matrix goes back to the phone, the way [profile] takes it, unless others still show lights. */
internal fun GlyphMatrixManager?.letGoApp(who: Any, profile: DeviceProfile?) {
    if (!appClaims.letGo(who) || this == null) return
    try {
        if (profile?.usesAppMatrix == false) turnOff() else closeAppMatrix()
        Log.i(GLYPH_TAG, "App matrix handed back")
    } catch (e: Exception) {
        Log.w(GLYPH_TAG, "Could not hand the app matrix back", e)
    }
}

/**
 * Which of our profiles this phone is: by codename (Build.DEVICE, e.g. "Metroid" for Phone (3)),
 * falling back to the matrix size the SDK reports.
 */
internal fun detectMatrixProfile(): DeviceProfile? {
    DeviceProfiles.byCodename(Build.DEVICE)?.takeIf { it.matrixSdkTarget() != null }?.let {
        Log.i(GLYPH_TAG, "Detected ${it.displayName} from codename ${Build.DEVICE}")
        return it
    }
    Log.i(GLYPH_TAG, "Unknown codename ${Build.DEVICE}, asking the SDK for the matrix size")
    val length = try {
        Common.getDeviceMatrixLength()
    } catch (e: Exception) {
        Log.w(GLYPH_TAG, "getDeviceMatrixLength failed", e)
        return null
    }
    Log.i(GLYPH_TAG, "Glyph matrix length reported: $length")
    return DeviceProfiles.all.firstOrNull { profile ->
        val surface = profile.surface as? MatrixSurface
        surface != null && surface.size == length && profile.matrixSdkTarget() != null
    }
}

/**
 * One user's handle on the Glyph Matrix service: the app backend, each Glyph Toy and the live
 * visualizer each hold one.
 *
 * The SDK's GlyphMatrixManager is one instance per process, so its connection is shared and
 * reference-counted here. A second init() on a connected manager never calls back, and one
 * user's unInit() would cut off every other user. The service is opened for the first handle,
 * registered once and released when the last handle closes.
 *
 * Every SDK call is guarded: failures reach [onError] and the log, never a crash. [open] and
 * [close] may be called from any thread; the SDK work and both callbacks run on the main thread.
 */
internal class MatrixConnection(
    context: Context,
    private val owner: String,
    private val onReady: (GlyphMatrixManager, DeviceProfile) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val appContext = context.applicationContext

    @Volatile
    var manager: GlyphMatrixManager? = null
        private set

    fun open() = onMain { Shared.add(this) }

    /** Releases this handle. [turnOff] also blanks the matrix (toys); app content uses closeAppMatrix instead. */
    fun close(turnOff: Boolean) = onMain { Shared.remove(this, turnOff) }

    private fun ready(gm: GlyphMatrixManager, profile: DeviceProfile) {
        manager = gm
        Log.i(GLYPH_TAG, "$owner: matrix ready")
        onReady(gm, profile)
    }

    private fun failed(message: String) {
        manager = null
        onError(message)
    }

    /** The process-wide connection. Main thread only. The manager holds the application context, so no leak. */
    @SuppressLint("StaticFieldLeak")
    private object Shared {
        private var gm: GlyphMatrixManager? = null
        private var profile: DeviceProfile? = null
        private var connecting = false
        private var attempts = 0
        private val clients = LinkedHashSet<MatrixConnection>()

        fun add(c: MatrixConnection) {
            if (!clients.add(c)) return
            val m = gm
            val p = profile
            when {
                m != null && p != null -> c.ready(m, p)
                !connecting -> connect(c.appContext)
            }
        }

        fun remove(c: MatrixConnection, turnOff: Boolean) {
            if (!clients.remove(c)) return
            c.manager = null
            val m = gm ?: return
            if (turnOff && profile != null) guarded(c.owner, "turnOff") { m.turnOff() }
            if (clients.isEmpty()) {
                guarded(c.owner, "unInit") { m.unInit() }
                reset()
                Log.i(GLYPH_TAG, "Glyph service released")
            }
        }

        private fun connect(context: Context) {
            val m = try {
                GlyphMatrixManager.getInstance(context)
            } catch (e: Exception) {
                fail("Glyph Matrix service not available", e)
                return
            }
            if (m == null) {
                fail("Glyph Matrix service not available", null)
                return
            }
            gm = m
            connecting = true
            main.postDelayed(noAnswer, ANSWER_MS)
            try {
                m.init(object : GlyphMatrixManager.Callback {
                    override fun onServiceConnected(name: ComponentName?) = register(m)

                    override fun onServiceDisconnected(name: ComponentName?) {
                        Log.w(GLYPH_TAG, "Glyph service disconnected")
                        reset()
                        notifyFailed("Glyph service disconnected")
                    }
                })
            } catch (e: Exception) {
                fail("Could not connect to the Glyph service", e)
            }
        }

        private fun register(m: GlyphMatrixManager) {
            if (gm !== m || !connecting) return // released meanwhile, or a late second answer
            val p = detectMatrixProfile()
            val target = p?.matrixSdkTarget()
            if (p == null || target == null) {
                fail("This phone's Glyph Matrix isn't supported yet", null)
                return
            }
            val result: Any? = try {
                m.register(target)
            } catch (e: Exception) {
                fail("Could not register ${p.displayName} with the Glyph service", e)
                return
            }
            // Reported on the Phone (4a) Pro: register can say no while the service is still starting.
            if (result == false) {
                if (++attempts < REGISTER_TRIES) {
                    Log.w(GLYPH_TAG, "Register refused, trying again ($attempts)")
                    main.postDelayed({ register(m) }, REGISTER_RETRY_MS)
                } else {
                    fail("The Glyph service refused ${p.displayName}", null)
                }
                return
            }
            attempts = 0
            Log.i(GLYPH_TAG, "Registered ${p.displayName} ($target) for ${clients.size} user(s)")
            connecting = false
            main.removeCallbacks(noAnswer)
            profile = p
            clients.toList().forEach { it.ready(m, p) }
        }

        private fun fail(message: String, cause: Exception?) {
            Log.e(GLYPH_TAG, message, cause)
            gm?.let { guarded("shared", "unInit") { it.unInit() } }
            reset()
            notifyFailed(message)
        }

        private fun notifyFailed(message: String) = clients.toList().forEach { it.failed(message) }

        /** The service never answered: without this, everyone would wait for ever. */
        private val noAnswer = Runnable { if (connecting) fail("The Glyph service doesn't answer", null) }

        private fun reset() {
            main.removeCallbacks(noAnswer)
            gm = null
            profile = null
            connecting = false
            attempts = 0
        }
    }

    private companion object {
        private val main = Handler(Looper.getMainLooper())
        /** Longer than every try to register takes. */
        const val ANSWER_MS = 15_000L
        const val REGISTER_TRIES = 3
        const val REGISTER_RETRY_MS = 2000L

        fun onMain(block: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
        }

        inline fun guarded(owner: String, what: String, block: () -> Unit) {
            try {
                block()
            } catch (e: Exception) {
                Log.w(GLYPH_TAG, "$owner: $what failed", e)
            }
        }
    }
}

/**
 * Logs SDK frame failures without flooding logcat at 60 fps: the first one, then every
 * [EVERY]th, always with the running count.
 */
internal class FrameDropLog(private val owner: String) {
    private var dropped = 0L

    fun dropped(e: Exception) {
        dropped++
        if (dropped == 1L || dropped % EVERY == 0L) Log.w(GLYPH_TAG, "$owner: frame rejected by the Glyph service ($dropped so far)", e)
    }

    private companion object {
        const val EVERY = 300L
    }
}
