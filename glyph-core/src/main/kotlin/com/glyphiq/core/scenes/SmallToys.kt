package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.mid
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Drawing kit of the everyday and chance toys on a small matrix (13×13). These are always-on toys
 * there, seen as still frames: an LED is lit, dark, or at [MID] for a second part.
 */
internal object SmallToys {
    /** The one level between lit and dark: a scale, the liquid's body, a battery's case. */
    const val MID = 90


    val PLAY = art("""
        ##.....
        ####...
        ######.
        #######
        ######.
        ####...
        ##.....""")
    val PAUSE = art("""
        ##.##
        ##.##
        ##.##
        ##.##
        ##.##
        ##.##
        ##.##""")
    val MINI_PLAY = art("""
        #..
        ##.
        #..""")
    val MINI_PAUSE = art("""
        #.#
        #.#
        #.#""")
    val NOTE = art("""
        ..#######
        ..#######
        ..#.....#
        ..#.....#
        ..#.....#
        ..#.....#
        ###...###
        ###...###""")

    // ------------------------------------------------------------------ the outline as a scale

    /** The outline lit from the top clockwise to [fraction]; at least one LED while it is above 0. */
    fun arc(canvas: MatrixCanvas, fraction: Double, brightness: Int, rest: Int = 0) {
        val rim = canvas.circlePath()
        val lit = steps(fraction, rim.size)
        rim.forEachIndexed { i, (x, y) -> canvas.light(x, y, if (i < lit) brightness else rest) }
    }

    /** Twelve marks on the outline, where a clock's hours are. */
    fun marks(canvas: MatrixCanvas, quarters: Int, others: Int) {
        val rim = canvas.circlePath()
        for (h in 0 until 12) rim[h * rim.size / 12].let { (x, y) -> canvas.light(x, y, if (h % 3 == 0) quarters else others) }
    }

    /** One LED of the outline at [turns]: lit, or (but for 12 o'clock) dark where the outline is lit already. */
    fun rimDot(canvas: MatrixCanvas, turns: Double) {
        val rim = canvas.circlePath()
        val i = (turns * rim.size).toInt() % rim.size
        val (x, y) = rim[i]
        canvas.set(x, y, if (i > 0 && canvas.get(x, y) > MID) 0 else 255)
    }

    /** Darkens the middle rows, so words have the full width: a ring round them opens at the sides. */
    fun band(canvas: MatrixCanvas) = canvas.cut(0, canvas.mid - 3, canvas.size, PixelFont.HEIGHT + 2)

    /** [fraction] of [n] whole steps; at least one while it is above 0. */
    fun steps(fraction: Double, n: Int): Int = if (fraction <= 0) 0 else (fraction * n).roundToInt().coerceIn(1, n)

    // ------------------------------------------------------------------ numbers

    /**
     * The LEDs of [text] in the 3x5 font, centred, top at [y]; [tall] repeats two rows, for 3x7
     * digits. With [narrow] a leading 1 is a single column, so 100 stays clear of the outline.
     */
    fun digits(canvas: MatrixCanvas, text: String, y: Int, tall: Boolean = false, narrow: Boolean = text.length > 2): List<Pair<Int, Int>> {
        val glyphs = text.mapIndexed { i, c -> if (narrow && i == 0 && c == '1') ONE else PixelFont.glyph(c) }
        var x = (canvas.size - glyphs.sumOf { it[0].length + 1 } + 1) / 2
        val out = ArrayList<Pair<Int, Int>>()
        for (g in glyphs) {
            (if (tall) tall(g) else g).forEachIndexed { dy, row -> row.forEachIndexed { dx, c -> if (c == '#') out += x + dx to y + dy } }
            x += g[0].length + 1
        }
        return out
    }

    private val ONE = List(PixelFont.HEIGHT) { "#" }
    /** A 3x5 [glyph] as 3x7. */
    fun tall(glyph: List<String>) = TALL_ROWS.map { glyph[it] }

    private val TALL_ROWS = intArrayOf(0, 1, 1, 2, 3, 3, 4).toList()

    /** A number in the middle of a ring: tall digits, or the 3x5 ones where three don't fit. */
    fun inRing(canvas: MatrixCanvas, text: String, brightness: Int) {
        val tall = text.length < 3
        light(canvas, digits(canvas, text, canvas.mid - if (tall) 3 else 2, tall), brightness)
    }

    fun light(canvas: MatrixCanvas, cells: List<Pair<Int, Int>>, brightness: Int) {
        for ((x, y) in cells) canvas.lightText(x, y, brightness)
    }

    /** [cells] on top of something lit, with a dark edge all round so they stand out. */
    fun onTop(canvas: MatrixCanvas, cells: List<Pair<Int, Int>>, brightness: Int) {
        for ((x, y) in cells) for (dy in -1..1) for (dx in -1..1) canvas.set(x + dx, y + dy, 0)
        light(canvas, cells, brightness)
    }

    /** [text] on the middle rows from column [x], on its own. */
    fun line(canvas: MatrixCanvas, text: String, x: Int, brightness: Int = 255) {
        band(canvas)
        canvas.text(text, x, canvas.mid - PixelFont.HEIGHT / 2, brightness)
    }

    /** [text] passing by from right to left, [t] ms in: it takes [passMs]. Its first letter is there at once. */
    fun pass(canvas: MatrixCanvas, text: String, t: Long, brightness: Int = 255) =
        line(canvas, text, canvas.size - 3 - (t / SCROLL_MS).toInt(), brightness)

    fun passMs(canvas: MatrixCanvas, text: String): Long = (canvas.size - 5 + PixelFont.width(text)) * SCROLL_MS

    /** A four-letter word, two LEDs too wide for the matrix: its start, then, from [t] 700 ms, a slide to its end. */
    fun word(canvas: MatrixCanvas, text: String, t: Long, brightness: Int = 255) {
        val over = PixelFont.width(text) - canvas.size + 2
        line(canvas, text, 1 - ((t - 700) / 160).coerceIn(0, over.toLong()).toInt(), brightness)
    }

    private const val SCROLL_MS = 100L

    // ------------------------------------------------------------------ shapes

    /**
     * Liquid up to [level] (0..1): a bright surface tipped by [angle] over a calm body. With
     * [chargeT] a small wave crosses it and bubbles rise.
     */
    fun liquid(canvas: MatrixCanvas, level: Double, angle: Double, chargeT: Long?, brightness: Int) {
        val n = canvas.size
        val slope = tan(angle.coerceIn(-0.9, 0.9))
        val crest = chargeT?.let { (it / 160 % (n + 5)).toInt() - 2 }
        val top = IntArray(n) { x -> n - steps(level, n) + (slope * (x - canvas.center)).roundToInt() - if (crest != null && abs(x - crest) <= 1) 1 else 0 }
        for (x in 0 until n) for (y in top[x] until n) canvas.light(x, y, if (y == top[x]) brightness else brightness * MID / 255)
        if (chargeT != null) for ((i, x) in BUBBLES.withIndex()) {
            val y = n - 1 - ((chargeT / 150 + i * 5) % n).toInt()
            if (y > top[x] + 1) canvas.light(x, y, brightness)
        }
    }

    private val BUBBLES = intArrayOf(1, 11, 4, 8)

    /** An oval outline [w] by [h] LEDs (odd) with its middle on row [cy]; [w] 1 = edge on. */
    fun oval(canvas: MatrixCanvas, w: Int, h: Int, cy: Int, brightness: Int) {
        fun inside(x: Int, y: Int) = hypot(x * 2.0 / w, y * 2.0 / h) <= 1
        for (y in -h / 2..h / 2) for (x in -w / 2..w / 2) {
            if (inside(x, y) && !(inside(abs(x) + 1, y) && inside(x, abs(y) + 1))) canvas.light(canvas.mid + x, cy + y, brightness)
        }
    }

    /** A sun coming up or going down behind row [horizon], or at night a moon among stars, at ([x], [y]). */
    fun sky(canvas: MatrixCanvas, day: Boolean, x: Int, y: Int, horizon: Int, twinkle: Int) {
        if (day) {
            canvas.ball(3, 255, x, y)
            for ((dx, dy) in RAYS) canvas.light(x + dx, y + dy, 255)
        } else {
            canvas.sprite(MOON, x - 1, y - 1, 255)
            STARS.forEachIndexed { i, (sx, sy) -> if (abs(sx - x) > 3) canvas.light(sx, sy, if (i == twinkle % STARS.size) 255 else MID) }
        }
        for (yy in horizon until canvas.size) for (xx in 0 until canvas.size) canvas.set(xx, yy, 0)
    }

    private val RAYS = listOf(-3 to 0, 3 to 0, 0 to -3)
    private val STARS = listOf(2 to 2, 5 to 0, 8 to 3, 10 to 1)
    private val MOON = art("""
        .##
        ##.
        ##.
        .##""")
}
