package com.oxkrish.glyphiq.show

import android.app.Notification
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import com.oxkrish.glyphiq.MainActivity
import com.oxkrish.glyphiq.design.MyPicture
import com.oxkrish.glyphiq.glyph.BACKGROUND_START_REFUSED
import com.oxkrish.glyphiq.glyph.ForegroundChannel
import com.oxkrish.glyphiq.glyph.MatrixModeService
import com.oxkrish.glyphiq.glyph.foregroundNotification
import com.oxkrish.glyphiq.glyph.setIfWatched
import com.oxkrish.glyphiq.glyph.WakeAlarm
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.oxkrish.glyphiq.show.GlyphShow.TAG
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.show.ShowPlayer

/**
 * Plays the chosen animation on the Glyph Matrix until the user stops it (in the app or from
 * the notification), also with the app closed or the screen off.
 *
 * It draws at 30 fps (two 60 Hz animation steps per tick) and sends only frames that changed, so
 * a slow message costs little. It takes no wake lock. A lost Glyph service is reconnected with
 * backoff ([com.oxkrish.glyphiq.glyph.MatrixFeed]); START_STICKY and app start bring it back
 * after process death. Everything runs on one background thread ([MatrixModeService]).
 */
class GlyphShowService : MatrixModeService("glyph-show", "show", NOTIFICATION_ID, ACTION_STOP, TAG) {

    private lateinit var settings: ShowSettings
    override val prefs: SharedPreferences get() = settings.prefs
    override var enabled: Boolean
        get() = settings.enabled
        set(value) {
            settings.enabled = value
        }

    // Handler thread only.
    private var player: ShowPlayer? = null
    private var ticks = 0

    override fun onCreate() {
        super.onCreate()
        settings = ShowSettings(this)
    }

    override fun shouldRun() = settings.enabled && !sleepTimerDone()

    override fun startNotification() = notification()

    override fun onStartRefused() {
        GlyphShow._problem.value = BACKGROUND_START_REFUSED
    }

    override fun onRunning(running: Boolean) {
        if (running) GlyphShow._problem.value = null
        GlyphShow.setRunning(running)
        armSleepAlarm(running)
    }

    /** A newly picked picture shows at once. */
    private val onPicture: () -> Unit = { handler.post { if (started && settings.effect.ownPicture) rebuild() } }

    /** The timer's end with the phone asleep, when [tick] stands still. Main thread only. */
    private val sleepAlarm by lazy { WakeAlarm(this, "sleep") { handler.post(::sleepIfDone) } }

    private fun armSleepAlarm(running: Boolean = true) {
        val stopAt = settings.stopAt
        if (running && stopAt > 0L) sleepAlarm.set(stopAt - System.currentTimeMillis()) else sleepAlarm.cancel()
    }

    override fun onBegin() {
        MyPicture.listeners += onPicture
        handler.post(tick)
        Log.i(TAG, "Started")
    }

    override fun onEnd() {
        MyPicture.listeners -= onPicture
        playOut()
        if (isLatest) GlyphShow.frames.value = null
    }

    /** The animation's Out, if it has one, played to the end before the matrix is let go (at most 2 s), unless another mode wants it. */
    private fun playOut() {
        val p = player ?: return
        handler.removeCallbacks(tick)
        p.leave()
        while (!p.done && isLatest && !LiveVisualizer.ownsMatrix) {
            feed.send(perTick { p.next() })
            SystemClock.sleep(TICK_MS)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!started) return
            val now = SystemClock.uptimeMillis()
            if (++ticks % TICKS_PER_SECOND == 0 && sleepIfDone()) return
            player?.let { p ->
                val row = perTick { p.next() }
                feed.send(row)
                GlyphShow.frames.setIfWatched(row)
            }
            handler.postAtTime(this, now + TICK_MS)
        }
    }

    override fun onMatrixReady(surface: MatrixSurface) = rebuild()

    override fun onMatrixProblem(message: String) {
        GlyphShow._problem.value = message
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

    override fun onPrefChanged(key: String?) {
        if (key in settings.specKeys) handler.post {
            rebuild()
            notifyChanged()
        } else if (key == ShowSettings.KEY_STOP_AT) {
            armSleepAlarm()
            handler.post(::notifyChanged)
        }
    }

    private fun sleepTimerDone(): Boolean = settings.stopAt.let { it > 0L && System.currentTimeMillis() >= it }

    /** Handler thread: stops when the sleep timer is over; true if it did. */
    private fun sleepIfDone(): Boolean {
        if (!started || !sleepTimerDone()) return false
        Log.i(TAG, "Sleep timer ended")
        settings.enabled = false
        stopSelf()
        return true
    }

    private fun notifyChanged() {
        if (started) updateNotification(notification())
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
        private const val TICKS_PER_SECOND = 30
    }
}
