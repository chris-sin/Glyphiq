package com.glyphiq.core.input

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Turns accelerometer samples into shakes: [PEAKS] jolts beyond [threshold] (m/s², gravity taken
 * out) within [WINDOW_MS], each at least [GAP_MS] apart; then quiet for [COOLDOWN_MS]. Pure: feed
 * it samples with their times; tested in ShakeDetectorTest.
 */
class ShakeDetector(var threshold: Float = MEDIUM) {
    private val peaks = ArrayDeque<Long>()
    private var firedAt = Long.MIN_VALUE / 2

    /** One sample (the phone's x, y, z in m/s²) at [timeMs]; true when it completes a shake. */
    fun update(timeMs: Long, x: Float, y: Float, z: Float): Boolean {
        if (timeMs - firedAt < COOLDOWN_MS) return false
        if (abs(sqrt(x * x + y * y + z * z) - GRAVITY) < threshold) return false
        if (peaks.isNotEmpty() && timeMs - peaks.last() < GAP_MS) return false
        peaks += timeMs
        while (timeMs - peaks.first() > WINDOW_MS) peaks.removeFirst()
        if (peaks.size < PEAKS) return false
        peaks.clear()
        firedAt = timeMs
        return true
    }

    companion object {
        const val GENTLE = 7f
        const val MEDIUM = 11f
        const val FIRM = 16f
        /** Sensitivity choices, gentle to firm. */
        val LEVELS = listOf("Gentle" to GENTLE, "Medium" to MEDIUM, "Firm" to FIRM)

        private const val GRAVITY = 9.81f
        private const val PEAKS = 3
        private const val GAP_MS = 80L
        private const val WINDOW_MS = 800L
        private const val COOLDOWN_MS = 1_500L
    }
}
