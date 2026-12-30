package com.oxkrish.glyphiq.ringtone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import com.glyphiq.core.ringtone.TrimRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The trim step's preview: a [MediaPlayer] on the picked file, played inside the selection
 * ([range]). Optional: a file it can't play may still decode, so trimming works without it.
 * Main thread only; failures go to [onError] (a message for the user) and the log.
 */
internal class TrimPreview(
    private val scope: CoroutineScope,
    private val focus: PreviewFocus,
    private val range: () -> TrimRange,
    private val onError: (String) -> Unit,
) {
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableDoubleStateOf(0.0)
        private set
    var loop by mutableStateOf(true)

    private var player: MediaPlayer? = null
    private var ticker: Job? = null

    val available: Boolean get() = player != null

    /** Replaces the player (null = no preview) and moves to the start of the selection. */
    fun attach(p: MediaPlayer?) {
        release()
        player = p
        p?.setOnErrorListener { _, what, extra ->
            Log.e(TAG, "Preview player error what=$what extra=$extra")
            stopped()
            onError("Preview playback failed. Trimming still works.")
            true
        }
        // A selection up to the end of the file: the player is done before the ticker sees the end.
        p?.setOnCompletionListener {
            if (playing && loop) {
                seek(range().startMs)
                guarded("restart") { it.start() }
            } else if (playing) {
                stop()
            }
        }
        positionMs = range().startMs
    }

    fun toggle() = if (playing) pause() else play()

    private fun play() {
        val p = player ?: return
        val r = range()
        if (positionMs < r.startMs || positionMs >= r.endMs) seek(r.startMs)
        if (!focus.take(::pause)) return onError(BUSY_AUDIO)
        if (!guarded("start") { p.start() }) return
        playing = true
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && playing) {
                val pos = try {
                    p.currentPosition.toDouble()
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Preview position unavailable", e)
                    pause()
                    break
                }
                positionMs = pos
                if (pos >= range().endMs) {
                    if (!loop) pause()
                    seek(range().startMs)
                }
                delay(16)
            }
        }
    }

    /** Stops and goes back to the start of the selection. */
    fun stop() {
        pause()
        seek(range().startMs)
    }

    fun pause() {
        player?.let { p -> guarded("pause") { if (p.isPlaying) p.pause() } }
        stopped()
    }

    private fun stopped() {
        playing = false
        ticker?.cancel()
        focus.letGo()
    }

    /** Moves there, kept inside the selection. */
    fun seekTo(ms: Double) = seek(ms.coerceIn(range().startMs, range().endMs))

    /** After the selection moved: a position outside it goes back to its start. */
    fun keepInRange() {
        val r = range()
        if (positionMs !in r.startMs..r.endMs) seek(r.startMs)
    }

    private fun seek(ms: Double) {
        positionMs = ms
        player?.let { p -> guarded("seek") { p.seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST) } }
    }

    fun release() {
        pause()
        player?.release()
        player = null
    }

    /** Runs a MediaPlayer call; on failure logs it, tells the user and returns false. */
    private inline fun guarded(what: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Preview $what failed", e)
        onError("Playback is not available right now.")
        stopped()
        false
    }

    companion object {
        private const val TAG = "TrimPreview"

        /**
         * A prepared player for [uri], made off the main thread (content URIs can block). Released
         * again if the caller is cancelled meanwhile, so a cancelled load leaks nothing.
         */
        suspend fun open(context: Context, uri: Uri): MediaPlayer {
            val mp = MediaPlayer()
            try {
                withContext(Dispatchers.IO) {
                    try {
                        mp.setDataSource(context, uri)
                        mp.prepare()
                    } catch (e: Exception) {
                        throw CodecException("This file can't be played on this phone", e)
                    }
                }
            } catch (e: Throwable) {
                mp.release()
                throw e
            }
            return mp
        }
    }
}
