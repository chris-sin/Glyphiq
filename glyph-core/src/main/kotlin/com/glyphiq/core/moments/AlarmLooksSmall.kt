package com.glyphiq.core.moments

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.pointOn
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.turnsOf
import com.glyphiq.core.render.window
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * What the held lights' looks (alarm, in a call) share on a small matrix: clock hands in clean
 * poses, a rim that fills, rays, sound arcs. All in whole LEDs.
 */

private const val FULL = 255

/** Brightness for a part of its own fading in or out: it shows at [s] (0..1) beside something fully lit, whatever the Contrast. */
internal fun MomentFrame.fade(s: Double): Int {
    if (s >= 1) return FULL
    val soft = shade(1000) / 1000.0
    return (FULL * s.coerceAtLeast(0.0) * (MatrixCanvas.CRISP_FULL + (1 - MatrixCanvas.CRISP_FULL) * soft)).roundToInt()
}

/** A clock hand from the middle, [length] LEDs long, at [turns] rounded to one of 16 clean poses. */
internal fun MatrixCanvas.hand(turns: Double, length: Int, brightness: Int = FULL) {
    val (x, y) = pointAt(length.toDouble(), (turns * 16).roundToInt() / 16.0)
    line(mid, mid, x.roundToInt(), y.roundToInt(), brightness)
}

/** The outline lit from 12 o'clock round to [q] (0..1, at least one LED), the rest at [rest]. */
internal fun MatrixCanvas.rimFill(q: Double, rest: Int) {
    val leds = circlePath()
    val lit = (q * leds.size).toInt() + 1
    leds.forEachIndexed { i, (x, y) -> light(x, y, if (i < lit) FULL else rest) }
}

/** [n] single LEDs evenly round the outline; [level] gives each one's brightness. */
internal fun MatrixCanvas.rimDots(n: Int, level: (Int) -> Int) {
    val leds = circlePath()
    for (i in 0 until n) leds[(i * leds.size.toDouble() / n).roundToInt() % leds.size].let { (x, y) -> light(x, y, level(i)) }
}

/** One LED of each of [n] rays, [r] from ([mid], [cy]), above row [below]. */
private fun MatrixCanvas.rays(n: Int, r: Double, cy: Int = mid, below: Int = size, brightness: Int = FULL) {
    for (i in 0 until n) {
        val (x, y) = pointOn(mid.toDouble(), cy.toDouble(), r, i.toDouble() / n)
        if (y.roundToInt() < below) light(x.roundToInt(), y.roundToInt(), brightness)
    }
}

/** A sound wave [r] LEDs (4..6) to one [side] (-1 or 1) of the middle, taller the further out. */
private fun MatrixCanvas.soundArc(r: Int, side: Int) {
    val h = if (r <= 4) 1 else 2
    for (y in -h..h) light(mid + side * r, mid + y)
    if (r >= 6) for (y in listOf(-3, 3)) light(mid + side * 5, mid + y)
}

/** Alarm and timer's looks on a small matrix ([ScreenLooks.alarm]). */
internal object AlarmLooksSmall {

    /** The bell leaning into its swing to the left, the clapper thrown further. */
    private val SWUNG = art("""
        ......#....
        .....###...
        ....#####..
        ....#####..
        ...#####...
        ...#####...
        ..#######..
        #########..
        ...........
        .###.......""")
    private val SLIM_BELL = art("""
        ...#...
        ..###..
        .#####.
        .#####.
        .#####.
        .#####.
        #######
        .......
        ..###..""")

    fun bell(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val phase = sin(2 * PI * t / 1200)
        val side = if (phase > 0) 1 else -1
        if (abs(phase) <= 0.6) c.icon(SmallSprites.BELL)
        else {
            c.icon(if (side > 0) SWUNG else SWUNG.map { it.reversed() })
            if (m.flag("waves")) c.soundArc(6, side)
        }
        c.rim(m.shade(60))
    }

    /** The clock shakes on its planted feet in bursts: Rattle is how much of each second it rings. */
    fun alarmClock(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val at = t % 1000
        val cx = c.mid + if (at < 1000 * m.num("rattle")) intArrayOf(1, 0, -1, 0)[(at / 70 % 4).toInt()] else 0
        val cy = c.mid + 1
        c.ball(7, m.shade(50), cx, cy)
        c.circle(9, cx = cx, cy = cy)
        for (side in listOf(-1, 1)) {
            c.rect(minOf(cx + side * 3, cx + side * 4), 1, 2, 1)
            c.rect(minOf(cx + side * 3, cx + side * 4), 2, 2, 1)
            c.light(c.mid + side * 4, cy + 4)
        }
        c.line(cx, cy, cx, cy - 2)
        c.line(cx, cy, cx + 2, cy)
    }

    fun beacon(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val beams = m.num("beams", 1f).toInt()
        val cy = 9
        val turn = (t % 1400 * 16 / 1400) / 16.0
        // Each beam: a narrow solid cone from the dome to the edge, never down through the base.
        for (y in 0..cy) for (x in 0 until c.size) {
            if (hypot((x - c.mid).toDouble(), (y - cy).toDouble()) < 3.5) continue
            val off = wrap((turnsOf(x.toDouble(), y.toDouble(), c.mid.toDouble(), cy.toDouble()) - turn) * beams + 0.5, 1.0) - 0.5
            if (abs(off) / beams <= 0.034) c.light(x, y)
        }
        c.rect(c.mid - 1, cy - 2, 3, 1)
        c.rect(c.mid - 2, cy - 1, 5, 2)
        c.rect(c.mid - 4, cy + 2, 9, 1)
        c.rim(m.shade(60))
    }

    fun wakeSun(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val q = (t % 4000) / 4000.0
        val horizon = 10
        val cy = (12 - 7 * smooth(q * 1.6)).roundToInt()
        // It leaves as softly as it came: the loop starts from a bare horizon again.
        val glow = m.fade((1 - q) / 0.08)
        c.ball(5, glow, cy = cy)
        val rays = m.num("rays", 8f).toInt()
        if (q > 0.62) c.rays(rays, 4.3, cy, horizon - 1, minOf(glow, m.fade((q - 0.62) / 0.06)))
        if (q > 0.72) c.rays(rays, 5.3, cy, horizon - 1, minOf(glow, m.fade((q - 0.72) / 0.06)))
        c.cut(0, horizon, c.size, c.size - horizon)
        c.rect(0, horizon, c.size, 1)
        c.rect(0, horizon + 1, c.size, 2, m.shade(45))
    }

    fun timer(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val q = (t % 2000) / 2000.0
        c.rimFill(q, m.shade(60))
        if (m.flag("ticks")) c.rimDots(12) { FULL }
        c.hand(q, 4)
    }

    /** The timer's round knob, its notch turning past the dots it has counted. */
    fun kitchenTimer(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("steps", 8f).toInt()
        val step = (t % 2400 * n / 2400).toInt()
        c.rimDots(n) { if (it <= step) FULL else m.shade(80) }
        c.ball(7)
        val notch = MatrixCanvas(c.surface).also { it.hand(step.toDouble() / n, 3) }
        for (y in 0 until c.size) for (x in 0 until c.size) if (notch.get(x, y) > 0) c.set(x, y, m.shade(60))
    }

    fun edgePulse(c: MatrixCanvas, t: Long, m: MomentFrame) {
        for (k in 0 until m.num("rings", 2f).toInt()) {
            val b = breathe(t - k * 120L, 500)
            when (k) {
                0 -> c.rim(m.fade(0.35 + 0.65 * b))
                else -> c.circle(if (k == 1) 9 else 5, m.fade(b))
            }
        }
        // Where the echoes land.
        c.light(c.mid, c.mid)
    }

    /** Spelled out in big letters, each hopping once, then the whole word at a glance. */
    fun word(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val word = ScreenLooks.WORDS[m.num("word").toInt().coerceIn(0, ScreenLooks.WORDS.size - 1)]
        val at = t % (word.length * LETTER_MS + WORD_MS)
        val i = (at / LETTER_MS).toInt()
        if (i < word.length) {
            val hop = (3 * sin(PI * window(at % LETTER_MS, 40, 260))).roundToInt()
            c.icon(LETTERS.getValue(word[i]), cy = c.mid + 1 - hop)
        } else if (word.length < 4) c.textCentered(word, 4)
        else {
            c.textCentered(word.take(2), 1)
            c.textCentered(word.drop(2), 7)
        }
        c.rect(0, 12, c.size, 1, m.shade(70))
    }

    /** A burst of waves runs outward from the bell, then a rest. */
    fun soundWaves(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.icon(SLIM_BELL, cy = c.mid + 1)
        val step = (t % 1200 / 100).toInt()
        for (k in 0 until m.num("waves", 3f).toInt()) {
            val r = 4 + step - 2 * k
            if (r in 4..6) for (side in listOf(-1, 1)) c.soundArc(r, side)
        }
        c.rim(m.shade(60))
    }

    fun burst(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val step = (t % 600 / 110).toInt()
        val n = m.num("rays", 8f).toInt()
        c.ball(5)
        // Each ray, two LEDs long, runs from the sun to the edge and off it.
        for ((k, r) in listOf(4.3, 5.3, 6.2).withIndex()) if (step - k in 0..1) c.rays(n, r)
        c.rim(m.shade(60))
    }

    private const val LETTER_MS = 380L
    private const val WORD_MS = 900L

    /** The words' letters, 7×7 with two-LED stems. */
    private val LETTERS = mapOf(
        'W' to art("""
            ##...##
            ##...##
            ##.#.##
            ##.#.##
            #######
            ###.###
            ##...##"""),
        'A' to art("""
            ..###..
            .##.##.
            ##...##
            ##...##
            #######
            ##...##
            ##...##"""),
        'K' to art("""
            ##...##
            ##..##.
            ##.##..
            ####...
            ##.##..
            ##..##.
            ##...##"""),
        'E' to art("""
            #######
            ##.....
            ##.....
            #####..
            ##.....
            ##.....
            #######"""),
        'U' to art("""
            ##...##
            ##...##
            ##...##
            ##...##
            ##...##
            ##...##
            .#####."""),
        'P' to art("""
            ######.
            ##...##
            ##...##
            ######.
            ##.....
            ##.....
            ##....."""),
        '!' to art("""
            ...#...
            ..###..
            ..###..
            ..###..
            ...#...
            .......
            ...#..."""),
        'R' to art("""
            ######.
            ##...##
            ##...##
            ######.
            ##.##..
            ##..##.
            ##...##"""),
        'I' to art("""
            #######
            ..###..
            ..###..
            ..###..
            ..###..
            ..###..
            #######"""),
        'S' to art("""
            .######
            ##.....
            ##.....
            .#####.
            .....##
            .....##
            ######."""),
        'T' to art("""
            #######
            #######
            ..###..
            ..###..
            ..###..
            ..###..
            ..###.."""),
        'M' to art("""
            ##...##
            ###.###
            #######
            ##.#.##
            ##.#.##
            ##...##
            ##...##"""),
    )
}
