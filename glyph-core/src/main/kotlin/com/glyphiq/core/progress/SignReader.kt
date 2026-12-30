package com.glyphiq.core.progress

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Tells which [Sign] a small icon shows. An icon shrunk to LEDs loses its shape (a lopsided
 * arrowhead, a line of dots), so a known one is drawn by hand instead. Each sign's outline as a few
 * strokes is compared with the icon, both cropped, scaled to one size and softened a little.
 */
internal object SignReader {
    private const val N = 12
    private const val SIDE = N + 2
    /** Real arrows score 0.78 or more, every other icon tried 0.72 or less. */
    private const val SURE = 0.76

    private class Stroke(vararg val points: Pair<Double, Double>)

    // In a unit square, y down; the left-hand ones are mirrored for the right.
    private val STROKES: List<Pair<Sign, List<Stroke>>> = listOf(
        Sign.STRAIGHT to listOf(Stroke(.5 to 1.0, .5 to .0), Stroke(.27 to .23, .5 to .0, .73 to .23)),
        Sign.LEFT to listOf(Stroke(.0 to .3, .9 to .3, .9 to 1.0), Stroke(.27 to .03, .0 to .3, .27 to .57)),
        Sign.SLIGHT_LEFT to listOf(Stroke(.0 to .0, .6 to .55, .6 to 1.0), Stroke(.4 to .0, .0 to .0, .0 to .4)),
        Sign.LEFT to listOf(Stroke(.0 to .85, .75 to .1, .75 to 1.0), Stroke(.0 to .45, .0 to .85, .4 to .85)),
        Sign.U_TURN_LEFT to listOf(
            Stroke(.85 to 1.0, .85 to .3, .75 to .1, .55 to .0, .35 to .1, .25 to .3, .25 to .78),
            Stroke(.0 to .53, .25 to .78, .5 to .53),
        ),
        Sign.PIN to listOf(Stroke(.5 to 1.0, .15 to .6, .08 to .35, .2 to .1, .5 to .0, .8 to .1, .92 to .35, .85 to .6, .5 to 1.0)),
        Sign.DOWNLOAD to listOf(Stroke(.5 to .0, .5 to .7), Stroke(.27 to .47, .5 to .7, .73 to .47), Stroke(.0 to .75, .0 to 1.0, 1.0 to 1.0, 1.0 to .75)),
        Sign.DOWNLOAD to listOf(Stroke(.5 to .0, .5 to .7), Stroke(.2 to .4, .5 to .7, .8 to .4), Stroke(.1 to 1.0, .9 to 1.0)),
    )

    private val templates: List<Pair<Shown, DoubleArray>> by lazy {
        STROKES.flatMap { (sign, strokes) ->
            (if (sign.turns) listOf(false, true) else listOf(false)).map { Shown(sign, it) to normal(drawn(strokes, it))!! }
        }
    }

    /** [icon]: a square of brightness 0..255. */
    fun read(icon: IntArray): Shown? {
        val seen = normal(icon) ?: return null
        val (sign, score) = templates.map { (s, t) -> s to t.indices.sumOf { t[it] * seen[it] } }.maxBy { it.second }
        return sign.takeIf { score >= SURE }
    }

    /** An app's icon with [sign], for samples. */
    fun icon(sign: Sign): IntArray = drawn(STROKES.first { it.first == sign }.second, flip = false)

    /** [strokes] as an icon 17 LEDs wide in the middle of 25. */
    private fun drawn(strokes: List<Stroke>, flip: Boolean) = IntArray(25 * 25) { i ->
        val x = (i % 25 - 3.5) / 17
        val y = (i / 25 - 3.5) / 17
        val d = strokes.minOf { s -> s.points.toList().zipWithNext().minOf { (a, b) -> distance(if (flip) 1 - x else x, y, a, b) } }
        (255 * ((0.055 - d) * 17 + 0.5).coerceIn(0.0, 1.0)).toInt()
    }

    private fun distance(x: Double, y: Double, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val t = (((x - a.first) * dx + (y - a.second) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        return hypot(x - a.first - t * dx, y - a.second - t * dy)
    }

    /** [icon] cropped to what is lit, N wide with a border, softened, around 0 and of length 1. */
    private fun normal(icon: IntArray): DoubleArray? {
        val box = Box.of(icon) ?: return null
        val cells = DoubleArray(SIDE * SIDE) { box.share(icon, it % SIDE - 1, it / SIDE - 1, N) }
        val soft = DoubleArray(SIDE * SIDE) { i ->
            var sum = 0.0
            for (y in maxOf(0, i / SIDE - 1)..minOf(SIDE - 1, i / SIDE + 1)) for (x in maxOf(0, i % SIDE - 1)..minOf(SIDE - 1, i % SIDE + 1)) sum += cells[y * SIDE + x]
            sum
        }
        val mean = soft.average()
        val length = sqrt(soft.sumOf { (it - mean) * (it - mean) })
        return if (length == 0.0) null else DoubleArray(soft.size) { (soft[it] - mean) / length }
    }

    /** The square round an icon's lit part. */
    private class Box(val n: Int, val left: Double, val top: Double, val side: Double) {
        /** How bright cell ([cx], [cy]) of [cells] across is, 0..255. */
        fun share(icon: IntArray, cx: Int, cy: Int, cells: Int): Double {
            var sum = 0.0
            for (j in 0 until FINE) for (i in 0 until FINE) {
                val x = floor(left + (cx + (i + 0.5) / FINE) * side / cells).toInt()
                val y = floor(top + (cy + (j + 0.5) / FINE) * side / cells).toInt()
                if (x in 0 until n && y in 0 until n) sum += icon[y * n + x]
            }
            return sum / (FINE * FINE)
        }

        companion object {
            const val FINE = 4

            fun of(icon: IntArray): Box? {
                val n = sqrt(icon.size.toDouble()).toInt()
                val least = icon.max() * 0.4
                if (least <= 0) return null
                val lit = icon.indices.filter { icon[it] >= least }
                val x0 = lit.minOf { it % n }
                val x1 = lit.maxOf { it % n } + 1
                val y0 = lit.first() / n
                val y1 = lit.last() / n + 1
                val side = maxOf(x1 - x0, y1 - y0).toDouble()
                return Box(n, (x0 + x1 - side) / 2, (y0 + y1 - side) / 2, side)
            }
        }
    }

    /** An unknown icon as [cells] x [cells] whole LEDs, cropped so it uses them all; null if it is only a line (a frame of a moving icon). */
    fun rough(icon: IntArray, cells: Int): List<String>? {
        val box = Box.of(icon) ?: return null
        val shares = DoubleArray(cells * cells) { box.share(icon, it % cells, it / cells, cells) }
        val rows = shares.max().let { top -> List(cells) { y -> String(CharArray(cells) { x -> if (shares[y * cells + x] >= top / 2) '#' else '.' }) } }
        val columns = (0 until cells).count { x -> rows.any { it[x] == '#' } }
        return rows.takeIf { columns >= 3 && rows.count { '#' in it } >= 3 }
    }
}
