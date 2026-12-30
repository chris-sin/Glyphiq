package com.glyphiq.core.events

import com.glyphiq.core.events.VolumeLook.Companion.has
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.along
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scenes.SmallToys
import com.glyphiq.core.scenes.crestAt
import com.glyphiq.core.scenes.fillByArea
import com.glyphiq.core.scenes.levelNumber
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The volume looks for a small matrix: the level in whole LEDs, at least 15 steps each, so every press shows. */
@Suppress("UNUSED_PARAMETER") // all share VolumeLook's drawing signature
internal object VolumeLooksSmall {
    private fun percent(level: Double) = (level * 100).roundToInt()

    private fun MatrixCanvas.speaker(v: EffectValues) {
        if (v.has(VolumeLook.SPEAKER)) icon(SmallSprites.MID_SPEAKER)
    }

    fun ring(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        c.speaker(v) // the edge is the halo
    }

    /** The edge from 7:30 over the top to 4:30, the number inside. */
    fun dial(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        if (v.flag("number")) c.levelNumber(percent(level))
    }

    /** Four bars, two LEDs wide, 3 to 9 high, filling from the bottom one after the other. */
    fun steps(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        val bars = (0 until 4).flatMap { i -> List(3 + 2 * i) { row -> i to row } }
        val lit = (level * bars.size).roundToInt()
        bars.forEachIndexed { k, (i, row) -> c.rect(1 + 3 * i, 10 - row, 2, 1, if (k < lit) 255 else dim) }
    }

    fun fill(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        c.fillByArea(level, crestAt(t), 200, 255)
        if (dim > 0) c.fill(dim)
        if (v.flag("number")) SmallToys.onTop(c, SmallToys.digits(c, percent(level).toString(), 3, tall = true), 255)
    }

    /** Every other LED of the edge: 18 dots. */
    fun dots(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        c.along(c.circlePath().filterIndexed { i, _ -> i % 2 == 0 }, level, track = dim)
        c.speaker(v)
    }

    private val CONE = listOf("....#", "...##", "#####", "#####", "#####", "...##", "....#")

    /** Three waves, the nearest first, each growing from its middle outward. */
    private val WAVES = buildList {
        fun wave(vararg points: Pair<Int, Int>) = points.forEach { (x, dy) -> add(x to 6 - dy); if (dy > 0) add(x to 6 + dy) }
        wave(7 to 0, 7 to 1)
        wave(9 to 0, 9 to 1, 9 to 2, 8 to 3)
        wave(11 to 0, 11 to 1, 11 to 2, 11 to 3, 10 to 4, 9 to 5)
    }

    fun waves(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        c.sprite(CONE, 1, 3)
        c.along(WAVES, level, track = dim)
    }

    private val GLASS = listOf(
        "#########", "#.......#", "#.......#", ".#.....#.", "..#...#..", "...#.#...",
        "..#...#..", ".#.....#.", "#.......#", "#.......#", "#########",
    )

    /** The pile's 15 LEDs from the bottom row up, each row from its middle outward, clear of the glass (upside down, the top bulb's). */
    private val SAND = listOf(2, 2, 1, 0, 0).flatMapIndexed { row, w ->
        (0..w).flatMap { dx -> if (dx == 0) listOf(6 to 10 - row) else listOf(6 - dx to 10 - row, 6 + dx to 10 - row) }
    }

    fun hourglass(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        c.icon(GLASS)
        c.along(SAND, level)
        val lit = (level * SAND.size).roundToInt()
        // What is not reached yet waits on top, only shaded.
        if (dim > 0) SAND.drop(lit).forEach { (x, y) -> c.light(x, 12 - y, dim * 3) }
        val pile = SAND.take(lit).filter { it.first == c.mid }.minOfOrNull { it.second } ?: 11
        // A grain falls every four LEDs, from the neck to just above the pile.
        if (level > 0 && level < 1) for (y in 5 until pile - 1) if ((y - t / 90).mod(4L) == 0L) c.light(c.mid, y, 255)
    }

    /** The edge is the groove being played, lit up to the level round a record whose gap turns. */
    /** A whole record: a shade of grooves, a glint turning on them, a bright label with its hole; the edge is the level. */
    fun vinyl(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        c.along(c.circlePath(), level, track = dim * 2)
        val label = c.circlePath(3)
        for ((x, y) in label) c.light(x, y)
        val a = (t * 0.6 * 8 / 1000).toInt() * PI / 4
        for (s in listOf(-1, 1)) for (r in 3..4) c.second(c.mid + (s * r * cos(a)).roundToInt(), c.mid + (s * r * sin(a)).roundToInt(), GLINT)
        for (y in 2..10) for (x in 2..10) if ((x != c.mid || y != c.mid) && hypot(x - c.center, y - c.center) <= 4.5) c.second(x, y, GROOVES)
    }

    private const val GROOVES = 95
    private const val GLINT = 175

    /** A download: its arrow, in a shade, fills from the top; the tray waits below. */
    fun download(c: MatrixCanvas, level: Double, dim: Int) {
        val lit = (level * ARROW.size).roundToInt()
        ARROW.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch == '#') if (y < lit) c.light(2 + x, y) else c.second(2 + x, y, GROOVES + dim) } }
        c.rect(2, 11, 9, 1)
    }

    private val ARROW = listOf("...###...", "...###...", "...###...", "...###...", "...###...", "#########", ".#######.", "..#####..", "...###...", "....#....")

    /** The knob has 11 places; the marks beside it lengthen as it passes, halfway between two, so 15 steps all show. */
    fun fader(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        val across = v["direction"] >= 0.5f
        // Drawn as "up": [along] LEDs from the bottom, [side] LEDs from the left.
        fun dot(side: Int, along: Int, b: Int = 255) = if (across) c.light(along, side, b) else c.light(side, c.size - 1 - along, b)
        val at = 1 + (level * 10).roundToInt()
        for (a in 0 until c.size) dot(c.mid, a, if (a < at) 255 else dim)
        for (a in at - 1..at + 1) for (s in 4..8) dot(s, a)
        for (k in 0 until 5) {
            val passed = level >= 0.1 + 0.2 * k
            for (s in listOf(1, 11)) dot(s, 2 + 2 * k)
            if (passed) for (s in listOf(2, 10)) dot(s, 2 + 2 * k)
        }
    }

    fun number(c: MatrixCanvas, level: Double, t: Long, v: EffectValues, dim: Int) {
        val bar = v.flag("bar")
        val y = if (bar) 2 else 3
        val n = percent(level)
        if (n < 100) {
            SlimDigits.draw(c, n.toString(), y)
        } else { // the 1 as a single line, so all three digits fit
            c.rect(1, y, 1, SlimDigits.glyphHeight)
            SlimDigits.draw(c, "00", y, cx = 7.0)
        }
        if (bar) c.along((1..11).map { it to 10 }, level, track = dim)
    }
}
