package com.glyphiq.core.render

import kotlin.math.roundToInt

/** 5x7 digits for numbers that must read at a glance (clock, battery, timer). */
object BigDigits {
    const val WIDTH = 5
    const val HEIGHT = 7
    const val GAP = 1

    private val digits = listOf(
        listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
        listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
        listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
        listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        listOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
        listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
        listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
    )

    fun width(text: String): Int = if (text.isEmpty()) 0 else text.length * (WIDTH + GAP) - GAP

    /** The LEDs the digits of [text] would light, as with [draw]. */
    fun pixels(text: String, y: Int, cx: Double): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var x = (cx - (width(text) - 1) / 2.0).roundToInt()
        for (c in text) {
            if (c in '0'..'9') {
                digits[c - '0'].forEachIndexed { dy, row -> row.forEachIndexed { dx, ch -> if (ch == '#') out += (x + dx) to (y + dy) } }
            }
            x += WIDTH + GAP
        }
        return out
    }

    /** Draws the digits of [text] (other characters leave a gap) centred on column [cx], top at [y]. */
    fun draw(canvas: MatrixCanvas, text: String, y: Int, brightness: Int = 255, cx: Double = canvas.center) {
        for ((x, yy) in pixels(text, y, cx)) canvas.light(x, yy, brightness)
    }
}

/**
 * Lights the ring of [radius] from 12 o'clock clockwise up to [fraction] (0..1) at [brightness],
 * with a soft edge on the last LED; [track] lights the rest dimly.
 */
fun MatrixCanvas.arc(radius: Double, fraction: Double, brightness: Int, track: Int = 0, thickness: Double = 1.2) {
    val f = fraction.coerceIn(0.0, 1.0)
    for (y in 0 until size) for (x in 0 until size) {
        val coverage = ringCoverage(x, y, radius, thickness)
        if (coverage <= 0) continue
        val on = ((f - turnsAt(x, y)) * 40).coerceIn(0.0, 1.0) // soften the tip over about one LED
        val v = track + (brightness - track) * on
        light(x, y, (v * coverage).roundToInt())
    }
}
