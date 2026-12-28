package com.glyphiq.core.render

import java.text.Normalizer

/** 5x7 capitals, digits and signs, every LED on or off: the letters a small matrix can show at a glance. */
internal object BigLetters : DigitFont(
    5, 7,
    glyphMap(
        'A' to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'B' to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
        'C' to listOf(".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."),
        'D' to listOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
        'E' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
        'F' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
        'G' to listOf(".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."),
        'H' to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'I' to listOf("###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"),
        'J' to listOf("....#", "....#", "....#", "....#", "....#", "#...#", ".###."),
        'K' to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
        'L' to listOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
        'M' to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
        'N' to listOf("#...#", "##..#", "##..#", "#.#.#", "#..##", "#..##", "#...#"),
        'O' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'P' to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
        'Q' to listOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
        'R' to listOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
        'S' to listOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
        'T' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
        'U' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'V' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
        'W' to listOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"),
        'X' to listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
        'Y' to listOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
        'Z' to listOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
        '0' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        '1' to listOf(".#.", "##.", ".#.", ".#.", ".#.", ".#.", "###"),
        ' ' to List(7) { "..." },
        '.' to listOf(".", ".", ".", ".", ".", ".", "#"),
        ',' to listOf("..", "..", "..", "..", "..", ".#", "#."),
        ':' to listOf(".", ".", "#", ".", "#", ".", "."),
        '!' to listOf("#", "#", "#", "#", "#", ".", "#"),
        '?' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#.."),
        '-' to listOf("...", "...", "...", "###", "...", "...", "..."),
        '\'' to listOf("#", "#", ".", ".", ".", ".", "."),
        '"' to listOf("#.#", "#.#", "...", "...", "...", "...", "..."),
        '&' to listOf(".##..", "#..#.", "#.#..", ".#...", "#.#.#", "#..#.", ".##.#"),
        '+' to listOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
        '=' to listOf("....", "....", "####", "....", "####", "....", "...."),
        '/' to listOf("....#", "....#", "...#.", "..#..", ".#...", "#....", "#...."),
        '%' to listOf("##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##"),
        '#' to listOf(".#.#.", ".#.#.", "#####", ".#.#.", "#####", ".#.#.", ".#.#."),
        '*' to listOf(".....", "#.#.#", ".###.", "#####", ".###.", "#.#.#", "....."),
        '@' to listOf(".###.", "#...#", "#.###", "#.#.#", "#.###", "#....", ".###."),
        '(' to listOf(".#", "#.", "#.", "#.", "#.", "#.", ".#"),
        ')' to listOf("#.", ".#", ".#", ".#", ".#", ".#", "#."),
    ) + ('2'..'9').associateWith { BigDigits.glyph(it)!! },
)

/**
 * Text for a small matrix, drawn by hand rather than shrunk from a typeface (which blurs into
 * blobs at this size): every LED on or off. Each [TextFont] is a style of the two pixel fonts
 * ([BigLetters], and the 3x5 [PixelFont]) that keeps the typeface's character: Condensed is narrow,
 * Serif has feet, Handwritten leans, Casual is rounded and hops, NType is wide, Ndot is dots; Space saga has letters of its own ([SpaceLetters]).
 * Text the pixel fonts can't write (another script, a sign) comes from the platform's typeface,
 * cut to whole LEDs.
 */
internal object SmallText {
    /** [LINE] = 7 LEDs tall, for a line of letters; [BIG] = 9, for one letter in view; [QUARTER] = 5, four at once. */
    enum class Size(val height: Int) { LINE(7), BIG(9), QUARTER(5) }

    /** The widest letter at [Size.QUARTER]. */
    const val QUARTER_WIDTH = 4

    fun render(text: String, font: TextFont, size: Size): TextBitmap {
        val letters = plain(text)
        if (!letters.all { it == ' ' || BigLetters.glyph(it) != null }) return cut(text, font, size)
        val hop = if (font == TextFont.CASUAL && letters.length > 1) 1 else 0
        val glyphs = letters.map { style(it, font, size) }
        val gap = if (size == Size.QUARTER) 1 else if (font == TextFont.NDOT) 3 else if (size == Size.BIG) 2 else 1
        val width = glyphs.sumOf { it[0].length + gap } - gap
        if (width <= 0) return TextBitmap.EMPTY
        val height = glyphs.maxOf { it.size } + hop
        val out = FloatArray(width * height)
        var x = 0
        glyphs.forEachIndexed { i, g ->
            val top = if (i % 2 == 1) hop else 0
            g.forEachIndexed { y, row -> row.forEachIndexed { dx, c -> if (c == '#') out[(y + top) * width + x + dx] = 1f } }
            x += g[0].length + gap
        }
        return TextBitmap(width, height, out)
    }

    /** Capitals without accents: what the pixel fonts write. */
    fun plain(text: String): String =
        Normalizer.normalize(text.uppercase(), Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            .replace('’', '\'').replace('–', '-')

    /** The platform's typeface with each LED on or off. */
    private fun cut(text: String, font: TextFont, size: Size): TextBitmap {
        val b = TextRasterizers.forFont(if (font == TextFont.PIXEL) TextFont.SANS else font)
            .render(text, font, size.height, if (size == Size.QUARTER) QUARTER_WIDTH else if (text.codePointCount(0, text.length) == 1) 9 else null)
        return TextBitmap(b.width, b.height, FloatArray(b.coverage.size) { if (b.coverage[it] >= 0.5f) 1f else 0f })
    }

    private fun style(c: Char, font: TextFont, size: Size): List<String> {
        val small = PIXEL_EXTRA[c] ?: PixelFont.glyph(c)
        val quarter = size == Size.QUARTER
        val big = size == Size.BIG
        if (quarter) return when (font) {
            // Four up there is room for little style: wider, leaning, rounded (or huddled: TextScene).
            TextFont.SERIF, TextFont.NTYPE, TextFont.SPACE -> stretch(small, 1)
            TextFont.HANDWRITTEN -> lean(small)
            TextFont.CASUAL -> rounded(small)
            else -> small
        }
        val base = BigLetters.glyph(c)!!.let { if (big) tall(it, 1, 5) else it }
        return when (font) {
            TextFont.PIXEL -> if (big) doubled(small) else small
            TextFont.SANS -> if (big) bold(base) else base
            TextFont.CONDENSED -> if (big) tall(small, 1, 1, 3, 3) else tall(small, 1, 3)
            TextFont.SERIF -> feet(base)
            TextFont.HANDWRITTEN -> lean(base)
            TextFont.CASUAL -> rounded(if (big) bold(base) else base)
            TextFont.NTYPE -> stretch(base, 1, 3)
            TextFont.NDOT -> dots(small)
            TextFont.SPACE -> SpaceLetters.solid(c, if (big) intArrayOf(2, 2, 1, 2, 2) else intArrayOf(1, 2, 1, 2, 1), if (big) 2 else 1) ?: base
        }
    }

    /** Signs the 3x5 font lacks. */
    val PIXEL_EXTRA: Map<Char, List<String>> = mapOf(
        '\'' to listOf("#", "#", ".", ".", "."),
        '"' to listOf("#.#", "#.#", "...", "...", "..."),
        ',' to listOf("..", "..", "..", ".#", "#."),
        '&' to listOf(".#.", "#.#", ".#.", "#.#", ".##"),
        '+' to listOf("...", ".#.", "###", ".#.", "..."),
        '=' to listOf("...", "###", "...", "###", "..."),
        '/' to listOf("..#", "..#", ".#.", "#..", "#.."),
        '#' to listOf("#.#", "###", "#.#", "###", "#.#"),
        '*' to listOf("#.#", ".#.", "###", ".#.", "#.#"),
        '@' to listOf("###", "#.#", "###", "#..", "###"),
        '(' to listOf(".#", "#.", "#.", "#.", ".#"),
        ')' to listOf("#.", ".#", ".#", ".#", "#."),
    )

    // ------------------------------------------------------------------ styles, from the pixels alone

    /** Rows [at] doubled. */
    private fun tall(g: List<String>, vararg at: Int) = g.flatMapIndexed { y, row -> List(1 + at.count { it == y }) { row } }

    /** Columns [at] doubled (a narrow sign stays as it is). */
    private fun stretch(g: List<String>, vararg at: Int): List<String> =
        if (g[0].length <= at.max()) g else g.map { row -> row.indices.joinToString("") { x -> row[x].toString().repeat(1 + at.count { it == x }) } }

    private fun doubled(g: List<String>) = g.flatMap { row -> row.flatMap { listOf(it, it) }.joinToString("").let { listOf(it, it) } }

    private fun lit(g: List<String>, x: Int, y: Int) = y in g.indices && x in g[y].indices && g[y][x] == '#'

    private fun redraw(g: List<String>, width: Int, on: (x: Int, y: Int) -> Boolean) =
        g.indices.map { y -> String(CharArray(width) { x -> if (on(x, y)) '#' else '.' }) }

    /** Upright strokes two LEDs wide, never closing the gap to the next one. */
    private fun bold(g: List<String>) = redraw(g, g[0].length + (if (g[0].length <= 1) 0 else 1)) { x, y ->
        lit(g, x, y) || (lit(g, x - 1, y) && !lit(g, x + 1, y))
    }

    /** Feet: a stroke that ends at the top or bottom widens there. */
    private fun feet(g: List<String>): List<String> {
        val last = g.lastIndex
        fun ends(x: Int, y: Int) = lit(g, x, y) && !lit(g, x - 1, y) && !lit(g, x + 1, y)
        return if (g[0].length < 3) g else redraw(g, g[0].length) { x, y -> lit(g, x, y) || ((y == 0 || y == last) && (ends(x - 1, y) || ends(x + 1, y))) }
    }

    /** Leaning to the right. */
    private fun lean(g: List<String>): List<String> {
        val most = (g.size - 1) / 3
        return redraw(g, g[0].length + most) { x, y -> lit(g, x - (g.size - 1 - y) / 3, y) }
    }

    /** Square corners cut off. */
    private fun rounded(g: List<String>): List<String> {
        val right = g[0].length - 1
        val last = g.lastIndex
        return if (right < 2) g else redraw(g, right + 1) { x, y ->
            lit(g, x, y) && !((x == 0 || x == right) && (y == 0 || y == last) &&
                lit(g, x, if (y == 0) 1 else last - 1) && lit(g, if (x == 0) 1 else right - 1, y))
        }
    }

    /** Every LED a dot of its own, a dark one between. */
    private fun dots(g: List<String>) = List(g.size * 2 - 1) { y ->
        String(CharArray(g[0].length * 2 - 1) { x -> if (x % 2 == 0 && y % 2 == 0 && lit(g, x / 2, y / 2)) '#' else '.' })
    }
}
