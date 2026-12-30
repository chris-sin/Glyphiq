package com.oxkrish.glyphiq.trigger

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.ContextCompat
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.input.ShakeDetector
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.scene.GlyphEvent

/**
 * Watches the phone for the event lights while a trigger host is up ([TriggerMonitor]): screen
 * off and unlock, the volume, the torch, the call audio mode and, while the
 * screen is on, shakes. Alarms come from the notification listener ([onNotification]). Needs no
 * permission. Everything runs on the main thread; each callback checks its event's switch.
 */
object EventMonitor {
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var settings: TriggerSettings? = null

    /** The light [e] shows, as set by the user. */
    private fun light(s: TriggerSettings, e: PhoneEvent): LightMaker {
        val look = s.eventLook(e)
        val values = s.eventValues(e, look)
        val moment = e.moment()
        return { surface -> MomentScene(look, values, moment, surface, lasting = e.held) }
    }

    private fun play(e: PhoneEvent) {
        val c = app ?: return
        val s = settings ?: return
        log(e, s)
        if (s.lights(e)) TriggerPlayer.play(c, light(s, e))
    }

    /** Which event happened and whether it lights (nothing else). */
    private fun log(e: PhoneEvent, s: TriggerSettings, on: Boolean = true) =
        Log.d(TAG, "Event ${e.id}" + (if (!on) " ended" else if (s.lights(e)) ": light" else ": off"))

    // Held events under way.
    private val ongoing = mutableSetOf<PhoneEvent>()

    /** Holds [e]'s light while [on], else releases it; only on a change. */
    private fun held(e: PhoneEvent, on: Boolean) {
        val c = app ?: return
        val s = settings ?: return
        if (!(if (on) ongoing.add(e) else ongoing.remove(e))) return
        log(e, s, on)
        if (on && s.lights(e)) TriggerPlayer.hold(c, e.id, make = light(s, e)) else TriggerPlayer.release(e.id)
    }

    // Screen, unlock and volume.
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> play(PhoneEvent.UNLOCK)
                Intent.ACTION_SCREEN_OFF -> {
                    play(PhoneEvent.LOCK)
                    listenForShakes()
                }
                Intent.ACTION_SCREEN_ON -> listenForShakes()
                VOLUME_CHANGED -> if (intent.getIntExtra(EXTRA_STREAM, -1) == AudioManager.STREAM_MUSIC) volume(context)
            }
        }
    }

    // The volume. Android hands a background app each change about 0.5 s late, so once one arrives,
    // the level is read directly, 30 times a second, for as long as its light shows: later presses
    // show at once, and their late broadcasts find the level already shown.
    private var shownLevel = -1f
    private var changedAt = 0L
    private val poll = object : Runnable {
        override fun run() {
            val c = app ?: return
            when {
                musicLevel(c) != shownLevel -> volume(c) // which schedules the next check
                SystemClock.uptimeMillis() - changedAt < VolumeScene.HOLD_MS -> main.postDelayed(this, POLL_MS)
                else -> shownLevel = -1f
            }
        }
    }

    private fun musicLevel(context: Context): Float {
        val audio = context.getSystemService(AudioManager::class.java)
        val min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        return (audio.getStreamVolume(AudioManager.STREAM_MUSIC) - min).toFloat() /
            (audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) - min).coerceAtLeast(1)
    }

    private fun volume(context: Context) {
        val s = settings ?: return
        val level = musicLevel(context)
        if (level == shownLevel) return
        log(PhoneEvent.VOLUME, s)
        if (!s.lights(PhoneEvent.VOLUME)) return
        shownLevel = level
        changedAt = SystemClock.uptimeMillis()
        val look = s.volumeLook()
        val values = s.eventValues(PhoneEvent.VOLUME, look)
        TriggerPlayer.hold(context, PhoneEvent.VOLUME.id, comesBack = false) { VolumeScene(level, look, values) }
        TriggerPlayer.send(PhoneEvent.VOLUME.id) { GlyphEvent.Level(it, level) }
        main.removeCallbacks(poll)
        main.postDelayed(poll, POLL_MS)
    }

    // The torch. (There is no camera event: Android tells background apps nothing about a camera in
    // use on the Phone (3), whose camera app opens a camera hidden from apps; checked 2026-12-22.)
    private val torches = mutableSetOf<String>()

    private val torch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (enabled) torches += id else torches -= id
            held(PhoneEvent.TORCH, torches.isNotEmpty())
        }
    }

    private val mode = AudioManager.OnModeChangedListener { m ->
        held(PhoneEvent.IN_CALL, m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION)
    }

    // Shakes: the accelerometer, only while the screen is on and Shake is switched on.
    private val shakes = ShakeDetector()
    private var shaking = false
    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (shakes.update(e.timestamp / 1_000_000, e.values[0], e.values[1], e.values[2])) play(PhoneEvent.SHAKE)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private fun listenForShakes() {
        val c = app ?: return
        val s = settings ?: return
        val sensors = c.getSystemService(SensorManager::class.java)
        val want = s.lights(PhoneEvent.SHAKE) && c.screenOn()
        shakes.threshold = ShakeDetector.LEVELS.getOrElse(s.shakeLevel) { ShakeDetector.LEVELS[1] }.second
        if (want == shaking) return
        shaking = want
        if (want) {
            // 25 Hz is plenty for a shake's swings, and batched delivery lets the CPU sleep between them.
            sensors.registerListener(shakeListener, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SHAKE_SAMPLE_US, SHAKE_BATCH_US)
        } else {
            sensors.unregisterListener(shakeListener)
        }
    }

    // A switch changed in the app: start or stop listening for shakes, and let go of a light now off.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        listenForShakes()
        val s = settings ?: return@OnSharedPreferenceChangeListener
        PhoneEvent.entries.filter { it.held && !s.lights(it) }.forEach { TriggerPlayer.release(it.id) }
    }

    /**
     * An alarm or timer rings while its notification is up with a full-screen intent or a
     * repeating sound (upcoming-alarm notifications have neither).
     */
    fun onNotification(sbn: StatusBarNotification, posted: Boolean) {
        val n = sbn.notification
        val key = sbn.key
        if (n.category != Notification.CATEGORY_ALARM) {
            main.post { if (alarms.remove(key)) held(PhoneEvent.ALARM, alarms.isNotEmpty()) }
            return
        }
        val ringing = posted && (n.fullScreenIntent != null || n.flags and Notification.FLAG_INSISTENT != 0)
        // Its shape only, never the app or text.
        Log.d(TAG, "Alarm notification: full screen ${n.fullScreenIntent != null}, ongoing ${sbn.isOngoing}, posted $posted -> ringing $ringing")
        main.post {
            if (ringing) alarms += key else alarms -= key
            held(PhoneEvent.ALARM, alarms.isNotEmpty())
        }
    }

    /** The ringing alarms' notifications: another alarm app's running timer must not end them. */
    private val alarms = mutableSetOf<String>()

    /** Notification access is gone, and with it the word that an alarm ended. */
    fun alarmsUnknown() = main.post {
        alarms.clear()
        held(PhoneEvent.ALARM, false)
    }

    fun attach(context: Context) = main.post {
        if (app != null) return@post
        val c = context.applicationContext
        app = c
        settings = TriggerSettings(c).also { it.prefs.registerOnSharedPreferenceChangeListener(prefsListener) }
        c.listenFor(receiver, Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, VOLUME_CHANGED)
        // System UI (an app, not the system) sends the unlock, so a not-exported receiver never gets it.
        // Only the system may send this protected broadcast, so exporting it is safe.
        ContextCompat.registerReceiver(c, receiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED)
        c.getSystemService(CameraManager::class.java).registerTorchCallback(torch, main)
        c.getSystemService(AudioManager::class.java).addOnModeChangedListener(c.mainExecutor, mode)
        listenForShakes()
    }

    fun detach() = main.post {
        val c = app ?: return@post
        runCatching { c.unregisterReceiver(receiver) }
        main.removeCallbacks(poll)
        shownLevel = -1f
        c.getSystemService(CameraManager::class.java).unregisterTorchCallback(torch)
        c.getSystemService(AudioManager::class.java).removeOnModeChangedListener(mode)
        settings?.prefs?.unregisterOnSharedPreferenceChangeListener(prefsListener)
        if (shaking) c.getSystemService(SensorManager::class.java).unregisterListener(shakeListener)
        shaking = false
        torches.clear()
        // Nobody will say when these end: let go now (attached again, those still on come back).
        ongoing.toList().forEach { held(it, false) }
        app = null
        settings = null
    }

    private const val POLL_MS = 33L
    private const val SHAKE_SAMPLE_US = 40_000
    private const val SHAKE_BATCH_US = 120_000
    private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
}
