package com.oxkrish.glyphiq.trigger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.oxkrish.glyphiq.toy.BatteryInfo
import com.glyphiq.core.moments.BatteryLight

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
                    TriggerPlayer.playAt(context, at + NOTHING_CHARGING_MS) { s.batteryScene(BatteryLight.CHARGING, level) }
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
            TriggerPlayer.play(context) { s.batteryScene(BatteryLight.LOW, level) }
        }
        if (!charging) {
            if (s.chargedFired) s.chargedFired = false
        } else if (s.charged && level >= s.chargedLevel && !s.chargedFired) {
            s.chargedFired = true
            if (justPlugged()) {
                // Plugged in already above the level: wait for Nothing's light, and go after our
                // charging light (due 1 ms earlier), so a hand-off look still picks up from Nothing's.
                TriggerPlayer.playAt(context, plugAt + NOTHING_CHARGING_MS + 1) { s.batteryScene(BatteryLight.CHARGED, level) }
            } else {
                TriggerPlayer.play(context) { s.batteryScene(BatteryLight.CHARGED, level) }
            }
        }
    }

    @Synchronized
    fun attach(context: Context, host: String) {
        hosts += host
        if (registered != null) return
        val app = context.applicationContext
        app.listenFor(receiver, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_CHANGED)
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
