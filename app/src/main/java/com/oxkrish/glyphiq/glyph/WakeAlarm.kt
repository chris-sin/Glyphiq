package com.oxkrish.glyphiq.glyph

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Calls [onAlarm] (main thread) after a while, also when the phone fell asleep meanwhile: a Handler's
 * clock stands still then. One alarm at a time, and only while the app's process lives. Android may
 * bring it a little late to save power. Main thread only; [name] tells the app's alarms apart.
 */
internal class WakeAlarm(private val context: Context, private val name: String, private val onAlarm: () -> Unit) {
    // Lazy: a service that has one as a field makes it before Android gives the service its context.
    private val app by lazy { context.applicationContext }
    private val action by lazy { "${app.packageName}.alarm.$name" }

    /** When it is due (`SystemClock.elapsedRealtime`), or null. */
    private var due: Long? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (due == null) return
            clear()
            onAlarm()
        }
    }

    /** Due in [delayMs], in place of the one before. */
    fun set(delayMs: Long) {
        if (due == null) ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        val at = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(0)
        due = at
        alarms().setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending())
    }

    /** Due in [delayMs] at the latest: one that comes sooner stays (whoever it wakes looks again and sets the rest). */
    fun setBy(delayMs: Long) {
        if ((due ?: Long.MAX_VALUE) > SystemClock.elapsedRealtime() + delayMs) set(delayMs)
    }

    fun cancel() {
        if (due == null) return
        alarms().cancel(pending())
        clear()
    }

    private fun clear() {
        due = null
        app.unregisterReceiver(receiver)
    }

    private fun alarms() = app.getSystemService(AlarmManager::class.java)

    private fun pending() = PendingIntent.getBroadcast(app, 0, Intent(action).setPackage(app.packageName), PendingIntent.FLAG_IMMUTABLE)
}
