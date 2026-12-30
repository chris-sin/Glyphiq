package com.oxkrish.glyphiq.trigger

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.util.Log
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.progress.Progress
import com.glyphiq.core.progress.ProgressBoard
import com.glyphiq.core.scene.GlyphEvent
import com.oxkrish.glyphiq.glyph.MatrixOwners
import com.oxkrish.glyphiq.glyph.WakeAlarm

/**
 * Progress indicators: keeps the progress of ongoing notifications on the matrix, one at a time,
 * under every other light of ours ([TriggerPlayer.rest]). Lives with the notification listener;
 * everything runs on the main thread.
 */
object ProgressMonitor {
    private val main = Handler(Looper.getMainLooper())
    private val board = ProgressBoard()
    private val icons = HashMap<String, Icon?>()
    private val seen = LinkedHashSet<String>()
    private var listener: GlyphNotificationListener? = null
    private var settings: TriggerSettings? = null

    /** Looks again when the one shown has stood still for too long, also with the phone asleep. */
    private var stall: WakeAlarm? = null

    /** The notification on the matrix, and the level and time left it shows. */
    private var shown: String? = null
    @Volatile
    private var level = GlyphEvent.Level(0, 0f)

    /** A setting or the icon changed: the light is drawn afresh. */
    private var restyle = false

    /** Apps that showed progress since Glyphiq started (memory only), the latest first: they lead the app list. */
    fun recentApps(): List<String> = seen.toList().asReversed()

    private val refresh = Runnable { show() }

    /** The screen went on or off, or an app screen took or left the matrix: look again. */
    fun refresh() {
        main.removeCallbacks(refresh)
        main.post(refresh)
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || !TriggerSettings.PROGRESS_KEYS.matchesAt(key, 0)) return@OnSharedPreferenceChangeListener
        if (key == TriggerSettings.KEY_PROGRESS_STILL) return@OnSharedPreferenceChangeListener refresh()
        restyle = true
        // A look or its settings (also each step of a slider's drag) only redraws; which apps, and the switch, read again.
        if (key.startsWith("event_") && key != "event_progress" || key.startsWith("progress_look_")) refresh() else readAll()
    }

    fun attach(l: GlyphNotificationListener) {
        if (listener != null) detach()
        listener = l
        stall = WakeAlarm(l, "stall", ::show)
        settings = TriggerSettings(l).also { it.prefs.registerOnSharedPreferenceChangeListener(prefsListener) }
        l.listenFor(screen, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF)
        readAll()
    }

    fun detach() {
        val l = listener ?: return
        settings?.prefs?.unregisterOnSharedPreferenceChangeListener(prefsListener)
        runCatching { l.unregisterReceiver(screen) }
        listener = null
        settings = null
        forget()
        show()
        stall = null
    }

    private fun forget() {
        board.clear()
        icons.clear()
    }

    /** What is already under way: on connecting and when a setting changes. */
    private fun readAll() {
        if (settings?.lights(PhoneEvent.PROGRESS) == true) {
            runCatching { listener?.activeNotifications }.getOrNull()?.forEach { sbn ->
                // One that can't be read must not hide the others (see the listener's safely).
                runCatching { read(sbn) }.onFailure { Log.w(TAG, "Unreadable notification: ${it.javaClass.simpleName}") }
            }
        } else {
            forget()
        }
        show()
    }

    fun onPosted(sbn: StatusBarNotification) {
        if (settings?.lights(PhoneEvent.PROGRESS) != true) return
        read(sbn)
        show()
    }

    fun onRemoved(key: String) = over(key, replaced = false)

    /** Nothing under way with [key] any more: its light says so if it got to its end. */
    private fun over(key: String, replaced: Boolean) {
        val done = board.remove(key, System.currentTimeMillis())?.finished(System.currentTimeMillis(), replaced) == true
        icons.remove(key)
        if (shown != key) return
        if (done) celebrate()
        show()
    }

    private fun celebrate() {
        if (hidden()) return
        Log.d(TAG, "Progress: done")
        shown = null
        TriggerPlayer.endRest(once = false, done = true)
    }

    /** No light now: switched off, an app screen has the matrix, or only with the screen off. */
    private fun hidden(): Boolean {
        val c = listener
        val s = settings
        return c == null || s == null || !s.lights(PhoneEvent.PROGRESS) || MatrixOwners.screen || s.progressScreenOff && c.screenOn()
    }

    private fun read(sbn: StatusBarNotification) {
        val l = listener ?: return
        val pkg = sbn.packageName
        if (pkg == l.packageName || settings?.progressFrom(pkg) != true) return
        val n = sbn.notification
        val reading = n.progress(l)
        if (reading == null && !n.underWay) return over(sbn.key, replaced = true)
        board.update(sbn.key, pkg, n.category == Notification.CATEGORY_NAVIGATION, reading, System.currentTimeMillis(), n.distance())
        val icon = n.smallIcon
        if (sbn.key == shown && !Triggers.sameIcon(l, icon, icons[sbn.key])) restyle = true // the next turn's arrow
        icons[sbn.key] = icon
        if (board[sbn.key] != null) {
            seen.remove(pkg)
            seen.add(pkg)
        }
    }

    /** Puts the first in line on the matrix, moves its level, or lets the light go. */
    private fun show() {
        main.removeCallbacks(refresh)
        val c = listener?.applicationContext
        val s = settings
        val now = System.currentTimeMillis()
        val stillMs = (s?.progressStillFor ?: 0) * 60_000L
        val top = if (s == null || hidden()) null else board.top(now, stillMs, s::progressFrom)
        // A countdown at its end, while its app still rings.
        if (shown?.let { board[it]?.ended(now) } == true) celebrate()
        if (c == null || s == null || top == null) {
            stall?.cancel()
            if (shown == null) return
            Log.d(TAG, "Progress: over, stalled or hidden")
            shown = null
            TriggerPlayer.endRest(once = MatrixOwners.screen)
            return
        }
        level = GlyphEvent.Level(0, top.level(now), top.left(now), top.distance)
        if (shown != top.key || restyle) draw(c, s, top) else TriggerPlayer.sendResting(level)
        if (top.ticking) {
            stall?.cancel()
            main.postDelayed(refresh, (top.left(now)?.ms ?: TICK_MS).coerceIn(50, TICK_MS))
        } else {
            stall?.setBy(stillMs - top.stillFor(now))
        }
    }

    /** Makes [top]'s light, in the look of its app. */
    private fun draw(c: Context, s: TriggerSettings, top: Progress) {
        restyle = false
        // Which look only, never the app or its text.
        Log.d(TAG, "Progress: shown")
        var entered = shown == top.key
        shown = top.key
        val look = s.progressAppLook(top.app) ?: s.progressLook()
        val values = s.eventValues(PhoneEvent.PROGRESS, look)
        val icon = icons[top.key]
        // Made again after a light that covered it, so it reads the level as it is then.
        TriggerPlayer.rest(c) {
            VolumeScene(level.level, look, values, lasting = true, icon = Triggers.iconPixels(c, icon, Triggers.FULL_SIZE), entered = entered)
                .apply { onEvent(level) }.also { entered = false }
        }
    }

    private const val TICK_MS = 1_000L
}
