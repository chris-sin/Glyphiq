package com.glyphiq.core.input

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Turns the phone's gravity vector into a two-way tilt, as seen when looking at the matrix on the
 * back: [Tilt.x] -1 left .. 1 right, [Tilt.y] -1 up .. 1 down. Both are the sine of the angle.
 *
 * Sideways ([Tilt.x]) is absolute: people hold a phone level side to side without thinking. Up and
 * down can't be: a phone held up to look at is already tipped 60–90° from flat. So [Tilt.y] is the
 * pitch against a baseline that follows the way the phone is held: quickly while the tip is small
 * ([nearDegrees], a new comfortable hold), slowly beyond it (so a deliberate tip holds steady).
 *
 * Like a tray with a marble on it: tip the top edge away from you (the back turns to face the sky)
 * and the marble rolls up the matrix; tip it toward you and it rolls down. [Tilt.y] is negated by
 * the games' "up is" option for people who think of it the other way round.
 *
 * Pure and deterministic: feed it samples with their times; tested in TiltPadTest.
 */
class TiltPad(
    private val nearDegrees: Double = 8.0,
    private val nearSeconds: Double = 1.5,
    private val farSeconds: Double = 12.0,
) {
    data class Tilt(val x: Float, val y: Float)

    private val pitch = PitchBaseline()

    /** Forget the hold: the next sample is level. */
    fun reset() = pitch.reset()

    /** One gravity sample (m/s², the phone's x, y and z axes) at [timeMs]. */
    fun update(timeMs: Long, gx: Float, gy: Float, gz: Float): Tilt {
        val x = (gx / GRAVITY).coerceIn(-1f, 1f)
        val off = pitch.update(timeMs, gy, gz) { if (abs(it) < nearDegrees) nearSeconds else farSeconds } ?: return Tilt(x, 0f)
        // Pitch grows as the top edge tips away from you: that is "up", so negate.
        val y = (-sin(off * PI / 180)).toFloat().coerceIn(-1f, 1f)
        return Tilt(x, y)
    }

    private companion object {
        const val GRAVITY = 9.80665f
    }
}
