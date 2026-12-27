package com.glyphiq.core.render

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * Drawing for a small matrix (the Phone (4a) Pro's 13×13), where an LED is lit or it isn't: whole
 * LEDs, one-LED lines, circles of a fixed width. Shapes are placed on whole LEDs, never smeared
 * between two; one that moves is rounded once, as a whole ([Steady]).
 */

/** True inside a round shape [d] LEDs wide (odd), [dx], [dy] LEDs from its middle. */
private fun inRound(d: Int, dx: Int, dy: Int) = hypot(dx.toDouble(), dy.toDouble()) <= d / 2.0

/**
 * True on a ring of whole LEDs around radius [r], [wide] of them thick, [dx], [dy] LEDs from its
 * middle. Its outside is always half an LED past a whole one, so its flat sides are 3 LEDs or more.
 */
internal fun onHoop(dx: Double, dy: Double, r: Double, wide: Double = 1.0): Boolean {
    val thick = wide.roundToInt().coerceAtLeast(1)
    val edge = (r + (thick - 1) / 2.0).roundToInt() + 0.5
    val x = abs(dx)
    val y = abs(dy)
    if (hypot(x, y) > edge) return false
    return if (thick > 1) hypot(x, y) > edge - thick else hypot(x + 1, y) > edge || hypot(x, y + 1) > edge
}

/** The middle LED's index. */
internal val MatrixCanvas.mid: Int get() = size / 2

/** A round outline one LED wide, [d] LEDs across (odd: 3, 5, 7, ...; the matrix's own size is its edge). */
internal fun MatrixCanvas.circle(d: Int, brightness: Int = MAX_BRIGHTNESS, cx: Int = mid, cy: Int = mid) {
    val r = d / 2
    for (y in -r..r) for (x in -r..r) {
        if (inRound(d, x, y) && !(inRound(d, abs(x) + 1, y) && inRound(d, x, abs(y) + 1))) light(cx + x, cy + y, brightness)
    }
}

/** A round band [wide] LEDs thick inside a [d] LEDs wide edge, without pinholes. */
internal fun MatrixCanvas.band(d: Int, wide: Int, brightness: Int = MAX_BRIGHTNESS) {
    if (wide <= 1) return circle(d, brightness)
    val r = d / 2
    for (y in -r..r) for (x in -r..r) if (inRound(d, x, y) && !inRound(d - 2 * wide, x, y)) light(mid + x, mid + y, brightness)
}

/** A solid round shape [d] LEDs across (odd). */
internal fun MatrixCanvas.ball(d: Int, brightness: Int = MAX_BRIGHTNESS, cx: Int = mid, cy: Int = mid) {
    val r = d / 2
    for (y in -r..r) for (x in -r..r) if (inRound(d, x, y)) light(cx + x, cy + y, brightness)
}

/** [rows] ('#' = lit) centred on LED ([cx], [cy]). */
internal fun MatrixCanvas.icon(rows: List<String>, cx: Int = mid, cy: Int = mid, brightness: Int = MAX_BRIGHTNESS) =
    sprite(rows, cx - rows[0].length / 2, cy - rows.size / 2, brightness)

/** Darkens every LED of a box: cuts a hole or a gap. */
internal fun MatrixCanvas.cut(x: Int, y: Int, w: Int = 1, h: Int = 1) {
    for (yy in y until y + h) for (xx in x until x + w) set(xx, yy, 0)
}

/** A drawing's rows from a raw string, LED by LED ('#' = lit). */
internal fun art(rows: String): List<String> = rows.trimIndent().lines()

/** A drawing's left half, its middle column last, made whole: the same on both sides. Short rows end in dark LEDs. */
internal fun mirrored(half: List<String>): List<String> {
    val wide = half.maxOf { it.length }
    return half.map { row -> row.padEnd(wide, '.').let { it + it.dropLast(1).reversed() } }
}

private val paths = ConcurrentHashMap<Pair<Int, Int>, List<Pair<Int, Int>>>()

/** The LEDs of a [circle] [d] LEDs across (the matrix's own size: its edge), clockwise from 12 o'clock. */
internal fun MatrixCanvas.circlePath(d: Int = size): List<Pair<Int, Int>> = paths.getOrPut(size to d) {
    val c = MatrixCanvas(surface).apply { circle(d) }
    surface.leds.indices.map { surface.leds[it].channel }.map { it % size to it / size }.filter { (x, y) -> c.get(x, y) > 0 }.sortedBy { (x, y) -> turnsAt(x, y) }
}

/** Lights the first [level] (0..1) of [path], LED by LED, and the rest at [track]. */
internal fun MatrixCanvas.along(path: List<Pair<Int, Int>>, level: Double, brightness: Int = MAX_BRIGHTNESS, track: Int = 0) {
    val lit = (level.coerceIn(0.0, 1.0) * path.size).roundToInt()
    path.forEachIndexed { i, (x, y) -> light(x, y, if (i < lit) brightness else track) }
}

/**
 * A moving value rounded to whole LEDs without flickering between two: it steps only once the value
 * is [slack] past the LED it is on. One per moving coordinate, fed every frame.
 */
internal class Steady(private val slack: Double = 0.65) {
    private var at: Int? = null
    fun of(v: Double): Int {
        val now = at
        return if (now != null && abs(v - now) < slack) now else v.roundToInt().also { at = it }
    }
}

/** The shapes small lights share, drawn LED by LED ('#' = lit). Glyphiq's own. */
internal object SmallSprites {

    val BELL = art("""
        ...###...
        ..#####..
        .#######.
        .#######.
        .#######.
        .#######.
        #########
        ...###...""")
    val RECEIVER = art("""
        .##......
        ####.....
        ####.....
        .##......
        .###.....
        ..###.##.
        ...######
        ....#####
        .....###.""")
    val HEART = art("""
        .##...##.
        ####.####
        #########
        #########
        .#######.
        ..#####..
        ...###...
        ....#....""")
    val ENVELOPE = art("""
        #########
        ##.....##
        #.#...#.#
        #..#.#..#
        #...#...#
        #.......#
        #########""")
    val BUBBLE = art("""
        .#######.
        #########
        #########
        #########
        .#######.
        ..##.....
        ..#......""")
    val STAR = art("""
        ....#....
        ...###...
        ...###...
        #########
        .#######.
        ..#####..
        ..#####..
        .###.###.
        .#.....#.""")
    val LOCK = art("""
        ..#####..
        .##...##.
        .#.....#.
        .#.....#.
        #########
        ####.####
        ####.####
        #########
        #########""")
    val UNLOCK = art("""
        ..#####..
        .##...##.
        .#.......
        .#.......
        #########
        ####.####
        ####.####
        #########
        #########""")
    val SPEAKER = art("""
        ....#....
        ...##....
        ..###.#..
        #####..#.
        #####..#.
        #####..#.
        ..###.#..
        ...##....
        ....#....""")
    val TORCH = art("""
        #...#...#
        .#..#..#.
        .........
        .#######.
        ..#####..
        ...###...
        ...#.#...
        ...###...
        ...###...""")
    val SHAKE = art("""
        ..#####..
        ..#...#..
        ..#...#..
        #.#...#.#
        #.#...#.#
        #.#...#.#
        ..#...#..
        ..#...#..
        ..#####..""")
    val ALARM = art("""
        ##.....##
        #..###..#
        ..#...#..
        .#..#..#.
        .#..##.#.
        .#.....#.
        ..#...#..
        ...###...
        ..#...#..""")
    val SUN = art("""
        .....#.....
        .#...#...#.
        ..#.....#..
        ....###....
        ...#####...
        ##.#####.##
        ...#####...
        ....###....
        ..#.....#..
        .#...#...#.
        .....#.....""")
    val MOON = art("""
        ...###...
        .####....
        .###.....
        ####.....
        ####.....
        ####....#
        #####..##
        .#######.
        ..#####..""")
    val BOLT = art("""
        ....##.
        ...###.
        ..###..
        .###...
        #######
        ...###.
        ..###..
        .###...
        .##....""")
    val EYE = art("""
        ..#######..
        .#.......#.
        #...###...#
        #...###...#
        #...###...#
        .#.......#.
        ..#######..""")
    val POWER = art("""
        ....#....
        .##.#.##.
        ##..#..##
        #...#...#
        #.......#
        #.......#
        ##.....##
        .##...##.
        ..#####..""")

    /** 5–7 LEDs wide, for beside or inside something else. */
    val MINI_BELL = art("""
        ..#..
        .###.
        .###.
        #####
        ..#..""")
    val MINI_RECEIVER = art("""
        ##...
        ##...
        .##..
        ..###
        ...##""")
    val MINI_HEART = art("""
        .#.#.
        #####
        #####
        .###.
        ..#..""")
    val MINI_ENVELOPE = art("""
        #######
        ##...##
        #.#.#.#
        #..#..#
        #######""")
    val MINI_BUBBLE = art("""
        #####
        #####
        #####
        .#...""")
    val MINI_STAR = art("""
        ..#..
        #####
        .###.
        ##.##
        #...#""")
    val MINI_LOCK = art("""
        .###.
        .#.#.
        #####
        ##.##
        #####""")
    val MINI_UNLOCK = art("""
        .###.
        .#...
        #####
        ##.##
        #####""")
    val MINI_SPEAKER = art("""
        ...#.
        ..##.
        ####.
        ..##.
        ...#.""")
    val MINI_TORCH = art("""
        #####
        .###.
        .....
        .###.
        .###.""")
    val MINI_SHAKE = art("""
        ..###..
        #.#.#.#
        #.#.#.#
        #.#.#.#
        ..###..""")
    val MINI_ALARM = art("""
        #...#
        .###.
        #.#.#
        #...#
        .###.""")

    /** 7 LEDs wide: with a dark ring between it and the edge. */
    val MID_BELL = art("""
        ...#...
        ..###..
        .#####.
        .#####.
        .#####.
        #######
        ...#...""")
    val MID_RECEIVER = art("""
        ##.....
        ###....
        ##.....
        ##.....
        .##..#.
        ..#####
        ...####""")
    val MID_HEART = art("""
        .##.##.
        #######
        #######
        .#####.
        ..###..
        ...#...""")
    val MID_BUBBLE = art("""
        .#####.
        #######
        #######
        #######
        .#####.
        .##....""")
    val MID_STAR = art("""
        ...#...
        ..###..
        #######
        .#####.
        .#####.
        .##.##.
        .#...#.""")
    val MID_LOCK = art("""
        ..###..
        .#...#.
        .#...#.
        #######
        ###.###
        ###.###
        #######""")
    val MID_UNLOCK = art("""
        ..###..
        .#...#.
        .#.....
        #######
        ###.###
        ###.###
        #######""")
    val MID_SPEAKER = art("""
        ...#...
        ..##.#.
        ####..#
        ####..#
        ####..#
        ..##.#.
        ...#...""")
    val MID_TORCH = art("""
        #..#..#
        .......
        .#####.
        .#####.
        ..###..
        ..#.#..
        ..###..""")
    val MID_SHAKE = art("""
        ..###..
        ..#.#..
        #.#.#.#
        #.#.#.#
        #.#.#.#
        ..#.#..
        ..###..""")
    val MID_ALARM = art("""
        ##...##
        ..###..
        .##.##.
        .##..#.
        .#####.
        ..###..
        .#...#.""")
    val MID_ENVELOPE get() = MINI_ENVELOPE

    /** 11 LEDs wide: line drawings a step bigger than their 9-wide ones. */
    val GROWN_ENVELOPE = art("""
        ###########
        ##.......##
        #.#.....#.#
        #..#...#..#
        #...#.#...#
        #....#....#
        #.........#
        ###########""")
    val GROWN_SHAKE = art("""
        ...#####...
        #..#...#..#
        #..#...#..#
        #..#...#..#
        #..#...#..#
        #..#...#..#
        #..#...#..#
        #..#...#..#
        ...#####...""")
    val GROWN_ALARM = art("""
        .##.....##.
        ##..###..##
        #.##...##.#
        ..#..#..#..
        .#...#...#.
        .#...##..#.
        .#.......#.
        ..#.....#..
        ...#####...
        ..#.....#..""")
}
