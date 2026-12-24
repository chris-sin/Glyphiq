package com.glyphiq.core.ringtone

import kotlin.math.sqrt
import kotlin.math.roundToInt
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.render.GlyphFrame
import kotlin.math.ceil

/** Effects, analysis and shows step at 60 Hz, the ringtone's row rate. */
internal const val FPS = 60

/** Seconds per 60 Hz step. */
internal const val DT = 1.0 / FPS

/**
 * The light part of a Glyph ringtone: one row of [channelCount] values per 16.666 ms (60 Hz).
 *
 * Values are raw ringtone units, 0..[MAX_VALUE] (4095). That is the same scale as raw SDK frames
 * ([GlyphBrightness.SDK_MAX]), so a row can be mirrored to the matrix with no conversion.
 */
class GlyphTrack(val channelCount: Int, frames: List<IntArray>) {

    val frames: List<IntArray> = frames.map { row ->
        require(row.size == channelCount) { "Row has ${row.size} values, track needs $channelCount" }
        IntArray(row.size) { row[it].coerceIn(0, MAX_VALUE) }
    }

    val frameCount: Int get() = frames.size

    val durationMs: Double get() = frameCount * FRAME_MS

    /** Index of the row the phone shows at [timeMs], or -1 past the end. */
    fun indexAt(timeMs: Double): Int {
        if (timeMs < 0) return 0
        val i = (timeMs / FRAME_MS).toInt()
        return if (i < frameCount) i else -1
    }

    /** Row [index] scaled to core brightness (0..255) for the on-screen preview. */
    fun previewFrame(surface: GlyphSurface, index: Int): GlyphFrame {
        if (index !in frames.indices) return GlyphFrame.blank(surface)
        return preview(surface, frames[index])
    }

    /** A copy with exactly [rows] rows: extra rows are dropped, missing rows are dark. */
    fun withRowCount(rows: Int): GlyphTrack =
        GlyphTrack(channelCount, List(rows) { frames.getOrNull(it) ?: IntArray(channelCount) })

    companion object {
        /** One row per 16.666 ms, as the Glyph Composer uses. */
        const val FRAME_MS = 16.666

        /** Ringtone brightness full scale (12 bit), equal to the raw SDK full scale. */
        const val MAX_VALUE = GlyphBrightness.SDK_MAX

        /**
         * A raw row (0..4095) scaled to core brightness (0..255) for the on-screen preview. A row of
         * another matrix size (a light still running while another phone is simulated) is fitted.
         */
        fun preview(surface: GlyphSurface, row: IntArray): GlyphFrame {
            val core = IntArray(row.size) { GlyphBrightness.rawToCore(row[it]) }
            if (row.size == surface.channelCount || surface !is MatrixSurface) return GlyphFrame(surface, core)
            return GlyphFrame(MatrixSurface(sqrt(row.size.toDouble()).roundToInt()), core).on(surface)
        }

        /**
         * Rows needed to light the whole audio. Light data longer than the audio is not played, and
         * Light data is padded to `ceil(duration / 16.666)` rows, so round up.
         */
        fun rowsFor(durationMs: Double): Int = ceil(durationMs / FRAME_MS - 1e-9).toInt().coerceAtLeast(0)
    }
}
