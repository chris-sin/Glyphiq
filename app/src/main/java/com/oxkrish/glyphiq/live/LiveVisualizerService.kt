package com.oxkrish.glyphiq.live

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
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
import com.oxkrish.glyphiq.live.LiveVisualizer.State
import com.oxkrish.glyphiq.live.LiveVisualizer.Status
import com.oxkrish.glyphiq.live.LiveVisualizer.TAG
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.LiveAudioAnalyzer
import com.glyphiq.core.ringtone.Cover
import com.glyphiq.core.ringtone.EffectCategory
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.LiveLights
import com.oxkrish.glyphiq.toy.MediaFeed

/**
 * Runs the live visualizer in the background: a foreground service, so Android keeps it alive
 * while the user is in other apps or the screen is off.
 *
 * Battery: it sleeps until something plays. An AudioPlaybackCallback (no polling) wakes it. Only
 * then does it open the audio tap and draw at 30 fps. When the music stops it lets the lights
 * fade, closes the tap, hands the matrix back and goes idle again. It takes no wake lock: playing
 * audio already keeps the CPU awake. Frames that didn't change aren't sent, and long silences
 * inside a song drop to a slow check rate.
 *
 * Resilience:
 * - A tap that stops delivering (audio server restart, output change) is reopened, with backoff.
 * - A lost Glyph service connection is re-established, with backoff.
 * - START_STICKY plus [com.oxkrish.glyphiq.RestartReceiver] bring it back after process death, reboots and app
 *   updates, as long as the user left it on.
 *
 * All state lives on one background thread ([handler]).
 */
class LiveVisualizerService : Service() {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var audio: AudioManager
    private lateinit var settings: LiveSettings

    // Everything below is touched on the handler thread only.
    private var started = false
    private val analyzer = LiveAudioAnalyzer()
    private val tap = AudioTap { fft, wave, rate, rmsMb ->
        captures++
        analyzer.push(fft, wave, rate, SystemClock.uptimeMillis(), rmsMb)
    }
    private var captures = 0
    private var framesSent = 0
    private var statsAt = 0L
    private lateinit var feed: MatrixFeed
    private var lights: LiveLights? = null

    /** The effect's In (as music starts) and Out (as it stops). */
    private var ends: Transitions.Run? = null
    /** The playing song's cover, followed only while an album-art effect is picked. */
    private var coverFeed: MediaFeed? = null
    private var cover: Cover? = null

    private var playing = false
    private var fadingSince = 0L
    private var ticking = false
    private var tapRetryAt = 0L
    private var tapRetryDelay = RETRY_MIN_MS
    private var notifiedStatus: Status? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        settings = LiveSettings(this)
        thread = HandlerThread("live-visualizer").also { it.start() }
        handler = Handler(thread.looper)
        feed = MatrixFeed(
            this, owner = "live", handler = handler,
            onReady = { onMatrixReady() },
            onProblem = { message -> if (started) publish(Status(State.PROBLEM, message)) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { // from our own notification: already in the foreground
            settings.enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = buildNotification(LiveVisualizer.status.value.takeIf { it.running } ?: Status(State.WAITING))
        if (!enterForeground(NOTIFICATION_ID, notification, TAG)) {
            LiveVisualizer.update(Status(State.PROBLEM, BACKGROUND_START_REFUSED))
            stopSelf()
            return START_NOT_STICKY
        }
        if (!settings.enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        LiveVisualizer.alive.value = true
        handler.post { if (!started) begin() }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        LiveVisualizer.alive.value = false
        handler.post(::end)
        thread.quitSafely() // runs end() first
        super.onDestroy()
    }

    // ---- lifecycle on the handler thread ----

    private fun begin() {
        if (!LiveVisualizer.hasAudioPermission(this)) {
            // Not started, so end() won't overwrite this with OFF.
            LiveVisualizer.update(Status(State.PROBLEM, "Allow audio access in Glyphiq to visualize music"))
            settings.enabled = false
            stopSelf()
            return
        }
        started = true
        settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        feed.connect()
        checkPlayback()
    }

    private fun end() {
        if (!started) return
        started = false
        settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        runCatching { audio.unregisterAudioPlaybackCallback(playbackCallback) }
        handler.removeCallbacksAndMessages(null)
        tap.close()
        followCovers(false)
        feed.close()
        clearPreview()
        LiveVisualizer.update(Status(State.OFF))
        Log.i(TAG, "Stopped")
    }

    // ---- what is playing ----

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            checkPlayback()
            // A player is often reported before the mixer marks the stream active: look again shortly.
            handler.postDelayed(::checkPlayback, 400)
            handler.postDelayed(::checkPlayback, 1500)
        }
    }

    private fun checkPlayback() {
        if (!started) return
        val active = audio.isMusicActive
        when {
            active && !playing -> startPlaying()
            active -> if (fadingSince != 0L) {
                // It came back while going out: come in again.
                fadingSince = 0
                ends?.enter(SystemClock.uptimeMillis())
            }
            !active && playing && fadingSince == 0L -> {
                fadingSince = SystemClock.uptimeMillis()
                ends?.leave(fadingSince)
            }
        }
        if (!active && !playing) publish(Status(State.WAITING))
    }

    private fun startPlaying() {
        Log.i(TAG, "Music started")
        statsAt = 0
        playing = true
        fadingSince = 0
        analyzer.reset()
        openTap()
        ends?.enter(SystemClock.uptimeMillis())
        publish(Status(State.PLAYING))
        if (!ticking) {
            ticking = true
            handler.post(tick)
        }
    }

    private fun stopPlaying() {
        Log.i(TAG, "Music stopped, idle")
        playing = false
        fadingSince = 0
        ticking = false
        handler.removeCallbacks(tick)
        tap.close()
        analyzer.reset()
        feed.release()
        clearPreview()
        publish(Status(State.WAITING))
    }

    // ---- frames ----

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            val now = SystemClock.uptimeMillis()
            if (fadingSince != 0L && now - fadingSince > maxOf(FADE_MS, ends?.outMs ?: 0L)) {
                stopPlaying()
                return
            }
            watchTap(now)
            logStats(now)
            val l = lights
            var row: IntArray? = null
            var features: AudioFeatures? = null
            if (l != null) repeat(FRAMES_PER_TICK) { features = analyzer.next().also { row = l.next(it) } }
            val heard = analyzer.lastSoundMs
            val quiet = heard == Long.MIN_VALUE || now - heard > QUIET_MS
            if (quiet) {
                // A pause inside a song, or muted: dark, and check rarely until sound returns.
                feed.release()
                clearPreview()
                handler.postAtTime(this, now + QUIET_TICK_MS)
                return
            }
            row?.let { r ->
                ends?.apply(r, now)
                if (feed.send(r)) framesSent++
                if (LiveVisualizer.frames.subscriptionCount.value > 0) LiveVisualizer.frames.value = r
            }
            if (LiveVisualizer.heard.subscriptionCount.value > 0) LiveVisualizer.heard.value = features
            handler.postAtTime(this, now + TICK_MS)
        }
    }

    /** The on-screen preview and the effect browser's sound go blank (setting a StateFlow to its value is free). */
    private fun clearPreview() {
        LiveVisualizer.frames.value = null
        LiveVisualizer.heard.value = null
    }

    /** Health line every 10 s while playing: counts only, nothing about what is playing. */
    private fun logStats(now: Long) {
        if (now - statsAt < STATS_MS) return
        if (statsAt != 0L) Log.i(TAG, "Last ${STATS_MS / 1000} s: $captures captures, $framesSent frames sent")
        statsAt = now
        captures = 0
        framesSent = 0
    }

    /** Reopens a tap that stopped delivering captures, backing off while it keeps failing. */
    private fun watchTap(now: Long) {
        val stalled = !tap.isOpen || now - tap.lastCaptureMs > STALL_MS
        if (!stalled || now < tapRetryAt) return
        if (tap.isOpen) Log.w(TAG, "Audio tap stalled, reopening")
        if (openTap()) return
        tapRetryAt = now + tapRetryDelay
        tapRetryDelay = (tapRetryDelay * 2).coerceAtMost(RETRY_MAX_MS)
    }

    private fun openTap(): Boolean {
        val ok = tap.open()
        if (ok) {
            tapRetryDelay = RETRY_MIN_MS
            tapRetryAt = 0
            if (LiveVisualizer.status.value.state == State.PROBLEM) publish(Status(State.PLAYING))
        } else {
            publish(Status(State.PROBLEM, "Can't read the audio output right now. Retrying…"))
        }
        return ok
    }

    // ---- Glyph service ----

    private fun onMatrixReady() {
        if (!started) return
        rebuildLights()
        Log.i(TAG, "Glyph matrix ready")
    }

    private fun rebuildLights() {
        val s = feed.surface ?: return
        lights = try {
            followCovers(settings.effect.category == EffectCategory.COVER)
            LiveLights(s, settings.effect, settings.values.withCover(cover)).also {
                // A change while playing doesn't replay the In.
                ends = Transitions.Run(Transitions.Spec(settings.values), s).apply { if (playing) enter(SystemClock.uptimeMillis() - IN_PLAYED_MS) }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not create the effect", e)
            null
        }
        if (LiveVisualizer.status.value.state == State.PROBLEM && feed.surface != null) {
            publish(Status(if (playing) State.PLAYING else State.WAITING))
        }
    }

    /** Starts or stops following the cover art; each new cover rebuilds the lights with it. */
    private fun followCovers(on: Boolean) {
        if (on == (coverFeed != null)) return
        coverFeed?.stop()
        cover = null
        coverFeed = if (!on) null else MediaFeed(this, send = {}) { bitmap ->
            handler.post {
                if (coverFeed == null) return@post
                cover = bitmap?.let { runCatching { Covers.of(it) }.getOrNull() }
                rebuildLights()
            }
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in settings.effectKeys) handler.post(::rebuildLights)
    }

    // ---- foreground notification ----

    /** Publishes [status] to the UI and, when it changed, to the notification. */
    private fun publish(status: Status) {
        LiveVisualizer.update(status)
        if (status == notifiedStatus || !started) return
        notifiedStatus = status
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(status)) }
    }

    private fun buildNotification(status: Status): Notification {
        val text = when (status.state) {
            State.PLAYING -> "Following the music on the Glyph Matrix"
            State.WAITING, State.OFF -> "Waiting for music"
            State.PROBLEM -> status.detail
        }
        return foregroundNotification(CHANNEL, MainActivity.DESTINATION_LIVE, Intent(this, LiveVisualizerService::class.java).setAction(ACTION_STOP))
            .setContentTitle("Music visualizer · ${settings.effect.title}")
            .setContentText(text)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.oxkrish.glyphiq.live.STOP"
        private val CHANNEL = ForegroundChannel("live_visualizer", "Music visualizer", "Shown while the Glyph Matrix follows your music")
        private const val NOTIFICATION_ID = 7

        /** 30 fps on the matrix; effects still step at their 60 Hz frame rate (two steps per tick). */
        private const val TICK_MS = 33L
        private const val FRAMES_PER_TICK = 2
        /** After this much silence inside a song the matrix goes dark and checks slowly. */
        private const val QUIET_MS = 2_000L
        private const val QUIET_TICK_MS = 250L
        /** Lights keep fading this long after playback stops, in case it resumes. */
        private const val FADE_MS = 1_500L

        /** Longer ago than any In takes. */
        private const val IN_PLAYED_MS = 60_000L
        /** No capture for this long while playing = the tap is stuck. */
        private const val STALL_MS = 3_000L
        private const val RETRY_MIN_MS = 1_000L
        private const val RETRY_MAX_MS = 30_000L
        private const val STATS_MS = 10_000L
    }
}
