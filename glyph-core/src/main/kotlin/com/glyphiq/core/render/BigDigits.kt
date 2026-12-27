package com.glyphiq.core.render

import kotlin.math.roundToInt

/**
 * A pixel font for times and numbers: hand-drawn glyphs whose LEDs are fully on or off, so text
 * stays sharp on the matrix. A character the font lacks leaves a glyph-wide gap; narrower glyphs
 * (a colon) take only their own width.
 */
open class DigitFont(val glyphWidth: Int, val glyphHeight: Int, private val glyphs: Map<Char, List<String>>, val gap: Int = 1) {

    /** [c]'s rows ('#' = lit), or null if the font lacks it. */
    fun glyph(c: Char): List<String>? = glyphs[c]

    private fun advance(c: Char): Int = glyphs[c]?.get(0)?.length ?: glyphWidth

    fun width(text: String): Int = if (text.isEmpty()) 0 else text.sumOf { advance(it) } + (text.length - 1) * gap

    /** The LEDs [text] would light, centred on column [cx], top at [y]; characters in [hide] keep their place unlit. */
    fun pixels(text: String, y: Int, cx: Double, hide: Set<Char> = emptySet()): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var x = (cx - (width(text) - 1) / 2.0).roundToInt()
        for (c in text) {
            if (c !in hide) {
                glyphs[c]?.forEachIndexed { dy, row -> row.forEachIndexed { dx, ch -> if (ch == '#') out += (x + dx) to (y + dy) } }
            }
            x += advance(c) + gap
        }
        return out
    }

    /** Draws [text] centred on column [cx], top at [y]. */
    fun draw(canvas: MatrixCanvas, text: String, y: Int, brightness: Int = 255, cx: Double = canvas.center, hide: Set<Char> = emptySet()) {
        canvas.letters?.let { marks ->
            var x = (cx - (width(text) - 1) / 2.0).roundToInt()
            for (c in text) {
                if (c !in hide) marks += MatrixCanvas.Letter(c, x, y, advance(c), glyphHeight, brightness)
                x += advance(c) + gap
            }
            return
        }
        for ((x, yy) in pixels(text, y, cx, hide)) canvas.lightText(x, yy, brightness)
    }
}

/** Builds a font's glyph map from rows per character. */
internal fun glyphMap(vararg glyphs: Pair<Char, List<String>>): Map<Char, List<String>> = mapOf(*glyphs)

/** 5x7 digits for numbers that must read at a glance (clock, battery, timer). */
object BigDigits : DigitFont(
    5, 7,
    glyphMap(
        '0' to listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
        '1' to listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        '2' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
        '3' to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
        '4' to listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        '5' to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        '6' to listOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
        '7' to listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
        '8' to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        '9' to listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
    ),
) {
    const val WIDTH = 5
    const val HEIGHT = 7
    const val GAP = 1
}

/** 4x7 digits and a colon: a whole time ("23:59", 21 LEDs) fits on one line across the middle. */
object SlimDigits : DigitFont(
    4, 7,
    glyphMap(
        '0' to listOf(".##.", "#..#", "#..#", "#..#", "#..#", "#..#", ".##."),
        '1' to listOf("..#.", ".##.", "..#.", "..#.", "..#.", "..#.", ".###"),
        '2' to listOf(".##.", "#..#", "...#", "..#.", ".#..", "#...", "####"),
        '3' to listOf("###.", "...#", "...#", ".##.", "...#", "...#", "###."),
        '4' to listOf("#..#", "#..#", "#..#", "####", "...#", "...#", "...#"),
        '5' to listOf("####", "#...", "###.", "...#", "...#", "#..#", ".##."),
        '6' to listOf(".##.", "#...", "#...", "###.", "#..#", "#..#", ".##."),
        '7' to listOf("####", "...#", "..#.", "..#.", ".#..", ".#..", ".#.."),
        '8' to listOf(".##.", "#..#", "#..#", ".##.", "#..#", "#..#", ".##."),
        '9' to listOf(".##.", "#..#", "#..#", ".###", "...#", "...#", ".##."),
        ':' to listOf(".", ".", "#", ".", "#", ".", "."),
    ),
)

/** 6x9 digits with two-LED strokes: an hour over its minutes fills the matrix, readable from across a room. */
object BoldDigits : DigitFont(
    6, 9,
    glyphMap(
        '0' to listOf(".####.", "##..##", "##..##", "##..##", "##..##", "##..##", "##..##", "##..##", ".####."),
        '1' to listOf("..##..", ".###..", "..##..", "..##..", "..##..", "..##..", "..##..", "..##..", ".####."),
        '2' to listOf(".####.", "##..##", "....##", "....##", "...##.", "..##..", ".##...", "##....", "######"),
        '3' to listOf("#####.", "....##", "....##", "....##", ".####.", "....##", "....##", "....##", "#####."),
        '4' to listOf("...##.", "..###.", ".####.", "##.##.", "##.##.", "######", "...##.", "...##.", "...##."),
        '5' to listOf("######", "##....", "##....", "#####.", "....##", "....##", "....##", "##..##", ".####."),
        '6' to listOf("..###.", ".##...", "##....", "#####.", "##..##", "##..##", "##..##", "##..##", ".####."),
        '7' to listOf("######", "....##", "....##", "...##.", "..##..", "..##..", ".##...", ".##...", ".##..."),
        '8' to listOf(".####.", "##..##", "##..##", "##..##", ".####.", "##..##", "##..##", "##..##", ".####."),
        '9' to listOf(".####.", "##..##", "##..##", "##..##", ".#####", "....##", "....##", "...##.", ".###.."),
    ),
)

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

/**
 * A round halo at the edge, lit from 12 o'clock clockwise up to [level] (0..1), the rest at
 * [track]. On the 25×25 it is two LEDs thick with soft sides: draw it after Contrast, which would
 * make its edge ragged. On a small matrix it is the edge itself, in whole LEDs. [open]: a gauge from
 * 7:30 over the top to 4:30, the bottom quarter left out.
 */
internal fun MatrixCanvas.halo(level: Double, track: Int, brightness: Int = 255, open: Boolean = false) {
    if (surface.compact) {
        val edge = circlePath()
        val eighth = edge.size / 8
        along(if (open) edge.drop(edge.size / 2 + eighth) + edge.take(edge.size / 2 - eighth + 1) else edge, level, brightness, track)
    } else if (!open) {
        arc(center - 0.8, level, brightness, track, 2.0)
    } else {
        for (y in 0 until size) for (x in 0 until size) {
            val at = (turnsAt(x, y) + 0.375) % 1 / 0.75 // 0 at 7:30, 1 at 4:30
            val on = ((level - at) * 30 + 0.5).coerceIn(0.0, 1.0)
            if (at <= 1) light(x, y, ((track + (brightness - track) * if (level <= 0) 0.0 else on) * ringCoverage(x, y, center - 0.8, 2.0)).roundToInt())
        }
    }
}

/** The [halo] as 16 round dots on the 25×25: the next one brightens as [level] gets to it. */
internal fun MatrixCanvas.haloDots(level: Double, track: Int, dots: Int = 16) {
    for (i in 0 until dots) {
        val (x, y) = pointAt(center - 1.2, i.toDouble() / dots)
        disc(1.1, (track + (255 - track) * (level * dots - i).coerceIn(0.0, 1.0)).roundToInt(), x, y)
    }
}
