package com.glyphiq.core.render

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Text that climbs away into the distance like a film's opening words: it comes in large at the foot and shrinks towards a
 * point above the top. [tilt] 0..1: how steeply it leans back. [draw] depends only on how far it has climbed, in LEDs at the foot.
 *
 * A large matrix gets lines in real perspective, every row narrower than the one below. On a small one words can't shrink and
 * stay words, so there one letter climbs behind the other ([Letter]), each clean and whole at every size.
 */
internal class TextCrawl(text: String, private val font: TextFont, private val n: Int, private val tilt: Double) {
    private val small = n < 21

    /** A line, how large it is at the foot, and how far down the text its top is. */
    private class Line(val art: TextBitmap, val wide: Double, val high: Double, val top: Double)

    private val lines: List<Line>
    private val letters: List<Letter>
    /** The climb after which it all starts again: when the last of it is gone. */
    val length: Double

    init {
        var at = 0.0
        lines = if (small) emptyList() else split(text).mapNotNull { words ->
            val art = raster(words)
            if (art.width == 0) return@mapNotNull null
            Line(art, min(WIDE, art.width * CAP / art.height * 1.35), CAP, at).also { at += CAP + 3 } // broad letters keep their holes open
        }
        letters = if (!small) emptyList() else text.codePoints().toArray().map { String(Character.toChars(it)) }.mapNotNull { c ->
            if (c.isBlank()) null.also { at += SPACE } else Letter(c, at.toInt()).also { at += APART }
        }
        length = max(at, 1.0) + if (small) CLIMB.size.toDouble() else deep(n - 1.0) - deep(0.0)
    }

    /** Words to a line as long as they fit; a longer word is cut into even parts. */
    private fun split(text: String): List<String> {
        val out = ArrayList<String>()
        for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val marks = word.codePoints().toArray().map { String(Character.toChars(it)) }
            val parts = (marks.size + MOST - 1) / MOST
            if (parts == 1 && out.isNotEmpty() && out.last().length + 1 + word.length <= MOST) { out[out.lastIndex] += " $word"; continue }
            for (k in 0 until parts) out += marks.subList(marks.size * k / parts, marks.size * (k + 1) / parts).joinToString("")
        }
        return out.ifEmpty { listOf(" ") }
    }

    /** Large enough to be scaled down cleanly; the built-in fonts are whole LEDs, which scale by themselves. */
    private fun raster(line: String) =
        TextRasterizers.forFont(font).render(line, font, if (font == TextFont.PIXEL || font == TextFont.SPACE) 5 else 28, null)

    /** A letter for a small matrix in every size it goes through, nearest first; it sets off [from] LEDs into the text. */
    private inner class Letter(c: String, val from: Int) {
        val sizes: List<List<BooleanArray>> = run {
            val line = grid(SmallText.render(c, font, SmallText.Size.LINE))
            val tiny = grid(SmallText.render(c, font, SmallText.Size.QUARTER))
            // The pixel font's letters are 3 LEDs wide, the others' 5.
            val unit = if (font == TextFont.PIXEL) 3 else 5
            fun near(w: Int, h: Int) = resized(line, if (line[0].size < unit) line[0].size else line[0].size * w / unit, h)
            // Slanted strokes go lumpy when rows are put in: plain letters with them are drawn anew.
            val plain = SmallText.plain(c).singleOrNull()?.takeIf { BigLetters.glyph(it)?.map { row -> row.map { x -> x == '#' } } == line.map { it.toList() } }
            fun large(n: Int) = SLANTED[plain]?.let { strokes(it, n) } ?: near(n, n)
            listOf(large(9), large(7), near(5, 7), near(5, 5), resized(tiny, min(3, tiny[0].size), 5))
        }
    }

    /** Lines from point to point, given on a field 9 by 9, one LED thick on [n] by [n]. */
    private fun strokes(lines: List<List<Pair<Int, Int>>>, n: Int): List<BooleanArray> {
        val out = List(n) { BooleanArray(n) }
        fun at(v: Int) = (v * (n - 1) / 8.0).roundToInt()
        for (l in lines) l.zipWithNext { a, b ->
            val x0 = at(a.first); val y0 = at(a.second); val dx = at(b.first) - x0; val dy = at(b.second) - y0
            val steps = maxOf(abs(dx), abs(dy), 1)
            for (k in 0..steps) out[y0 + (dy * k / steps.toDouble()).roundToInt()][x0 + (dx * k / steps.toDouble()).roundToInt()] = true
        }
        return out
    }

    private fun grid(b: TextBitmap) = if (b.width == 0) listOf(BooleanArray(1)) else List(b.height) { y -> BooleanArray(b.width) { x -> b[x, y] > 0.5f } }

    private fun resized(g: List<BooleanArray>, w: Int, h: Int): List<BooleanArray> = flipped(rows(flipped(rows(g, h)), w or 1))

    private fun flipped(g: List<BooleanArray>) = List(g[0].size) { x -> BooleanArray(g.size) { y -> g[y][x] } }

    /** [g] on [h] rows: some left out, or some put in between that keep every stroke one LED thick and joined. */
    private fun rows(g: List<BooleanArray>, h: Int): List<BooleanArray> {
        if (h <= g.size) return List(h) { y -> g[if (y <= h / 2) ((y + 0.5) * g.size / h).toInt() else g.size - 1 - ((h - y - 0.5) * g.size / h).toInt()] }
        val out = g.toMutableList()
        while (out.size < h) {
            // From both ends in turn, inside the corners, so what was even stays even.
            val at = min(2, (out.size - 1) / 2).coerceAtLeast(1).let { if ((h - out.size) % 2 == 0) it else out.size - it }
            if (out.size == 1) { out += g[0]; continue }
            val a = out[at - 1]; val b = out[at]
            out.add(at, BooleanArray(a.size) { x ->
                a[x] && b[x] || a[x] && intArrayOf(-1, 1).any { d -> b.getOrElse(x + d) { false } && !b[x] && !a.getOrElse(x + d) { false } }
            })
        }
        return out
    }

    /** Where all lines meet, in LEDs above the top. */
    private val horizon = 3.0 + 24.0 * (1 - tilt) * (1 - tilt)
    /** How large things are at row [y], 1 at [NEAR]. */
    private fun scale(y: Double) = (y + horizon) / (NEAR + horizon)
    /** How far down the text row [y] looks. */
    private fun deep(y: Double) = (NEAR + horizon) * ln(max(scale(y), 0.02))

    /** Gives each lit LED its brightness, 0..1, after [climb]. */
    fun draw(climb: Double, light: (x: Int, y: Int, b: Double) -> Unit) = if (small) drawSmall(climb, light) else drawLarge(climb, light)

    private fun drawLarge(climb: Double, light: (x: Int, y: Int, b: Double) -> Unit) {
        val c = (n - 1) / 2.0
        val foot = deep(n - 0.5)
        val sum = DoubleArray(n)
        for (y in 0 until n) {
            sum.fill(0.0)
            for (j in 0 until SUB) {
                val row = y + (j + 0.5) / SUB - 0.5
                val s = scale(row)
                val v = climb - (foot - deep(row))
                val line = lines.firstOrNull { v >= it.top && v < it.top + it.high } ?: continue
                val from = ((v - line.top) / line.high * line.art.height).toInt().coerceIn(0, line.art.height - 1)
                for (x in 0 until n) for (i in 0 until SUB) {
                    val u = ((x + (i + 0.5) / SUB - 0.5 - c) / s / line.wide + 0.5) * line.art.width
                    if (u >= 0 && u < line.art.width) sum[x] += line.art[u.toInt(), from]
                }
            }
            // Further away is dimmer.
            val far = (0.3 + 0.9 * scale(y.toDouble())).coerceAtMost(1.0)
            for (x in 0 until n) {
                val t = ((sum[x] / (SUB * SUB) - 0.36) / 0.3).coerceIn(0.0, 1.0)
                if (t > 0) light(x, y, t * t * (3 - 2 * t) * far)
            }
        }
    }

    private fun drawSmall(climb: Double, light: (x: Int, y: Int, b: Double) -> Unit) {
        for (letter in letters) {
            val step = floor(climb).toInt() - letter.from
            if (step !in CLIMB.indices) continue
            var (size, top) = CLIMB[step]
            if (tilt < 0.25) { // almost upright: it climbs straight on and off the top
                top = n - 1 - step
                size = size.coerceAtMost(2)
            } else if (tilt > 0.75 && step in 5..12) size = (size + 1).coerceAtMost(3) // shrinks sooner
            val art = letter.sizes[size]
            val x0 = n / 2 - art[0].size / 2
            for (y in art.indices) for (x in art[y].indices) if (art[y][x]) light(x0 + x, top + y, FADE[if (size == 4) 4 + step - (CLIMB.size - 3) else size])
        }
    }

    private companion object {
        /** The row where letters have their full size, on a large matrix. */
        const val NEAR = 17.0
        const val WIDE = 23.0
        const val CAP = 9.0
        const val SUB = 5
        /** The letters with slanted strokes: points as "xy", strokes apart by a bar. */
        val SLANTED = mapOf(
            'K' to "00 08|70 34 78|04 34", 'M' to "08 00 44 80 88", 'N' to "08 00 88 80", 'Q' to "10 70 81 87 78 18 07 01 10|55 88",
            'R' to "08 00 70 81 83 74 04|44 88", 'V' to "00 04 48 84 80", 'W' to "00 08 44 88 80", 'X' to "00 88|80 08", 'Y' to "00 44 80|44 48",
            'Z' to "00 80 08 88", '2' to "01 10 70 81 82 28 08 88", '4' to "68 60 06 86", '7' to "00 80 35 38",
        ).mapValues { (_, v) -> v.split('|').map { l -> l.split(' ').map { p -> p[0].digitToInt() to p[1].digitToInt() } } }

        /** Letters to a line. */
        const val MOST = 5

        /** A letter's way up a small matrix, step by step: which of its sizes, and the row of its top. The one behind it stays a dark row away. */
        val CLIMB = listOf(
            0 to 12, 0 to 11, 0 to 10, 0 to 9, 0 to 8, 0 to 7, 0 to 6, 0 to 5, 0 to 4, 0 to 3, 1 to 3, 1 to 2, 2 to 2,
            2 to 1, 3 to 1, 3 to 1, 4 to 0, 4 to 0, 4 to 0,
        )
        /** Smaller than 3 by 5 a letter is debris: it goes out while it can still be read. */
        val FADE = doubleArrayOf(1.0, 1.0, 0.95, 0.8, 0.7, 0.45, 0.25)
        /** Steps from one letter to the next, and more between two words. */
        const val APART = 12
        const val SPACE = 4
    }
}
