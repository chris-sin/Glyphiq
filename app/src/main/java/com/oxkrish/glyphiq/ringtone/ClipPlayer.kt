package com.oxkrish.glyphiq.ringtone

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.glyphiq.core.ringtone.AudioClip

/**
 * Plays the exact samples the light track was made from, so lights and sound stay in step
 * (a MediaPlayer on the source file would have to seek to the trim start, which is imprecise in
 * VBR mp3). Streams 16-bit stereo through an [AudioTrack] from a writer thread.
 *
 * Call from one thread (the main thread). Each play() makes a fresh track, so the position is
 * always `startFrame + playbackHeadPosition`.
 */
class ClipPlayer(clip: AudioClip) {

    private val rate = clip.sampleRate
    private val pcm: ShortArray = clip.toInterleavedPcm16()
    private val frames = pcm.size / 2

    @Volatile private var running = false
    private var track: AudioTrack? = null
    private var writer: Thread? = null
    private var startFrame = 0

    val durationMs: Double = frames * 1000.0 / rate
    val playing: Boolean get() = running
    val positionMs: Double get() = currentFrame() * 1000.0 / rate
    /** Every sample has been played. */
    val finished: Boolean get() = currentFrame() >= frames

    private fun currentFrame(): Int {
        val head = track?.let { t ->
            try {
                t.playbackHeadPosition
            } catch (e: IllegalStateException) {
                0
            }
        } ?: 0
        return (startFrame + head).coerceAtMost(frames)
    }

    /** Starts from the current position. Throws [CodecException] if no audio output is available. */
    fun play() {
        if (running) return
        if (startFrame >= frames) startFrame = 0
        val t = try {
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(min, 0) * 2)
                .build()
                .also { it.play() }
        } catch (e: Exception) {
            throw CodecException("Audio playback is not available", e)
        }
        track = t
        running = true
        val from = startFrame
        writer = Thread({ write(t, from) }, "ClipPlayer").apply { start() }
    }

    private fun write(t: AudioTrack, from: Int) {
        var pos = from * 2
        while (running && pos < pcm.size) {
            val n = t.write(pcm, pos, minOf(CHUNK, pcm.size - pos), AudioTrack.WRITE_NON_BLOCKING)
            when {
                n < 0 -> {
                    Log.e(TAG, "AudioTrack write failed: $n")
                    return
                }
                n == 0 -> Thread.sleep(5)
                else -> pos += n
            }
        }
    }

    /** Stops at the current position. */
    fun pause() {
        if (!running) return
        val at = currentFrame()
        running = false
        writer?.join(500)
        writer = null
        releaseTrack()
        startFrame = at
    }

    fun seek(ms: Double) {
        val wasPlaying = running
        pause()
        startFrame = (ms / 1000 * rate).toInt().coerceIn(0, frames)
        if (wasPlaying) play()
    }

    fun release() {
        pause()
        releaseTrack()
    }

    private fun releaseTrack() {
        track?.let { t ->
            try {
                t.pause()
                t.flush()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "AudioTrack stop failed", e)
            }
            t.release()
        }
        track = null
    }

    private companion object {
        const val TAG = "ClipPlayer"
        const val CHUNK = 4096
    }
}
