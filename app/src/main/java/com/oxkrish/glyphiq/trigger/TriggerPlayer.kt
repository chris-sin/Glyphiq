package com.oxkrish.glyphiq.trigger

import com.glyphiq.core.device.MatrixSurface
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.oxkrish.glyphiq.glyph.MatrixFeed
import com.oxkrish.glyphiq.glyph.MatrixOverlay
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.OneShotScene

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
    /** The matrix [scene] was made for: it keeps it to its end, even if another phone is simulated meanwhile. */
    private var sceneSurface: MatrixSurface? = null

    /** What lasts now (a call, the torch), by key, the last one on top; those under it show again when it is over. */
    private val holds = LinkedHashMap<String, LightMaker>()

    // The top one's key (a call's notification key, an event's id), its maker and its scene once playing.
    private var heldKey: String? = null
    private var heldMake: LightMaker? = null
    private var held: OneShotScene? = null
    private var heldComesBack = true

    /** The light under all others ([rest]): it plays whenever nothing else does. */
    private var resting: LightMaker? = null
    private var restingScene: OneShotScene? = null

    /** True while a held light (a ringing call, the torch on...) is queued or playing. */
    @Volatile
    var holding = false
        private set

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

    fun cancelWaiting() {
        handler.removeCallbacksAndMessages(WAITING)
        handler.post(::next) // nothing else to play: lets the connection made for it go
    }

    /**
     * Shows a light at once, cutting short any other (they wait behind it), for as long as
     * something lasts: until [release] with the same [key], or its own end. Holding the same key
     * again does nothing. A light it covers that was held too shows again after, if it [comesBack].
     */
    fun hold(context: Context, key: String, comesBack: Boolean = true, make: LightMaker) {
        val app = context.applicationContext
        handler.post {
            if (heldKey == key) return@post
            if (!heldComesBack) holds.remove(heldKey)
            heldMake?.let { queue.remove(it) }
            holds.remove(key)
            holds[key] = make
            heldComesBack = comesBack
            top()
            val f = connect(app)
            cut()
            if (f.surface != null) next()
        }
    }

    /**
     * Keeps a light on the matrix under all others (progress): any other light cuts in, and it comes
     * back after. Replaces the one before.
     */
    fun rest(context: Context, make: LightMaker) {
        val app = context.applicationContext
        handler.post {
            resting = make
            if (restingScene != null) cut()
            if (connect(app).surface != null) next()
        }
    }

    /** The resting light is over: it shows that it is [done], fades out, or goes at [once] when an app screen needs the matrix. */
    fun endRest(once: Boolean, done: Boolean = false) = handler.post {
        resting = null
        if (once && restingScene != null) cut()
        restingScene?.onEvent(GlyphEvent.End(SystemClock.uptimeMillis() - startedAt, done))
        if (done) restingScene = null // it plays to its end, also when the next one is waiting
        if (scene == null) next() // nothing left: lets the matrix go
    }

    /** The resting light's new [level], its time set to now. */
    fun sendResting(level: GlyphEvent.Level) = handler.post { restingScene?.onEvent(level.copy(timeMs = SystemClock.uptimeMillis() - startedAt)) }

    /** Cuts the current light short; it isn't replayed (a resting one comes back by itself). */
    private fun cut() {
        if (scene == null) return
        handler.removeCallbacks(tick)
        scene = null
        restingScene = null
        MatrixOverlay.end()
    }

    /** Sends the held light with [key] an event made for its scene time (the volume's new level). */
    fun send(key: String, event: (Long) -> GlyphEvent) = handler.post {
        if (heldKey == key) held?.onEvent(event(SystemClock.uptimeMillis() - startedAt))
    }

    /** What [key] held is over: its light fades out (or is dropped if it hasn't started). */
    fun release(key: String) = handler.post {
        if (heldKey != key) {
            holds.remove(key)
            return@post
        }
        heldMake?.let { queue.remove(it) }
        held?.onEvent(GlyphEvent.End(SystemClock.uptimeMillis() - startedAt))
        unhold()
    }

    /** The top held light is over: the one under it is next. */
    private fun unhold() {
        holds.remove(heldKey)
        heldComesBack = true
        top()
    }

    /** Puts the last of [holds] first in line. */
    private fun top() {
        val last = holds.entries.lastOrNull()
        heldKey = last?.key
        heldMake = last?.value
        held = null
        holding = last != null
        heldMake?.let(queue::addFirst)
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
        if (restingScene != null) cut()
        if (f.surface != null) next()
    }

    private fun next() {
        if (scene != null) return
        val surface = feed?.surface ?: return
        val make = queue.removeFirstOrNull() ?: resting ?: run {
            feed?.release()
            handler.removeCallbacks(close)
            handler.postDelayed(close, KEEP_MS)
            return
        }
        scene = try {
            make(surface)
        } catch (e: Exception) {
            Log.e(TAG, "Could not build a light", e)
            if (make === resting) resting = null // or it would be tried for ever
            null
        } ?: run {
            if (make === heldMake) unhold() // or it would hold back every notification light
            return next()
        }
        sceneSurface = surface
        if (make === heldMake) held = scene
        restingScene = scene.takeIf { make === resting }
        startedAt = SystemClock.uptimeMillis()
        MatrixOverlay.begin()
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = scene ?: return
            val f = feed ?: return
            val surface = sceneSurface ?: return
            val t = SystemClock.uptimeMillis() - startedAt
            if (t > s.durationMs) {
                finish()
                return
            }
            f.send(s.render(surface, t).toHardware(GlyphBrightness.SDK_MAX), lasting = s === restingScene)
            handler.postDelayed(this, s.frameIntervalMs.coerceAtLeast(16))
        }
    }

    private fun finish() {
        if (scene === held) unhold()
        scene = null
        restingScene = null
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
