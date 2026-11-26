package com.glyphiq.core.ringtone

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Length rules for the part of the input that becomes the ringtone. */
object RingtoneLength {
    /**
     * Longest ringtone the composer makes. Calls usually go to voicemail after 20–30 s (the GSM
     * "no reply" timer defaults to 20 s and can be set to at most 30 s), so a longer ringtone is
     * rarely heard, and Nothing OS loops a shorter one on its own.
     */
    const val MAX_MS = 30_000.0

    /**
     * Longest notification sound. Nothing OS plays only about the first 3 s of a notification's
     * lights, and its Settings preview reads all the light data before the first frame: a 30 s
     * sound waited 2.5 s on a Phone (3) (2026-12-13), a 10 s one started at once.
     */
    const val NOTIFICATION_MAX_MS = 10_000.0

    /** Shortest selection (unless the input itself is shorter). */
    const val MIN_MS = 1_000.0

    /** Sanity cap for the input file: reading it takes time, not memory, but an hour is plenty. */
    const val MAX_INPUT_MS = 60 * 60_000.0
}

/** The selected part of the input, in ms. Always within the input and [RingtoneLength] rules. */
data class TrimRange(val startMs: Double, val endMs: Double) {
    val lengthMs: Double get() = endMs - startMs

    companion object {
        /** The first [lengthMs] (at most [RingtoneLength.MAX_MS]) of the input, or all of it if shorter. */
        fun initial(durationMs: Double, lengthMs: Double = RingtoneLength.MAX_MS): TrimRange =
            TrimRange(0.0, minOf(floor(durationMs.coerceAtLeast(0.0)), lengthMs.coerceIn(RingtoneLength.MIN_MS, RingtoneLength.MAX_MS)))

        /**
         * Moves one handle and keeps the range valid: inside 0..[durationMs], at least
         * [RingtoneLength.MIN_MS] and at most [maxMs] (≤ [RingtoneLength.MAX_MS]) long. When the moved handle
         * would break a length rule the other handle follows it, so dragging feels like moving a window.
         */
        fun adjust(
            current: TrimRange,
            startMs: Double,
            endMs: Double,
            durationMs: Double,
            maxMs: Double = RingtoneLength.MAX_MS,
        ): TrimRange {
            // Whole milliseconds: exact arithmetic, so a 30 s range is exactly 30 000 ms long.
            val dur = floor(durationMs.coerceAtLeast(0.0))
            val minLen = minOf(RingtoneLength.MIN_MS, dur)
            val maxLen = minOf(maxMs.coerceIn(RingtoneLength.MIN_MS, RingtoneLength.MAX_MS), dur)
            val s0 = (startMs.takeIf { it.isFinite() } ?: current.startMs).coerceIn(-1e12, 1e12).roundToLong().toDouble()
            val e0 = (endMs.takeIf { it.isFinite() } ?: current.endMs).coerceIn(-1e12, 1e12).roundToLong().toDouble()
            val movedStart = abs(s0 - current.startMs) >= abs(e0 - current.endMs)
            return if (movedStart) {
                val s = s0.coerceIn(0.0, dur - minLen)
                TrimRange(s, e0.coerceIn(s + minLen, s + maxLen).coerceAtMost(dur))
            } else {
                val e = e0.coerceIn(minLen, dur)
                TrimRange(s0.coerceIn(e - maxLen, e - minLen).coerceAtLeast(0.0), e)
            }
        }
    }
}

/**
 * Builds a waveform outline while audio streams past, without keeping the audio: the peak of
 * every [blockMs] block. Memory grows with the input's length (an hour at 20 ms is 180 000 floats).
 */
class PeakAccumulator(private val blockMs: Int = 20) {
    init {
        require(blockMs > 0) { "blockMs must be positive" }
    }

    private var peaks = FloatArray(1024)
    private var count = 0
    private var inBlock = 0
    private var blockPeak = 0f

    /** Adds one frame (already mixed to one value) at [sampleRate]. */
    fun add(value: Float, sampleRate: Int) {
        val a = abs(value)
        if (a.isFinite() && a > blockPeak) blockPeak = a
        if (++inBlock >= maxOf(1, sampleRate * blockMs / 1000)) flush()
    }

    private fun flush() {
        if (count == peaks.size) peaks = peaks.copyOf(count * 2)
        peaks[count++] = blockPeak.coerceAtMost(1f)
        inBlock = 0
        blockPeak = 0f
    }

    /** The outline in [n] bins (max of the blocks in each), scaled so the loudest bin is 1. */
    fun bins(n: Int): FloatArray {
        require(n > 0) { "n must be positive" }
        if (inBlock > 0) flush()
        val out = FloatArray(n)
        if (count == 0) return out
        for (b in 0 until n) {
            val from = (b.toLong() * count / n).toInt()
            val to = maxOf(from + 1, ((b + 1).toLong() * count / n).toInt()).coerceAtMost(count)
            out[b] = peaks.maxIn(from until to)
        }
        val top = out.max()
        if (top > 0f) for (i in out.indices) out[i] /= top
        return out
    }
}
