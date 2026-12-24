package com.glyphiq.core.render

import com.glyphiq.core.device.MatrixSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// The hourglass and the vinyl record on a small matrix (13×13), LED by LED.

private const val LIT = 210

/** The glass's half-width inside, by rows from its one-LED neck: funnel, then straight sides. */
private val BULB_ROWS = intArrayOf(-1, 0, 1, 2, 2)
private const val BULB_CELLS = 14 // the LEDs of sand one bulb holds

/** [hourglass] for a small matrix: it flips in eighths of a turn, and the sand moves grain by grain. */
internal fun MatrixCanvas.smallHourglass(top: Double, bottom: Double, t: Long, falling: Boolean, glass: Int, topSand: Int, angle: Double) {
    val a = (angle / (PI / 4)).roundToInt() * PI / 4
    val left = sand(top)
    val pile = sand(bottom)
    for (y in 0 until size) for (x in 0 until size) {
        val u = (cos(a) * (x - mid) + sin(a) * (y - mid)).roundToInt()
        val v = (-sin(a) * (x - mid) + cos(a) * (y - mid)).roundToInt()
        val d = abs(v)
        val side = abs(u)
        val w = BULB_ROWS.getOrElse(d) { 3 }
        light(x, y, when {
            d == 5 -> if (side <= 4) glass else 0
            d > 5 || side > w + 1 -> 0
            side == w + 1 -> glass
            // The top empties from its surface down, the pile builds from the base up, both from the middle.
            v < 0 -> if (rank(d, side, u > 0) < left) topSand else 0
            v > 0 && rank(5 - d, side, u > 0, up = true) < pile -> LIT
            falling && u == 0 && (v - (t / 90).toInt()).mod(3) == 0 -> LIT
            else -> 0
        })
    }
}

private fun sand(full: Double) = (full.coerceIn(0.0, 1.0) * BULB_CELLS).roundToInt()

/** The order in which LED ([row] from the neck, or [up] from the base; [side] from the middle) takes sand. */
private fun rank(row: Int, side: Int, right: Boolean, up: Boolean = false): Int {
    val rows = if (up) BULB_ROWS.drop(1).reversed() else BULB_ROWS.drop(1)
    val before = rows.take(row - 1).sumOf { 2 * it + 1 }
    val across = if (side == 0) 0 else 2 * side - (if (right) 0 else 1)
    // What's left on top drains from its middle, so the middle is the last to hold sand there.
    return before + if (up) across else 2 * rows[row - 1] - across
}

/**
 * [vinyl] for a small matrix: the edge, one groove and the label. [rings] is how many gleams (dark
 * gaps in the groove) turn with it, as there is room for one groove only.
 */
internal fun MatrixCanvas.smallVinyl(turns: Double, grooves: Double, track: Int, arm: Double?, rings: Int) {
    circle(13, LIT)
    ball(5, LIT)
    cut(mid, mid)
    val n = rings.coerceIn(1, 3)
    val groove = MatrixCanvas(MatrixSurface(size)).apply { circle(9) }
    for (y in 0 until size) for (x in 0 until size) if (groove.get(x, y) > 0) {
        val at = turnsAt(x, y)
        val gap = wrap(((at - turns) * 24).roundToInt() / 24.0, 1.0 / n) < 2.9 / 24
        if (!gap) light(x, y, if (at < grooves.coerceIn(0.0, 1.0)) LIT else track)
    }
    if (arm == null) return
    // The tonearm from the top right, a dark line round it so it reads as lying on top.
    val tip = 11 - (3 * arm.coerceIn(0.0, 1.0)).roundToInt()
    val line = MatrixCanvas(MatrixSurface(size)).apply { line(10, 1, tip, 7); ball(3, cx = 10, cy = 2) }
    for (y in 0 until size) for (x in 0 until size) if (line.get(x, y) > 0) cut(x - 1, y - 1, 3, 3)
    for (y in 0 until size) for (x in 0 until size) if (line.get(x, y) > 0) light(x, y, LIT)
}
