package com.oxkrish.glyphiq.trigger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.glyph.WakeAlarm

/**
 * Lights that play again while their notification is still there and the phone lies unused:
 * every [TriggerSettings.remindEvery] minutes, for at most [TriggerSettings.REMIND_FOR_MS].
 * Several waiting take turns (up to three a round). Unlocking the phone clears them: you've seen it.
 * Main thread only.
 */
internal class NotificationReminders(private val listener: NotificationListenerService) {
    private class Waiting(val since: Long, val always: Boolean, val make: LightMaker)

    private val waiting = LinkedHashMap<String, Waiting>()
    private val alarm = WakeAlarm(listener, "remind", ::round)

    /** Registered while something waits. */
    private var unlocks: BroadcastReceiver? = null

    /** Remembers the light [make] of notification [key]; [always] = it may play in quiet hours. */
    fun add(key: String, always: Boolean, make: LightMaker) {
        val every = TriggerSettings(listener).remindEvery
        if (every <= 0) return
        waiting.remove(key)
        waiting[key] = Waiting(System.currentTimeMillis(), always, make)
        if (waiting.size > 10) waiting.remove(waiting.keys.first())
        watchUnlocks()
        alarm.set(every * MINUTE)
    }

    fun remove(key: String) {
        if (waiting.remove(key) != null && waiting.isEmpty()) clear()
    }

    fun clear() {
        waiting.clear()
        alarm.cancel()
        unlocks?.let(listener::unregisterReceiver)
        unlocks = null
    }

    private fun watchUnlocks() {
        if (unlocks != null) return
        unlocks = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = clear()
        }
        // Exported, as in EventMonitor: System UI sends this protected broadcast, not the system itself.
        ContextCompat.registerReceiver(listener, unlocks, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED)
    }

    private fun round() {
        val s = TriggerSettings(listener)
        val now = System.currentTimeMillis()
        if (!s.notify || s.remindEvery <= 0 || listener.screenOn()) return clear()
        waiting.entries.removeAll { now - it.value.since > TriggerSettings.REMIND_FOR_MS }
        // Only what's still in the shade.
        val active = runCatching { listener.activeNotifications.map { it.key }.toSet() }.getOrNull()
        if (active != null) waiting.keys.retainAll(active)
        if (waiting.isEmpty()) return clear()
        if (!TriggerPlayer.holding) {
            val due = waiting.values.toList().takeLast(3).filter { !s.inQuietHours(now) || it.always }
            due.forEach { TriggerPlayer.play(listener, it.make) }
            Log.d(TAG, "Reminder: ${due.size} of ${waiting.size} waiting")
        }
        alarm.set(s.remindEvery * MINUTE)
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
