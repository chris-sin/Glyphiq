package com.oxkrish.glyphiq.show

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.oxkrish.glyphiq.MainActivity
import com.oxkrish.glyphiq.glyph.BACKGROUND_START_REFUSED
import com.oxkrish.glyphiq.glyph.ForegroundChannel
import com.oxkrish.glyphiq.glyph.MatrixFeed
import com.oxkrish.glyphiq.glyph.enterForeground
import com.oxkrish.glyphiq.glyph.foregroundNotification
import com.oxkrish.glyphiq.show.GlyphShow.TAG
import com.glyphiq.core.show.ShowPlayer

/**
 * Plays the chosen animation on the Glyph Matrix until the user stops it (in the app or from
 * the notification), also with the app closed or the screen off.
 *
 * It draws at 30 fps (two 60 Hz animation steps per tick) and sends only frames that changed, so
 * a slow message costs little. It takes no wake lock. A lost Glyph service is reconnected with
 * backoff ([MatrixFeed]); START_STICKY and app start bring it back after process death.
 * Everything runs on one background thread.
 */
class GlyphShowService : Service() {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var settings: ShowSettings
    private lateinit var feed: MatrixFeed

    // Handler thread only.
    private var started = false
    private var player: ShowPlayer? = null
    private var ticks = 0

    override fun onCreate() {
        super.onCreate()
        settings = ShowSettings(this)
        thread = HandlerThread("glyph-show").also { it.start() }
        handler = Handler(thread.looper)
        feed = MatrixFeed(
            this, owner = "show", handler = handler,
            onReady = { rebuild() },
            onProblem = { GlyphShow._problem.value = it },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { // from our own notification: already in the foreground
            settings.enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!enterForeground(NOTIFICATION_ID, notification(), TAG)) {
            GlyphShow._problem.value = BACKGROUND_START_REFUSED
            stopSelf()
            return START_NOT_STICKY
        }
        if (!settings.enabled || sleepTimerDone()) {
            settings.enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        GlyphShow._problem.value = null
        GlyphShow.setRunning(true)
        handler.post { if (!started) begin() }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.post {
            playOut()
            end()
        }
        thread.quitSafely()
        GlyphShow.setRunning(false)
        super.onDestroy()
    }

    private fun begin() {
        started = true
        settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        feed.connect()
        handler.post(tick)
        Log.i(TAG, "Started")
    }

    private fun end() {
        if (!started) return
        started = false
        settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        handler.removeCallbacksAndMessages(null)
        feed.close()
        GlyphShow.frames.value = null
        Log.i(TAG, "Stopped")
    }

    /** The animation's Out, if it has one, played to the end before the matrix is let go (at most 2 s). */
    private fun playOut() {
        val p = player ?: return
        if (!started) return
        handler.removeCallbacks(tick)
        p.leave()
        while (!p.done) {
            var row: IntArray? = null
            repeat(STEPS_PER_TICK) { row = p.next() }
            row?.let { feed.send(it) }
            SystemClock.sleep(TICK_MS)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!started) return
            val now = SystemClock.uptimeMillis()
            if (++ticks % TICKS_PER_SECOND == 0 && sleepTimerDone()) {
                Log.i(TAG, "Sleep timer ended")
                settings.enabled = false
                stopSelf()
                return
            }
            val p = player
            if (p != null) {
                var row: IntArray? = null
                repeat(STEPS_PER_TICK) { row = p.next() }
                row?.let { r ->
                    feed.send(r)
                    if (GlyphShow.frames.subscriptionCount.value > 0) GlyphShow.frames.value = r
                }
            }
            handler.postAtTime(this, now + TICK_MS)
        }
    }

    private fun rebuild() {
        val s = feed.surface ?: return
        player = try {
            GlyphShow._problem.value = null
            ShowPlayer(s, settings.spec, settings.tempo.toDouble())
        } catch (e: Exception) {
            Log.e(TAG, "Could not create the animation", e)
            null
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in settings.specKeys) handler.post {
            rebuild()
            notifyChanged()
        } else if (key == ShowSettings.KEY_STOP_AT) handler.post(::notifyChanged)
    }

    private fun sleepTimerDone(): Boolean = settings.stopAt.let { it > 0L && System.currentTimeMillis() >= it }

    private fun notifyChanged() {
        if (!started) return
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification()) }
    }

    private fun notification(): Notification {
        val stopAt = settings.stopAt
        return foregroundNotification(CHANNEL, if (settings.playsDesign) MainActivity.DESTINATION_DESIGNS else MainActivity.DESTINATION_ANIMATIONS, Intent(this, GlyphShowService::class.java).setAction(ACTION_STOP))
            .setContentTitle(settings.heading)
            .setContentText(if (stopAt > 0L) "On the Glyph Matrix · sleep timer" else "Playing on the Glyph Matrix")
            .apply {
                // A countdown to the sleep timer's end.
                if (stopAt > 0L) setWhen(stopAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            }
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.oxkrish.glyphiq.show.STOP"
        private val CHANNEL = ForegroundChannel("glyph_show", "Live animation and designs", "Shown while an animation or a design plays on the Glyph Matrix")
        private const val NOTIFICATION_ID = 8
        private const val TICK_MS = 33L
        private const val STEPS_PER_TICK = 2
        private const val TICKS_PER_SECOND = 30
    }
}
