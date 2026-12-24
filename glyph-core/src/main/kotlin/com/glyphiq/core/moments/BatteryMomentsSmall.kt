package com.glyphiq.core.moments

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.insideStar
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.window
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The [BatteryMoments] drawn for a 13×13 matrix: there is no room for a picture and its number
 * at once, so the picture fills the matrix first and the level follows in large digits ([turns]).
 */
internal object BatteryMomentsSmall {
    private const val FULL = 255
    /** When the picture gives way to the number, in each pass. */
    private const val NUMBER_AT = 2200L

    /** The middle column and row. */
    private const val mid = 6

    private fun level(m: MomentFrame) = BatteryMoments.level(m)
    private fun fill(m: MomentFrame) = BatteryMoments.fill(m)

    /** [picture], then the level (when shown) for the rest of each pass: one fades out before the other comes in. */
    private fun turns(c: MatrixCanvas, t: Long, m: MomentFrame, number: (Int) -> Unit = { number(c, m, it) }, picture: () -> Unit) {
        val p = t % BatteryMoments.PASS
        if (BatteryMoments.shows(m) && p >= NUMBER_AT) return number((FULL * window(p, NUMBER_AT, NUMBER_AT + 200)).roundToInt())
        picture()
        if (!BatteryMoments.shows(m)) return
        if (t >= BatteryMoments.PASS) c.scale(window(p, 0, 450)) // a full sea comes back gently
        c.scale(1 - window(p, NUMBER_AT - 130, NUMBER_AT))
    }

    /** The level in digits 7 LEDs tall. */
    private fun number(c: MatrixCanvas, m: MomentFrame, b: Int) {
        if (level(m) < 100) return SlimDigits.draw(c, level(m).toString(), 3, b)
        c.line(1, 3, 1, 9, b)
        SlimDigits.draw(c, "00", 3, b, cx = 7.0)
    }

    /** The level in small digits inside a ring lit up to [to] (turns); 100 needs the whole width, so no ring. */
    private fun ringed(c: MatrixCanvas, m: MomentFrame, b: Int, to: Double) {
        if (level(m) == 100) return number(c, m, b)
        rimArc(c, to, b, m.shade(b / 5))
        c.textCentered(level(m).toString(), 4, b)
    }

    /** The matrix's edge lit from 12 o'clock clockwise up to [to] (turns), the rest at [rest]. */
    private fun rimArc(c: MatrixCanvas, to: Double, b: Int, rest: Int = 0) {
        c.rim(rest)
        for ((x, y) in c.circlePath()) if (c.turnsAt(x, y) < to) c.light(x, y, b)
    }

    private fun MatrixCanvas.dots(vararg at: Pair<Int, Int>, b: Int = FULL) = at.forEach { (x, y) -> light(x, y, b) }

    /** Which of a motion's held poses it is in: a new one every [ms]. */
    private fun pose(t: Long, ms: Long) = (t / ms).toInt()

    // ------------------------------------------------------------------ plugging in

    private val SOCKET = art("""
        #######
        ##.#.##
        ##.#.##""")
    private val PLUG = art("""
        ..#.#..
        ..#.#..
        ..#.#..
        ..#.#..
        #######
        #######
        .#####.""")

    fun plug(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val p = t % BatteryMoments.PASS
        if (p < 1450) {
            val top = 2 + ((1 - easeOut(window(p, 0, 700))) * 6).roundToInt()
            c.sprite(SOCKET, 3, 1)
            c.sprite(PLUG, 3, top)
            c.line(mid, top + 7, mid, 12)
            if (m.flag("spark") && p in 720..1320) when (pose(p - 720, 150)) {
                0, 2 -> c.dots(3 to 5, 9 to 5)
                1, 3 -> c.dots(1 to 3, 1 to 5, 1 to 7, 11 to 3, 11 to 5, 11 to 7)
            }
            c.scale(1 - window(p, 1300, 1450))
            return
        }
        val b = (FULL * window(p, 1450, 1650)).roundToInt()
        val to = fill(m) * easeOut(window(p, 1450, 2500))
        if (BatteryMoments.shows(m) && (level(m) < 100 || p > 2500)) return ringed(c, m, b, to)
        rimArc(c, to, b, m.shade(b / 5))
        c.icon(SmallSprites.BOLT, brightness = b)
    }

    fun sprout(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val full = 5 + 5 * fill(m)
        val h = (full * easeOut(window(t, 0, 1500))).roundToInt()
        c.line(4, 12, 8, 12)
        c.line(3, 11, 9, 11, m.shade(80))
        c.line(mid, 11, mid, 11 - h)
        // Leaves left and right in turn, spread below the bud.
        val n = m.num("leaves", 4f).toInt()
        val highest = full.roundToInt() - 3
        for (i in 0 until n) {
            val rise = 1 + (i * maxOf(1.0, (highest - 1.0) / (n - 1))).roundToInt()
            val side = if (i % 2 == 0) 1 else -1
            if (rise > highest) break
            if (h > rise) c.light(mid + side, 11 - rise)
            if (h > rise + 1) c.light(mid + 2 * side, 10 - rise)
        }
        // The bud nods from side to side.
        val sway = (1.2 * sin(t / 420.0)).roundToInt()
        fun at(rise: Int) = mid + if (rise >= h) sway else 0
        if (h >= full.roundToInt() && t > 1500) c.dots(at(h) to 11 - h, at(h) - 1 to 11 - h, at(h) + 1 to 11 - h, at(h) to 10 - h)
    }

    /** A spark's height along its way between the poles, one pattern per flash. */
    private val ARCS = listOf(
        listOf(0, 1, 1, 0, -1, -1, 0), listOf(0, -1, 0, 1, 1, 0, 0), listOf(0, 0, -1, -1, 0, 1, 0), listOf(0, 1, 0, -1, 0, 1, 0),
    )

    fun coil(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        for (x in listOf(1, 10)) for (y in 2..8) c.dots(x to y, x + 1 to y)
        val n = m.num("arcs", 2f).toInt()
        val step = pose(t, 150)
        if (t > 300 && hash01(step, 0, 0x51) > 0.2) {
            val arc = ARCS[(hash01(step, 1, 0x51) * ARCS.size).toInt().coerceAtMost(ARCS.size - 1)]
            val rows = when (n) { 1 -> listOf(5); 2 -> listOf(3, 7); else -> listOf(2, 5, 8) }
            for (y in rows) arc.forEachIndexed { i, dy -> c.light(3 + i, y + if (n == 3 && y != 5) 0 else dy) }
        }
        val lit = (9 * fill(m) * easeOut(window(t, 300, 1600))).roundToInt()
        for (x in 0 until 9) for (y in 10..11) c.light(2 + x, y, if (x < lit) FULL else m.shade(60))
    }

    fun tide(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val top = 12.5 - 10.5 * fill(m) * easeOut(window(t, 0, 1500))
        val amp = 0.3 + m.num("waves", 1.5f) * 0.6
        fun wave(x: Int) = sin(x * 0.8 + t / 210.0)
        for (x in 0 until c.size) {
            val y = (top + amp * wave(x)).roundToInt()
            for (v in y..12) c.light(x, v)
            c.light(x, (top - 1.5 - amp * sin(x * 0.8 - t / 260.0)).roundToInt(), m.shade(80))
            if (m.flag("foam") && top < 10 && wave(x) < -0.9) c.light(x, y - 2)
        }
    }

    // ------------------------------------------------------------------ low battery

    fun fuel(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val at = 1 - (1 - fill(m)) * easeOut(window(t, 0, 1300)) + if (m.flag("wobble")) 0.05 * sin(t / 110.0) else 0.0
        // The dial: whole up to the needle, dotted from there to F.
        for ((x, y) in c.circlePath()) if (y <= mid) {
            val here = (c.turnsAt(x, y) + 0.25) % 1.0 * 2
            c.light(x, y, if (here <= at + 0.02 || (x + y) % 2 == 0) FULL else m.shade(70))
        }
        val (nx, ny) = c.pointAt(4.2, (at.coerceIn(0.0, 1.0) - 0.5) / 2)
        c.line(mid, mid, nx.roundToInt(), ny.roundToInt())
        c.textCentered("E", 8)
    }

    private val TULIP = art("""
        #.#.#
        #####
        #####
        .###.""")
    private val TULIP_SIDE = art("""
        .###
        ###.
        ####
        ###.
        .###""")
    private val TULIP_DOWN = TULIP.reversed()

    fun wilt(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        c.line(3, 12, 9, 12, m.shade(70))
        c.dots(3 to 8, 2 to 7) // the leaf
        when {
            t < 450 -> { c.line(4, 5, 4, 11); c.sprite(TULIP, 2, 1) }
            t < 850 -> { c.line(4, 6, 4, 11); c.light(5, 5); c.sprite(TULIP, 4, 1) }
            t < 1250 -> { c.line(4, 5, 4, 11); c.light(5, 4); c.sprite(TULIP_SIDE, 6, 2) }
            else -> {
                c.line(4, 4, 4, 11)
                c.line(5, 3, 7, 3)
                c.light(8, 4)
                c.sprite(TULIP_DOWN, 6, 5)
                if (m.flag("petal") && t > 1450) {
                    val q = window(t, 1450, 2100)
                    c.cut(10, 8)
                    val y = 8 + (3 * q).roundToInt()
                    c.light(if (y == 9) 11 else 10, y)
                }
            }
        }
    }

    private val FLAMES = listOf(
        art("""
            .#.
            .#.
            ###
            ###
            .#."""),
        art("""
            #..
            ##.
            ###
            ###
            .#."""),
        art("""
            ..#
            .##
            ###
            ###
            .#."""),
        art("""
            ...
            .#.
            .#.
            ###
            .#."""),
    )

    fun candle(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val left = 1.6 + 3.2 * fill(m)
        val h = (left + (5 - left) * (1 - smooth(window(t, 200, 1500)))).roundToInt()
        for (y in 11 - h..10) c.line(4, y, 8, y)
        c.line(2, 11, 10, 11)
        val step = pose(t, 120)
        val flame = if (hash01(step, 1, 0x77) < 0.8 * m.num("flicker", 0.6f)) FLAMES[1 + step % 3] else FLAMES[0]
        c.sprite(flame, 5, 5 - h)
        c.ball(7, m.shade(50), cy = 7 - h)
    }

    fun dusk(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val low = 9 - (3 * fill(m)).roundToInt()
        val cy = (5 + (low - 5) * easeOut(window(t, 0, 1700))).roundToInt()
        c.ball(7, cy = cy)
        if (m.flag("rays")) {
            // The straight and the slanted rays reach out in turn.
            val long = pose(t, 450) % 2
            c.light(mid, cy - 5)
            c.dots(2 to cy - 4, 10 to cy - 4, 1 to cy, 11 to cy)
            if (long == 0) c.light(mid, cy - 6) else c.dots(1 to cy - 5, 11 to cy - 5)
        }
        c.cut(0, 8, 13, 5)
        c.line(0, 8, 12, 8)
        val drift = pose(t, 450) % 2
        c.line(3 + drift, 10, 8 + drift, 10)
        c.line(6 - drift, 12, 7 - drift, 12)
        for (y in listOf(9, 11)) c.line(1, y, 11, y, m.shade(45))
    }

    private val HEART = art("""
        ..##...##..
        .#..#.#..#.
        #....#....#
        #.........#
        #.........#
        .#.......#.
        ..#.....#..
        ...#...#...
        ....#.#....
        .....#.....""")

    fun heart(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val top = 1
        c.sprite(HEART, 1, top)
        val left = 1 - (1 - fill(m)) * easeOut(window(t, 0, 1500))
        val rows = ceil(8 * left).toInt().coerceIn(0, 8)
        for (r in 1..8) {
            val from = HEART[r].indexOf('#')
            val gap = if (r <= 2) 5 else -1 // the dip between the two lobes
            for (x in from + 1 until HEART[r].lastIndexOf('#')) if (!(r == 1 && x == gap)) c.light(1 + x, top + r, if (r > 8 - rows) FULL else m.shade(60))
        }
        if (m.flag("beat")) {
            val p = (t % 1100).toDouble()
            fun beat(at: Double) = sin(PI * ((p - at) / 260).coerceIn(0.0, 1.0))
            c.scale(0.45 + 0.55 * maxOf(beat(0.0), 0.8 * beat(320.0)))
        }
    }

    fun sleepy(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        c.rim()
        c.dots(2 to 7, 3 to 7, 9 to 7, 10 to 7)
        c.dots(2 to 9, 10 to 9, b = m.shade(80))
        if (t % 2200 in 700..1700) c.sprite(YAWN, 5, 8) else c.line(5, 9, 7, 9)
        if (m.flag("zzz")) {
            // They drift out over the top right of the face, whose outline makes room.
            c.cut(6, 0, 7, 6)
            val p = t % 1100
            val q = sin(PI * window(p, 0, 1100))
            if (p < 450) c.sprite(SMALL_Z, 7, 1, (FULL * minOf(1.0, 3 * q)).roundToInt()) else c.text("Z", 8, 1, (FULL * minOf(1.0, 3 * q)).roundToInt())
        }
    }

    private val YAWN = listOf("###", "#.#", "###")
    private val SMALL_Z = listOf("##", ".#", "#.", "##")

    private val GLASS = art("""
        .#########.
        #.........#
        .#.......#.
        ..#.....#..
        ...#...#...
        ....#.#....
        ...#...#...
        ..#.....#..
        .#.......#.
        #.........#
        .#########.""")
    /** The rows of sand a bulb holds, from the neck out. */
    private val SAND = listOf(3, 5, 7, 9)

    fun lastSand(c: MatrixCanvas, t: Long, m: MomentFrame) {
        if (m.flag("glass")) c.sprite(GLASS, 1, 1)
        val left = fill(m) + (1 - fill(m)) * 0.35 * (1 - window(t, 0, 2400))
        val top = maxOf(if (level(m) > 0) 1 else 0, (SAND.sum() * left).roundToInt())
        fun pour(grains: Int, order: IntProgression, y: (Int) -> Int) {
            var rest = grains
            for (i in order) {
                val w = minOf(rest, SAND[i])
                if (w > 0) ((w - 1) / 2).let { c.line(mid - it, y(i), mid + it, y(i)) } // whole and centred
                rest -= w
            }
        }
        pour(top, SAND.indices) { 5 - it }
        pour(SAND.sum() - top, SAND.indices.reversed()) { 7 + it }
        // Grains fall through the neck on to the pile.
        for (y in 6..10) c.light(mid, y, if ((y + 30 - pose(t, 110)) % 3 == 0) FULL else m.shade(80))
    }

    private val BULB = art("""
        ..#####..
        .#.....#.
        #.......#
        #.......#
        #.......#
        #.......#
        .#.....#.
        ..#...#..
        ..#...#..
        ..#####..
        .........
        ..#####..
        ...###...""")

    fun bulb(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.sprite(BULB, 2, 0)
        val off = m.flag("flicker") && hash01(pose(t, 120), 3, 0x99) < 0.12 + 0.25 * (1 - fill(m))
        if (!off) { c.line(5, 3, 5, 6); c.line(7, 3, 7, 6); c.light(mid, 4) }
        c.ball(7, m.shade((40 + 180 * fill(m)).roundToInt()), cy = 4)
    }

    /** A warning sign [h] rows tall, two rows a step, with its mark cut out. */
    private fun sign(c: MatrixCanvas, top: Int, widths: List<Int>, mark: List<Int>) {
        widths.forEachIndexed { i, half -> c.line(mid - half, top + i, mid + half, top + i) }
        for (r in mark) c.cut(mid, top + r)
    }

    fun warning(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val shown = 1 - (1 - fill(m)) * easeOut(window(t, 0, 1400))
        val ring = m.flag("ring")
        turns(c, t, m, { if (ring) ringed(c, m, it, shown) else number(c, m, it) }) {
            if (ring) sign(c, 2, listOf(0, 1, 1, 2, 2, 3, 3, 4), listOf(2, 3, 4, 6))
            else sign(c, 1, listOf(0, 1, 1, 2, 2, 3, 3, 4, 4, 5), listOf(3, 4, 5, 6, 8))
            c.scale(0.4 + 0.6 * breathe(t + 400, 1100))
            if (ring) rimArc(c, shown, FULL, m.shade(60))
        }
    }

    // ------------------------------------------------------------------ charged

    fun moon(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        // The lit side's inner edge: from bulging right (a crescent) to the left limb (full).
        val k = cos(PI * (0.25 + 0.75 * smooth(window(t, 0, 1600))))
        for (y in -4..4) for (x in -4..4) if (hypot(x.toDouble(), y.toDouble()) <= 4.5) {
            c.light(mid + x, mid + y, if (x >= k * sqrt(20.25 - y * y) - 0.3) FULL else m.shade(60))
        }
        if (m.flag("stars")) STARS.forEachIndexed { i, (x, y) -> if (breathe(t + i * 370L, 1300) > 0.35) c.light(x, y) }
    }

    private val STARS = listOf(1 to 3, 10 to 1, 11 to 10, 2 to 10, 0 to 6)

    private val CUP = art("""
        #.....#..
        #.....###
        #.....#.#
        #.....#.#
        #.....###
        #.....#..
        .#####...""")

    fun cup(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        c.sprite(CUP, 2, 5)
        val full = (6 * easeOut(window(t, 0, 1300))).roundToInt()
        for (y in 5..10) c.line(3, y, 7, y, if (y > 10 - full) FULL else m.shade(60))
        if (m.flag("steam") && t > 1000) {
            val bend = pose(t, 260)
            for (x in listOf(3, 6)) for (i in 0 until minOf(3, pose(t - 1000, 150) + 1)) c.light(x + (bend + i) % 2, 3 - i)
        }
    }

    private val ROCKET = art("""
        ...#...
        ..###..
        ..#.#..
        ..###..
        ..###..
        .#####.
        ##.#.##""")

    fun rocket(c: MatrixCanvas, t: Long, m: MomentFrame) {
        // It climbs off its pad, then hangs in view while stars and smoke stream past; with a number to show, it leaves.
        turns(c, t % BatteryMoments.PASS, m) {
            val p = t % BatteryMoments.PASS
            val leaves = if (BatteryMoments.shows(m)) window(p, 1750, 2200).let { it * it } * 9 else 0.0
            val top = (4 - 4 * smooth(window(p, 800, 1300)) - leaves).roundToInt()
            val pad = (12 + 8 * window(p, 800, 1100)).roundToInt()
            c.line(4, pad, 8, pad)
            if (p > 1100) for ((i, from) in listOf(0, 7, 11, 17).withIndex()) {
                val y = (p / 45 + from).toInt() % 22 - 3
                val x = if (i % 2 == 0) 1 else 11
                c.dots(x to y, x to y + 1)
            }
            c.sprite(ROCKET, 3, top)
            if (p > 350) {
                val long = pose(p, 90) % 2
                c.line(mid, top + 7, mid, top + 7 + long)
            }
            if (m.flag("trail") && p > 600) {
                // Puffs roll out over the pad, then trail behind.
                val step = pose(p, 80)
                if (p < 1000) c.dots(3 - step % 2 to 11, 9 + step % 2 to 11)
                else for (y in top + 10..12) when ((y + 60 - step) % 4) { 0 -> c.light(5, y); 2 -> c.light(7, y) }
            }
            c.ball(5, m.shade(70), cy = top + 9)
        }
    }

    private val CHECK = listOf(3 to 6, 4 to 7, 5 to 8, 6 to 7, 7 to 6, 8 to 5, 9 to 4)

    fun check(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val ring = m.flag("ring")
        turns(c, t, m, { if (ring) ringed(c, m, it, 1.0) else number(c, m, it) }) {
            if (ring) rimArc(c, easeOut(window(t, 0, 800)), FULL)
            c.ball(9, m.shade(40))
            for ((x, y) in CHECK.take((CHECK.size * window(t, 700, 1200)).roundToInt())) c.dots(x to y, x to y + 1)
            if (!ring && t < 700) c.dots(3 to 6, 3 to 7)
        }
    }

    fun bloom(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val n = m.num("petals", 6f).toInt()
        val open = easeOut(window(t, 0, 1200))
        val turn = pose(t, 500) % 2 / (2.0 * n)
        val end = 2.2 + 4.3 * open
        for (y in 0 until c.size) for (x in 0 until c.size) {
            val r = hypot((x - mid).toDouble(), (y - mid).toDouble())
            if (r <= 1.0) c.light(x, y)
            if (r < 2.2) c.light(x, y, m.shade(80))
            if (r < 2.2 || r > end) continue
            // How far beside the nearest petal's middle; petals widen, then close to a round tip.
            val k = (c.turnsAt(x, y) - turn) * n
            val beside = abs(k - k.roundToInt()) / n * 2 * PI * r
            if (beside <= 1.25 * sqrt((1 - ((r - 4.4) / 2.6).let { it * it }).coerceAtLeast(0.05))) c.light(x, y)
        }
    }

    fun noon(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val n = m.num("rays", 8f).toInt()
        val open = window(t, 0, 900)
        val step = pose(t, 450)
        c.ball(5)
        c.ball(7, m.shade(70))
        for (i in 0 until n) {
            val reach = if ((i + step) % 2 == 0) 6 else 5
            for (r in 4..reach) if (r - 4 < 3 * open && (n <= 8 || r > 4)) {
                val (x, y) = c.pointAt(r.toDouble(), i.toDouble() / n)
                c.light(x.roundToInt(), y.roundToInt())
            }
        }
    }

    fun smile(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        c.rim()
        val shut = t % 1700 in 1350..1600
        for (x in listOf(4, 8)) if (shut && (x == 8 || !m.flag("wink"))) c.line(x - 1, 5, x + 1, 5) else c.line(x, 4, x, 5)
        c.line(5, 9, 7, 9)
        if (t > 350) c.dots(4 to 8, 8 to 8)
        if (t > 550) c.dots(3 to 7, 9 to 7)
        c.dots(2 to 6, 10 to 6, b = m.shade(70))
    }

    fun starburst(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        val n = m.num("points", 5f).toInt()
        val r = 5.7 * easeOut(window(t, 0, 600))
        for (y in 0 until c.size) for (x in 0 until c.size) if (insideStar(x.toDouble(), y.toDouble(), c.center, c.center, r, n)) c.light(x, y)
        c.ball(9, m.shade(80))
        // Between the points, rays shoot out again and again.
        val p = (t - 500) % 800
        if (t > 500 && p < 480) for (i in 0 until n) {
            for (r2 in listOf(5.4, 6.4).drop((p / 240).toInt())) {
                val (x, y) = c.pointAt(r2, (i + 0.5) / n)
                c.light(x.roundToInt(), y.roundToInt())
            }
        }
    }

    private val TROPHY = art("""
        ..#######..
        ###########
        #.#######.#
        #.#######.#
        .#########.
        ...#####...
        ....###....
        .....#.....
        .....#.....
        ...#####...
        ..#######..""")

    fun trophy(c: MatrixCanvas, t: Long, m: MomentFrame) = turns(c, t, m) {
        c.sprite(TROPHY, 1, 1)
        // A gleam crosses the cup as a dark slant.
        val gleam = pose(t % 1300, 90) - 1
        for (y in 1..5) { val x = 3 + gleam - y + 3; if (x in 3..9) c.set(x, y, m.shade(90)) }
        if (m.flag("confetti") && t > 300) for (i in 0 until 8) {
            val y = ((t - 300) / 1000.0 * (5 + 3 * hash01(i, 1, 0x44)) + hash01(i, 2, 0x44) * 13).toInt() % 13
            val x = listOf(1, 3, 9, 11, 2, 10, 0, 12)[i]
            if (y >= 7) c.light(x, y)
        }
    }
}
