package com.oxkrish.glyphiq.ringtone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.glyphiq.core.ringtone.VideoCrop
import com.glyphiq.core.ringtone.VideoSampler

private const val TAG = "VideoCodec"

/**
 * Reads a video's picture for video lights. Only brightness is used (the matrix has one colour),
 * so frames are read from the decoder's luma plane and reduced at once to the matrix's cells:
 * no full frame is kept, whatever the video's size or length.
 */
object VideoDecoder {

    /** A video's stored size, the turn needed to show it upright, and its length. */
    class Info(val width: Int, val height: Int, val rotation: Int, val durationMs: Double) {
        val shownWidth get() = if (rotation % 180 != 0) height else width
        val shownHeight get() = if (rotation % 180 != 0) width else height
    }

    /** The decoded part: each frame's cell brightness (n × n) and its time from the part's start (ms). */
    class Frames(val cells: List<FloatArray>, val timesMs: DoubleArray)

    /** The video's size and turn, or null when the file has no picture. */
    fun probe(context: Context, uri: Uri): Info? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") return null
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toDoubleOrNull() ?: 0.0
            if (w <= 0 || h <= 0) return null
            return Info(w, h, ((rotation % 360) + 360) % 360, duration)
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the video's details", e)
            return null
        } finally {
            r.release()
        }
    }

    /**
     * The picture at [ms], upright, at most [maxSide] pixels on its longer side (for framing). Null
     * when the phone can't produce one.
     */
    fun still(context: Context, uri: Uri, info: Info, ms: Double, maxSide: Int = 720): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val scale = maxSide.toDouble() / maxOf(info.shownWidth, info.shownHeight)
            val w = (info.shownWidth * minOf(1.0, scale)).toInt().coerceAtLeast(1)
            val h = (info.shownHeight * minOf(1.0, scale)).toInt().coerceAtLeast(1)
            val us = (ms * 1000).toLong()
            val bmp = r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, w, h)
                ?: r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            // Retrievers normally return the picture upright; turn it if this one didn't.
            val upright = (bmp.width >= bmp.height) == (info.shownWidth >= info.shownHeight) || info.rotation % 180 == 0
            return if (upright) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(info.rotation.toFloat()) }, true)
        } catch (e: Exception) {
            Log.w(TAG, "Could not get a still of the video", e)
            return null
        } finally {
            r.release()
        }
    }

    /** An upright picture's brightness (0..255 per pixel), read once so the crop can move freely. */
    class Luma(val width: Int, val height: Int, private val values: ByteArray) {
        /** Cell brightness under [crop]. */
        fun cells(crop: VideoCrop, n: Int): FloatArray =
            VideoSampler(width, height, 0, crop, n).sample { x, y -> values[y * width + x].toInt() and 0xFF }

        companion object {
            fun of(bitmap: Bitmap): Luma {
                val w = bitmap.width
                val px = IntArray(w * bitmap.height)
                bitmap.getPixels(px, 0, w, 0, 0, w, bitmap.height)
                // Rec. 601 luma, as video decoders use.
                return Luma(w, bitmap.height, ByteArray(px.size) { i ->
                    val c = px[i]
                    ((299 * (c shr 16 and 0xFF) + 587 * (c shr 8 and 0xFF) + 114 * (c and 0xFF)) / 1000).toByte()
                })
            }
        }
    }

    /**
     * Decodes [startMs]..[endMs] of the picture and reduces every frame to cell brightness under
     * [crop]. Seeks to the key frame before the start (video timestamps are exact, unlike the audio
     * seeks [AudioDecoder] avoids) and keeps the last frame before the start, so row 0 has a picture.
     */
    fun extract(
        context: Context,
        uri: Uri,
        info: Info,
        startMs: Double,
        endMs: Double,
        crop: VideoCrop,
        n: Int,
        onProgress: (Float) -> Unit = {},
    ): Frames {
        val startUs = (startMs * 1000).toLong()
        val endUs = (endMs * 1000).toLong()
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val format = extractor.selectFirst("video/", "This file has no video")
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            return startDecoder(format, "video").use { codec -> pump(codec, extractor, info, startUs, endUs, crop, n, onProgress) }
        } finally {
            extractor.release()
        }
    }

    private fun pump(
        codec: MediaCodec,
        extractor: MediaExtractor,
        info: Info,
        startUs: Long,
        endUs: Long,
        crop: VideoCrop,
        n: Int,
        onProgress: (Float) -> Unit,
    ): Frames {
        val cells = ArrayList<FloatArray>()
        val times = ArrayList<Double>()
        var before: FloatArray? = null
        var beforeUs = 0L
        var sampler: VideoSampler? = null
        val span = (endUs - startUs).coerceAtLeast(1)
        codec.decode(extractor, "Video decoder", endInput = { it > endUs + LOOKAHEAD_US }) { o, bufferInfo ->
            val pts = bufferInfo.presentationTimeUs
            if (bufferInfo.size > 0 && pts <= endUs) {
                codec.getOutputImage(o)?.use { image ->
                    val rect = image.cropRect
                    val s = sampler?.takeIf { it.width == rect.width() && it.height == rect.height() }
                        ?: VideoSampler(rect.width(), rect.height(), info.rotation, crop, n).also { sampler = it }
                    val plane = image.planes[0]
                    val buf = plane.buffer
                    val row = plane.rowStride
                    val step = plane.pixelStride
                    // 10-bit video (P010): the high byte of each 16-bit sample is its 8-bit brightness.
                    val high = if (image.format == ImageFormat.YCBCR_P010) 1 else 0
                    val frame = s.sample { x, y -> buf.get((rect.top + y) * row + (rect.left + x) * step + high).toInt() and 0xFF }
                    if (pts < startUs) {
                        before = frame
                        beforeUs = pts
                    } else {
                        cells += frame
                        times += (pts - startUs) / 1000.0
                    }
                }
                onProgress(((pts - startUs).toFloat() / span).coerceIn(0f, 1f))
            }
            pts > endUs
        }
        before?.let { cells.add(0, it); times.add(0, (beforeUs - startUs) / 1000.0) }
        if (cells.isEmpty()) throw CodecException("No picture could be decoded from this part of the video")
        Log.i(TAG, "Decoded ${cells.size} frames of ${info.width}x${info.height}")
        return Frames(cells, times.toDoubleArray())
    }

    /** Decoders hold a few frames back: keep feeding a little past the end. */
    private const val LOOKAHEAD_US = 500_000L
}
