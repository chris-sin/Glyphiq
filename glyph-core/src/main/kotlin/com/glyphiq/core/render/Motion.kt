package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Timing curves and circle geometry shared by the scenes, toys and moment looks.
 */

/** 0..1 progress of [t] through the window [from]..[to]. */
internal fun window(t: Long, from: Long, to: Long): Double = ((t - from).toDouble() / (to - from)).coerceIn(0.0, 1.0)

/** Smoothstep of [x] (clamped to 0..1). */
internal fun smooth(x: Double): Double = x.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

/** Fast start, gentle stop (cubic), of [x] clamped to 0..1. */
internal fun easeOut(x: Double): Double = 1 - (1 - x.coerceIn(0.0, 1.0)).pow(3)

/** Where wave [k] of [n] evenly spaced ones is, 0 until 1, each flowing out once every [periodMs]. */
internal fun waveAt(t: Long, periodMs: Long, k: Int, n: Int): Double = ((t % periodMs) / periodMs.toDouble() + k.toDouble() / n) % 1.0

/** 0..1..0 over [periodMs]. */
internal fun breathe(timeMs: Long, periodMs: Long): Double = 0.5 - 0.5 * cos(2 * PI * (timeMs % periodMs) / periodMs)

/** [a] wrapped into 0 until [period]. */
internal fun wrap(a: Double, period: Double = 2 * PI): Double = ((a % period) + period) % period

/** A point on the circle of [radius] round the centre at [turns] (0 = 12 o'clock, clockwise). */
internal fun MatrixCanvas.pointAt(radius: Double, turns: Double): Pair<Double, Double> {
    val a = 2 * PI * turns
    return (center + radius * sin(a)) to (center - radius * cos(a))
}

/** How far round LED ([x], [y]) is, in turns from 12 o'clock clockwise (0 until 1). */
internal fun MatrixCanvas.turnsAt(x: Int, y: Int): Double {
    val a = atan2(x - center, -(y - center)) / (2 * PI)
    return if (a < 0) a + 1.0 else a
}

/** A comet on the circle of [radius]: a bright head at [head] (turns) and a fading tail [tail] turns long. */
internal fun MatrixCanvas.comet(radius: Double, head: Double, tail: Double, brightness: Int) {
    // A sample every 0.6 LEDs at most: sparser ones leave dim gaps in the tail.
    val steps = maxOf(14, ceil(2 * PI * radius * tail / 0.6).toInt())
    for (k in 0..steps) {
        val (x, y) = pointAt(radius, head - tail * k / steps)
        disc(if (k == 0) 0.9 else 0.6, (brightness * (1 - k.toDouble() / (steps + 1)).pow(2)).roundToInt(), x, y)
    }
}

/**
 * A damped spring: [value] chases [target] with overshoot, like a needle, a speaker cone or a
 * landing jump. [stiffness] (per frame²) sets how fast, [damping] (0..1 kept per frame) how
 * much it wobbles. Step once per frame.
 */
internal class Spring(var value: Double = 0.0, private val stiffness: Double = 0.08, private val damping: Double = 0.8) {
    var target = value
    var speed = 0.0
    fun step(): Double {
        speed = (speed + (target - value) * stiffness) * damping
        value += speed
        return value
    }

    /** A sudden push, as from a hit. */
    fun kick(by: Double) { speed += by }
}
