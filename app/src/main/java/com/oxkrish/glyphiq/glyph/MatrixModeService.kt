package com.oxkrish.glyphiq.glyph

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import com.glyphiq.core.device.MatrixSurface
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The shared shape of the modes that drive the app matrix with the app closed (the live
 * visualizer, the animation player): a special-use foreground service whose state all lives on
 * one background thread ([handler]), with a [MatrixFeed], a Stop action in its notification and
 * START_STICKY, so it comes back after process death as long as the user left it on.
 *
 * Lifecycle: [onStartCommand] enters the foreground first (always: see [enterForeground]), then
 * the thread runs [onBegin] once; [onDestroy] runs [onEnd] there before the thread quits. Between
 * the two, [started] is true and changes to [prefs] reach [onPrefChanged] (on the main thread).
 */
abstract class MatrixModeService(
    private val threadName: String,
    private val feedOwner: String,
    private val notificationId: Int,
    private val stopAction: String,
    private val tag: String,
) : Service() {

    private lateinit var thread: HandlerThread
    protected lateinit var handler: Handler
        private set
    protected lateinit var feed: MatrixFeed
        private set

    private val number = latest.merge(threadName, 1, Int::plus)

    /** No newer service of this mode runs: switched off and on again quickly, the old one still ends while the new one plays. */
    protected val isLatest: Boolean get() = latest[threadName] == number

    /** Handler thread only: between [onBegin] and [onEnd]. */
    protected var started = false
        private set

    /** The mode's saved choices, listened to while [started]. */
    protected abstract val prefs: SharedPreferences

    /** The user wants the mode on (saved, so restarts resume it). */
    protected abstract var enabled: Boolean

    /** Whether to run when started; false stops the service and turns the mode off. */
    protected open fun shouldRun(): Boolean = enabled

    /** The notification to enter the foreground with. */
    protected abstract fun startNotification(): Notification

    /** Android refused the foreground: report [BACKGROUND_START_REFUSED]. */
    protected abstract fun onStartRefused()

    /** Main thread: the service runs (or stops), for the UI's flows. */
    protected abstract fun onRunning(running: Boolean)

    /** Handler thread: false to not start at all (the mode then stops itself). */
    protected open fun canBegin(): Boolean = true

    /** Handler thread: the mode starts, after the feed began connecting. */
    protected abstract fun onBegin()

    /** Handler thread, still [started]: let go of everything but the feed, which closes after. */
    protected abstract fun onEnd()

    protected abstract fun onMatrixReady(surface: MatrixSurface)

    protected abstract fun onMatrixProblem(message: String)

    /** Main thread: [key] changed in [prefs]. */
    protected abstract fun onPrefChanged(key: String?)

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> onPrefChanged(key) }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread(threadName).also { it.start() }
        handler = Handler(thread.looper)
        feed = MatrixFeed(this, owner = feedOwner, handler = handler, onReady = ::onMatrixReady, onProblem = ::onMatrixProblem)
    }

    final override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == stopAction) { // from our own notification: already in the foreground
            enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!enterForeground(notificationId, startNotification(), tag)) {
            onStartRefused()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!shouldRun()) {
            enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        onRunning(true)
        handler.post { if (!started) begin() }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        onRunning(false)
        handler.post(::end)
        thread.quitSafely() // runs end() first
        super.onDestroy()
    }

    /** Shows [notification] in place of the current one. */
    protected fun updateNotification(notification: Notification) {
        runCatching { getSystemService(NotificationManager::class.java).notify(notificationId, notification) }
    }

    private fun begin() {
        if (!canBegin()) return
        started = true
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        feed.connect()
        onBegin()
    }

    private fun end() {
        if (!started) return
        onEnd()
        started = false
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        handler.removeCallbacksAndMessages(null)
        feed.close()
        Log.i(tag, "Stopped")
    }

    companion object {
        /** How many services each mode has had, by thread name. */
        private val latest = ConcurrentHashMap<String, Int>()

        /** 30 fps on the matrix; effects and animations still step at 60 Hz ([STEPS_PER_TICK] per tick). */
        const val TICK_MS = 33L
        const val STEPS_PER_TICK = 2

        /** Runs [step] [STEPS_PER_TICK] times and returns the last result: one tick's frame. */
        inline fun <T> perTick(step: () -> T): T {
            repeat(STEPS_PER_TICK - 1) { step() }
            return step()
        }
    }
}

/** Sets [value] only while someone collects this flow, so an unwatched mode does no preview work. */
fun <T> MutableStateFlow<T>.setIfWatched(value: T) {
    if (subscriptionCount.value > 0) this.value = value
}
