package com.glyphiq.core.input

import kotlin.math.abs

/**
 * Turns the phone's gravity vector into "nods": a quick tip of the phone's top edge toward or
 * away from you, and back. A gentle rotation, not a jolt (no shaking of the camera's stabiliser).
 *
 * The pitch is the angle of gravity in the phone's y–z plane. It is compared with a baseline that
 * slowly follows the way the phone is being held ([baselineSeconds]), so only quick tips count:
 * holding the phone at a new angle, or drifting there slowly, never does. A nod fires once when the
 * pitch moves [triggerDegrees] from the baseline, and the detector re-arms once it is back within
 * [rearmDegrees] (and [cooldownMs] has passed).
 *
 * Pure and deterministic: feed it samples with their times ([update]); tested in NodDetectorTest.
 */
class NodDetector(
    private val triggerDegrees: Double = 12.0,
    private val rearmDegrees: Double = 5.0,
    private val baselineSeconds: Double = 1.0,
    private val cooldownMs: Long = 300,
) {
    private val pitch = PitchBaseline()
    private var armed = true
    private var firedAt = Long.MIN_VALUE / 2

    /**
     * One gravity sample (m/s², the phone's y and z axes) at [timeMs]; true when it completes a nod.
     * With the phone on its side (little gravity in y–z) the pitch means nothing: it resets instead.
     */
    fun update(timeMs: Long, y: Float, z: Float): Boolean {
        // The baseline follows the hold slowly (exponential, time-constant baselineSeconds).
        val distance = abs(pitch.update(timeMs, y, z) { baselineSeconds } ?: return false)
        if (!armed) {
            if (distance < rearmDegrees && timeMs - firedAt >= cooldownMs) armed = true
            return false
        }
        if (distance >= triggerDegrees && timeMs - firedAt >= cooldownMs) {
            armed = false
            firedAt = timeMs
            return true
        }
        return false
    }

    fun reset() {
        pitch.reset()
        armed = true
    }
}
