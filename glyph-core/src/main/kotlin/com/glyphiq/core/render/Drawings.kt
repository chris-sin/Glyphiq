package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Objects the lights' own looks share (in units, see Sketch.kt): a sun, a moon, a padlock, the
 * power symbol, an eye and a bell. Each look moves them its own way.
 */

/** A sun of radius [r] at ([cx], [cy]) with [rays] rays [len] long, turned [turns]; parts below [horizon] are left out. */
internal fun MatrixCanvas.sun(cx: Double, cy: Double, r: Double, rays: Int, len: Double, turns: Double, brightness: Int, horizon: Double = 99.0) {
    area(brightness) { u, v -> v < horizon && hypot(u - cx, v - cy) <= r }
    if (len > 0.2) for (i in 0 until rays) {
        val (ax, ay) = pointOn(cx, cy, r + 1.4, i.toDouble() / rays + turns)
        val (bx, by) = pointOn(cx, cy, r + 1.4 + len, i.toDouble() / rays + turns)
        if (ay < horizon && by < horizon) stroke(ax, ay, bx, by, brightness)
    }
}

/** A moon of radius [r]: lit where its shadow disc, [off] to the left, doesn't cover it (0 = new, 2r+ = full). */
internal fun MatrixCanvas.moon(cx: Double, cy: Double, r: Double, off: Double, brightness: Int) =
    area(brightness) { u, v -> hypot(u - cx, v - cy) <= r && hypot(u - cx + off, v - cy) > r }

/**
 * A padlock with its body's top at [top]: the shackle raised [lift] units and swung open by
 * [swing] (0 = shut, 1 = turned out to the left); a keyhole cut in the body when [keyhole].
 */
internal fun MatrixCanvas.padlock(top: Double, lift: Double, swing: Double, brightness: Int, keyhole: Boolean = true, cx: Double = 12.0) {
    area(brightness) { u, v ->
        u in cx - 5..cx + 5 && v in top..top + 8 && !(keyhole && (hypot(u - cx, v - top - 3) < 1.1 || (abs(u - cx) < 0.6 && v in top + 3.0..top + 5.6)))
    }
    val y = top - lift
    // The shackle: a hoop over the body, its left leg swinging out.
    val lx = cx - 3 - 5 * swing
    arcStroke((lx + cx + 3) / 2, y - 1, (cx + 3 - lx) / 2, 0.75, 1.25, brightness, 1.2)
    stroke(cx + 3, y - 1, cx + 3, top, brightness, 1.2)
    stroke(lx, y - 1, lx, y + 0.8 - 1.5 * swing, brightness, 1.2)
}

/** The power symbol: its arc drawn over [arc] (0..1, from the top gap round both ways) and its line over [line]. */
internal fun MatrixCanvas.power(cx: Double, cy: Double, r: Double, arc: Double, line: Double, brightness: Int) {
    if (arc > 0) {
        arcStroke(cx, cy, r, 0.5 - 0.42 * arc, 0.5, brightness, 1.2)
        arcStroke(cx, cy, r, 0.5, 0.5 + 0.42 * arc, brightness, 1.2)
    }
    if (line > 0) stroke(cx, cy - r - 1, cx, cy - r - 1 + (r + 1) * line, brightness, 1.2)
}

/**
 * An eye [w] wide, open by [open] (0 = shut, a line; 1 = wide), its pupil looking [look]
 * (-1..1, left to right); the pupil left out when [pupil] is false.
 */
internal fun MatrixCanvas.eye(cx: Double, cy: Double, w: Double, open: Double, look: Double, brightness: Int, pupil: Boolean = true) {
    val h = 0.1 + 0.9 * open.coerceIn(0.0, 1.0)
    fun lid(u: Double) = (1 - ((u - cx) / w).pow(2)).coerceAtLeast(0.0) * w * 0.55 * h
    area(brightness) { u, v -> abs(u - cx) <= w && abs(abs(v - cy) - lid(u)) <= 0.55 }
    if (pupil && open > 0.25) area(brightness) { u, v -> hypot(u - cx - look * w * 0.35, v - cy) <= 2.2 * h && abs(v - cy) < lid(u) - 0.4 }
}

/**
 * A bell hanging from ([cx], [top]), swung [angle] radians, its clapper swung [clapper] more:
 * a round dome, sides that flare to a wide lip, a clapper peeping out below. [size] 1 is about
 * 13 units tall.
 */
internal fun MatrixCanvas.bell(cx: Double, top: Double, angle: Double, brightness: Int, clapper: Double = 0.0, size: Double = 1.0) {
    val s = sin(angle)
    val c = cos(angle)
    fun halfWidth(y: Double): Double = when {
        y < 1.0 -> -1.0
        y < 5.5 -> sqrt((4.5 * 4.5 - (5.5 - y).pow(2)).coerceAtLeast(0.0))
        y < 9.5 -> 4.5 + 0.05 * (y - 5.5).pow(2)
        y <= 10.8 -> 6.3
        else -> -1.0
    }
    area(brightness) { u, v ->
        // The point in the bell's own upright frame, at size 1.
        val x = (c * (u - cx) + s * (v - top)) / size
        val y = (-s * (u - cx) + c * (v - top)) / size
        abs(x) <= halfWidth(y) || (abs(x) <= 0.7 && y in 0.0..1.0)
    }
    val a = angle + clapper
    dot(cx - 12.0 * size * sin(a), top + 12.0 * size * cos(a), 1.1 * size, brightness)
}
