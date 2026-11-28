package com.glyphiq.core.ringtone

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Estimates the beat period from the onset strength curve (one value per 60 Hz frame), so the
 * beat detector can tell beats from onsets between them (a bass note on the off-beat).
 *
 * Every half second it takes the autocorrelation of the last 6 s of onset strength over the lags
 * of 50..180 BPM, weighted towards 120 BPM on a log scale (a log-Gaussian tempo prior, centre 120 BPM, about an
 * octave wide). The best lag
 * is the period. A weak peak (no steady pulse) gives no period.
 */
internal class TempoTracker {
    private val buf = FloatArray(LEN)
    private val x = DoubleArray(LEN)
    private var pos = 0
    private var filled = 0
    private var sinceEstimate = 0

    /** Beat period in frames, or 0 when there is no steady pulse. */
    var period = 0.0
        private set

    fun push(value: Float) {
        buf[pos] = value
        pos = (pos + 1) % LEN
        filled = min(filled + 1, LEN)
        if (++sinceEstimate >= ESTIMATE_EVERY && filled >= MIN_FILLED) {
            sinceEstimate = 0
            estimate()
        }
    }

    private fun estimate() {
        var mean = 0.0
        for (i in 0 until filled) mean += buf[(pos - filled + i + LEN) % LEN]
        mean /= filled
        var energy = 0.0
        for (i in 0 until filled) {
            x[i] = max(0.0, buf[(pos - filled + i + LEN) % LEN] - mean)
            energy += x[i] * x[i]
        }
        if (energy <= 1e-9) { period = 0.0; return }
        energy /= filled
        val r = DoubleArray(MAX_LAG + 2)
        var best = -1
        var bestScore = 0.0
        for (lag in MIN_LAG - 1..MAX_LAG + 1) {
            var s = 0.0
            for (i in lag until filled) s += x[i] * x[i - lag]
            r[lag] = s / (filled - lag)
            if (lag in MIN_LAG..MAX_LAG) {
                val score = r[lag] * prior(lag.toDouble())
                if (score > bestScore) { bestScore = score; best = lag }
            }
        }
        if (best < 0 || r[best] / energy < MIN_CONFIDENCE) { period = 0.0; return }
        // Parabolic refinement between the neighbouring lags.
        val a = r[best - 1]; val b = r[best]; val c = r[best + 1]
        val denom = a - 2 * b + c
        period = best + if (denom < 0) (0.5 * (a - c) / denom).coerceIn(-0.5, 0.5) else 0.0
    }

    private companion object {
        /** 6 s of frames. */
        const val LEN = 360
        const val MIN_FILLED = 180
        const val ESTIMATE_EVERY = 30
        /** 180 BPM and 50 BPM at 60 frames a second. */
        const val MIN_LAG = 20
        const val MAX_LAG = 72
        /** The periodic part must be at least this share of the onset energy. */
        const val MIN_CONFIDENCE = 0.2

        fun prior(lag: Double): Double {
            val octaves = ln(3600.0 / lag / 120.0) / ln(2.0)
            return exp(-0.5 * octaves * octaves / (0.9 * 0.9))
        }
    }
}
