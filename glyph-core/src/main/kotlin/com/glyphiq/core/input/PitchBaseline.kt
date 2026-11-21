package com.glyphiq.core.input

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot

/**
 * The phone's pitch (the angle of gravity in its y–z plane) against a baseline that follows the
 * way it is held. Shared by [NodDetector] and [TiltPad].
 */
internal class PitchBaseline {
    private var baseline = Double.NaN
    private var lastMs = 0L

    /** Forget the hold: the next sample becomes the baseline. */
    fun reset() {
        baseline = Double.NaN
    }

    /**
     * Degrees the pitch is off the baseline at [timeMs] (gravity [y], [z] in m/s²), then moves the
     * baseline toward it with the time constant [tau] (seconds) gives for that offset. Null for the
     * first sample, and with the phone on its side (little gravity in y–z), where pitch means nothing.
     */
    fun update(timeMs: Long, y: Float, z: Float, tau: (offDegrees: Double) -> Double): Double? {
        if (hypot(y.toDouble(), z.toDouble()) < MIN_GRAVITY) {
            baseline = Double.NaN
            return null
        }
        val pitch = atan2(y.toDouble(), z.toDouble()) * 180 / PI
        if (baseline.isNaN()) {
            baseline = pitch
            lastMs = timeMs
            return null
        }
        val off = wrap(pitch - baseline)
        val dt = (timeMs - lastMs).coerceAtLeast(0) / 1000.0
        lastMs = timeMs
        baseline = wrap(baseline + off * (1 - exp(-dt / tau(off))))
        return off
    }

    private fun wrap(deg: Double): Double {
        var d = deg % 360
        if (d > 180) d -= 360
        if (d < -180) d += 360
        return d
    }

    private companion object {
        const val MIN_GRAVITY = 3.0 // m/s² in the y–z plane: about 18° or more away from lying on its side
    }
}
