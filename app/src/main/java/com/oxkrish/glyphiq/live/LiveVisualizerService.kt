package com.oxkrish.glyphiq.live

import android.app.Notification
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.SystemClock
import android.util.Log
import com.glyphiq.core.device.MatrixSurface
import com.oxkrish.glyphiq.MainActivity
import com.oxkrish.glyphiq.design.MyPicture
import com.oxkrish.glyphiq.glyph.BACKGROUND_START_REFUSED
import com.oxkrish.glyphiq.glyph.Backoff
import com.oxkrish.glyphiq.glyph.ForegroundChannel
import com.oxkrish.glyphiq.glyph.MatrixModeService
import com.oxkrish.glyphiq.glyph.foregroundNotification
import com.oxkrish.glyphiq.glyph.setIfWatched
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
 * All state lives on one background thread ([handler]); the service plumbing is [MatrixModeService].
 */
class LiveVisualizerService : MatrixModeService("live-visualizer", "live", NOTIFICATION_ID, ACTION_STOP, TAG) {

    private lateinit var audio: AudioManager
    private lateinit var settings: LiveSettings
    override val prefs: SharedPreferences get() = settings.prefs
    override var enabled: Boolean
        get() = settings.enabled
        set(value) {
            settings.enabled = value
        }

    // Everything below is touched on the handler thread only.
    private val analyzer = LiveAudioAnalyzer()
    private val tap = AudioTap { fft, wave, rate, rmsMb ->
        captures++
        tapRetry.reset() // it delivers: only now is a reopened tap known to work
        analyzer.push(fft, wave, rate, SystemClock.uptimeMillis(), rmsMb)
    }
    private var captures = 0
    private var framesSent = 0
    private var statsAt = 0L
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
    private val tapRetry = Backoff()
    private var notifiedStatus: Status? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        settings = LiveSettings(this)
    }

    override fun startNotification() = buildNotification(LiveVisualizer.status.value.takeIf { it.running } ?: Status(State.WAITING))

    override fun onStartRefused() = LiveVisualizer.update(Status(State.PROBLEM, BACKGROUND_START_REFUSED))

    override fun onRunning(running: Boolean) {
        LiveVisualizer.alive.value = running
    }

    // ---- lifecycle on the handler thread ----

    override fun canBegin(): Boolean {
        if (LiveVisualizer.hasAudioPermission(this)) return true
        // Not started, so onEnd() won't overwrite this with OFF.
        LiveVisualizer.update(Status(State.PROBLEM, "Allow audio access in Glyphiq to visualize music"))
        settings.enabled = false
        stopSelf()
        return false
    }

    /** A newly picked picture shows at once. */
    private val onPicture: () -> Unit = { handler.post { if (started && settings.effect.ownPicture) rebuildLights() } }

    override fun onBegin() {
        MyPicture.listeners += onPicture
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        checkPlayback()
    }

    override fun onEnd() {
        MyPicture.listeners -= onPicture
        runCatching { audio.unregisterAudioPlaybackCallback(playbackCallback) }
        tap.close()
        followCovers(false)
        if (!isLatest) return // the one after it has the status now
        clearPreview()
        LiveVisualizer.update(Status(State.OFF))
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
        tapRetry.reset()
        tapRetryAt = 0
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
            if (l != null) row = perTick { l.next(analyzer.next().also { features = it }) }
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
                LiveVisualizer.frames.setIfWatched(r)
            }
            LiveVisualizer.heard.setIfWatched(features)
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
        openTap()
        tapRetryAt = now + tapRetry.next()
    }

    private fun openTap() {
        if (!tap.open()) publish(Status(State.PROBLEM, "Can't read the audio output right now. Retrying…"))
        else if (LiveVisualizer.status.value.state == State.PROBLEM) publish(Status(State.PLAYING))
    }

    // ---- Glyph service ----

    override fun onMatrixReady(surface: MatrixSurface) {
        if (!started) return
        rebuildLights()
        Log.i(TAG, "Glyph matrix ready")
    }

    private fun rebuildLights() {
        val s = feed.surface ?: return
        lights = try {
            val effect = settings.effect
            followCovers(effect.category == EffectCategory.COVER && !effect.ownPicture)
            LiveLights(s, effect, MyPicture.on(effect, settings.values.withCover(cover))).also {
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

    override fun onMatrixProblem(message: String) {
        if (started) publish(Status(State.PROBLEM, message))
    }

    override fun onPrefChanged(key: String?) {
        if (key in settings.effectKeys) handler.post(::rebuildLights)
    }

    // ---- foreground notification ----

    /** Publishes [status] to the UI and, when it changed, to the notification. */
    private fun publish(status: Status) {
        LiveVisualizer.update(status)
        if (status == notifiedStatus || !started) return
        notifiedStatus = status
        updateNotification(buildNotification(status))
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

        /** After this much silence inside a song the matrix goes dark and checks slowly. */
        private const val QUIET_MS = 2_000L
        private const val QUIET_TICK_MS = 250L
        /** Lights keep fading this long after playback stops, in case it resumes. */
        private const val FADE_MS = 1_500L

        /** Longer ago than any In takes. */
        private const val IN_PLAYED_MS = 60_000L
        /** No capture for this long while playing = the tap is stuck. */
        private const val STALL_MS = 3_000L
        private const val STATS_MS = 10_000L
    }
}
