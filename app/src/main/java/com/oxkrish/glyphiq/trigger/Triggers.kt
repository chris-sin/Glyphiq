package com.oxkrish.glyphiq.trigger

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.glyph.MatrixFeed
import com.oxkrish.glyphiq.glyph.MatrixOverlay
import com.oxkrish.glyphiq.glyph.MatrixOwners
import com.oxkrish.glyphiq.toy.BatteryInfo
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scenes.BatteryAlertScene
import com.glyphiq.core.scenes.ChargingScene

/*
 * Triggers: short lights on the Glyph Matrix when something happens (plugged in, battery low or
 * charged, a notification). They play on the app matrix on top of the live visualizer or an
 * animation ([MatrixOverlay]). Glyph Toys, ringtones and Nothing's own notification lights
 * outrank app content, so a trigger can't show over those.
 *
 * Something has to be running to notice events: the notification listener when the user granted
 * notification access (Android keeps it bound), otherwise [TriggerService], a small foreground
 * service, only while a battery trigger is on. [Triggers.sync] picks.
 */

internal const val TAG = "Triggers"

/** Builds a light for the phone's matrix. */
typealias LightMaker = (MatrixSurface) -> OneShotScene

/** Plays trigger lights one after another on their own thread and matrix feed. */
object TriggerPlayer {
    private const val KEEP_MS = 15_000L
    private const val MAX_QUEUED = 3

    private val thread by lazy { HandlerThread("glyph-triggers").apply { start() } }
    private val handler by lazy { Handler(thread.looper) }

    // Handler thread only.
    private var feed: MatrixFeed? = null
    private val queue = ArrayDeque<LightMaker>()
    private var scene: OneShotScene? = null
    private var startedAt = 0L

    private val WAITING = Any()

    /** Queues a light; [make] builds it for the phone's matrix. */
    fun play(context: Context, make: LightMaker) = playAt(context, SystemClock.uptimeMillis(), make)

    /**
     * Queues a light at [uptimeMs] (`SystemClock.uptimeMillis`), connecting the matrix meanwhile,
     * so it can start once a light of Nothing's is over; [cancelWaiting] drops it while it waits.
     * Lights due at different times are queued in that order, and each plays after the one before it.
     */
    fun playAt(context: Context, uptimeMs: Long, make: LightMaker) {
        val app = context.applicationContext
        if (uptimeMs > SystemClock.uptimeMillis()) {
            handler.post { connect(app) }
            handler.postAtTime({ enqueue(app, make) }, WAITING, uptimeMs)
        } else {
            handler.post { enqueue(app, make) }
        }
    }

    fun cancelWaiting() = handler.removeCallbacksAndMessages(WAITING)

    // Handler thread only: the held light's key (a call's notification key, an event's id), its maker and its scene once playing.
    private var heldKey: String? = null
    private var heldMake: LightMaker? = null
    private var held: OneShotScene? = null

    /** True while a held light (a ringing call, the torch on...) is queued or playing. */
    @Volatile
    var holding = false
        private set

    /**
     * Shows a light at once, cutting short any other (they wait behind it), for as long as
     * something lasts: until [release] with the same [key], or its own end. Holding the same key
     * again does nothing.
     */
    fun hold(context: Context, key: String, make: LightMaker) {
        val app = context.applicationContext
        handler.post {
            if (heldKey == key) return@post
            heldMake?.let { queue.remove(it) }
            heldKey = key
            heldMake = make
            held = null
            holding = true
            queue.addFirst(make)
            val f = connect(app)
            if (scene != null) {
                // Cut the current light short; it isn't replayed.
                handler.removeCallbacks(tick)
                scene = null
                MatrixOverlay.end()
            }
            if (f.surface != null) next()
        }
    }

    /** Sends the held light with [key] an event made for its scene time (the volume's new level). */
    fun send(key: String, event: (Long) -> GlyphEvent) = handler.post {
        if (heldKey == key) held?.onEvent(event(SystemClock.uptimeMillis() - startedAt))
    }

    /** What [key] held is over: its light fades out (or is dropped if it hasn't started). */
    fun release(key: String) = handler.post {
        if (heldKey != key) return@post
        heldMake?.let { queue.remove(it) }
        held?.onEvent(GlyphEvent.End(SystemClock.uptimeMillis() - startedAt))
        unhold()
    }

    private fun unhold() {
        heldKey = null
        heldMake = null
        held = null
        holding = false
    }

    private fun connect(app: Context): MatrixFeed {
        handler.removeCallbacks(close)
        return feed ?: MatrixFeed(
            app, owner = "triggers", handler = handler,
            onReady = { next() },
            onProblem = { Log.w(TAG, it) },
            overlay = true,
        ).also {
            feed = it
            it.connect()
        }
    }

    private fun enqueue(app: Context, make: LightMaker) {
        if (queue.size >= MAX_QUEUED) return
        queue += make
        val f = connect(app)
        if (f.surface != null) next()
    }

    private fun next() {
        if (scene != null) return
        val surface = feed?.surface ?: return
        val make = queue.removeFirstOrNull() ?: run {
            handler.removeCallbacks(close)
            handler.postDelayed(close, KEEP_MS)
            return
        }
        scene = try {
            make(surface)
        } catch (e: Exception) {
            Log.e(TAG, "Could not build a light", e)
            null
        } ?: return next()
        if (make === heldMake) held = scene
        startedAt = SystemClock.uptimeMillis()
        MatrixOverlay.begin()
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = scene ?: return
            val f = feed ?: return
            val surface = f.surface ?: return
            val t = SystemClock.uptimeMillis() - startedAt
            if (t > s.durationMs) {
                finish()
                return
            }
            f.send(s.render(surface, t).toHardware(GlyphBrightness.SDK_MAX))
            handler.postDelayed(this, s.frameIntervalMs.coerceAtLeast(16))
        }
    }

    private fun finish() {
        if (scene === held) unhold()
        scene = null
        // Under it, the live visualizer or an animation sends its next frame; else hand the matrix back.
        if (!MatrixOwners.background) feed?.release()
        MatrixOverlay.end()
        next()
    }

    private val close = Runnable {
        if (scene == null && queue.isEmpty()) {
            feed?.close()
            feed = null
        }
    }
}

/** Watches the battery for the battery triggers, and phone events ([EventMonitor]), while any host is up. */
object TriggerMonitor {
    /**
     * How long Nothing's own charging light holds the matrix after plugging in: its battery toy
     * (`com.nothing.hearthstone` GlyphMatrixBatteryService) gets a 3 s timeout and ends with a hard
     * cut; app lights show again about 0.1 s later (measured on the Phone (3), 2026-12-13). Ours
     * starts at 3 s, so its 150 ms fade-in is mostly hidden and the hand-off looks pick up at once.
     */
    const val NOTHING_CHARGING_MS = 3_000L

    /** Broadcasts within this long of each other belong to the same plug-in. */
    private const val SAME_PLUG_MS = 2_000L

    private val hosts = mutableSetOf<String>()
    private var registered: Context? = null

    // Main thread (the receiver's). When the current plug-in happened, and the last charging state seen.
    private var plugAt = Long.MIN_VALUE / 2
    private var wasCharging: Boolean? = null

    /** The plug-in moment for a broadcast arriving now: the one just seen, or now if it's a new one. */
    private fun plugMoment(): Long {
        val now = SystemClock.uptimeMillis()
        if (now - plugAt > SAME_PLUG_MS) plugAt = now
        return plugAt
    }

    private fun justPlugged() = SystemClock.uptimeMillis() - plugAt <= SAME_PLUG_MS

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val s = TriggerSettings(context)
            when (intent.action) {
                // Nothing OS shows its own charging light first, as a Glyph Toy that outranks app
                // lights and can't be turned off; ours starts when it ends, so it's seen whole.
                // The charging light comes first of everything a plug-in sets off (see [battery]).
                Intent.ACTION_POWER_CONNECTED -> {
                    val at = plugMoment()
                    if (!s.charging) return
                    val (level, _) = BatteryInfo.now(context) ?: return
                    val style = s.chargingStyle
                    TriggerPlayer.playAt(context, at + NOTHING_CHARGING_MS) { ChargingScene(level, style) }
                }
                Intent.ACTION_POWER_DISCONNECTED -> TriggerPlayer.cancelWaiting()
                Intent.ACTION_BATTERY_CHANGED -> {
                    val charging = BatteryInfo.charging(intent)
                    // The battery broadcast can arrive before POWER_CONNECTED: a switch to charging is the same plug-in.
                    if (wasCharging == false && charging) plugMoment()
                    wasCharging = charging
                    battery(context, s, BatteryInfo.level(intent), charging)
                }
            }
        }
    }

    private fun battery(context: Context, s: TriggerSettings, level: Int, charging: Boolean) {
        if (charging || level > s.lowLevel + 3) {
            if (s.lowFired) s.lowFired = false
        } else if (s.low && level <= s.lowLevel && !s.lowFired) {
            s.lowFired = true
            TriggerPlayer.play(context) { BatteryAlertScene(level, low = true) }
        }
        if (!charging) {
            if (s.chargedFired) s.chargedFired = false
        } else if (s.charged && level >= s.chargedLevel && !s.chargedFired) {
            s.chargedFired = true
            if (justPlugged()) {
                // Plugged in already above the level: wait for Nothing's light, and go after our
                // charging light (due 1 ms earlier), so a hand-off look still picks up from Nothing's.
                TriggerPlayer.playAt(context, plugAt + NOTHING_CHARGING_MS + 1) { BatteryAlertScene(level, low = false) }
            } else {
                TriggerPlayer.play(context) { BatteryAlertScene(level, low = false) }
            }
        }
    }

    @Synchronized
    fun attach(context: Context, host: String) {
        hosts += host
        if (registered != null) return
        val app = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = app
        EventMonitor.attach(app)
    }

    @Synchronized
    fun detach(host: String) {
        hosts -= host
        if (hosts.isNotEmpty()) return
        registered?.let { runCatching { it.unregisterReceiver(receiver) } }
        registered = null
        EventMonitor.detach()
        wasCharging = null // the sticky broadcast on the next attach isn't a plug-in
    }
}

object Triggers {
    /** Whether the user gave Glyphiq notification access (needed for notification lights and Now playing). */
    fun hasNotificationAccess(context: Context): Boolean = context.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(context, GlyphNotificationListener::class.java))

    /**
     * Keeps exactly one host for the battery and event lights: none when they're all off, the
     * listener when it's connected, else [TriggerService].
     */
    fun sync(context: Context) {
        val s = TriggerSettings(context)
        val needService = s.needsHost && !GlyphNotificationListener.connected
        if (needService) TriggerService.start(context) else TriggerService.stop(context)
    }

    /** The notification's small icon as brightness 0..255 on the matrix (its shape, from the alpha). */
    fun iconPixels(context: Context, icon: Icon?, surface: MatrixSurface): IntArray? {
        val n = surface.size
        val drawable = runCatching { icon?.loadDrawable(context) }.getOrNull() ?: return null
        val inset = (n * 0.16).toInt()
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        drawable.setBounds(inset, inset, n - inset, n - inset)
        drawable.draw(Canvas(bmp))
        val out = IntArray(n * n)
        bmp.getPixels(out, 0, n, 0, 0, n, n)
        bmp.recycle()
        for (i in out.indices) out[i] = (out[i] ushr 24).takeIf { it >= 48 } ?: 0
        return out.takeIf { o -> o.count { it > 0 } >= 4 }
    }
}
