package com.glyphiq.core.render

/** A 3x5 pixel font: about 6 characters fit across the Phone (3) matrix. */
object PixelFont {
    const val HEIGHT = 5
    const val TRACKING = 1

    private val UNKNOWN = listOf("###", "#.#", "#.#", "#.#", "###")

    private val glyphs: Map<Char, List<String>> = mapOf(
        'A' to listOf(".#.", "#.#", "###", "#.#", "#.#"),
        'B' to listOf("##.", "#.#", "##.", "#.#", "##."),
        'C' to listOf(".##", "#..", "#..", "#..", ".##"),
        'D' to listOf("##.", "#.#", "#.#", "#.#", "##."),
        'E' to listOf("###", "#..", "##.", "#..", "###"),
        'F' to listOf("###", "#..", "##.", "#..", "#.."),
        'G' to listOf(".##", "#..", "#.#", "#.#", ".##"),
        'H' to listOf("#.#", "#.#", "###", "#.#", "#.#"),
        'I' to listOf("###", ".#.", ".#.", ".#.", "###"),
        'J' to listOf("..#", "..#", "..#", "#.#", ".#."),
        'K' to listOf("#.#", "#.#", "##.", "#.#", "#.#"),
        'L' to listOf("#..", "#..", "#..", "#..", "###"),
        'M' to listOf("#.#", "###", "###", "#.#", "#.#"),
        'N' to listOf("##.", "#.#", "#.#", "#.#", "#.#"),
        'O' to listOf(".#.", "#.#", "#.#", "#.#", ".#."),
        'P' to listOf("##.", "#.#", "##.", "#..", "#.."),
        'Q' to listOf(".#.", "#.#", "#.#", "##.", ".##"),
        'R' to listOf("##.", "#.#", "##.", "#.#", "#.#"),
        'S' to listOf(".##", "#..", ".#.", "..#", "##."),
        'T' to listOf("###", ".#.", ".#.", ".#.", ".#."),
        'U' to listOf("#.#", "#.#", "#.#", "#.#", "###"),
        'V' to listOf("#.#", "#.#", "#.#", "#.#", ".#."),
        'W' to listOf("#.#", "#.#", "###", "###", "#.#"),
        'X' to listOf("#.#", "#.#", ".#.", "#.#", "#.#"),
        'Y' to listOf("#.#", "#.#", ".#.", ".#.", ".#."),
        'Z' to listOf("###", "..#", ".#.", "#..", "###"),
        '0' to listOf("###", "#.#", "#.#", "#.#", "###"),
        '1' to listOf(".#.", "##.", ".#.", ".#.", "###"),
        '2' to listOf("##.", "..#", ".#.", "#..", "###"),
        '3' to listOf("##.", "..#", ".#.", "..#", "##."),
        '4' to listOf("#.#", "#.#", "###", "..#", "..#"),
        '5' to listOf("###", "#..", "##.", "..#", "##."),
        '6' to listOf(".##", "#..", "###", "#.#", "###"),
        '7' to listOf("###", "..#", ".#.", ".#.", ".#."),
        '8' to listOf("###", "#.#", "###", "#.#", "###"),
        '9' to listOf("###", "#.#", "###", "..#", "##."),
        ' ' to listOf("..", "..", "..", "..", ".."),
        ':' to listOf(".", "#", ".", "#", "."),
        '.' to listOf(".", ".", ".", ".", "#"),
        '-' to listOf("...", "...", "###", "...", "..."),
        '!' to listOf("#", "#", "#", ".", "#"),
        '?' to listOf("##.", "..#", ".#.", "...", ".#."),
        '%' to listOf("#.#", "..#", ".#.", "#..", "#.#"),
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

    fun glyph(c: Char): List<String> = glyphs[c.uppercaseChar()] ?: UNKNOWN

    /** Whether the font has [c] (else it draws a box). */
    fun has(c: Char): Boolean = glyphs.containsKey(c.uppercaseChar())

    /** [text] in letters the font has where it can be: É is E, a curly apostrophe a straight one. Others stay as they are. */
    fun plain(text: String): String = buildString {
        for (c in text.uppercase()) if (has(c)) append(c) else append(SmallText.plain(c.toString()).takeIf { it.isNotEmpty() && it.all(::has) } ?: c)
    }

    fun width(text: String): Int =
        text.sumOf { glyph(it)[0].length + TRACKING } - if (text.isEmpty()) 0 else TRACKING
}
