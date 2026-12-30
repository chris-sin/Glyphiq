package com.oxkrish.glyphiq.ringtone

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.OpusFormat
import com.glyphiq.core.ringtone.OpusStream
import com.glyphiq.core.ringtone.PeakAccumulator
import com.glyphiq.core.ringtone.RingtoneLength
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodes the audio track of any file Android can read: mp3, ogg (Vorbis or Opus), m4a/aac, flac,
 * wav, a video's sound... Memory stays bounded for inputs of any length: [scan] keeps only a
 * waveform outline, [decode] keeps only the selected window.
 */
object AudioDecoder {

    class TooLong(val seconds: Int) : Exception("Longer than $seconds s")

    /** What the trim step needs: the input's real length and a waveform outline. */
    class Overview(val durationMs: Double, val peaks: FloatArray)

    /** Reads the whole input once for its length and outline (container durations can be missing or wrong). */
    fun scan(context: Context, uri: Uri, bins: Int, onProgress: (Float) -> Unit = {}): Overview {
        val peaks = PeakAccumulator()
        var endUs = 0L
        stream(context, uri, Long.MAX_VALUE, onProgress) { tUs, l, r, rate ->
            peaks.add((l + r) / 2f, rate)
            endUs = tUs
        }
        if (endUs <= 0L) throw CodecException("No audio could be decoded from this file")
        val durationMs = endUs / 1000.0
        Log.i(CODEC_TAG, "Scanned input: ${"%.2f".format(durationMs / 1000)} s")
        return Overview(durationMs, peaks.bins(bins))
    }

    /** Decodes [startMs]..[endMs] of the input (or to its end, if it is shorter). */
    fun decode(context: Context, uri: Uri, startMs: Double, endMs: Double, onProgress: (Float) -> Unit = {}): AudioClip {
        require(startMs >= 0 && endMs > startMs) { "Bad window $startMs..$endMs" }
        val startUs = (startMs * 1000).toLong()
        val endUs = (endMs * 1000).toLong()
        val left = FloatBuilder()
        val right = FloatBuilder()
        var rate = 0
        stream(context, uri, endUs, onProgress) { tUs, l, r, frameRate ->
            if (tUs < startUs) return@stream
            if (rate == 0) rate = frameRate
            if (frameRate != rate) throw CodecException("The sample rate changes inside this file")
            left.add(l)
            right.add(r)
        }
        if (left.size == 0 || rate == 0) throw CodecException("No audio could be decoded from this part of the file")
        val clip = AudioClip(rate, left.toArray(), right.toArray())
        Log.i(CODEC_TAG, "Decoded window: $rate Hz, ${"%.2f".format(clip.durationMs / 1000)} s")
        return clip
    }

    /**
     * Streams the first audio track's frames from the beginning until [endUs] or the end, as
     * (time, left, right, sample rate). Time is decoded frames ÷ sample rate, from the first decoded
     * sample: container timestamps (mp3's start later than 0) are ignored, so every caller shares one timeline.
     *
     * No seeking, on purpose: measured on the Phone (3), audio after a MediaExtractor seek is off by
     * up to 50 ms depending on the format (mp3 +36, Vorbis −51, AAC −27 ms), which is 3 light frames.
     * Decoding from 0 gives every format the same timeline as [scan], at a few seconds' cost for a
     * part deep inside a long file.
     */
    private fun stream(
        context: Context,
        uri: Uri,
        endUs: Long,
        onProgress: (Float) -> Unit,
        sink: PcmSink,
    ) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val input = extractor.selectFirst("audio/", "This file has no audio track")
            val durationUs = if (input.containsKey(MediaFormat.KEY_DURATION)) input.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durationUs > MAX_INPUT_US) throw TooLong(MAX_INPUT_SECONDS)
            val span = minOf(endUs, durationUs.takeIf { it > 0 } ?: endUs).takeIf { it in 1 until Long.MAX_VALUE / 2 }
            startDecoder(input, "audio").use { codec -> pump(codec, extractor, input, endUs, span, onProgress, sink) }
        } finally {
            extractor.release()
        }
    }

    /** Gets each decoded frame. Not a lambda type: that would box four numbers per frame, millions for a song. */
    private fun interface PcmSink {
        fun frame(tUs: Long, l: Float, r: Float, rate: Int)
    }

    private fun pump(
        codec: MediaCodec,
        extractor: MediaExtractor,
        input: MediaFormat,
        endUs: Long,
        spanUs: Long?,
        onProgress: (Float) -> Unit,
        sink: PcmSink,
    ) {
        var channels = input.intOr(MediaFormat.KEY_CHANNEL_COUNT, 2)
        var rate = input.intOr(MediaFormat.KEY_SAMPLE_RATE, 48_000)
        var float = false
        var frames = 0L
        codec.decode(
            extractor, "Audio decoder",
            onInput = { t -> onProgress(if (spanUs != null) (t.toFloat() / spanUs).coerceIn(0f, 1f) else 0f) }, // always: it also stops a cancelled job
            onFormat = { f ->
                channels = f.intOr(MediaFormat.KEY_CHANNEL_COUNT, channels)
                rate = f.intOr(MediaFormat.KEY_SAMPLE_RATE, rate)
                float = f.intOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_FLOAT
            },
        ) { o, info ->
            if (channels !in 1..MAX_CHANNELS || rate !in 8_000..192_000) {
                throw CodecException("Unsupported audio format ($channels channels, $rate Hz)")
            }
            val buf = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
            buf.position(info.offset).limit(info.offset + info.size)
            var reachedEnd = false
            readPcm(buf, float, channels) { l, r ->
                val tUs = frames * 1_000_000L / rate
                frames++
                if (tUs >= endUs) reachedEnd = true else sink.frame(tUs, l, r, rate)
            }
            if (frames * 1_000_000L / rate > MAX_INPUT_US) throw TooLong(MAX_INPUT_SECONDS)
            reachedEnd
        }
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        if (containsKey(key)) getInteger(key) else fallback

    /** Calls [frame] for every frame, keeping the first two channels (5.1 etc. are cut to L/R). */
    private inline fun readPcm(buf: ByteBuffer, float: Boolean, channels: Int, frame: (Float, Float) -> Unit) {
        if (float) {
            val fb = buf.asFloatBuffer()
            while (fb.remaining() >= channels) {
                val l = fb.get()
                val r = if (channels > 1) fb.get() else l
                repeat(channels - minOf(channels, 2)) { fb.get() }
                frame(l, r)
            }
        } else {
            val sb = buf.asShortBuffer()
            while (sb.remaining() >= channels) {
                val l = sb.get() / 32768f
                val r = if (channels > 1) sb.get() / 32768f else l
                repeat(channels - minOf(channels, 2)) { sb.get() }
                frame(l, r)
            }
        }
    }

    private val MAX_INPUT_SECONDS = (RingtoneLength.MAX_INPUT_MS / 1000).toInt()
    private val MAX_INPUT_US = MAX_INPUT_SECONDS * 1_000_000L
    private const val MAX_CHANNELS = 8

    private class FloatBuilder {
        private var data = FloatArray(1 shl 16)
        var size = 0
            private set

        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }

        fun toArray(): FloatArray = data.copyOf(size)
    }
}

/** Opus audio from Android's encoder (`c2.android.opus.encoder` on the Phone (3)), ready for an Ogg file. */
object OpusEncoder {
    private const val BITRATE = 128_000
    /** One 20 ms Opus frame of silence; covers any pre-skip up to that length. */
    private const val TAIL_PADDING_SAMPLES = 960

    /** [clip] must be 48 kHz and non-empty. Always encodes stereo, like the Composer's own files. */
    fun encode(clip: AudioClip, onProgress: (Float) -> Unit = {}): OpusStream {
        require(clip.sampleRate == OpusFormat.SAMPLE_RATE) { "Opus needs 48 kHz, got ${clip.sampleRate}" }
        require(clip.sampleCount > 0) { "Nothing to encode" }
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, OpusFormat.SAMPLE_RATE, 2).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
            setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        }
        val codec = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        } catch (e: Exception) {
            throw CodecException("This phone has no Opus encoder", e)
        }
        return codec.use {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            // Trailing silence: the encoder's output starts with pre-skip samples, so without it the
            // packets end pre-skip samples short of the input (seen on the Phone (3): 6.5 ms lost).
            pump(codec, clip.toInterleavedPcm16() + ShortArray(TAIL_PADDING_SAMPLES * 2), onProgress)
        }.let { (encoded, codecPreSkip) ->
            if (encoded.isEmpty()) throw CodecException("The Opus encoder produced no audio")
            val preSkip = codecPreSkip ?: OpusFormat.DEFAULT_PRE_SKIP
            val needed = preSkip + clip.sampleCount.toLong()
            val packets = trimToLength(encoded, needed)
            val covered = packets.sumOf { OpusFormat.packetSamples(it).toLong() }
            if (covered < needed) Log.w(CODEC_TAG, "Opus packets cover $covered of $needed samples; the end is cut short")
            Log.i(CODEC_TAG, "Encoded Opus: ${packets.size} packets, pre-skip $preSkip")
            OpusStream(2, preSkip, packets, (covered - preSkip).coerceIn(0, clip.sampleCount.toLong()))
        }
    }

    /** Drops trailing packets not needed to cover [samples], so the end trim stays within the last packet. */
    private fun trimToLength(packets: List<ByteArray>, samples: Long): List<ByteArray> {
        var total = 0L
        val kept = packets.takeWhile { p -> (total < samples).also { if (it) total += OpusFormat.packetSamples(p) } }
        return kept.ifEmpty { packets.take(1) }
    }

    private fun pump(codec: MediaCodec, pcm: ShortArray, onProgress: (Float) -> Unit): Pair<List<ByteArray>, Int?> {
        val packets = ArrayList<ByteArray>()
        var preSkip: Int? = null
        val info = MediaCodec.BufferInfo()
        val guard = StallGuard("Opus encoder")
        var offset = 0 // in shorts, always a whole stereo frame
        var inputDone = false
        while (true) {
            if (!inputDone) {
                val i = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                if (i >= 0) {
                    guard.progressed()
                    val buf = codec.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                    val count = minOf(buf.remaining() / 4 * 2, pcm.size - offset)
                    val timeUs = offset / 2 * 1_000_000L / OpusFormat.SAMPLE_RATE
                    if (count <= 0) {
                        codec.queueInputBuffer(i, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        buf.asShortBuffer().put(pcm, offset, count)
                        codec.queueInputBuffer(i, 0, count * 2, timeUs, 0)
                        offset += count
                        onProgress(offset.toFloat() / pcm.size)
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
            when {
                o >= 0 -> {
                    guard.progressed()
                    val buf = codec.getOutputBuffer(o)!!
                    buf.position(info.offset).limit(info.offset + info.size)
                    val bytes = ByteArray(info.size).also { buf.get(it) }
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        preSkip = preSkip ?: OpusFormat.preSkipFrom(bytes)
                    } else if (bytes.isNotEmpty()) {
                        packets += bytes
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val csd = codec.outputFormat.getByteBuffer("csd-0")
                    if (preSkip == null && csd != null) {
                        preSkip = OpusFormat.preSkipFrom(ByteArray(csd.remaining()).also { csd.duplicate().get(it) })
                    }
                }
                else -> guard.check()
            }
        }
        return packets to preSkip
    }
}
