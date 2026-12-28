package com.glyphiq.core.render

/**
 * The "Space saga" typeface, drawn for LEDs: wide square letters whose S, R and Q run out into a long flat stroke, hollow
 * where there is room (15 LEDs tall) and solid where there isn't. Needs no platform font. Capitals and digits only; other
 * signs come from the pixel font, and text it can't write from the platform's sans.
 */
internal object SpaceLetters : TextRasterizer {
    private const val ROWS = 5

    /** Every letter on 5 rows, one cell a stroke. */
    private val CELLS: Map<Char, List<String>> = mapOf(
        'A' to "#####,#...#,#####,#...#,#...#", 'B' to "####.,#...#,####.,#...#,#####", 'C' to "#####,#....,#....,#....,#####",
        'D' to "####.,#...#,#...#,#...#,####.", 'E' to "#####,#....,####.,#....,#####", 'F' to "#####,#....,####.,#....,#....",
        'G' to "#####,#....,#..##,#...#,#####", 'H' to "#...#,#...#,#####,#...#,#...#", 'I' to "#,#,#,#,#",
        'J' to "....#,....#,....#,#...#,#####", 'K' to "#...#,#..#.,###..,#..#.,#...#", 'L' to "#....,#....,#....,#....,#####",
        'M' to "#####,#.#.#,#.#.#,#.#.#,#.#.#", 'N' to "##..#,#.#.#,#.#.#,#.#.#,#..##", 'O' to "#####,#...#,#...#,#...#,#####",
        'P' to "#####,#...#,#####,#....,#....", 'Q' to "#####.,#...#.,#...#.,#..##.,######", 'R' to "#####.,#...#.,#####.,#..#..,#..###",
        'S' to ".#####,.#....,.#####,.....#,######", 'T' to "#####,..#..,..#..,..#..,..#..", 'U' to "#...#,#...#,#...#,#...#,#####",
        'V' to "#...#,#...#,#...#,.#.#.,..#..", 'W' to "#.#.#,#.#.#,#.#.#,#.#.#,#####", 'X' to "#...#,.#.#.,..#..,.#.#.,#...#",
        'Y' to "#...#,#...#,#####,..#..,..#..", 'Z' to "#####,...#.,..#..,.#...,#####",
        '0' to "#####,#...#,#.#.#,#...#,#####", '1' to "##.,.#.,.#.,.#.,###", '2' to "#####,....#,#####,#....,#####",
        '3' to "#####,....#,.####,....#,#####", '4' to "#...#,#...#,#####,....#,....#", '5' to "#####,#....,#####,....#,#####",
        '6' to "#####,#....,#####,#...#,#####", '7' to "#####,....#,...#.,..#..,..#..", '8' to "#####,#...#,#####,#...#,#####",
        '9' to "#####,#...#,#####,....#,#####", ' ' to "...,...,...,...,...",
    ).mapValues { it.value.split(',') }

    private fun cells(c: Char): List<String>? = CELLS[c] ?: SmallText.PIXEL_EXTRA[c] ?: PixelFont.glyph(c).takeIf { c in '!'..'?' }

    /** The letter with row r drawn [rows]`[r]` times, and its outer columns [edge] LEDs wide. */
    fun solid(c: Char, rows: IntArray, edge: Int = 1): List<String>? = cells(c)?.let { g ->
        g.flatMapIndexed { r, row -> List(rows[r]) { row.indices.joinToString("") { x -> row[x].toString().repeat(if (row.length > 1 && (x == 0 || x == row.lastIndex)) edge else 1) } } }
    }

    /** Three LEDs a cell, and only the outline of the strokes. */
    private fun hollow(g: List<String>): List<String> {
        fun lit(x: Int, y: Int) = x >= 0 && y >= 0 && y / 3 in g.indices && x / 3 in g[0].indices && g[y / 3][x / 3] == '#'
        return List(g.size * 3) { y -> String(CharArray(g[0].length * 3) { x ->
            val inside = (-1..1).all { dy -> (-1..1).all { dx -> lit(x + dx, y + dy) } }
            if (lit(x, y) && !inside) '#' else '.'
        }) }
    }

    override fun render(text: String, font: TextFont, height: Int, maxWidth: Int?): TextBitmap {
        val letters = SmallText.plain(text)
        if (letters.any { cells(it) == null }) return (TextRasterizers.platform ?: PixelRasterizer).render(text, TextFont.SANS, height, maxWidth)
        fun line(glyphs: List<List<String>>, gap: Int): TextBitmap {
            val width = glyphs.sumOf { it[0].length + gap } - gap
            val rows = glyphs.maxOf { it.size }
            val out = FloatArray(width * rows)
            var at = 0
            for (g in glyphs) {
                g.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c == '#') out[y * width + at + x] = 1f } }
                at += g[0].length + gap
            }
            return TextBitmap(width, rows, out)
        }
        if (letters.isEmpty()) return TextBitmap.EMPTY
        fun fits(b: TextBitmap) = maxWidth == null || b.width <= maxWidth
        if (height >= ROWS * 3) line(letters.map { hollow(cells(it)!!) }, 1).let { if (fits(it)) return it }
        // Rows as tall as they can be, the same above and below the middle.
        val rows = IntArray(ROWS) { height / ROWS }.also { r -> repeat(height % ROWS / 2 * 2) { r[intArrayOf(1, 3, 0, 4)[it]]++ } }
        if (height >= ROWS * 2) line(letters.map { solid(it, rows, 2)!! }, 2).let { if (fits(it)) return it }
        return line(letters.map { solid(it, rows)!! }, 1).let { if (fits(it)) it else narrow(it, maxWidth!!) }
    }

    /** Squeezed to [width] LEDs, each on or off. */
    private fun narrow(b: TextBitmap, width: Int) = TextBitmap(width, b.height, FloatArray(width * b.height) { b[(it % width) * b.width / width, it / width] })
}
