package com.oxkrish.glyphiq.trigger

import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log

/**
 * Lights that play again while their notification is still there and the phone lies unused:
 * every [TriggerSettings.remindEvery] minutes, for at most [TriggerSettings.REMIND_FOR_MS].
 * Several waiting take turns (up to three a round). Using the phone clears them: you've seen it.
 * Main thread only.
 */
internal class NotificationReminders(private val listener: NotificationListenerService) {
    private class Waiting(val since: Long, val always: Boolean, val make: LightMaker)

    private val handler = Handler(Looper.getMainLooper())
    private val waiting = LinkedHashMap<String, Waiting>()
    private val tick = Runnable { round() }

    /** Remembers the light [make] of notification [key]; [always] = it may play in quiet hours. */
    fun add(key: String, always: Boolean, make: LightMaker) {
        val every = TriggerSettings(listener).remindEvery
        if (every <= 0) return
        waiting.remove(key)
        waiting[key] = Waiting(System.currentTimeMillis(), always, make)
        if (waiting.size > 10) waiting.remove(waiting.keys.first())
        schedule(every)
    }

    fun remove(key: String) {
        if (waiting.remove(key) != null && waiting.isEmpty()) handler.removeCallbacks(tick)
    }

    fun clear() {
        waiting.clear()
        handler.removeCallbacks(tick)
    }

    private fun schedule(everyMin: Int) {
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, everyMin * 60_000L)
    }

    private fun round() {
        val s = TriggerSettings(listener)
        val now = System.currentTimeMillis()
        if (!s.notify || s.remindEvery <= 0 || listener.screenOn()) return clear()
        waiting.entries.removeAll { now - it.value.since > TriggerSettings.REMIND_FOR_MS }
        // Only what's still in the shade.
        val active = runCatching { listener.activeNotifications.map { it.key }.toSet() }.getOrNull()
        if (active != null) waiting.keys.retainAll(active)
        if (waiting.isEmpty()) return
        if (!TriggerPlayer.holding) {
            val due = waiting.values.toList().takeLast(3).filter { !s.inQuietHours(now) || it.always }
            due.forEach { TriggerPlayer.play(listener, it.make) }
            Log.d(TAG, "Reminder: ${due.size} of ${waiting.size} waiting")
        }
        schedule(s.remindEvery)
    }
}
