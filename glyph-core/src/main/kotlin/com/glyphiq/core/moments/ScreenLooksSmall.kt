package com.glyphiq.core.moments

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.window
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * [ScreenLooks]' Unlock and Lock looks drawn for a small matrix (13×13), LED by LED
 * (`render/Pixels.kt`): the same ideas, timing and settings, in poses that are clean at every step.
 */
internal object ScreenLooksSmall {
    private const val FULL = 255
    private const val SHADE = 60

    // ------------------------------------------------------------------ shared drawing


    /** Lights [x], [y] and its mirror image across the middle column. */
    private fun MatrixCanvas.both(x: Int, y: Int) {
        light(x, y)
        light(size - 1 - x, y)
    }

    /** Where [q] (0..1) is among [n] steps: 0 until it moves, [n] at the end. */
    private fun step(q: Double, n: Int) = (q * n).roundToInt()

    /** [v] rounded the same way on both sides of 0, so mirrored points stay mirrored. */
    private fun even(v: Double) = (abs(v) + 1e-6).roundToInt() * sign(v).toInt()

    /** The small cross a light ends on. */
    private fun MatrixCanvas.spark() {
        light(mid, mid)
        both(mid - 1, mid)
        light(mid, mid - 1)
        light(mid, mid + 1)
    }

    /** The outline from the top clockwise, from [from] to [to] (turns). */
    private fun MatrixCanvas.rimArc(from: Double, to: Double) {
        for ((x, y) in circlePath()) if (turnsAt(x, y) in from..to - 1e-3) light(x, y)
    }

    /** The blades [pose] steps open (0 = shut, [OPEN] = gone): [n] edges inside the rim, turning half a blade a step as they draw back. */
    private fun MatrixCanvas.shutter(pose: Int, n: Int, m: MomentFrame) {
        rim()
        ball(size - 4, m.shade(SHADE))
        if (pose >= OPEN) return
        for (i in 0 until n) {
            val a = 2 * PI * (i + 0.5 * pose) / n
            line(mid + even(pose * sin(a)), mid - even(pose * cos(a)), mid + even(4 * sin(a)), mid - even(4 * cos(a)))
        }
    }

    private const val OPEN = 5

    /** A padlock, its shackle [lift] LEDs up (0..2) and its left leg [cut] LEDs short. */
    private fun MatrixCanvas.lock(lift: Int, cut: Int, m: MomentFrame) {
        val top = 3 - lift
        rect(2, 7, 9, 5)
        if (m.flag("keyhole")) cut(mid, 8, h = 2)
        rect(4, top, 5, 1)
        for (y in top + 1..6) {
            light(9, y)
            if (y <= 6 - cut) light(3, y)
        }
        rim(m.shade(SHADE))
    }

    /** The horizon, and a sun [d] LEDs wide at height [cy] behind it. */
    private fun MatrixCanvas.sea(d: Int, cy: Int, m: MomentFrame) {
        ball(d, cy = cy)
        cut(0, HORIZON - 1, size, size)
        rect(1, HORIZON, 11, 1)
        rect(2, HORIZON + 1, 9, 1, m.shade(SHADE))
    }

    private const val HORIZON = 10

    /** An almond eye around row [cy]: [open] 3 (wide) to 1 (a slit), 0 = asleep, lashes down; the pupil [look] LEDs aside. */
    private fun MatrixCanvas.eye(open: Int, look: Int, cy: Int) {
        icon(EYES[open], cy = cy)
        if (open == 2) rect(mid - 1 + look, cy, 3, 1)
        if (open == 3) rect(mid - 1 + look, cy - 1, 3, 3)
    }

    private val EYES = listOf(
        art("""
            .............
            .............
            .............
            #...........#
            .##.......##.
            ...#######...
            ..#...#...#.."""),
        art("""
            ..#########..
            ##.........##
            ..#########.."""),
        art("""
            ...#######...
            .##.......##.
            #...........#
            .##.......##.
            ...#######..."""),
        art("""
            ....#####....
            ..##.....##..
            .#.........#.
            #...........#
            .#.........#.
            ..##.....##..
            ....#####...."""),
    )

    // ------------------------------------------------------------------ unlock

    fun shutterOpen(c: MatrixCanvas, t: Long, m: MomentFrame) =
        c.shutter(step(smooth(window(t, 250, 1450)), OPEN), m.num("blades", 6f).toInt(), m)

    fun padlockOpen(c: MatrixCanvas, t: Long, m: MomentFrame) =
        c.lock(step(window(t, 350, 650), 2), step(window(t, 700, 1000), 3), m)

    fun keyhole(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.icon(KEYHOLE)
        // The key's slot turns a quarter round and back as the light gets out.
        val turn = when (t) { in 550..1350 -> 2; in 400..1500 -> 1; else -> 0 }
        for (i in -1..1) c.cut(c.mid + if (turn == 0) 0 else i, 4 + if (turn == 2) 0 else -i, 1, 1)
        c.ball(9, m.shade(SHADE))
        if (!m.flag("flood") || t < 1000) return
        // Ramped, so the ring doesn't flash on.
        c.rim((FULL * window(t, 1000, 1300).pow(2)).roundToInt())
    }

    private val KEYHOLE = art("""
        ..###..
        .#####.
        .#####.
        .#####.
        ..###..
        ..###..
        ..###..
        .#####.
        .#####.""")

    fun sunrise(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.sea(5, 12 - step(easeOut(window(t, 0, 1200)), 7), m)
        val len = step(window(t, 1000, 1400), 2)
        val n = m.num("rays", 8f).toInt()
        for (i in 0..n / 2) {
            val a = 2 * PI * i / n
            // Many rays are dots, so they stay apart; fewer flicker, long and short in turn.
            val long = n <= 9 && (t < 1500 || (i + t / 300) % 2 == 0L)
            for (k in 0 until if (long) len else minOf(len, 1)) {
                val r = (if (n > 9) 4.5 else 4.0) + k / maxOf(abs(sin(a)), abs(cos(a)))
                val y = 5 - even(r * cos(a))
                if (y < HORIZON - 1) for (side in listOf(-1, 1)) c.light(c.mid + side * even(r * sin(a)), y)
            }
        }
    }

    fun lotus(c: MatrixCanvas, t: Long, m: MomentFrame) {
        // The bud is the middle alone, low; it grows, then the petals fan out from it.
        val low = 3 - step(easeOut(window(t, 100, 600)), 3)
        val reach = 1 + step(smooth(window(t, 450, 1500)), 5)
        LOTUS[m.num("petals", 5f).toInt().coerceIn(3, 7) - 3].forEachIndexed { y, row ->
            row.forEachIndexed { x, ch -> if (ch == '#' && abs(x - c.mid) <= reach && (y < 8 || reach > 2)) c.light(x, y + 1 + low) }
        }
        c.rim(m.shade(SHADE))
    }

    /** The open flower with 3 to 7 petals. */
    private val LOTUS = listOf(
        art("""
            ......#......
            .....###.....
            .....###.....
            ##...###...##
            ####.###.####
            .###.###.###.
            .####.#.####.
            ..###.#.###..
            ...###.###...
            .....###....."""),
        art("""
            ...#.....#...
            ...##...##...
            ...###.###...
            ...###.###...
            #...##.##...#
            ##..##.##..##
            ###..#.#..###
            .###.....###.
            ..####.####..
            ....##.##...."""),
        art("""
            ......#......
            .....###.....
            .#...###...#.
            .##..###..##.
            .###.###.###.
            ..##.###.##..
            #..#..#..#..#
            ##..#.#.#..##
            .##.......##.
            ..###...###..
            ....#####...."""),
        art("""
            .....#.#.....
            ....##.##....
            .#..##.##..#.
            .##.##.##.##.
            ..#.##.##.#..
            ..##.#.#.##..
            #..#.#.#.#..#
            ##..#...#..##
            .##.......##.
            ..###...###..
            ....#####...."""),
        art("""
            ......#......
            ...#..#..#...
            ...##.#.##...
            .#..#.#.#..#.
            .##.#.#.#.##.
            ..#.#.#.#.#..
            #.##.#.#.##.#
            ##.#.....#.##
            .#..#...#..#.
            .###.....###.
            ...#######..."""),
    )

    fun curtainOpen(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val gap = 1 + step(smooth(window(t, 300, 1400)), 5)
        val upDown = m.num("direction") >= 0.5f
        fun light(along: Int, across: Int, b: Int = FULL) = if (upDown) c.light(across, along, b) else c.light(along, across, b)
        for (y in 0 until c.size) {
            for (k in gap..c.mid step 2) { light(c.mid - k, y); light(c.mid + k, y) }
            for (k in gap + 1..c.mid step 2) { light(c.mid - k, y, m.shade(SHADE)); light(c.mid + k, y, m.shade(SHADE)) }
        }
        // The ring behind, as far as the curtains show it.
        if (gap < 3) return
        c.circle(7)
        c.light(c.mid, c.mid)
        if (gap < 5) for (k in listOf(-3, 3)) if (upDown) c.cut(0, c.mid + k, w = c.size) else c.cut(c.mid + k, 0, h = c.size)
        if (gap == 3) for (y in 0 until c.size) { light(c.mid - 3, y); light(c.mid + 3, y) }
    }

    fun boot(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val wanted = m.num("dots", 24f).toInt()
        val n = if (wanted <= 24) 9 + (wanted - 12) / 3 else 13 + (wanted - 24) / 2
        for (i in 0 until n) if (t >= 100L + i * 1100L / n) c.light(c.mid + SPIRAL[i].first, c.mid + SPIRAL[i].second)
        c.rimArc(0.0, easeOut(window(t, 1300, 1900)))
        c.rim(m.shade(SHADE))
    }

    /** Dots two LEDs apart, from the middle outward and round each ring clockwise. */
    private val SPIRAL: List<Pair<Int, Int>> = (-4..4 step 2).flatMap { y -> (-4..4 step 2).map { x -> x to y } }
        .filter { (x, y) -> x * x + y * y <= 20 }
        .sortedWith(compareBy({ (x, y) -> x * x + y * y }, { (x, y) -> (atan2(x.toDouble(), -y.toDouble()) + 2 * PI) % (2 * PI) }))

    fun waveHello(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val q = window(t, 200, 1800)
        val lean = 2.0 * sin(2 * PI * m.num("waves", 2f) * q)
        // The arm stays, the hand sways, the fingertips a little more.
        HAND.forEachIndexed { i, row -> c.sprite(listOf(row), 2 + even(lean * (if (i < 3) 1.0 else if (i < 9) 0.5 else 0.0)), 1 + i) }
        c.rim(m.shade(SHADE))
    }

    private val HAND = art("""
        ..#.#....
        #.#.#.#..
        #.#.#.#..
        #.#.#.#..
        #.#.#.#.#
        #######.#
        #########
        ########.
        .######..
        ..####...
        ..####...""")

    fun wakeEye(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val shut = m.flag("blink") && t in 1700..1950
        val open = if (shut) (if (t in 1760..1890) 0 else 1) else step(window(t, 150, 750), 3)
        c.eye(open, if (shut) 0 else even(2.4 * sin(2 * PI * window(t, 800, 1700))), c.mid)
        c.rim(m.shade(SHADE))
    }

    fun powerOn(c: MatrixCanvas, t: Long, m: MomentFrame) {
        if (!m.flag("ring")) return c.power(easeOut(window(t, 100, 800)), step(window(t, 600, 900), 4), m)
        // The ring closes in from the edge and becomes the symbol's own.
        val d = 13 - 2 * step(smooth(window(t, 250, 950)), 2)
        if (d > 9 || t < 950) c.circle(d) else c.power(1.0, step(window(t, 950, 1250), 4), m)
    }

    /** The power symbol: its arc drawn up both sides from the bottom as far as [arc] (0..1), its line [line] LEDs long (0..4). */
    private fun MatrixCanvas.power(arc: Double, line: Int, m: MomentFrame) {
        val s = SmallSprites.POWER
        val half = s.size / 2
        s.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                val dx = x - half
                val dy = y - half
                val lit = if (dx == 0 && y < 4) y >= 4 - line else arc > 0 && 1 - abs(atan2(dx.toDouble(), -dy.toDouble())) / PI <= arc
                if (ch == '#' && lit) light(mid + dx, mid + dy)
            }
        }
        ball(5, m.shade(SHADE), cy = mid + 1)
    }

    // ------------------------------------------------------------------ lock

    fun shutterClose(c: MatrixCanvas, t: Long, m: MomentFrame) =
        c.shutter(OPEN - step(smooth(window(t, 100, 1000)), OPEN), m.num("blades", 6f).toInt(), m)

    fun padlockSnap(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.lock(2 - step(window(t, 750, 900), 2), 3 - step(window(t, 250, 650), 3), m)
        // The click.
        if (t in 900..1200) { c.both(1, 5); c.both(0, 4) }
    }

    fun sunset(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.sea(7, 5 + step(smooth(window(t, 100, 1400)), 7), m)
        if (m.flag("stars")) DUSK.forEachIndexed { i, (x, y) -> if (t > 1300 + i * 130L) c.light(x, y) }
    }

    private val DUSK = listOf(3 to 2, 9 to 4, 6 to 6, 1 to 6, 7 to 1, 11 to 7)

    fun tvOff(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val lines = 3 - step(smooth(window(t, 250, 700)), 3)
        val w = 6 - step(window(t, 700, 1000), 6)
        if (w > 0) for (k in -lines..lines) c.rect(c.mid - w, c.mid + 2 * k, 2 * w + 1, 1)
        if (m.flag("dot") && t >= 950) c.spark()
        c.rim(m.shade(SHADE))
    }

    fun goodnight(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.icon(SmallSprites.MOON, 5, 7)
        c.ball(9, m.shade(SHADE), 5, 7)
        val n = m.num("stars", 6f).toInt()
        for (i in 0 until n) if (t < 900 + i * 1100L / n) c.light(NIGHT[i].first, NIGHT[i].second)
    }

    private val NIGHT = listOf(9 to 2, 7 to 6, 2 to 2, 11 to 5, 6 to 1, 11 to 9, 0 to 4, 9 to 4)

    fun sleepyEye(c: MatrixCanvas, t: Long, m: MomentFrame) {
        // Heavy, a last flicker of effort, then shut.
        val open = when {
            t < 400 -> 3
            t < 600 -> 2
            t < 850 -> 3
            t < 1050 -> 2
            t < 1250 -> 1
            else -> 0
        }
        c.eye(open, 0, 8)
        if (m.flag("zzz")) {
            if (t > 1400) c.sprite(Z, 2, if (t < 1900) 4 else 3)
            if (t > 1650) c.sprite(Z, 7, if (t < 2100) 2 else 1)
        }
        c.rim(m.shade(SHADE))
    }

    private val Z = art("""
        ####
        ..#.
        .#..
        ####""")

    fun spiralIn(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val arms = m.num("arms", 3f).toInt()
        val s = (t / 100).toInt()
        // A whirl of dotted arms, drawn in from the edge as it turns.
        val reach = 6 - (s - 3).coerceAtLeast(0) / 2
        for (a in 0 until arms) for (r in 1..reach) {
            val at = 2 * PI * (a.toDouble() / arms + s / 16.0 - r * 0.045)
            c.light(c.mid + even(r * sin(at)), c.mid - even(r * cos(at)))
        }
        if (reach > 1) c.light(c.mid, c.mid) else c.spark()
        c.rim(m.shade(SHADE))
    }

    fun fold(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val start = if (m.flag("crease")) 350L else 0L
        val top = 1 - step(smooth(window(t, start, start + 400)), 3) / 3.0
        val left = 1 - step(smooth(window(t, start + 450, start + 800)), 3) / 3.0
        val r = 5.5 - 2 * step(window(t, start + 850, start + 1150), 3)
        fun inside(x: Int, y: Int): Boolean {
            val kx = if (x < 0) left else 1.0
            val ky = if (y < 0) top else 1.0
            return kx > 0.1 && ky > 0.1 && hypot(x / kx, y / ky) <= r
        }
        for (y in -6..6) for (x in -6..6) if (inside(x, y)) {
            val edge = !inside(x - 1, y) || !inside(x + 1, y) || !inside(x, y - 1) || !inside(x, y + 1)
            c.light(c.mid + x, c.mid + y, if (edge || y == 0 && start > 0 && top > 0) FULL else m.shade(SHADE))
        }
        if (r < 1) c.spark()
    }

    fun shield(c: MatrixCanvas, t: Long, m: MomentFrame) {
        for (i in 0 until step(easeOut(window(t, 0, 900)), SHIELD.size).coerceAtLeast(3)) c.both(SHIELD[i].first, SHIELD[i].second)
        if (m.flag("check")) for (i in 0 until step(window(t, 900, 1350), CHECK.size)) c.light(CHECK[i].first, CHECK[i].second)
        c.ball(7, m.shade(SHADE), cy = 5)
    }

    /** The shield's left half from the top's middle to its point; the check mark in writing order. */
    private val SHIELD = listOf(6 to 1, 5 to 1, 4 to 1, 3 to 1, 2 to 1, 2 to 2, 2 to 3, 2 to 4, 2 to 5, 2 to 6, 2 to 7, 3 to 8, 4 to 9, 5 to 10, 6 to 11)
    private val CHECK = listOf(4 to 5, 5 to 6, 6 to 5, 7 to 4, 8 to 3)

    fun powerDown(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val ring = m.flag("ring")
        // The symbol's own ring opens out to the edge; without it the symbol unwinds.
        if (ring && t >= 650) c.circle(9 + 2 * step(smooth(window(t, 650, 1250)), 2), (FULL * (1 - window(t, 1200, 1400))).roundToInt())
        else c.power(if (ring) 1.0 else 1 - smooth(window(t, 300, 1100)), 4 - step(if (ring) window(t, 250, 600) else window(t, 950, 1250), 4), m)
        if (t >= if (ring) 650 else 1150) c.light(c.mid, c.mid)
    }
}
