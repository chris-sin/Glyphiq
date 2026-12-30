package com.oxkrish.glyphiq.toy

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.trigger.GlyphNotificationListener
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scenes.faces.FaceData
import com.glyphiq.core.scenes.faces.FaceScene
import java.util.TimeZone

/*
 * Outside data for the everyday toys, sent to their scenes as events (scenes never read the
 * clock, the battery or the media sessions themselves). The toy services and the on-screen
 * previews use the same feeds. Everything runs on the main thread.
 */

/** Sends one event made at scene time. */
typealias SendEvent = ((Long) -> GlyphEvent) -> Unit

/** Something feeding a scene; [stop] ends it. */
fun interface ToyFeed {
    fun stop()
}

/** The wall clock, once a second (on the second, so a minute change shows at once). */
fun clockFeed(send: SendEvent): ToyFeed {
    val handler = Handler(Looper.getMainLooper())
    val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            send { t -> GlyphEvent.Clock(t, now, TimeZone.getDefault().getOffset(now)) }
            handler.postDelayed(this, 1000 - now % 1000 + 5)
        }
    }
    tick.run()
    return ToyFeed { handler.removeCallbacks(tick) }
}

/** The next alarm the phone will ring (any clock app's), now and whenever it changes. */
fun alarmFeed(context: Context, send: SendEvent): ToyFeed {
    val app = context.applicationContext
    val alarms = app.getSystemService(AlarmManager::class.java)
    fun push() {
        val at = alarms?.nextAlarmClock?.triggerTime
        send { t -> GlyphEvent.NextAlarm(t, at, at?.let(TimeZone.getDefault()::getOffset)) }
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = push()
    }
    ContextCompat.registerReceiver(
        app, receiver, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    push()
    return ToyFeed { runCatching { app.unregisterReceiver(receiver) } }
}

/** Readies a clock face as the phone shows it (its 12/24-hour setting). */
fun prepareFace(context: Context, scene: GlyphScene) {
    (scene as? FaceScene)?.systemH24 = DateFormat.is24HourFormat(context)
}

/** A clock face's feeds: the clock, and the battery or the next alarm if it shows them. */
fun faceFeeds(context: Context, scene: FaceScene, send: SendEvent): List<ToyFeed> = buildList {
    add(clockFeed(send))
    if (FaceData.BATTERY in scene.data) add(batteryFeed(context, send))
    if (FaceData.ALARM in scene.data) add(alarmFeed(context, send))
}

/** Battery level and charging, from the sticky battery broadcast (sent on every change). */
fun batteryFeed(context: Context, send: SendEvent): ToyFeed {
    fun push(intent: Intent?) {
        val i = intent ?: return
        val level = BatteryInfo.level(i)
        send { t -> GlyphEvent.Battery(t, level, BatteryInfo.charging(i)) }
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = push(intent)
    }
    val app = context.applicationContext
    push(ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
    return ToyFeed { runCatching { app.unregisterReceiver(receiver) } }
}

object BatteryInfo {
    fun level(i: Intent): Int {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return if (level < 0) 0 else (level * 100 / scale).coerceIn(0, 100)
    }

    fun charging(i: Intent): Boolean {
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    /** The current level from the sticky broadcast, or null. */
    fun now(context: Context): Pair<Int, Boolean>? {
        val i = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        return level(i) to charging(i)
    }
}

/**
 * What's playing, from Android's media sessions. Reading them needs notification access (the
 * same access as notification lights); without it the scene shows nothing playing. Titles are
 * shown on the matrix only, never logged. Made and stopped on any thread; it works on the main one.
 */
class MediaFeed(
    context: Context,
    private val send: SendEvent,
    /** Gets the playing song's cover art when it changes (null when there is none); on the main thread. */
    private val cover: ((Bitmap?) -> Unit)? = null,
) : ToyFeed {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val sessions = app.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(app, GlyphNotificationListener::class.java)
    private var controller: MediaController? = null

    /**
     * What [controller] last reported. Kept, because asking it again is a binder call that brings a new
     * copy of the cover each time: [tick] would then report a "new" cover every second.
     */
    private var state: PlaybackState? = null
    private var metadata: MediaMetadata? = null

    @Volatile
    private var stopped = false
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    /** Changes arrive as callbacks; the clock ticks once a second only while something plays. */
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            this@MediaFeed.state = state
            push()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            this@MediaFeed.metadata = metadata
            push()
        }

        override fun onSessionDestroyed() = pick(runCatching { sessions?.getActiveSessions(listener) }.getOrNull())
    }
    private val tick = Runnable { push() }
    private var art: Bitmap? = null
    private var artSent = false

    init {
        onMain(::start)
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }

    private fun start() {
        if (stopped) return
        try {
            sessions?.addOnActiveSessionsChangedListener(changed, listener, handler)
            pick(sessions?.getActiveSessions(listener))
        } catch (e: SecurityException) {
            Log.i(TAG, "No notification access: now playing stays empty")
            push()
        }
    }

    private fun pick(list: List<MediaController>?) {
        if (stopped) return // a change that was already on its way
        controller?.unregisterCallback(callback)
        controller = (list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull())
            ?.also { it.registerCallback(callback, handler) }
        state = controller?.playbackState
        metadata = controller?.metadata
        push()
    }

    private fun push() {
        handler.removeCallbacks(tick)
        if (stopped) return
        val state = state
        if (state == null || state.state == PlaybackState.STATE_NONE || state.state == PlaybackState.STATE_STOPPED) {
            send { t -> GlyphEvent.Media(t, 0, 0, playing = false, active = false) }
            sendArt(null)
            return
        }
        val playing = state.state == PlaybackState.STATE_PLAYING
        if (playing) handler.postDelayed(tick, 1000)
        var pos = state.position
        if (playing && state.lastPositionUpdateTime > 0) {
            pos += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        }
        val meta = metadata
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        send { t -> GlyphEvent.Media(t, pos.coerceAtLeast(0), duration.coerceAtLeast(0), playing, title) }
        sendArt(meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART))
    }

    private fun sendArt(bitmap: Bitmap?) {
        if (cover == null || (artSent && bitmap === art)) return
        art = bitmap
        artSent = true
        cover.invoke(bitmap)
    }

    /** Play or pause what's playing (the toy's long press). */
    fun togglePlay() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    override fun stop() {
        stopped = true
        onMain {
            handler.removeCallbacks(tick)
            runCatching { sessions?.removeOnActiveSessionsChangedListener(changed) }
            controller?.unregisterCallback(callback)
            controller = null
        }
    }

    private companion object {
        const val TAG = "MediaFeed"
    }
}
