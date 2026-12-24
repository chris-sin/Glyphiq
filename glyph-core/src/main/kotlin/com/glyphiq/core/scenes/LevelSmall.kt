package com.glyphiq.core.scenes

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.along
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import kotlin.math.roundToInt

/*
 * A level (volume, battery) on a small matrix, in whole LEDs: shared by the volume looks, the
 * charging looks and the battery cells.
 */

/**
 * Liquid filling [level] (0..1) of the matrix's LEDs from the bottom, so every LED counts. The LEDs
 * that don't make a whole row are a crest on the surface, moved along by [crest] LEDs. The top LED
 * of each column is lit at [skin], the rest at [body].
 */
internal fun MatrixCanvas.fillByArea(level: Double, crest: Int, body: Int, skin: Int) {
    var left = (level.coerceIn(0.0, 1.0) * surface.leds.size).roundToInt()
    val top = IntArray(size) { size }
    for (y in size - 1 downTo 0) {
        val row = (0 until size).filter { surface.isLed(it, y) }
        row.forEachIndexed { i, x -> if ((i - crest).mod(row.size) < left) { light(x, y, body); top[x] = y } }
        left -= row.size
        if (left <= 0) break
    }
    for (x in 0 until size) light(x, top[x], skin)
}

/** A level's digits in the 3×5 font; the 1 of "100" is a single line, so three digits fit inside the edge ring. */
private fun levelGlyphs(text: String) = text.map { if (it == '1' && text.length > 2) SLIM_ONE else PixelFont.glyph(it) }

private val SLIM_ONE = List(PixelFont.HEIGHT) { "#" }

private fun widthOf(glyphs: List<List<String>>) = glyphs.sumOf { it[0].length + 1 } - 1

/** [n] in the middle, its top at row [y] (centred by default). */
internal fun MatrixCanvas.levelNumber(n: Int, brightness: Int = MAX_BRIGHTNESS, y: Int = (size - PixelFont.HEIGHT) / 2) {
    val glyphs = levelGlyphs(n.toString())
    var x = (size - widthOf(glyphs)) / 2
    for (g in glyphs) {
        sprite(g, x, y, brightness)
        x += g[0].length + 1
    }
}

/**
 * [levelNumber] in a dark window as wide as [widest] needs. As [shown] falls from 1 to 0 the digits
 * fade, then the window closes column by column from its sides.
 */
internal fun MatrixCanvas.numberWindow(n: Int, widest: Int, shown: Double, brightness: Int = MAX_BRIGHTNESS) {
    val open = (2 * shown).coerceIn(0.0, 1.0)
    val half = ((widthOf(levelGlyphs(widest.toString())) + 3) / 2 * open).roundToInt() // columns each side of the middle, with it
    val h = PixelFont.HEIGHT + 2
    for (y in (size - h) / 2 until (size + h) / 2) for (x in mid - half + 1 until mid + half) set(x, y, 0)
    if (open >= 1) levelNumber(n, (brightness * (2 * shown - 1)).roundToInt())
}

/** A battery [w]×[h] LEDs with its nub on the right, top left at ([x], [y]); its charge is [gap] dark LEDs in from the outline. */
internal class SmallCell(private val x: Int, private val y: Int, private val w: Int, private val h: Int, private val nub: IntRange, private val gap: Int) {
    private val inset = 1 + gap
    val columns = w - 2 * inset

    /** The outline clockwise from the top left, the nub where it passes it. */
    private val path = buildList {
        for (i in 0 until w) add(x + i to y)
        for (j in 1 until h) {
            add(x + w - 1 to y + j)
            if (j in nub) add(x + w to y + j)
        }
        for (i in w - 2 downTo 0) add(x + i to y + h - 1)
        for (j in h - 2 downTo 1) add(x to y + j)
    }

    fun outline(c: MatrixCanvas, drawn: Double, brightness: Int) = c.along(path, drawn, brightness)

    fun charge(c: MatrixCanvas, level: Double, brightness: Int) {
        val lit = (level.coerceIn(0.0, 1.0) * columns).roundToInt()
        c.rect(x + inset, y + inset, lit, h - 2 * inset, brightness)
    }

    /** One column of the charge, [i] from the left. */
    fun column(c: MatrixCanvas, i: Int, brightness: Int) {
        if (i in 0 until columns) c.rect(x + inset + i, y + inset, 1, h - 2 * inset, brightness)
    }

    companion object {
        /** Alone in the middle: a clear gap between outline and charge. */
        val LARGE = SmallCell(1, 3, 10, 7, 2..4, 1)

        /** Above a word or a number. */
        val ABOVE_TEXT = SmallCell(2, 1, 9, 4, 1..2, 0)
    }
}

/** The crest's place at [t]: one LED on every [stepMs], so the surface ripples. */
internal fun crestAt(t: Long, stepMs: Long = 160): Int = (t / stepMs).toInt()

/** A short light on [path], its head at [turns] (wraps): three lit LEDs, then two at [tail]. */
internal fun MatrixCanvas.runner(path: List<Pair<Int, Int>>, turns: Double, brightness: Int = MAX_BRIGHTNESS, tail: Int = 115) {
    val head = (wrap(turns, 1.0) * path.size).toInt()
    for (k in 0..4) path[(head - k).mod(path.size)].let { (x, y) -> light(x, y, if (k < 3) brightness else tail) }
}
