package com.glyphiq.core.scenes.faces

import com.glyphiq.core.render.DigitFont
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.glyphMap
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.turnsAt
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The 3x5 digits as a clock font. */
internal object SmallDigits : DigitFont(3, 5, ('0'..'9').associateWith(PixelFont::glyph))

/** 3x4 digits: cut out of a lit card, they leave it whole all round. */
internal object CardDigits : DigitFont(
    3, 4,
    glyphMap(
        '0' to listOf("###", "#.#", "#.#", "###"),
        '1' to listOf("##.", ".#.", ".#.", "###"),
        '2' to listOf("##.", "..#", ".#.", "###"),
        '3' to listOf("###", ".##", "..#", "###"),
        '4' to listOf("#.#", "#.#", "###", "..#"),
        '5' to listOf("###", "##.", "..#", "##."),
        '6' to listOf("#..", "###", "#.#", "###"),
        '7' to listOf("###", "..#", ".#.", ".#."),
        '8' to listOf("###", "###", "#.#", "###"),
        '9' to listOf("###", "#.#", "###", "..#"),
    ),
)

/** 4x5 digits with a two-LED stroke. */
internal object BoldSmallDigits : DigitFont(
    4, 5,
    glyphMap(
        '0' to listOf("####", "#.##", "#.##", "#.##", "####"),
        '1' to listOf(".##.", "###.", ".##.", ".##.", "####"),
        '2' to listOf("####", "..##", "####", "##..", "####"),
        '3' to listOf("####", "..##", ".###", "..##", "####"),
        '4' to listOf("#.##", "#.##", "####", "..##", "..##"),
        '5' to listOf("####", "##..", "####", "..##", "####"),
        '6' to listOf("####", "##..", "####", "#.##", "####"),
        '7' to listOf("####", "..##", "..##", ".##.", ".##."),
        '8' to listOf("####", "#.##", "####", "#.##", "####"),
        '9' to listOf("####", "#.##", "####", "..##", "####"),
    ),
)

/** 3x4 capitals for weekdays and months: three of them and a number fit with a dark row between. */
internal object SmallCaps : DigitFont(
    3, 4,
    glyphMap(
        'A' to listOf(".#.", "#.#", "###", "#.#"),
        'B' to listOf("##.", "###", "#.#", "###"),
        'C' to listOf(".##", "#..", "#..", ".##"),
        'D' to listOf("##.", "#.#", "#.#", "##."),
        'E' to listOf("###", "##.", "#..", "###"),
        'F' to listOf("###", "#..", "##.", "#.."),
        'G' to listOf(".##", "#..", "#.#", ".##"),
        'H' to listOf("#.#", "###", "#.#", "#.#"),
        'I' to listOf("###", ".#.", ".#.", "###"),
        'J' to listOf("..#", "..#", "#.#", ".#."),
        'L' to listOf("#..", "#..", "#..", "###"),
        'M' to listOf("#.#", "###", "#.#", "#.#"),
        'N' to listOf("##.", "#.#", "#.#", "#.#"),
        'O' to listOf("###", "#.#", "#.#", "###"),
        'P' to listOf("##.", "#.#", "##.", "#.."),
        'R' to listOf("##.", "#.#", "##.", "#.#"),
        'S' to listOf(".##", "##.", "..#", "##."),
        'T' to listOf("###", ".#.", ".#.", ".#."),
        'U' to listOf("#.#", "#.#", "#.#", "###"),
        'V' to listOf("#.#", "#.#", "#.#", ".#."),
        'W' to listOf("#.#", "#.#", "###", "#.#"),
        'Y' to listOf("#.#", "#.#", ".#.", ".#."),
    ),
)

/**
 * The faces' pieces on 13×13: two lines of digits (rows 1–5 and 7–11) with a dark row between, and
 * room for an accent at the sides. What doesn't fit takes turns with the time by the minute
 * ([infoTurn]), as always-on updates once a minute.
 */
internal object FacesSmall {
    /** The level of a second part: dimmed minutes, a gauge's unlit steps. */
    const val MID = 100
    const val UPPER = 1
    const val HINGE = 6
    const val LOWER = 7

    /** The column of LEDs [icon]s stand in, beside digits moved one LED left. */
    private const val ICON_X = 10

    /** 3x5 symbols that stand beside the time. */
    val BELL = listOf(".#.", "###", "###", "...", ".#.")
    val GLASS = listOf("###", "###", ".#.", "#.#", "###")
    val BOLT = listOf("..#", ".#.", "###", ".#.", "#..")

    /** Whether this minute shows a face's other page: one minute in three. */
    fun infoTurn(t: WallTime) = t.minute % 3 == 1

    /** Two numbers, one over the other; [beside] leaves room for an [icon] on the right. */
    fun numbers(c: MatrixCanvas, upper: String, lower: String, beside: Boolean = false, font: DigitFont = SmallDigits, level: Int = 255, lowerLevel: Int = level) {
        val cx = c.center - if (beside) 1 else 0
        font.draw(c, upper, UPPER, level, cx = cx)
        font.draw(c, lower, LOWER, lowerLevel, cx = cx)
    }

    /** A 3x5 symbol in the middle of the right side. */
    fun icon(c: MatrixCanvas, rows: List<String>, level: Int = 255) = c.sprite(rows, ICON_X, c.mid - 2, level)

    /** A battery standing on the right, its three cells filled by [level] (0..100). */
    fun battery(c: MatrixCanvas, level: Int) {
        c.sprite(listOf(".#.", "###", "#.#", "#.#", "#.#", "###"), ICON_X, c.mid - 3)
        val cells = if (level <= 0) 0 else maxOf(1, (level * 3 / 100.0).roundToInt())
        for (i in 0 until cells) c.light(ICON_X + 1, c.mid + 1 - i, 255)
    }

    /** How many of [n] steps [level] (0..100) lights: at least one while there is any. */
    fun steps(level: Int, n: Int) = ceil(level * n / 100.0).toInt()

    /** Three letters over a number. */
    fun page(c: MatrixCanvas, letters: String, number: String, font: DigitFont = SmallDigits) {
        SmallCaps.draw(c, letters, UPPER + 1)
        font.draw(c, number, LOWER)
    }

    fun weekdayPage(c: MatrixCanvas, t: WallTime) = page(c, t.weekday, t.day.toString())

    /** The day and month, in the order picked; the month in letters, so it is never read as a time. */
    fun datePage(c: MatrixCanvas, t: WallTime, monthFirst: Boolean) {
        if (monthFirst) return page(c, t.monthName, t.day.toString())
        SmallDigits.draw(c, t.day.toString(), UPPER)
        SmallCaps.draw(c, t.monthName, LOWER)
    }

    /** Lights the outline's LED at each side of [row]. */
    fun sides(c: MatrixCanvas, row: Int, level: Int = 255, left: Boolean = true) {
        val x = (0 until c.size).first { c.surface.isLed(it, row) }
        if (left) c.light(x, row, level)
        c.light(c.size - 1 - x, row, level)
    }

    /** The week down the right side, Monday on top, today bright. */
    fun week(c: MatrixCanvas, t: WallTime) {
        val today = t.date.dayOfWeek.value - 1
        for (d in 0 until 7) sides(c, c.mid - 3 + d, if (d == today) 255 else MID / 2, left = false)
    }

    /** The battery level over a bar of five steps, or over a bolt while charging. */
    fun batteryPage(c: MatrixCanvas, level: Int, charging: Boolean) {
        c.textCentered(if (level < 100) "$level%" else "$level", UPPER + 1)
        if (charging) return c.sprite(BOLT, c.mid - 1, 8)
        val lit = steps(level, 5)
        for (i in 0 until 5) c.rect(c.mid - 4 + 2 * i, 8, 1, 3, if (i < lit) 255 else MID / 2)
    }

    /** A clean hand: [turns] taken back to the last of [poses] it passed, [length] LEDs long. */
    fun hand(c: MatrixCanvas, turns: Double, poses: Int, length: Double) {
        val (x, y) = c.pointAt(length, floor(turns * poses + 1e-6) / poses)
        c.line(c.mid, c.mid, x.roundToInt(), y.roundToInt())
    }

    /** [width] LEDs of the edge around [turns]. */
    fun edge(c: MatrixCanvas, turns: Double, level: Int = 255, width: Int = 1) {
        val rim = c.circlePath()
        val (px, py) = c.pointAt(c.center, turns)
        val at = rim.indices.minBy { hypot(rim[it].first - px, rim[it].second - py) }
        for (i in -(width / 2)..width / 2) rim[Math.floorMod(at + i, rim.size)].let { (x, y) -> c.light(x, y, level) }
    }

    fun dial(c: MatrixCanvas, t: WallTime, twelve: Boolean, seconds: Boolean) {
        if (twelve) for (q in 0 until 12) edge(c, q / 12.0)
        else for (q in 0 until 4) edge(c, q / 4.0, width = 3)
        // The hour hand clicks on the hour: at this size a hand between two hours reads as either.
        hand(c, t.hour % 12 / 12.0, 12, 2.0)
        hand(c, t.minute / 60.0, 24, 4.0)
        // Always-on draws on the minute, when this sits on the mark at 12.
        if (seconds) edge(c, t.second.toInt() / 60.0)
    }

    /** Two split-flap cards: digits either side of the hinge's axle, or lit cards with the digits cut out and the hinge dark between. */
    fun flip(c: MatrixCanvas, upper: String, lower: String, lit: Boolean) {
        if (lit) {
            c.rect(0, 0, c.size, c.size)
            c.cut(0, HINGE, c.size)
            for ((text, row) in listOf(upper to 1, lower to HINGE + 2)) for ((x, y) in CardDigits.pixels(text, row, c.center)) c.set(x, y, 0)
        } else {
            numbers(c, upper, lower)
            for (x in listOf(0, 1, c.size - 2, c.size - 1)) c.light(x, HINGE)
        }
    }

    /** The hours (by the half hour) as a slice, or as a ring with its hand, growing round; the minute as three LEDs on the edge. */
    fun sweep(c: MatrixCanvas, t: WallTime, slice: Boolean, marks: Boolean) {
        val turns = (t.hour % 12 * 2 + t.minute / 30) / 24.0
        for (y in 0 until c.size) for (x in 0 until c.size) {
            val r = hypot(x - c.center, y - c.center)
            if (r <= SWEEP_R && (slice || r > SWEEP_R - 1) && c.turnsAt(x, y) <= turns + SLACK) c.light(x, y)
        }
        if (slice) c.line(c.mid, c.mid, c.mid, c.mid - 4) else hand(c, turns, 24, 4.0)
        if (marks) for (q in 0 until 12) edge(c, q / 12.0, MID)
        edge(c, t.minute / 60.0, width = 3)
    }

    private const val SWEEP_R = 4.3

    /** How far past the hour (in turns, 4°) an LED still counts, so each slice ends in a clean edge. */
    private const val SLACK = 4 / 360.0
}
