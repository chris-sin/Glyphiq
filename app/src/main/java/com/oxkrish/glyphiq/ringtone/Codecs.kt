package com.oxkrish.glyphiq.ringtone

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.util.Log

internal const val CODEC_TAG = "RingtoneCodec"
internal const val DEQUEUE_TIMEOUT_US = 10_000L

/** A codec step failed in a way the user can act on. The message is safe to show. */
class CodecException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Fails a MediaCodec loop that stops making progress: a broken codec or file must not hang the
 * app. [STALL_MS] without any input or output buffer moving is treated as a stall.
 */
internal class StallGuard(private val what: String) {
    private var last = SystemClock.elapsedRealtime()

    fun progressed() {
        last = SystemClock.elapsedRealtime()
    }

    fun check() {
        if (SystemClock.elapsedRealtime() - last > STALL_MS) throw CodecException("$what stopped responding")
    }

    companion object {
        const val STALL_MS = 10_000L
    }
}

/** Runs [block] with a started codec and always stops and releases it. */
internal fun <T> MediaCodec.use(block: (MediaCodec) -> T): T {
    try {
        return block(this)
    } finally {
        try {
            stop()
        } catch (e: IllegalStateException) {
            Log.w(CODEC_TAG, "codec stop failed", e) // codec never started or already in error state
        }
        release()
    }
}

/** Selects the first track whose MIME type starts with [kind] (`audio/`, `video/`) and returns its format; [missing] is the error without one. */
internal fun MediaExtractor.selectFirst(kind: String, missing: String): MediaFormat {
    val track = (0 until trackCount).firstOrNull { getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(kind) == true }
        ?: throw CodecException(missing)
    selectTrack(track)
    return getTrackFormat(track)
}

/** A started decoder for [format] ([what] names the content for the error: "audio", "video"). */
internal fun startDecoder(format: MediaFormat, what: String): MediaCodec {
    val mime = format.getString(MediaFormat.KEY_MIME)
    val codec = try {
        MediaCodec.createDecoderByType(mime!!)
    } catch (e: Exception) {
        throw CodecException("This phone cannot decode this $what ($mime)", e)
    }
    try {
        codec.configure(format, null, null, 0)
        codec.start()
    } catch (e: Exception) {
        codec.release()
        throw CodecException("This phone cannot decode this $what ($mime)", e)
    }
    return codec
}

/**
 * Feeds [extractor]'s samples to the decoder until the track ends or [endInput] says so for a
 * sample's time ([onInput] sees each one queued), and hands every decoded buffer to [output] before
 * releasing it; [output] returns true once it has all it needs. Stalls fail ([StallGuard] [what]).
 */
internal fun MediaCodec.decode(
    extractor: MediaExtractor,
    what: String,
    endInput: (sampleUs: Long) -> Boolean = { false },
    onInput: (sampleUs: Long) -> Unit = {},
    onFormat: (MediaFormat) -> Unit = {},
    output: (index: Int, info: MediaCodec.BufferInfo) -> Boolean,
) {
    val info = MediaCodec.BufferInfo()
    val guard = StallGuard(what)
    var inputDone = false
    while (true) {
        if (!inputDone) {
            val i = dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
            if (i >= 0) {
                guard.progressed()
                val n = extractor.readSampleData(getInputBuffer(i)!!, 0)
                if (n < 0 || endInput(extractor.sampleTime)) {
                    queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                    onInput(extractor.sampleTime)
                    extractor.advance()
                }
            }
        }
        val o = dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
        when {
            o >= 0 -> {
                guard.progressed()
                val done = output(o, info)
                releaseOutputBuffer(o, false)
                if (done || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
            o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormat(outputFormat)
            else -> guard.check()
        }
    }
}
