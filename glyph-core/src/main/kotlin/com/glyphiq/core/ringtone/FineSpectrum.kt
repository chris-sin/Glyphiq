package com.glyphiq.core.ringtone

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The fine spectrum in [AudioFeatures.spectrum]: [BINS] log-spaced bins from 30 Hz to 16 kHz with
 * automatic gain, fine enough for an LED to listen to a narrow slice of the music.
 *
 * One stage shared by [AudioAnalysis] (a whole clip, 60 times a second) and [LiveAudioAnalyzer]
 * (about 20 Visualizer captures a second). Both feed linear FFT magnitudes in any scale: the gain
 * adapts to it, so ringtones and live lights look the same.
 *
 * Per call:
 * 1. Treble is boosted (×1 at 0 Hz rising to ×5 at 10 kHz), as music's spectrum falls with frequency.
 * 2. Three bands (bass < 250 Hz, mids < 4 kHz, treble) each track their running peak and get the
 *    gain that puts that peak at [PEAK]. The gain drops fast on loud hits and rises slowly.
 * 3. Each log bin takes the larger of its peak FFT bin and the value interpolated at its centre
 *    frequency (narrow bins between two FFT bins still move), times the gain blended across the
 *    three bands in log frequency.
 *
 * Values are about 0..1 but not clamped: effects apply their own sensitivity, then clamp.
 * Stateful and deterministic: feed frames in order.
 */
class FineSpectrum {

    private val runningMax = FloatArray(3)
    private val gain = FloatArray(3) { 1f }
    private var primed = false

    /**
     * Turns [mags] (linear magnitude of FFT bins 0..[count)-1, bin k at k × [binHz]) into a new
     * array of [BINS] values. [dtSec] is the time since the previous call (0 for the first).
     */
    fun process(mags: DoubleArray, count: Int, binHz: Double, dtSec: Double): FloatArray {
        val n = min(count, mags.size)
        val bandMax = FloatArray(3)
        for (k in 0 until n) {
            val v = (mags[k] * boost(k * binHz)).toFloat()
            val band = bandOf(k * binHz) ?: continue
            if (v > bandMax[band]) bandMax[band] = v
        }
        val fall = FALL_PER_S.pow(dtSec).toFloat()
        val downAlpha = (1 - exp(-dtSec / GAIN_DOWN_S)).toFloat()
        val upAlpha = (1 - exp(-dtSec / GAIN_UP_S)).toFloat()
        val anySound = bandMax.any { it > SILENCE }
        for (b in 0 until 3) {
            runningMax[b] = max(runningMax[b] * fall, bandMax[b])
            val desired = (PEAK / max(runningMax[b], SILENCE * 10)).coerceIn(MIN_GAIN, MAX_GAIN)
            gain[b] = when {
                !primed && anySound -> desired
                desired < gain[b] -> gain[b] + (desired - gain[b]) * downAlpha
                else -> gain[b] + (desired - gain[b]) * upAlpha
            }
        }
        if (anySound) primed = true

        val out = FloatArray(BINS)
        if (n < 2) return out
        for (i in 0 until BINS) {
            val lo = EDGES[i]
            val hi = EDGES[i + 1]
            val centre = (lo + hi) / 2
            val first = (lo / binHz).toInt().coerceIn(0, n - 1)
            val last = ceil(hi / binHz).toInt().coerceIn(first, n - 1)
            val peak = mags.maxIn(first..last)
            val pos = (centre / binHz).coerceIn(0.0, n - 1.0)
            val k0 = pos.toInt().coerceAtMost(n - 2)
            val t = pos - k0
            val interpolated = mags[k0] * (1 - t) + mags[k0 + 1] * t
            out[i] = (max(peak, interpolated) * boost(centre) * gainAt(centre)).toFloat()
        }
        return out
    }

    fun reset() {
        runningMax.fill(0f)
        gain.fill(1f)
        primed = false
    }

    private fun gainAt(hz: Double): Float {
        val lf = log10(max(1.0, hz))
        return when {
            lf <= P0 -> gain[0]
            lf < P1 -> lerp(gain[0], gain[1], (lf - P0) / (P1 - P0))
            lf < P2 -> lerp(gain[1], gain[2], (lf - P1) / (P2 - P1))
            else -> gain[2]
        }
    }

    companion object {
        const val BINS = 512
        private const val MIN_HZ = 30.0
        private const val MAX_HZ = 16_000.0
        /** Edges of the [BINS] log bins (BINS + 1 values). */
        private val EDGES = DoubleArray(BINS + 1) { MIN_HZ * (MAX_HZ / MIN_HZ).pow(it.toDouble() / BINS) }
        private val LOG_RATIO = ln(MAX_HZ / MIN_HZ)

        /** Centre frequency of bin [bin] (geometric middle of its edges). */
        fun hzOf(bin: Int): Double = sqrt(EDGES[bin] * EDGES[bin + 1])

        /** The log bin that [hz] falls in, clamped to the range. */
        fun binOf(hz: Double): Int = (ln(max(hz, MIN_HZ) / MIN_HZ) / LOG_RATIO * BINS).toInt().coerceIn(0, BINS - 1)

        /** A band's running peak is shown at this level (slightly over 1, so peaks saturate and top slices fire). */
        private const val PEAK = 1.1f
        /** Running peaks fall to this fraction per second. */
        private const val FALL_PER_S = 0.88
        /** Gain time constants: down on loud hits, up in quiet passages. */
        private const val GAIN_DOWN_S = 0.12
        private const val GAIN_UP_S = 2.0
        private const val MIN_GAIN = 0.05f
        private const val MAX_GAIN = 400f
        /** Magnitudes below this are silence: they never raise the gain. */
        private const val SILENCE = 1e-4f

        private val P0 = log10(86.6)
        private val P1 = log10(1000.0)
        private val P2 = log10(8000.0)

        private fun boost(hz: Double) = 1 + hz / 10_000.0 * 4
        private fun bandOf(hz: Double): Int? = when {
            hz < MIN_HZ -> null
            hz < 250 -> 0
            hz < 4000 -> 1
            hz <= MAX_HZ -> 2
            else -> null
        }

        private fun lerp(a: Float, b: Float, t: Double) = (a + (b - a) * t).toFloat()
    }
}
