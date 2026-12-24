package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * Line drawing for the lights' own looks, in units of the 25-wide matrix (centre 12, 12, y down),
 * scaled to any matrix size. Every stroke and area lights whole LEDs at one brightness, so a drawing
 * stays whole at full contrast (MatrixCanvas.crisp); shading parts use MomentFrame.shade.
 */

/** Matrix LEDs per unit. */
internal val MatrixCanvas.unit: Double get() = size / 25.0

/** The unit position of LED column or row [i]. */
private fun MatrixCanvas.toUnit(i: Int): Double = 12 + (i - center) / unit

/** Lights every LED whose centre is inside, given in units. */
internal fun MatrixCanvas.area(brightness: Int, inside: (u: Double, v: Double) -> Boolean) {
    if (brightness <= 0) return
    for (y in 0 until size) for (x in 0 until size) if (inside(toUnit(x), toUnit(y))) light(x, y, brightness)
}

/** A line from ([ax], [ay]) to ([bx], [by]), [w] units wide (1 = one LED, diagonals stay connected). */
internal fun MatrixCanvas.stroke(ax: Double, ay: Double, bx: Double, by: Double, brightness: Int, w: Double = 1.0) =
    area(brightness) { u, v -> PathShape.toSegment(u, v, ax, ay, bx, by) <= w / 2 + 0.06 }

/** Lines through [points] in turn, back to the first when [closed]. */
internal fun MatrixCanvas.strokes(points: List<Pair<Double, Double>>, brightness: Int, w: Double = 1.0, closed: Boolean = false) {
    val n = if (closed) points.size else points.size - 1
    for (i in 0 until n) {
        val (ax, ay) = points[i]
        val (bx, by) = points[(i + 1) % points.size]
        stroke(ax, ay, bx, by, brightness, w)
    }
}

/** Turns (0 = 12 o'clock, clockwise) of the unit point ([u], [v]) around ([cx], [cy]). */
internal fun turnsOf(u: Double, v: Double, cx: Double, cy: Double): Double {
    val a = atan2(u - cx, -(v - cy)) / (2 * PI)
    return if (a < 0) a + 1 else a
}

/** The unit point [r] from ([cx], [cy]) at [turns] (0 = up, clockwise). */
internal fun pointOn(cx: Double, cy: Double, r: Double, turns: Double): Pair<Double, Double> =
    cx + r * sin(2 * PI * turns) to cy - r * cos(2 * PI * turns)

/** An arc of radius [r] around ([cx], [cy]) from [from] to [to] turns (clockwise; [to] may pass 1). */
internal fun MatrixCanvas.arcStroke(cx: Double, cy: Double, r: Double, from: Double, to: Double, brightness: Int, w: Double = 1.0) {
    if (to <= from) return
    area(brightness) { u, v ->
        (if (unit == 1.0) onHoop(u - cx, v - cy, r, w) else abs(hypot(u - cx, v - cy) - r) <= w / 2 + 0.06) && (to - from >= 1 || wrap(turnsOf(u, v, cx, cy) - from, 1.0) <= to - from)
    }
}

/** A filled disc in units. */
internal fun MatrixCanvas.dot(cx: Double, cy: Double, r: Double, brightness: Int) = area(brightness) { u, v -> hypot(u - cx, v - cy) <= r }

/** Lights the edge of a shape: LEDs inside it with a neighbour outside. */
internal fun MatrixCanvas.outline(brightness: Int, inside: (u: Double, v: Double) -> Boolean) {
    val s = 1 / unit
    area(brightness) { u, v -> inside(u, v) && (!inside(u - s, v) || !inside(u + s, v) || !inside(u, v - s) || !inside(u, v + s)) }
}

/** A shape's outline at [edge] with its inside at [fill] (a shading part: pass `MomentFrame.shade`). */
internal fun MatrixCanvas.outlined(fill: Int, edge: Int = 255, inside: (u: Double, v: Double) -> Boolean) {
    outline(edge, inside)
    area(fill, inside)
}

/** A ring of radius [r] lit at [lit] from the top clockwise to [at] (0..1), the rest at [rest]. */
internal fun MatrixCanvas.progressRing(at: Double, lit: Int, rest: Int, r: Double = 11.0, cx: Double = 12.0, cy: Double = 12.0) {
    arcStroke(cx, cy, r, 0.0, at, lit)
    arcStroke(cx, cy, r, at, 1.0, rest)
}

/**
 * A star with [points] points around ([cx], [cy]): outer radius [r], inner [r] × [inner],
 * turned [turns]; true inside.
 */
internal fun insideStar(u: Double, v: Double, cx: Double, cy: Double, r: Double, points: Int, turns: Double = 0.0, inner: Double = 0.45): Boolean {
    val d = hypot(u - cx, v - cy)
    if (d > r) return false
    val k = wrap(turnsOf(u, v, cx, cy) - turns, 1.0) * points * 2
    val f = k - k.toInt()
    val outer = k.toInt() % 2 == 0
    val a = if (outer) 1.0 else inner
    val b = if (outer) inner else 1.0
    return d <= r * (a + (b - a) * f)
}

/** A teardrop flame standing on ([cx], [base]): [h] tall, [r] wide at its round bottom; true inside. */
internal fun insideFlame(u: Double, v: Double, cx: Double, base: Double, h: Double, r: Double): Boolean {
    val cy = base - r
    val dy = v - cy
    return if (dy >= 0) hypot(u - cx, dy) <= r else abs(u - cx) <= r * (1 + dy / (h - r)).coerceAtLeast(0.0)
}

/** A heart of [r] half-width around ([cx], [cy]); true inside. */
internal fun insideHeart(u: Double, v: Double, cx: Double, cy: Double, r: Double): Boolean = PathShape.heart((u - cx) / r, (v - cy) / r) > 0
