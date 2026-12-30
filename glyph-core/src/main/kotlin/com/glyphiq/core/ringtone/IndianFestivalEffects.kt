package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectCategory.INDIA
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.flame
import com.glyphiq.core.ringtone.Festive.hop
import com.glyphiq.core.ringtone.Festive.inStar
import com.glyphiq.core.ringtone.Festive.leds
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.paintAt
import com.glyphiq.core.ringtone.Festive.petal
import com.glyphiq.core.ringtone.Festive.polar
import com.glyphiq.core.ringtone.Festive.rays
import com.glyphiq.core.ringtone.Festive.softPolar
import com.glyphiq.core.ringtone.Festive.specks
import com.glyphiq.core.ringtone.Festive.stick
import com.glyphiq.core.ringtone.Festive.swing
import com.glyphiq.core.ringtone.Festive.takeTurns
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Festivals of India section: Pongal and Makar Sankranti, Holi, Eid, Janmashtami,
 * Ganesh Chaturthi, Onam, Navratri, Durga Puja, Dussehra and Diwali, three or more effects each. Glyphiq's own
 * drawings, from the [Festive] kit; a small matrix has its own pictures. They show what people do and
 * make on the day (lamps, drums, flowers, kites), never a deity as a dancing figure.
 */
object IndianFestivalEffects {
    /** How many petals to draw for [n]: a small matrix keeps to the counts that come out even. */
    private fun even(g: Grid, n: Int) = if (!g.compact) n else if (n < 8) 6 else if (n < 11) 8 else 12

    /** Where a figure of [n] petals has turned to: on a small matrix one of its two even poses, as others lose their shape. */
    private fun snapped(g: Grid, turned: Double, n: Int) = if (g.compact) (turned / (PI / n)).roundToInt() * PI / n else turned

    // ------------------------------------------------------------------ Pongal and Makar Sankranti

    private val CLAY_POT = art("""
        .###############.
        .###############.
        ....ooooooooo....
        ..ooooooooooooo..
        .ooooooooooooooo.
        ooo#ooo#ooo#ooooo
        oo#o#o#o#o#o#o#oo
        ooooo#ooo#ooo#ooo
        .ooooooooooooooo.
        ..ooooooooooooo..
        ....ooooooooo....""")
    private val SMALL_CLAY_POT = art("""
        .#######.
        ..ooooo..
        ooooooooo
        o#o#o#o#o
        ooooooooo
        .ooooooo.""")

    /** The pot of rice and milk boiling over: round froth climbs with the music and runs down the pot on the beat. */
    private val pongalPot = festive(
        "pongal-pot", "Pongal pot", "Pongal and Makar Sankranti: the pot boils over on the beat, froth heaping up with the music and running down its sides",
        INDIA, pct("boil", "Boils over", 0.7f, MUSIC), toggle("fire", "Fire", true, LOOK),
    ) { g, v ->
        val rise = Spring(0.0, stiffness = 0.12, damping = 0.72);
        { m ->
            rise.target = v["boil"] * (0.35 * m.energy + 0.75 * m.pulse)
            val high = rise.step().coerceIn(0.0, 1.0)
            canvas {
                val pic = if (g.compact) SMALL_CLAY_POT else CLAY_POT
                val top = (if (g.compact) 4 else 9) + if (v.flag("fire")) 0 else 1
                val x = mid - pic[0].length / 2
                if (v.flag("fire")) for (k in -2..2) flame(g.c + k * (if (g.compact) 2.0 else 3.4), g.last, if (g.compact) 1.0 else 3.0, g.s(2.4 + 3.4 * bandAt(m.bands, abs(k) / 2.0)), m, beat(m, 0.35))
                for (row in pic.indices) cut(x, top + row, pic[0].length)
                paint(pic, x, top, m)
                // One soft heap of froth, humped like a cloud, its middle rising highest.
                val b = beat(m, 0.6)
                val up = high * (if (g.compact) 2.0 else 4.0)
                val side = if (g.compact) 2.6 else 5.2
                for (y in 0 until top) for (xx in 0 until size) {
                    val dy = y - top
                    val heap = hypot((xx - g.c), dy + up) <= g.s(4.6) || abs(xx - g.c) <= g.s(4.0) && dy >= -up ||
                        (-1..1 step 2).any { hypot(xx - g.c - it * side, dy + up * 0.35) <= g.s(3.4) }
                    if (heap) set(xx, y, b)
                }
                // What boils over runs down the sides.
                val run = (high * (pic.size - 1)).roundToInt()
                for (k in intArrayOf(-1, 1)) {
                    val rx = mid + k * (if (g.compact) 3 else 5)
                    if (run > 0) { rect(rx, top, 1, run, 255); if (!g.compact) rect(rx - k, top, 1, run * 2 / 3, 255) }
                }
            }
        }
    }

    /** One big kite, two shades either side of its spars. */
    private val SMALL_KITE = art("""
        .......#.....
        ......##o....
        .....###oo...
        ....####ooo..
        ....oooo###..
        .....ooo##...
        ......oo#....
        .......o.....""")
    /** Its tail's four LEDs, waving. */
    private val SMALL_TAIL = listOf(intArrayOf(6, 5, 6, 5), intArrayOf(7, 6, 5, 6))

    /** A kite diving and climbing on its string, its tail streaming; two kites cross strings. */
    private val kites = festive(
        "sankranti-kites", "Kites", "Pongal and Makar Sankranti: kites swoop on every beat, tails streaming, climbing as the music lifts",
        INDIA, count("kites", "Kites", 1, 3, 2), pct("swoop", "Swoop", 0.6f, MUSIC),
    ) { g, v ->
        val n = v.int("kites")
        val xs = List(n) { Spring(0.0, stiffness = 0.02, damping = 0.9) }
        val ys = List(n) { Spring(0.0, stiffness = 0.02, damping = 0.9) }
        val size = if (n == 3) 3 else 4;
        { m ->
            if (g.compact) canvas {
                // One at a time, each climbing out over the top as the next comes up, every other one leaning the other way.
                val turn = takeTurns(m, n)
                val x0 = (swing(m) * v["swoop"] * 1.1).roundToInt()
                val y0 = -turn.away
                val b = beat(m, 0.6)
                fun at(x: Int) = x0 + if (turn.who == 1) this.size - 1 - x else x
                SMALL_KITE.forEachIndexed { y, row -> row.forEachIndexed { x, c ->
                    if (c != '.') light(at(x), y + y0, if ((c == '#') == (turn.who != 2)) b else MID)
                } }
                SMALL_TAIL[if (m.phase < 0.5f) 0 else 1].forEachIndexed { k, x -> light(at(x), SMALL_KITE.size + k + y0, b) }
            } else canvas {
                for (k in 0 until n) {
                    // A new spot in its own part of the sky on every beat.
                    val home = if (n == 1) 0.0 else (k * 2.0 / (n - 1) - 1) * g.s(5.8)
                    xs[k].target = home + (hash01(m.beats, k) - 0.5) * g.s(9.0) * v["swoop"]
                    ys[k].target = -g.s(3.5) * (if (k % 2 == 0) 1.0 else 0.2) + (hash01(k + 5, m.beats) - 0.5) * g.s(9.0) * v["swoop"] - g.s(2.0) * m.energy
                    val x = (g.c + xs[k].step()).roundToInt(); val y = (g.c + ys[k].step()).roundToInt()
                    val b = beat(m, 0.45)
                    // The string down to the hand, the tail behind.
                    stick(x.toDouble(), y.toDouble(), g.c + (k - (n - 1) / 2.0) * 3, g.n.toDouble(), 48)
                    for (j in 1..6) light(x + (sin(m.frame * 0.15 - j * 0.9 + k) * 1.4).roundToInt(), y + size + j, MID + 40)
                    for (dy in -size..size) for (dx in -size..size) if (abs(dx) + abs(dy) <= size) {
                        val rim = abs(dx) + abs(dy) == size
                        set(x + dx, y + dy, if (rim || dx == 0 || dy == 0) b else MID / 2)
                    }
                }
            }
        }
    }

    /** The sun turning north: half of it stands over the fields, a true half circle, rays the length of the spectrum. */
    private val harvestSun = festive(
        "sankranti-sun", "Harvest sun", "Pongal and Makar Sankranti: a great half sun stands over the fields, every ray as long as its part of the music",
        INDIA, count("rays", "Rays", 5, 11, 7), toggle("field", "Field", true, LOOK),
    ) { g, v ->
        val rays = if (g.compact) (if (v.int("rays") < 6) 3 else if (v.int("rays") < 9) 5 else 7) else v.int("rays")
        val long = List(rays) { Spring(0.3, stiffness = 0.22, damping = 0.6) };
        { m ->
            canvas {
                val ground = if (g.compact) 9 else 17
                val r = if (g.compact) 4.5 else 7.6
                val b = beat(m)
                leds(b) { dx, dy -> hypot(dx.toDouble(), (dy + mid - ground).toDouble()) <= r && dy + mid < ground }
                for (k in 0 until rays) {
                    val a = -PI + PI * (k + 0.5) / rays
                    long[k].target = max(bandAt(m.bands, abs(k * 2.0 / (rays - 1) - 1)), 0.5 * m.pulse)
                    val from = r + if (g.compact) 1.5 else 2.2
                    val to = from + g.s(0.6) + g.s(7.0) * long[k].step().coerceIn(0.0, 1.1)
                    stick(g.c + cos(a) * from, ground + sin(a) * from, g.c + cos(a) * to, ground + sin(a) * to, b)
                }
                rect(0, ground, size, 1, beat(m, 0.55))
                // Furrows, wider apart the nearer they are.
                if (v.flag("field")) for (y in ground + 2..g.last step 2) {
                    val gap = if (g.compact) 3 else 3 + (y - ground) / 2
                    for (x in 0 until size) if ((x - mid + (if ((y - ground) % 4 == 0) 0 else gap / 2)).mod(gap) != 0) light(x, y, MID)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Holi

    /** A splat as paint makes one: a round middle, arms of different lengths, a drop on the end of each, thin runs down. */
    private fun MatrixCanvas.splat(x: Double, y: Double, r: Double, seed: Int, out: Double, b: Int, age: Int) {
        val small = size < 21
        val arms = if (small) 6 else 8 + seed.mod(3)
        val core = r * 0.5 * out
        for (py in 0 until size) for (px in 0 until size) if (hypot(px - x, py - y) <= core + 0.2) set(px, py, b)
        for (k in 0 until arms) {
            val a = TAU * (k + 0.5 * hash01(k, seed)) / arms + seed
            val long = r * out * (0.75 + 0.5 * hash01(seed, k))
            val ex = x + cos(a) * long; val ey = y + sin(a) * long
            val steps = (long * 2).toInt()
            for (j in 0..steps) { val u = j / steps.coerceAtLeast(1).toDouble(); set((x + (ex - x) * u).roundToInt(), (y + (ey - y) * u).roundToInt(), b) }
            val drop = if (small) 0.0 else 0.8 + 0.8 * hash01(k + 9, seed)
            if (drop > 0) for (py in 0 until size) for (px in 0 until size) if (hypot(px - ex, py - ey) <= drop) set(px, py, b)
        }
        // It runs a little before it dries.
        for (k in 0 until if (small) 1 else 3) {
            val px = (x + (k - 1) * core * 0.8 * (if (small) 0 else 1)).roundToInt()
            rect(px, y.roundToInt(), 1, (core + r * 0.9 * min(1.0, age / 60.0) * (0.5 + 0.5 * hash01(k, seed + 3))).roundToInt(), b)
        }
    }

    /** Splats landing on the beat, the last one bright and those before it drying. */
    private val splash = festive(
        "holi-splash", "Colour splash", "Holi: a great splat of paint lands on every beat, throws out arms and drops, and runs down over the ones before it",
        INDIA, p("size", "Size", 0.6f, 1.4f, 1f), count("splashes", "Splats kept", 1, 3, 2),
    ) { g, v ->
        class Splat(val x: Double, val y: Double, val r: Double, val seed: Int, var age: Int = 0)
        val splats = ArrayList<Splat>();
        { m ->
            if (m.hit || m.frame == 0) {
                val a = m.beats * 2.4; val d = g.r * (0.1 + 0.4 * hash01(m.beats, 1))
                splats += Splat(g.c + cos(a) * d, g.c + sin(a) * d, g.s(8.0) * v["size"] * (0.85 + 0.3 * m.energy), m.beats * 7 + 1)
                while (splats.size > v.int("splashes")) splats.removeAt(0)
            }
            splats.forEach { it.age++ }
            canvas {
                splats.forEachIndexed { i, s ->
                    val old = splats.size - 1 - i
                    splat(s.x, s.y, s.r, s.seed, easeOut(s.age / 8.0), if (old == 0) beat(m, 0.5) else MID / old, s.age)
                }
            }
        }
    }

    private val SMALL_SPLAT = art("""
        #...#..#.
        ..####...
        .######.#
        ########.
        .#######.
        .######..""")

    /** Paint thrown at a wall: it hits high up on the beat and runs down it in drips, a bead at the end of each. */
    private val splash2 = festive(
        "holi-splash-2", "Colour splash 2", "Holi: paint thrown at a wall hits it on every beat and runs down in long drips, over the coat before it",
        INDIA, count("drips", "Drips", 2, 5, 3), pct("runny", "Runny", 0.55f),
    ) { g, v ->
        class Coat(val x: Int, val seed: Int, var age: Int = 0)
        val coats = ArrayList<Coat>();
        { m ->
            if (m.hit || m.frame == 0) {
                coats += Coat((if (m.beats % 2 == 0) -1 else 1) * (if (g.compact) 1 else 3), m.beats * 5 + 2)
                while (coats.size > 2) coats.removeAt(0)
            }
            coats.forEach { it.age++ }
            canvas {
                coats.forEachIndexed { i, coat ->
                    val b = if (i == coats.lastIndex) beat(m, 0.55) else MID / 2 + 10
                    val cx = mid + coat.x; val cy = if (g.compact) 4 else 8
                    val out = easeOut(min(1.0, coat.age / 7.0))
                    val r = (if (g.compact) 2.9 else 5.6) * out
                    // The splat: a lumpy round, wider than it is high, with drops flung up and out.
                    if (g.compact) paintAt(SMALL_SPLAT, cx, cy - 1, m, b, flip = coat.x > 0)
                    else for (y in 0 until size) for (x in 0 until size) {
                        val dx = (x - cx) / 1.2; val dy = (y - cy).toDouble()
                        val a = kotlin.math.atan2(dy, dx)
                        val lump = 0.06 * sin(3 * a + coat.seed) + 0.08 * sin(5 * a + coat.seed * 2) + 0.06 * sin(8 * a)
                        if (hypot(dx, dy) <= r * (1 + lump)) light(x, y, b)
                    }
                    if (!g.compact) for (k in 0 until 7) {
                        val a = -PI * (k + 0.5 + 0.5 * (hash01(k, coat.seed) - 0.5)) / 7
                        val far = r * (1.5 + 0.35 * hash01(coat.seed, k))
                        val x = (cx + cos(a) * far * 1.15).roundToInt(); val y = (cy + sin(a) * far).roundToInt()
                        light(x, y, b)
                        if (k % 2 == 0) { light(x + 1, y, b); light(x, y + 1, b); light(x + 1, y + 1, b) }
                    }
                    val n = if (g.compact) v.int("drips").coerceAtMost(4) else v.int("drips")
                    val gap = if (g.compact) 2 else if (n < 4) 5 else if (n == 4) 4 else 3
                    for (k in 0 until n) {
                        val x = cx + (k * 2 - (n - 1)) * gap / 2
                        val run = g.s(0.16 + 0.5 * v["runny"]) * (0.4 + 0.3 * (k * 2 + coat.seed).mod(3)) * (coat.age - 5).coerceAtLeast(0)
                        val from = cy + r.roundToInt() - 1 - (if (abs(k * 2 - (n - 1)) >= n - 1) 1 else 0)
                        val foot = from + run.roundToInt()
                        rect(x, from, 1, foot - from + 1, b)
                        if (gap > 3 && run > 2) { rect(x - 1, foot - 1, 3, 2, b); light(x, foot + 1, b) }
                    }
                }
            }
        }
    }

    /** Two fistfuls of powder thrown at each other: clouds roll in from both sides, meet in the middle and thin out grain by grain. */
    private val splash3 = festive(
        "holi-splash-3", "Colour splash 3", "Holi: powder thrown from both sides at once on every beat; the clouds roll in, meet in the middle and thin out grain by grain",
        INDIA, pct("powder", "Powder", 0.6f), pct("thin", "Thins out", 0.6f),
    ) { g, v ->
        var age = 0;
        { m ->
            age = if (m.hit) 0 else age + 1
            canvas {
                val u = easeOut(min(1.0, age / 16.0))
                val big = g.r * (0.36 + (0.26 + 0.34 * v["powder"]) * u)
                val gone = ((age - 8) / 34.0 * (0.25 + 0.9 * v["thin"])).coerceIn(0.0, 0.94)
                val b = beat(m, 0.5)
                val left = g.r * (1.0 - 0.52 * u) // how far each cloud's middle is from the centre
                for (y in 0 until size) for (x in 0 until size) {
                    val dx = abs(x - g.c) - left
                    val dy = y - g.c - g.s(2.0) * (1 - u)
                    val a = kotlin.math.atan2(dy, dx)
                    // Billows: round lumps along the edge, other ones on each beat.
                    val edge = big * (1 + 0.16 * cos(5 * a + m.beats * 1.7))
                    val d = hypot(dx, dy) / edge
                    if (d > 1 || hash01(x * 31 + y, m.beats) < gone) continue
                    light(x, y, if (d < 0.68) b else MID)
                }
            }
        }
    }

    /** A water balloon thrown in: it flies up, wobbling, and bursts on the beat in a crown of drops. */
    private val balloon = festive(
        "holi-balloon", "Water balloon", "Holi: a water balloon flies in and bursts right on the beat, water flying off every way",
        INDIA, pct("water", "Water", 0.6f), pct("wobble", "Wobble", 0.5f),
    ) { g, v ->
        val water = Particles(if (g.compact) 28 else 90);
        { m ->
            val side = if (m.clock % 2 == 0) 1 else -1
            if (m.hit) for (k in 0 until ((if (g.compact) 6 else 18) + v["water"] * (if (g.compact) 12 else 44)).roundToInt()) {
                val a = TAU * (k + hash01(k, m.beats)) / 16
                val sp = g.s(0.22 + 0.4 * hash01(m.beats, k))
                water.spawn(g.c + cos(a) * g.s(2.0), g.c + sin(a) * g.s(2.0), cos(a) * sp, sin(a) * sp - g.s(0.1), tag = k)
            }
            water.step(0.034, g.s(0.016))
            canvas {
                val b = beat(m, 0.5)
                specks(water, 255, fat = !g.compact)
                // In from below by turns, at the middle on the beat.
                val u = ((m.phase - 0.5) / 0.5).toDouble()
                if (u > 0) {
                    val x = (g.c + side * g.s(12.0) * (1 - u)).roundToInt(); val y = (g.c + g.s(12.0) * (1 - u) * (1 - u)).roundToInt()
                    val fat = sin(m.frame * 0.25) * v["wobble"] * 1.6
                    val r = g.s(4.6)
                    for (py in 0 until size) for (px in 0 until size) {
                        val d = hypot((px - x) / (1 + fat * 0.12), (py - y) / (1 - fat * 0.12))
                        if (d <= r) set(px, py, if (d > r - (if (g.compact) 1.0 else 1.3)) lv(0.85) else MID / 2)
                    }
                    // Its knot, and the shine on it.
                    light(x, y + r.roundToInt() + 1, 255)
                    if (!g.compact) { rect(x - 1, y + r.roundToInt() + 2, 3, 1, 255); light(x - 2, y - 2, 255); light(x - 1, y - 3, 255) } else light(x - 1, y - 1, 255)
                } else if (m.phase < 0.2f) circle(((if (g.compact) 5 else 9) + (m.phase * 60 * g.n / 25).toInt() * 2).coerceAtMost(size), b)
            }
        }
    }

    /** A right hand's print: a wide palm, four spread fingers, the middle one longest, and the thumb out to the side. LEDs from the middle of the matrix. */
    private fun inHand(dx: Double, dy: Double): Boolean {
        fun limb(x0: Double, y0: Double, x1: Double, y1: Double, r: Double) = PathShape.toSegment(dx, dy, x0, y0, x1, y1) <= r
        return hypot((dx - 0.4) / 5.6, (dy - 5.4) / 4.9) <= 1 || limb(-4.0, 1.0, -6.2, -6.2, 1.1) || limb(-1.0, 0.0, -1.8, -9.6, 1.15) ||
            limb(2.4, 0.0, 3.0, -8.6, 1.15) || limb(5.0, 2.0, 7.6, -4.2, 1.0) || limb(-4.0, 6.4, -9.0, 1.6, 1.25)
    }
    private val HAND = (0 until 25).map { y -> (0 until 25).joinToString("") { x ->
        val dx = x - 12.0; val dy = y - 12.0
        // Paint is thin where the palm is hollow.
        if (!inHand(dx, dy)) "." else if (hypot((dx - 0.6) / 2.6, (dy - 5.6) / 1.9) <= 1) "o" else "#"
    } }
    private val SMALL_HAND = art("""
        .....#.....
        ...#.#.#...
        ...#.#.#...
        .#.#.#.#...
        .#.#.#.#...
        .#.#.#.#..#
        .#######.##
        .#########.
        .###oo###..
        .##oo###...
        ..#####....
        ...###.....""")

    /** Handprints in colour, left and right by turns, slapped on by the beat. */
    private val hands = festive(
        "holi-hands", "Handprints", "Holi: a hand dipped in colour slaps its print on every beat, left and right by turns, flecks flying off it",
        INDIA, pct("flecks", "Flecks", 0.6f), toggle("before", "Print before it", true, LOOK),
    ) { g, v ->
        val flecks = Particles(if (g.compact) 12 else 40)
        var since = 0;
        { m ->
            since = if (m.hit) 0 else since + 1
            if (m.hit) for (k in 0 until (v["flecks"] * (if (g.compact) 10 else 36)).roundToInt()) {
                val a = TAU * hash01(k, m.beats)
                val sp = g.s(0.15 + 0.25 * hash01(m.beats, k))
                flecks.spawn(g.c + cos(a) * g.s(9.0), g.c + sin(a) * g.s(9.0), cos(a) * sp, sin(a) * sp, tag = k)
            }
            flecks.step(0.03)
            canvas {
                val pic = if (g.compact) SMALL_HAND else HAND
                fun print(n: Int, b: Int, hollow: Int) {
                    val flip = n % 2 == 0
                    val x = mid - pic[0].length / 2 + (if (g.compact) (if (flip) 1 else -1) else if (flip) -1 else 1)
                    val y = if (g.compact) 0 else (hash01(n, 4) * 3).toInt() - 1
                    fun at(row: Int, c: Int) = pic[row][if (flip) pic[row].length - 1 - c else c]
                    // Outlined in dark, so the new print stands on the one before.
                    for (row in pic.indices) for (c in pic[row].indices) if (at(row, c) != '.') cut(x + c - 1, y + row - 1, 3, 3)
                    for (row in pic.indices) for (c in pic[row].indices) when (at(row, c)) { '#' -> light(x + c, y + row, b); 'o' -> light(x + c, y + row, hollow) }
                }
                if (v.flag("before") && m.beats > 0) print(m.beats - 1, MID / 2 + 14, MID / 2)
                specks(flecks, 200)
                // Wet all over as it lands, then the hollow of the palm dries first.
                val b = beat(m, 0.45)
                print(m.beats, b, if (since < 8) b else b / 3)
            }
        }
    }

    /** A squirt from ([x], [y]) to the right: one stream at the muzzle that spreads, droops and breaks into drops. */
    private fun squirt(water: Particles, g: Grid, m: MusicPulse, x: Double, y: Double, jet: Float) {
        if (m.pulse > 0.22f) {
            val sp = if (g.compact) 0.24 + 0.32 * jet else 0.4 + 0.55 * jet
            val n = if (g.compact) 1 else 4
            for (k in 0 until n) {
                val a = (if (g.compact) -0.22 else -0.36) + (hash01(m.frame, k) - 0.5) * (if (g.compact) 0.6 else 0.62)
                water.spawn(x + cos(a) * sp * k / n, y + sin(a) * sp * k / n, cos(a) * sp, sin(a) * sp, tag = k + 1)
            }
        }
        water.step(0.022, if (g.compact) 0.02 else 0.045)
    }

    /** From the side: a tank on top, the barrel with its flared muzzle, a raked grip and the guard round the trigger. */
    private val PISTOL = art("""
        ...#######......
        ..#.......#.....
        ..#.......#.....
        ..#.......#.....
        ...#######......
        ....##.##.......
        ############..#.
        #############.##
        ################
        #############.##
        ############..#.
        ..####.#...#....
        ..####.#...#....
        ..####..###.....
        ..####..........
        ...####.........
        ...####.........""")
    private val SMALL_PISTOL = art("""
        .####...
        .####...
        ..#.....
        #######.
        ########
        #######.
        .##.#...
        .###....
        .##.....
        ..##....""")

    /** A water gun: a toy pistol with its tank on top, or the old brass pump whose handle the beat pushes in. */
    private val pichkari = festive(
        "holi-pichkari", "Pichkari", "Holi: a water gun fires on every beat, its jet of colour spreading out and breaking into drops",
        INDIA, choice("gun", "Water gun", listOf("Pistol", "Pump"), 0), pct("jet", "Jet", 0.6f, MUSIC),
    ) { g, v ->
        val water = Particles(if (g.compact) 30 else 130)
        val push = Spring(0.0, stiffness = 0.2, damping = 0.68);
        { m ->
            val pump = v.int("gun") == 1
            push.target = if (m.pulse > 0.42f) 1.0 else 0.0
            val inward = push.step().coerceIn(0.0, 1.0)
            val back = if (inward > 0.5) 1 else 0
            squirt(water, g, m, if (g.compact) (if (pump) 9.0 else 8.0) else if (pump) 18.0 else 16.0, if (g.compact) 6.0 else 12.0, v["jet"])
            canvas {
                val b = beat(m, 0.5)
                specks(water, lv(0.6 + 0.4 * m.pulse), fat = false)
                if (!pump && g.compact) {
                    paint(SMALL_PISTOL, 0, 2, m, b)
                    if (back == 1) { set(4, 8, 0); light(4, 9, b) } // the trigger, pulled
                } else if (!pump) {
                    paint(PISTOL, 0, 4, m, b)
                    // The colour in the tank, a shot less on each beat and filled again every four.
                    val left = 3 - (m.beats.mod(4)).coerceAtMost(3) + if (m.beats.mod(4) == 3) 1 else 0
                    rect(3, 8 - left, 7, left, MID)
                    // The trigger, pulled back as it fires.
                    rect(9 - back, 15, 1, 2, b)
                } else if (g.compact) {
                    val hx = (inward * 2).roundToInt()
                    rect(hx, 4, 1, 5, b); line(hx, 6, 3, 6, b)
                    rect(3, 5, 5, 3, b); cut(4, 6, 4, 1); rect(4 + hx, 6, 4 - hx, 1, MID)
                    light(8, 6, b)
                } else {
                    val hx = (inward * 4).roundToInt()
                    // The handle, a bar across the end of the rod.
                    rect(hx, 9, 2, 7, b); rect(hx, 12, 6 - hx, 1, b)
                    // The barrel: a brass tube between two collars, narrowing to its spout.
                    rect(5, 9, 1, 7, b); rect(5, 10, 10, 5, b); cut(6, 11, 8, 3); rect(14, 9, 1, 7, b)
                    rect(15, 11, 1, 3, b); rect(16, 12, 3, 1, b)
                    // What is left in it, the plunger behind.
                    val from = 6 + (inward * 5).roundToInt()
                    rect(from, 11, 1, 3, b); rect(from + 1, 11, 13 - from, 3, MID)
                }
            }
        }
    }

    /** Fistfuls of powder thrown up: puffs that bloom out of nothing and drift apart grain by grain. */
    private val gulal = festive(
        "holi-gulal", "Gulal clouds", "Holi: clouds of coloured powder burst up on every beat and drift apart grain by grain",
        INDIA, pct("powder", "Powder", 0.6f), pct("wind", "Wind", 0.4f),
    ) { g, v ->
        val grains = Particles(if (g.compact) 60 else 260);
        { m ->
            if (m.hit || m.frame == 0) {
                // Left, right and middle by turns; the middle one biggest.
                val from = g.c + intArrayOf(-1, 1, 0)[m.beats.mod(3)] * g.s(6.0)
                for (k in 0 until ((if (g.compact) 10 else 34) + v["powder"] * (if (g.compact) 18 else 70)).toInt()) {
                    val a = -PI / 2 + (hash01(m.beats, k) - 0.5) * 1.9
                    val sp = g.s(0.25 + 1.05 * sqrt(hash01(k, m.beats)))
                    grains.spawn(from, g.s(21.0), cos(a) * sp * 0.8, sin(a) * sp, tag = k)
                }
            }
            grains.step(0.013, g.s(0.004), 0.93)
            canvas {
                grains.forEach { i ->
                    grains.x[i] += v["wind"] * g.s(0.12) * sin(m.frame * 0.02) + (hash01(i, m.frame / 9) - 0.5) * g.s(0.1)
                    light(grains.x[i].roundToInt(), grains.y[i].roundToInt(), lv(sqrt(grains.life[i].toDouble()) * (0.5 + 0.5 * m.pulse) * (0.6 + 0.4 * hash01(i, 2))))
                }
            }
        }
    }

    // ------------------------------------------------------------------ Eid

    /** A slim moon (#), the star it cradles (s) and one small star (d). */
    private val SMALL_CRESCENT = art("""
        ...####......
        ..####.......
        .###.........
        ###.......s..
        ###.....sssss
        ###......sss.
        ###......s.s.
        ###..........
        .####....d...
        .#####.###...
        ..#######....
        ....###......""")

    /** The new moon and its star over quiet rooftops: the star shines out on the beat. */
    private val crescent = festive(
        "eid-crescent", "Crescent and star", "Eid: a slim new moon cradles a star that shines out on every beat, small stars twinkling round it",
        INDIA, pct("shine", "Shine", 0.7f, MUSIC), toggle("sky", "Small stars", true, LOOK),
    ) { g, v ->
        { m ->
            if (g.compact) canvas {
                val star = lv(0.6 + 0.4 * m.pulse * v["shine"])
                SMALL_CRESCENT.forEachIndexed { y, row -> row.forEachIndexed { x, c ->
                    when (c) { '#' -> light(x, y + 1, beat(m, 0.6)); 's' -> light(x, y + 1, star); 'd' -> if (v.flag("sky")) light(x, y + 1, star) }
                } }
            } else canvas {
                val b = beat(m, 0.5)
                val r = 10.6
                val ox = 4.4
                val oy = -2.0
                leds(b) { dx, dy -> hypot(dx + g.s(0.6), dy + 0.0) <= r && hypot(dx + g.s(0.6) - ox, dy - oy) > r * 0.88 }
                val sx = mid + 4; val sy = mid - 2
                val glow = m.pulse * v["shine"]
                val star = 3.2 + 1.9 * glow
                leds(lv(0.55 + 0.45 * m.pulse)) { dx, dy -> inStar(dx + mid - sx + 0.0, dy + mid - sy + 0.0, star) }
                if (glow > 0.3) rays(sx.toDouble(), sy.toDouble(), 5, 6.0, 6.0 + 2.5 * glow, lv(glow.toDouble()), PI / 2)
                if (v.flag("sky")) for (k in 0 until 14) {
                    val x = (hash01(k, 31) * size).toInt(); val y = (hash01(k, 32) * size).toInt()
                    if (get(x, y) == 0 && get(x - 1, y) == 0 && get(x + 1, y) == 0 && get(x, y - 1) == 0 && get(x, y + 1) == 0 && hash01(k, m.beats) < 0.6) light(x, y, lv(0.25 + 0.5 * m.pulse))
                }
            }
        }
    }

    private val LANTERN = art("""
        ....#....
        ...###...
        ..#####..
        .#######.
        #########
        ##.---.##
        #.-----.#
        #.-----.#
        #.-----.#
        #.-----.#
        ##.---.##
        #########
        .#######.
        ...###...
        ....#....""")
    private val SMALL_LANTERN = art("""
        ..#..
        .###.
        #####
        #---#
        #---#
        #---#
        #####
        .###.""")

    /** A lantern swinging on its chain, the light inside breathing with the bass and throwing a pattern round it. */
    private val lantern = festive(
        "eid-lantern", "Eid lantern", "Eid: a brass lantern swings to the beat, the light inside glowing with the bass and scattering round the room",
        INDIA, pct("swing", "Swing", 0.6f), toggle("scatter", "Scattered light", true, LOOK),
    ) { g, v ->
        val pic = if (g.compact) SMALL_LANTERN else LANTERN;
        { m ->
            canvas {
                val lean = swing(m) * v["swing"]
                val dx = (lean * (if (g.compact) 1.4 else 3.4)).roundToInt()
                val x = mid + dx; val top = if (g.compact) 3 else 5
                if (v.flag("scatter")) polar { d, a ->
                    // Light falls through the cut-outs in turning rays.
                    val n = if (g.compact) 8 else 12
                    val ray = wrap(a + m.frame * 0.006, TAU / n) / (TAU / n)
                    if (d > g.r * (if (g.compact) 0.86 else 0.72) && ray < 0.4) lv(0.15 + 0.5 * m.pulse) else 0
                }
                for (y in pic.indices) cut(x - pic[y].trim('.').length / 2 - 1, top + y, pic[y].trim('.').length + 2)
                stick(g.c, -1.0, x.toDouble(), top.toDouble(), MID + 30)
                paint(pic, x - pic[0].length / 2, top, m, beat(m, 0.4))
                // The flame, as tall as the bass.
                val tall = 1 + (max(m.bass, m.pulse) * if (g.compact) 2 else 4).roundToInt()
                flame(x.toDouble(), top + (if (g.compact) 5 else 10), if (g.compact) 1.0 else 3.4, tall.toDouble(), m, 255)
            }
        }
    }

    /** An eight-pointed star lattice: stars within stars, opening out of each other on the beat. */
    private val starTile = festive(
        "eid-star-tile", "Star tile", "Eid: an eight-pointed star of woven lines opens ring by ring, each ring a part of the music",
        INDIA, count("rings", "Rings", 2, 4, 3), pct("turn", "Turns on beats", 0.5f, MUSIC),
    ) { g, v ->
        val rings = if (g.compact) v.int("rings") - 1 else v.int("rings")
        val twist = Spring(0.0, stiffness = 0.08, damping = 0.75);
        { m ->
            twist.target = if (m.beats % 2 == 0) 0.0 else v["turn"] * PI / 8
            val tw = twist.step().let { if (g.compact) (if (it > PI / 16) PI / 8 else 0.0) else it }
            canvas {
                for (k in 0 until rings) {
                    val r = (g.r - 0.2) * (k + 1.0) / rings * (if (g.compact) 1.0 else 0.98)
                    val a0 = (if (k % 2 == 0) 1 else -1) * tw + (if ((rings - k) % 2 == 0) PI / 8 else 0.0)
                    val b = lv(0.3 + 0.35 * bandAt(m.bands, k / (rings - 1.0).coerceAtLeast(1.0)) + 0.35 * m.pulse)
                    // Two squares, one turned an eighth: the edge of either.
                    leds(b) { dx, dy ->
                        val d = hypot(dx.toDouble(), dy.toDouble()); val a = kotlin.math.atan2(dy.toDouble(), dx.toDouble()) - a0
                        val near = abs(wrap(a, PI / 4) - PI / 8)
                        // The star's side runs from a point at r to the notch between two points.
                        val edge = r * 0.7071 / cos(PI / 4 - (PI / 8 - near)).coerceAtLeast(0.7071)
                        abs(d - edge) < 0.52
                    }
                }
                ball(if (m.pulse > 0.5f && !g.compact) 3 else 1, 255)
            }
        }
    }

    // ------------------------------------------------------------------ Janmashtami

    private val MATKI = art("""
        ..###########..
        ....-------....
        ...#########...
        ..###########..
        .#############.
        ###############
        ###############
        ###############
        .#############.
        ..###########..
        ....#######....""")
    private val SMALL_MATKI = art("""
        .#######.
        ..-----..
        .#######.
        #########
        #########
        #########
        .#######.
        ..#####..""")

    /** The pot of butter hung high: it swings to the beat, cracks, and breaks open every eighth one. */
    private val handi = festive(
        "janmashtami-handi", "Dahi handi", "Janmashtami: the butter pot swings overhead, cracks beat by beat, then breaks and showers down",
        INDIA, count("hits", "Beats to break", 4, 12, 8), pct("swing", "Swing", 0.6f),
    ) { g, v ->
        val hits = v.int("hits")
        val bits = Particles(if (g.compact) 24 else 70);
        { m ->
            val at = m.beats.mod(hits + 3)
            val broken = at >= hits
            val lean: Double = if (broken) 0.0 else swing(m) * v["swing"]
            val x = g.n / 2 + (lean * (if (g.compact) 1.2 else 4.0)).roundToInt()
            val top = if (g.compact) 3 else 7
            if (m.hit && broken) for (k in 0 until if (g.compact) 8 else 24) {
                val a = TAU * hash01(m.beats, k)
                val sp = g.s(0.15 + 0.3 * hash01(k, m.beats)) * (if (at == hits) 1.0 else 0.5)
                bits.spawn(g.c + cos(a) * g.s(3.0), top + g.s(5.0) + sin(a) * g.s(2.0), cos(a) * sp, sin(a) * sp - g.s(0.08), tag = k)
            }
            bits.step(0.014, g.s(0.02))
            canvas {
                // The rope across, and the ones the pot hangs from.
                for (k in 0 until size) light(k, (sin(PI * k / g.last) * g.s(1.5)).roundToInt() + (if (g.compact) 1 else 2), MID)
                val pic = if (g.compact) SMALL_MATKI else MATKI
                if (!broken) {
                    for (s in intArrayOf(-1, 1)) stick(g.c, if (g.compact) 1.0 else 3.0, x + s * (pic[0].length / 2 - 1.0), top.toDouble(), MID)
                    paint(pic, x - pic[0].length / 2, top, m)
                    // One jagged crack runs down from the neck, longer with every hit.
                    for (k in 0 until at * (pic.size - 2) / hits) cut(x + intArrayOf(0, 1, 1, 0, -1, -1)[k % 6], top + 2 + k)
                } else specks(bits, beat(m, 0.6), fat = !g.compact)
                // Milk gathering below.
                if (broken) { val deep = (at - hits + 1) * (if (g.compact) 1 else 2); for (y in g.last - deep + 1..g.last) rect(0, y, size, 1, beat(m, 0.4)) }
            }
        }
    }

    private val NOTES = listOf(
        art("""
            ..##
            ..#.
            ..#.
            ###.
            ##.."""),
        art("""
            .####
            .#..#
            .#..#
            ##.##
            ##.##"""),
    )
    private val SMALL_NOTE = art("""
        .##
        .#.
        ##.""")

    /** A flute held up at a slant, its holes the bands of the melody; notes drift up from it on the beat. */
    private val flute = festive(
        "janmashtami-flute", "Flute", "Janmashtami: a bamboo flute plays the melody, its holes lighting up with the music and notes floating off on the beat",
        INDIA, count("holes", "Holes", 4, 7, 6), pct("notes", "Notes", 0.6f), fadeMs = 320f,
    ) { g, v ->
        val notes = Particles(4);
        { m ->
            if ((m.hit || m.frame == 0) && hash01(m.beats, 3) < 0.3 + 0.7 * v["notes"]) {
                val low = m.beats % 2 == 0
                notes.spawn(if (low) g.s(6.0) else g.s(12.0), if (low) g.s(12.0) else g.s(6.5), -g.s(0.02), -g.s(0.07 + 0.08 * v["notes"]), tag = m.beats)
            }
            notes.step(0.012)
            canvas {
                notes.forEach { i ->
                    val b = lv((0.45 + 0.55 * m.pulse) * (notes.life[i] * 2.5).coerceAtMost(1.0))
                    paintAt(if (g.compact) SMALL_NOTE else NOTES[notes.tag[i] % 2], notes.x[i].roundToInt(), notes.y[i].roundToInt(), m, b)
                }
                // Along the slant from the lower left (u < 0) to the upper right; w is the way across.
                val shift = if (g.compact) 2 else 4 // lower than the middle, to leave the notes room
                val half = if (g.compact) 1 else 2
                val end = if (g.compact) 7 else 15
                val b = beat(m, 0.4)
                for (y in 0 until size) for (x in 0 until size) {
                    val w = x + y - g.last - shift; val u = x - (g.last + shift - y)
                    if (abs(w) == half + 1 || abs(w) == half + 2) set(x, y, 0)
                    if (abs(w) > half || abs(u) > end) continue
                    // Bindings of thread near both ends.
                    val bound = !g.compact && abs(u) in 12..13
                    set(x, y, if (bound) 0 else b)
                }
                val holes = if (g.compact) (v.int("holes") + 1) / 2 else v.int("holes")
                for (k in 0 until holes) {
                    val along = (k - (holes - 1) / 2.0) * (if (g.compact) (if (holes > 3) 1.7 else 2.0) else 14.0 / (holes - 1) * 0.85)
                    val x = (g.c + shift / 2.0 + along).roundToInt(); val y = g.last + shift - x
                    val on = bandAt(m.bands, k / (holes - 1.0)) > 0.5
                    // Closed it is dark; one that sounds sends a tick of light over the edge.
                    set(x, y, 0)
                    if (on) for (j in 1..(if (g.compact) 1 else 2)) light(x - half - j, y - half - j, 255)
                }
            }
        }
    }

    /** A peacock feather: its eye opens with the bass, the barbs shimmer from the stem outwards. */
    private val feather = festive(
        "janmashtami-feather", "Peacock feather", "Janmashtami: a peacock feather sways, its eye opening with the bass and its barbs shimmering outwards",
        INDIA, pct("eye", "Eye opens", 0.6f, MUSIC), pct("sway", "Sway", 0.5f),
    ) { g, v ->
        val open = Spring(0.3, stiffness = 0.14, damping = 0.7);
        { m ->
            open.target = v["eye"] * (0.3 * m.bass + 0.7 * m.pulse)
            val o = open.step().coerceIn(0.0, 1.1)
            canvas {
                val lean = sin((if (g.compact) m.clock.toDouble() else m.t) * PI / 2) * v["sway"] * 0.3
                val ca = if (g.compact) 1.0 else cos(lean); val sa = if (g.compact) 0.0 else sin(lean)
                val shift = if (g.compact) (lean * 5).roundToInt() else 0 // a small feather sways whole
                val foot = g.last + g.s(1.0)
                for (y in 0 until size) for (x in 0 until size) {
                    val dx = x - g.c - shift; val dy = y - foot
                    val px = dx * ca - dy * sa; val up = -(dx * sa + dy * ca)
                    val cy = up - g.s(14.8) // from the eye's middle
                    val d = hypot(px / 0.86, cy.toDouble())
                    val big = g.s(8.8)
                    val b = if (g.compact) when {
                        d < 0.6 + 1.0 * o -> 255
                        abs(d - 3.1) < 0.5 -> beat(m, 0.5)
                        abs(d - 5.1) < 0.45 || (d > 5 && up < 5 && abs(px) < 0.55) -> MID
                        else -> 0
                    } else when {
                        d < g.s(1.4 + 1.6 * o) -> 255
                        d < g.s(3.0 + 1.8 * o) -> 0
                        d < g.s(4.6 + 1.8 * o) -> beat(m, 0.5)
                        d < big -> {
                            // Barbs: slanting lines with light running out along them.
                            val barb = (up - abs(px) * 0.8).let { wrap(it, 2.6) }
                            if (d > g.s(5.8 + 1.8 * o) && barb < 1.1) lv(0.25 + 0.5 * m.pulse * (0.5 + 0.5 * sin(d * 0.9 - m.t * TAU))) else 0
                        }
                        abs(px) < 0.55 && up < g.s(9.0) -> MID + 30
                        up in 0.0..8.0 && abs(px) < 1 + up * 0.35 && wrap(up - abs(px) * 0.8, 2.6) < 0.9 -> MID / 2 + 10
                        else -> 0
                    }
                    if (b > 0) light(x, y, b)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Ganesh Chaturthi

    /** A big drum struck by two sticks by turns: its skin shudders in rings, the shell shakes. */
    private val dhol = festive(
        "ganesh-dhol", "Dhol tasha", "Ganesh Chaturthi: two sticks strike the drum by turns on every beat and its skin shudders in rings",
        INDIA, pct("strike", "Strike", 0.7f, MUSIC), toggle("lacing", "Lacing", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val hit = (m.pulse * v["strike"]).toDouble()
                val cy = if (g.compact) 5 else 10
                val rx = if (g.compact) 5.4 else 10.6; val ry = if (g.compact) 2.4 else 4.4
                val deep = if (g.compact) 5 else 10
                val b = beat(m, 0.45)
                // The shell: an ellipse carried down, laced in zigzags.
                for (x in 0 until size) {
                    val u = (x - g.c) / rx
                    if (abs(u) > 1) continue
                    val e = ry * sqrt(1 - u * u)
                    light(x, (cy - e).roundToInt(), b); light(x, (cy + e).roundToInt(), b); light(x, (cy + e + deep).roundToInt(), b)
                    if (v.flag("lacing")) {
                        val zig = abs(wrap(x - g.c + (if (g.compact) 2 else 3), if (g.compact) 4.0 else 6.0) - (if (g.compact) 2 else 3)) / (if (g.compact) 2.0 else 3.0)
                        light(x, (cy + e + 1 + zig * (deep - 2)).roundToInt(), MID)
                    }
                }
                for (s in intArrayOf(-1, 1)) stick(g.c + s * rx, cy.toDouble(), g.c + s * rx, cy + deep.toDouble(), b)
                // The skin: ripples from where the stick landed.
                val side = if (m.beats % 2 == 0) -1 else 1
                for (y in 0 until size) for (x in 0 until size) {
                    val u = (x - g.c) / rx; val w = (y - cy) / ry
                    val d = hypot(u, w)
                    if (d > 0.86) continue
                    val from = hypot(u - side * 0.35, w)
                    if (abs(from - easeOut(m.phase.toDouble()) * 1.2) < (if (g.compact) 0.2 else 0.13)) light(x, y, lv(0.15 + 0.85 * hit))
                }
                // The sticks: one down as the other lifts.
                for (s in intArrayOf(-1, 1)) {
                    val down = if (s == side) hit else 0.0
                    val tx = g.c + s * rx * 0.35; val ty = cy - g.s(1.0) - (1 - down) * g.s(5.0)
                    stick(tx, ty, tx + s * g.s(6.0), ty - g.s(5.0), 255)
                    if (!g.compact) ball(3, 255, tx.roundToInt(), ty.roundToInt())
                }
            }
        }
    }

    private val MODAK = art("""
        ........#........
        .......###.......
        .......###.......
        ......#####......
        .....##-#-##.....
        ....##-##-###....
        ...##-#-##-###...
        ..##-##-##-#-##..
        .##-##-###-##-##.
        .##-##-###-##-##.
        ##-##-####-##-###
        ##-##-####-##-###
        .##-##-##-##-###.
        ..#############..""")
    private val SMALL_MODAK = art("""
        ....#....
        ...###...
        ..#-#-#..
        .#-###-#.
        #-##-##-#
        #-##-##-#
        .#######.""")

    /** A steaming modak on its leaf, plumping up on the beat, curls of steam above. */
    private val modak = festive(
        "ganesh-modak", "Modak", "Ganesh Chaturthi: a steaming sweet modak bounces on the beat, steam curling up with the music",
        INDIA, pct("bounce", "Bounce", 0.5f, MUSIC), toggle("steam", "Steam", true, LOOK),
    ) { g, v ->
        val hop = Spring(0.0, stiffness = 0.1, damping = 0.8);
        { m ->
            if (m.hit) hop.kick(g.s(1.3) * v["bounce"])
            val up = hop.step().coerceAtLeast(0.0).roundToInt()
            canvas {
                val pic = if (g.compact) SMALL_MODAK else MODAK
                val y = (if (g.compact) 5 else 9) - up
                if (v.flag("steam")) for (k in -1..1) {
                    val x0 = g.c + k * g.s(6.0)
                    for (j in 0 until if (g.compact) 5 else 11) {
                        val yy = (if (g.compact) 5 else 9) - (if (k == 0) 2 else -(if (g.compact) 1 else 2)) - j
                        val curl = sin(j * (if (g.compact) 0.9 else 0.55) + m.t * PI + k)
                        light((x0 + curl * g.s(1.7)).roundToInt(), yy - up, lv((0.25 + 0.6 * m.pulse) * (1 - j / (if (g.compact) 6.0 else 12.0))))
                    }
                }
                val x = mid - pic[0].length / 2
                pic.forEachIndexed { k, row -> cut(x + row.indexOfFirst { it != '.' } - 1, y + k, row.trim('.').length + 2) }
                paint(pic, x, y, m)
                // The banana leaf.
                val leaf = if (g.compact) 12 else 23
                rect(if (g.compact) 2 else 3, leaf, size - (if (g.compact) 4 else 6), 1, MID + 30)
            }
        }
    }

    /** Garlands of marigolds over the door, swinging; each flower a band, flaring in turn. */
    private val garland = festive(
        "ganesh-garland", "Marigold garlands", "Ganesh Chaturthi: marigold garlands swing over the doorway, every flower lit by a part of the music",
        INDIA, count("strands", "Strands", 3, 5, 5), pct("swing", "Swing", 0.6f),
    ) { g, v ->
        val strands = if (g.compact) 3 + (v.int("strands") - 3) / 2 else v.int("strands");
        { m ->
            canvas {
                for (k in 0 until strands) {
                    val u = k / (strands - 1.0) * 2 - 1
                    val x0 = g.c + u * g.s(9.6)
                    // Longer at the sides, as over a door.
                    val flowers = if (g.compact) 3 + (abs(u) * 2).roundToInt() else 3 + (abs(u) * 2.4).roundToInt()
                    val gap = if (g.compact) 2 else 4
                    for (j in 0 until flowers) {
                        val a = sin(m.t * PI + k * 0.6) * v["swing"] * 0.28
                        val r = (j + 0.6) * gap
                        val x = (x0 + sin(a) * r * (1 + 0.1 * j)).roundToInt(); val y = (g.s(2.0) + cos(a) * r + (1 - u * u) * 0.5).roundToInt()
                        val loud = bandAt(m.bands, j / (flowers - 1.0))
                        val now = (m.beats + k).mod(flowers) == j
                        val b = lv((if (now) 0.6 else 0.3) + 0.25 * loud + 0.35 * m.pulse)
                        if (g.compact) light(x, y, b) else { ball(3, b, x, y); if (now && m.pulse > 0.4f) set(x, y, 0) }
                    }
                }
                rect(0, if (g.compact) 1 else 2, size, 1, beat(m, 0.5))
                if (!g.compact) for (x in 0 until size step 3) line(x, 3, x + 1, 4, MID) // mango leaves along the string
            }
        }
    }

    // ------------------------------------------------------------------ Onam

    /** The flower carpet on a small matrix, for few, some and many petals: '1' to '4' its rings from the inside (the last one single flowers), '#' the middle. */
    private val SMALL_CARPETS = listOf(
        art("""
            .....333.....
            ...4..3..4...
            .............
            .33..222..33.
            .3..2...2..3.
            ...2.111.2...
            4..2.1#1.2..4
            ...2.111.2...
            .3..2...2..3.
            .33..222..33.
            .............
            ...4..3..4...
            .....333....."""),
        art("""
            ....4.3.4....
            .....333.....
            ..33.....33..
            ..3..222..3..
            4...2...2...4
            .3.2.111.2.3.
            33.2.1#1.2.33
            .3.2.111.2.3.
            4...2...2...4
            ..3..222..3..
            ..33.....33..
            .....333.....
            ....4.3.4...."""),
        art("""
            ....4.3.4....
            ...3..3..3...
            ....3...3....
            .3...222...3.
            4.3.2...2.3.4
            ...2.111.2...
            33.2.1#1.2.33
            ...2.111.2...
            4.3.2...2.3.4
            .3...222...3.
            ....3...3....
            ...3..3..3...
            ....4.3.4...."""),
    )

    /** Paints a [pattern] on a small matrix that stands still while a light goes round it, clockwise: [ring] gives a digit's brightness; the light adds to the outermost. */
    private fun MatrixCanvas.carpet(pattern: List<String>, turned: Double, middle: Int, ring: (Int) -> Int) = pattern.forEachIndexed { y, row ->
        row.forEachIndexed { x, c ->
            if (c == '#') light(x, y, middle)
            else if (c != '.') {
                val b = ring(c - '0')
                // Two lights, opposite each other, an eighth of a turn wide.
                val lead = c == '3' && b > 0 && floor((atan2((y - mid).toDouble(), (x - mid).toDouble()) - turned) / (PI / 4) + 0.5).toInt().mod(4) == 0
                light(x, y, if (lead) 255 else b)
            }
        }
    }

    /** Where the light on a small carpet stands: it steps an eighth of a turn at a time. */
    private fun eighths(turned: Double) = floor(turned / (PI / 4)) * PI / 4

    /** A carpet of flowers laid ring by ring, a new ring blooming on every beat. */
    private val pookalam = festive(
        "onam-pookalam", "Pookalam", "Onam: a flower carpet grows a new ring of petals on every beat until it fills the floor",
        INDIA, count("petals", "Petals", 6, 12, 8), count("rings", "Rings", 2, 4, 3), turn = Turn.CLOCKWISE,
    ) { g, v ->
        val petals = v.int("petals")
        val rings = v.int("rings")
        var turned = 0.0;
        { m ->
            turned += v.spinRate * (if (g.compact) 0.02 + 0.02 * m.energy else 0.004 + 0.006 * m.energy)
            val laid = m.beats.mod(rings + 2) + 1 // it lies whole for two beats, then starts afresh
            fun level(k: Int) = (if (k == laid - 1) 0.55 else 0.3) + 0.2 * bandAt(m.bands, k / (rings - 1.0).coerceAtLeast(1.0)) + 0.35 * m.pulse
            canvas {
                if (g.compact) return@canvas carpet(SMALL_CARPETS[if (petals < 8) 0 else if (petals < 11) 1 else 2], eighths(turned), 255) { k -> if (k <= min(laid, rings)) lv(level(k - 1)) else 0 }
                val wide = (g.r + 0.3 - 2.6) / rings
                softPolar { d, a ->
                    if (d < 1.9) return@softPolar 1.0
                    var b = 0.0
                    for (k in 0 until min(laid, rings)) {
                        val inner = 2.6 + wide * k
                        val outer = inner + wide * (if (k == laid - 1) easeOut(m.phase * 2.5) else 1.0)
                        if (d < inner || d > outer) continue
                        // Rings by turns: plump petals, and a garland with a scalloped edge.
                        val at = a - turned + (k % 2) * PI / petals
                        val on = if (k % 2 == 0) petal(d, at, petals, inner, outer, min(3.4, (inner + outer) * sin(PI / petals) - 0.9)) > 0
                        else d < inner + (outer - inner) * (0.62 + 0.3 * abs(cos(at * petals / 2.0)))
                        if (on) b = level(k)
                    }
                    b
                }
            }
        }
    }

    /** The long hull and its high stern. */
    private val SMALL_BOAT = art("""
        ...........#.
        ...........#.
        ...........##
        ...........##
        ...........##
        ...........#.
        ############.
        .##########..""")

    /** A snake boat race: the long hull rears up, every oar pulls on the beat, water streams past. */
    private val snakeBoat = festive(
        "onam-boat", "Snake boat", "Onam: a snake boat races on, all its oars pulling on every beat and the water rushing past",
        INDIA, count("oars", "Oars", 4, 8, 6), pct("waves", "Waves", 0.6f),
    ) { g, v ->
        val pull = Spring(0.0, stiffness = 0.12, damping = 0.75)
        var ahead = 0.0;
        { m ->
            if (m.hit) pull.kick(1.0)
            val surge = pull.step()
            ahead += g.s(0.1 + 0.15 * m.energy + 0.5 * m.pulse)
            if (g.compact) canvas {
                val b = beat(m, 0.6)
                paint(SMALL_BOAT, 0, 1, m, b)
                // The crew: a head and shoulders each, with room between.
                val crew = v.int("oars") / 2
                for (k in 0 until crew) {
                    val x = if (crew == 2) 3 + 4 * k else if (crew == 3) 2 + 3 * k else 1 + 2 * k
                    light(x, 4, b)
                    for (y in 5..6) { light(x, y, b); if (crew < 4) light(x - 1, y, b) }
                }
                if (v["waves"] > 0) for (x in 0..11) if ((x + ahead.toInt()).mod(3) == 0) light(x, 9, lv(0.12 + 0.42 * v["waves"]))
            } else canvas {
                val y = 12
                val shift = (surge * g.s(0.8)).roundToInt()
                val b = beat(m, 0.5)
                // The hull: nearly level, its stern sweeping high.
                fun keel(x: Int): Int { val u = (x - shift) / g.last.toDouble(); return y + 2 - (if (u < 0.32) (0.32 - u).let { it * it * g.s(105.0) } else if (u > 0.85) (u - 0.85) * g.s(14.0) else 0.0).roundToInt() }
                for (x in 0 until size) for (k in 0 until 2) light(x, keel(x) + k, b)
                val oars = v.int("oars")
                for (k in 0 until oars) {
                    val x = (g.s(8.5) + k * g.s(13.0) / (oars - 1)).roundToInt() + shift
                    // Head, body, and an oar that swings from forward to back through the beat.
                    val sway = if (m.phase < 0.4f) -1 else 0
                    rect(x, y - 1, 1, 3, b); ball(1, b, x + sway, y - 3); light(x + sway, y - 2, b)
                    val back = 1 - 2 * easeOut(m.phase * 1.6)
                    stick(x.toDouble(), keel(x) + 1.0, x + back * g.s(3.0), keel(x) + g.s(5.0), beat(m, 0.4) * 3 / 4)
                }
                for (row in 0 until 3) for (x in 0 until size) {
                    val yy = 19 + row * 2 + (sin((x + ahead * (1 + 0.3 * row)) * 0.5 + row) * v["waves"] * 1.2).roundToInt()
                    if ((x + ahead.toInt() + row * 3).mod(7) < 5) light(x, yy, lv(0.2 + 0.4 * m.pulse))
                }
            }
        }
    }

    /** A festival parasol from the side: a domed silk canopy twirling on its pole, tassels jumping round its hem. */
    private val parasol = festive(
        "onam-parasol", "Festival parasol", "Onam: a silk parasol is twirled and lifted on every beat, its panels lit by the music and the tassels round its hem dancing",
        INDIA, count("panels", "Panels", 6, 12, 8), pct("fringe", "Tassels", 0.7f, MUSIC), turn = Turn.CLOCKWISE,
    ) { g, v ->
        val panels = v.int("panels")
        val lift = Spring(0.0, stiffness = 0.16, damping = 0.7)
        var turned = 0.0
        var kick = 0.0;
        { m ->
            kick = kick * 0.92 + if (m.hit) 0.03 else 0.0
            turned += v.spinRate * (0.012 + 0.02 * m.energy + kick)
            lift.target = m.pulse.toDouble()
            canvas {
                val up = (lift.step() * g.s(2.0)).roundToInt()
                val hem = (if (g.compact) 7 else 13) - up // the canopy's lowest row
                val tall = if (g.compact) 5 else 9
                val wide = if (g.compact) 5.5 else 11.5
                val b = beat(m, 0.5)
                // Pole and finial.
                rect(mid, hem + 1, 1, size, if (g.compact) MID else MID + 40)
                light(mid, hem - tall, 255)
                if (!g.compact) { light(mid, hem - tall - 1, 255); light(mid, hem - tall - 2, 255) }
                for (row in 0 until tall) {
                    val y = hem - row
                    val half = wide * kotlin.math.sqrt((1 - (row / (tall - 0.2)) * (row / (tall - 0.2))).coerceAtLeast(0.02))
                    for (x in 0 until size) {
                        val dx = (x - mid) / half
                        if (abs(x - mid) > half) continue
                        // Which panel faces us here, on a dome that turns.
                        val at = wrap(kotlin.math.asin(dx.coerceIn(-1.0, 1.0)) - turned, TAU) / TAU * panels
                        val k = at.toInt().mod(panels)
                        if (g.compact) set(x, y, if (row == 0 || row == tall - 1) b else if (k % 2 == 0) b else MID / 2)
                        else set(x, y, if (row == 0) b else if (k % 2 == 0) lv(0.35 + 0.25 * bandAt(m.bands, k / (panels - 1.0)) + 0.4 * m.pulse) else MID / 3)
                    }
                }
                // Tassels hang from the hem and are thrown up by the beat.
                val gap = if (g.compact) 2 else 3
                val long = 1 + (v["fringe"] * (if (g.compact) 1.4 else 3.0) * (if (g.compact) m.pulse else 0.4f + 0.6f * m.pulse)).roundToInt()
                for (x in mid % gap until size step gap) if (x != mid && abs(x - mid) <= wide) rect(x, hem + (if (g.compact) 1 else 1), 1, long, b)
            }
        }
    }

    // ------------------------------------------------------------------ Navratri and Durga Puja

    /** Two clean dandiya sticks held in low hands, meeting on the beat; the clack is three short ticks above. */
    private val dandiya = festive(
        "navratri-dandiya", "Dandiya", "Navratri: two dandiya sticks swing in and clack together on every beat",
        INDIA, pct("swing", "Swing", 0.6f), toggle("clack", "Clack marks", true, LOOK), toggle("bands", "Striped sticks", false, LOOK),
    ) { g, v ->
        val apart = Spring(0.0, stiffness = 0.2, damping = 0.7);
        { m ->
            apart.target = sin(PI * m.phase) * (0.25 + 0.75 * v["swing"])
            val open = apart.step().coerceIn(-0.05, 1.0)
            canvas {
                val b = beat(m, 0.5)
                val handX = if (g.compact) 5.0 else 9.0; val handY = if (g.compact) 10.0 else 20.0
                val long = if (g.compact) 9.0 else 19.0
                for (s in intArrayOf(-1, 1)) {
                    // Leaning in to cross near the tips, upright when apart.
                    val a = 0.62 - 0.75 * open
                    val hx = g.c + s * handX; val dirX = -s * sin(a); val dirY = -cos(a)
                    if (g.compact) stick(hx, handY, hx + dirX * long, handY + dirY * long, b)
                    else for (y in 0 until size) for (x in 0 until size) {
                        val px = x - hx; val py = y - handY
                        val u = px * dirX + py * dirY; val w = px * dirY - py * dirX
                        if (u < 0 || u > long || abs(w) > 1.0) continue
                        light(x, y, if (v.flag("bands") && (u / 2.4).toInt() % 3 == 1) 0 else b)
                    }
                    if (g.compact && v.flag("bands")) for (k in intArrayOf(3, 6)) set((hx + dirX * k).roundToInt(), (handY + dirY * k).roundToInt(), MID / 2)
                }
                if (v.flag("clack") && m.phase < 0.45f) {
                    val tick = lv(1.0 - m.phase * 1.4)
                    if (g.compact) { rect(mid, 0, 1, 2, tick); line(mid - 3, 1, mid - 2, 2, tick); line(mid + 3, 1, mid + 2, 2, tick) }
                    else { rect(mid, 0, 1, 4, tick); for (k in intArrayOf(-1, 1)) line(mid + k * 6, 1, mid + k * 4, 4, tick) }
                }
            }
        }
    }

    /** The garba circle from above: dancers go round, step in and clap on the beat, a lamp in the middle. */
    private val garba = festive(
        "navratri-garba", "Garba circle", "Navratri: rings of dancers circle the lamp, stepping in to clap on every beat and swirling out again",
        INDIA, count("dancers", "Dancers", 6, 12, 8), choice("circles", "Circles", listOf("One", "Two"), 1), turn = Turn.CLOCKWISE,
    ) { g, v ->
        val circles = v.int("circles") + 1
        val inward = Spring(0.0, stiffness = 0.12, damping = 0.75)
        var round = 0.0;
        { m ->
            inward.target = m.pulse.toDouble()
            val step = inward.step()
            // They step on between claps.
            round += v.spinRate * (0.006 + 0.014 * m.energy + 0.02 * hop(m))
            canvas {
                for (c in 0 until circles) {
                    // On a small matrix the inner circle holds hands: four dots round the lamp would be a cross.
                    if (g.compact && c == 1) { circle(5, beat(m, 0.4)); continue }
                    val n = if (g.compact) even(g, v.int("dancers")) else v.int("dancers") - c * 2
                    val r = if (g.compact) 5.2 - 1.0 * step else (if (c == 0) g.r - 1.2 else g.s(6.6)) - g.s(if (c == 0) 3.0 else 1.4) * step
                    for (k in 0 until n.coerceAtLeast(3)) {
                        // On a small matrix only poses that are their own mirror image: any other can read as hooks.
                        val a = TAU * k / n.coerceAtLeast(3) + snapped(g, round, n) * (if (c == 0) 1 else -1)
                        val x = (g.c + cos(a) * r).roundToInt(); val y = (g.c + sin(a) * r).roundToInt()
                        val b = lv(0.4 + 0.2 * bandAt(m.bands, k / (n - 1.0)) + 0.4 * m.pulse)
                        if (g.compact) light(x, y, b) else {
                            // A dancer: a head, and a skirt that flares as they turn.
                            ball(3, b, x, y)
                            if (step < 0.4 && c == 0) { val t = a + PI / 2 * (if (c == 0) -1 else 1); light((x + cos(t) * 2).roundToInt(), (y + sin(t) * 2).roundToInt(), b / 2) }
                        }
                    }
                }
                ball(if (g.compact) 1 else if (m.pulse > 0.5f) 5 else 3, 255)
            }
        }
    }

    private val GARBO = art("""
        ....#######....
        .....#####.....
        ...#########...
        ..###########..
        .#############.
        ###+##+#+##+###
        ##+##+###+##+##
        ###############
        ##+##+###+##+##
        .##+##+#+##+##.
        ..###########..
        ....#######....""")
    private val SMALL_GARBO = art("""
        ..#####..
        ...###...
        .#######.
        ##-#-#-##
        #########
        ##-#-#-##
        .#######.
        ..#####..""")

    /** The pierced clay pot with a lamp inside: light streams out of its holes, further on each beat. */
    private val garbo = festive(
        "navratri-garbo", "Garbo lamp", "Navratri: a pierced clay pot glows from inside and light streams from its holes on every beat",
        INDIA, count("beams", "Beams", 8, 16, 12), pct("shine", "Glow", 0.7f, MUSIC),
    ) { g, v ->
        { m ->
            canvas {
                val beams = if (g.compact) v.int("beams") / 2 + 2 else v.int("beams")
                val glow = m.pulse * v["shine"]
                for (k in 0 until beams) {
                    val a = TAU * (k + 0.5) / beams + sin(m.frame * 0.01) * 0.1
                    val loud = bandAt(m.bands, abs(k * 2.0 / beams - 1))
                    val from = if (g.compact) 5.4 else 8.5; val to = from + g.s(1.0) + g.s(5.0) * (0.3 * loud + 0.7 * glow)
                    stick(g.c + cos(a) * from, g.c + sin(a) * from, g.c + cos(a) * to, g.c + sin(a) * to, lv(0.2 + 0.2 * loud + 0.6 * glow))
                }
                if (g.compact) paint(SMALL_GARBO, 2, 2, m, 60) else paint(GARBO, 5, 7, m, 80 + (50 * m.pulse).toInt(), 255)
                if (g.compact) for (y in intArrayOf(5, 7)) for (x in intArrayOf(4, 6, 8)) set(x, y, beat(m, 0.6))
                flame(g.c, if (g.compact) 1 else 6, if (g.compact) 1.0 else 3.0, g.s(3.5 + 2.0 * m.bass), m, 255)
            }
        }
    }

    private val BURNER = art("""
        ###########
        .#########.
        ..#######..
        ....###....
        ....###....
        ...#####...
        ..#######..""")
    private val SMALL_BURNER = art("""
        #######
        .#####.
        ...#...
        .#####.""")

    /** An incense burner danced from side to side, thick smoke swirling up and embers glowing. */
    private val dhunuchi = festive(
        "durga-puja-dhunuchi", "Dhunuchi dance", "Durga Puja: an incense burner is danced from side to side, smoke swirling up from its embers on the beat",
        INDIA, pct("dance", "Dance", 0.6f), pct("smoke", "Smoke", 0.7f),
    ) { g, v ->
        val puffs = Particles(if (g.compact) 14 else 36);
        { m ->
            val x = g.c + swing(m) * v["dance"] * g.s(5.0)
            val top = if (g.compact) 8 else 16
            if (hash01(m.frame, 2) < v["smoke"] * (0.12 + 0.4 * m.pulse)) puffs.spawn(x + (hash01(m.frame, 3) - 0.5) * g.s(4.0), top - 1.0, 0.0, -g.s(0.2 + 0.12 * m.pulse), size = 0.6 + hash01(m.frame, 4), tag = m.frame)
            puffs.step(0.014, drag = 0.995)
            canvas {
                puffs.forEach { i ->
                    val old = 1 - puffs.life[i]
                    val px = puffs.x[i] + sin(old * 9 + puffs.tag[i] * 0.05) * g.s(3.4) * old
                    val b = lv(puffs.life[i] * (0.25 + 0.45 * m.pulse) + 0.08)
                    if (g.compact) light(px.roundToInt(), puffs.y[i].roundToInt(), b) else ball(if (old < 0.25) 1 else if (old < 0.65) 3 else 5, b, px.roundToInt(), puffs.y[i].roundToInt())
                }
                val pic = if (g.compact) SMALL_BURNER else BURNER
                val x0 = x.roundToInt() - pic[0].length / 2
                cut(x0 - 1, top, pic[0].length + 2, 1)
                paint(pic, x0, top, m)
                // Embers along the rim, and tongues of fire on the beat.
                for (k in 0 until pic[0].length step 2) if (hash01(k, m.frame / 6) < 0.7) flame(x0 + k + 0.0, top - 1, if (g.compact) 1.0 else 2.0, g.s(1.0 + 4.0 * m.pulse * hash01(k, m.beats)), m, 255)
            }
        }
    }

    /** A shankha standing on its spout: a short stepped spire, a swollen body with its mouth open on the right, drawn out to a point. */
    private val CONCH = art("""
        ........#........
        .......###.......
        .......---.......
        ......#####......
        .....-------.....
        ....#########....
        ...###########...
        ..-------------..
        ..#############..
        .#####o####---##.
        .####o####-----##
        .###o####------##
        .###o####------##
        .###o####------##
        .####o###------##
        ..###o###-----##.
        ..####o###----##.
        ...###o###---##..
        ....#######--##..
        .....#####---#...
        ......####--##...
        .......###-##....
        ........####.....
        ........###......
        .........##......""")
    private val SMALL_CONCH = art("""
        ....#....
        ...###...
        ...ooo...
        ..#####..
        .ooooooo.
        #########
        ####---##
        ####---##
        .###---#.
        ..##--##.
        ..##--#..
        ...#-##..
        ....##...""")

    /** A conch, its spire up and its mouth to the right: its call rolls out of the mouth in arcs. */
    private val conch = festive(
        "durga-puja-conch", "Conch", "Durga Puja: a conch shell is blown on every beat, its call rolling out of its mouth in arcs",
        INDIA, count("rings", "Arcs", 1, 2, 2), pct("shake", "Shake", 0.5f, MUSIC),
    ) { g, v ->
        { m ->
            canvas {
                val push = (m.pulse * v["shake"] * g.s(2.4)).roundToInt()
                val pic = if (g.compact) SMALL_CONCH else CONCH
                val x0 = (if (g.compact) 1 else 3) - push
                // The call: arcs from the mouth, one after the other.
                val fx = x0 + (if (g.compact) 5 else 12); val fy = if (g.compact) 6 else 12
                val near = if (g.compact) 5.0 else 6.5
                for (k in 0 until v.int("rings")) {
                    val r = near + m.phase * g.s(9.0 + 3 * m.energy) - k * (if (g.compact) 3.0 else 3.4)
                    if (r < near - 0.5) continue
                    leds(lv((1 - m.phase * 0.8) * (1 - 0.22 * k))) { dx, dy ->
                        val x = dx + mid - fx; val y = dy + mid - fy
                        x > 0 && abs(y) * 2 <= x && abs(hypot(x.toDouble(), y.toDouble()) - r) < 0.5
                    }
                }
                paint(pic, x0, 0, m, beat(m, 0.5))
            }
        }
    }

    /** The drum of the festival on its side, plumes nodding at one end, the stick landing on the other. */
    private val dhak = festive(
        "durga-puja-dhak", "Dhak drum", "Durga Puja: a plumed dhak drum booms on every beat, its feathers tossing and its skin throwing out rings",
        INDIA, count("feathers", "Feathers", 3, 7, 5), pct("toss", "Toss", 0.6f, MUSIC),
    ) { g, v ->
        val toss = Spring(0.0, stiffness = 0.09, damping = 0.82);
        { m ->
            if (m.hit) toss.kick(0.5 * v["toss"])
            val lean = toss.step()
            canvas {
                val b = beat(m, 0.45)
                val x0 = if (g.compact) 3 else 6; val x1 = if (g.compact) 9 else 18
                val cy = if (g.compact) 8 else 15
                // The barrel: fatter in the middle, laced from end to end.
                for (x in x0..x1) {
                    val u = (x - x0) * 2.0 / (x1 - x0) - 1
                    val h = ((if (g.compact) 3.4 else 6.6) - (if (g.compact) 1.2 else 2.0) * u * u).roundToInt()
                    val end = x == x0 || x == x1
                    for (y in cy - h..cy + h) {
                        val rim = end || y == cy - h || y == cy + h
                        val lace = if (g.compact) (x + y) % 2 == 0 && (x - x0) % 3 == 0 else (x - x0 + abs(y - cy)) % 4 == 0
                        if (rim) light(x, y, b) else if (lace) light(x, y, MID)
                    }
                }
                // Plumes on the left end.
                val n = if (g.compact) v.int("feathers") / 2 + 1 else v.int("feathers")
                for (k in 0 until n) {
                    val a = -PI / 2 - 0.35 + (k - (n - 1) / 2.0) * (1.7 / n) + lean
                    val long = g.s(9.0) * (0.85 + 0.15 * m.pulse)
                    val fx = x0 + (if (g.compact) 1.0 else 2.0); val fy = cy - g.s(5.0)
                    val tx = fx + cos(a) * long; val ty = fy + sin(a) * long
                    stick(fx, fy, tx, ty, beat(m, 0.35))
                    if (!g.compact) ball(3, beat(m, 0.35), tx.roundToInt(), ty.roundToInt())
                }
                // The stick, landing on the right end, and the boom.
                val lift = sin(PI * m.phase.toDouble()).coerceAtLeast(0.0)
                val hx = x1 + 1.0; val hy = cy - g.s(1.5) - lift * g.s(3.0)
                stick(hx, hy, hx + g.s(5.0), hy - g.s(6.0), 255)
                val r = g.s(2.0) + easeOut(m.phase.toDouble()) * g.s(6.0)
                leds(lv(1 - m.phase * 1.3)) { dx, dy -> val x = dx + g.c - x1; val y = dy + g.c - cy - g.s(2.0); x > 1 && y > -g.s(1.0) && abs(hypot(x, y) - r) < 0.5 }
            }
        }
    }

    // ------------------------------------------------------------------ Dussehra

    /** A bow that stands still and shoots an arrow on every beat: the string snaps straight, the arrow flies off, the next one is nocked and drawn. */
    private val bow = festive(
        "dussehra-bow", "Bow and arrow", "Dussehra: a great bow shoots a blazing arrow on every beat, then draws the next one",
        INDIA, pct("draw", "Draw", 0.7f), pct("sparks", "Fire behind the arrow", 0.7f, MUSIC),
    ) { g, v ->
        val embers = Particles(if (g.compact) 8 else 40)
        val ends = if (g.compact) 3 else 7; val belly = if (g.compact) 6 else 14; val top = if (g.compact) 5 else 10
        val long = if (g.compact) 7 else 13 // the arrow, from nock to tip
        val pull = ((if (g.compact) 1.0 else 2.0) + v["draw"] * (if (g.compact) 2.0 else 5.0)).roundToInt();
        { m ->
            val u = m.phase.toDouble()
            // The nock: flying from full draw, or on the string and drawn back.
            val shot = u < SHOT
            val drawn = if (u < NOCKED) 0 else (pull * easeOut((u - NOCKED) / (0.92 - NOCKED))).roundToInt()
            val nock = if (shot) (ends - pull + u / SHOT * (g.n + pull)).roundToInt() else ends - drawn
            val fire = v["sparks"]
            if (shot && nock > belly && hash01(m.frame, 1) < fire) embers.spawn(nock.toDouble(), g.c + (hash01(m.frame, 2) - 0.5) * g.s(3.0), g.s(0.1), g.s(0.06) * (hash01(m.frame, 3) - 0.3), tag = 1)
            embers.step(0.06)
            canvas {
                val b = beat(m, 0.5)
                if (fire > 0) specks(embers, 200)
                // Its way through the air glows on for a moment.
                val glow = lv(fire * (1 - u / NOCKED) * 0.5)
                if (glow > 0) for (x in belly + 1 until if (shot) nock else g.n) if (x > nock - g.s(16.0) * fire || !shot) light(x, mid, glow)
                var before = Int.MIN_VALUE
                for (dy in -top..top) {
                    // A clean arc: deep at the grip, the tips curling back out.
                    val e = abs(dy) / top.toDouble()
                    val x = (ends + (belly - ends) * sqrt(1 - e * e * 0.97)).roundToInt()
                    val from = if (before == Int.MIN_VALUE) x else before
                    for (k in min(from, x)..max(from, x)) if (k == x || abs(k - x) < abs(from - x)) light(k, mid + dy, b)
                    if (!g.compact) light(x + 1, mid + dy, b)
                    before = x
                }
                // The string: humming once let go, then drawn back from both tips.
                val hum = if (shot && !g.compact && m.frame / 3 % 2 == 0) 1 else 0
                for (s in intArrayOf(-1, 1)) stick(ends.toDouble(), (mid + s * top).toDouble(), (ends - drawn + hum).toDouble(), g.c, MID + 30)
                if (!shot && u < NOCKED) return@canvas
                rect(nock, mid, long, 1, 255)
                val tip = nock + long - 1
                val head = if (g.compact) 1 else 3
                for (k in 0..head) rect(tip - k, mid - k, 1, 2 * k + 1, 255)
                if (!g.compact) for (k in 0..1) for (s in intArrayOf(-1, 1)) line(nock + 1 + k * 2, mid + s, nock + k * 2, mid + s * 2, 255)
            }
        }
    }

    /** Parts of a beat: until when the arrow flies, and when the next one is on the string. */
    private const val SHOT = 0.48
    private const val NOCKED = 0.56

    /* Taken out for now (too graphic, waiting for a review). To bring it back, uncomment this and its name in [all].

    /** The effigy as they build it: a tall crown, a row of heads, a wide tunic with a sash and a flared skirt, the arms at its sides. */
    private val EFFIGY = art("""
        ............#............
        ...........###...........
        ..........#.#.#..........
        ..........#####..........
        ....#....#######....#....
        .ooo.ooo.#-###-#.ooo.ooo.
        .o-o.o-o.#######.o-o.o-o.
        .ooo.ooo.#-----#.ooo.ooo.
        .........###o###.........
        ...........###...........
        ......#############......
        .....###############.....
        ....###.#########.###....
        ....##..####o####..##....
        ....##..####o####..##....
        ....##..####o####..##....
        ....##..ooooooooo..##....
        ....##..#########..##....
        .......###########.......
        .......###########.......
        ......#############......
        ......#############......
        ......#############......
        ........###...###........
        ........###...###........""")
    private val SMALL_EFFIGY = art("""
        ......#......
        .....###.....
        ....#####....
        .o.o#-#-#o.o.
        ....##-##....
        .....###.....
        ..#########..
        ..#.#####.#..
        ..#.ooooo.#..
        ..#.#####.#..
        ...#######...
        ...#######...
        ....##.##....""")

    /** The many-headed effigy, lit at its feet: fire climbs it beat by beat until it bursts. */
    private val effigy = festive(
        "dussehra-effigy", "Burning effigy", "Dussehra: fire climbs the many-headed effigy beat by beat until it goes up in a burst of sparks",
        INDIA, count("steps", "Beats to burn", 4, 12, 8), pct("fire", "Fire", 0.6f, MUSIC),
    ) { g, v ->
        val steps = v.int("steps")
        val pic = if (g.compact) SMALL_EFFIGY else EFFIGY;
        { m ->
            val at = m.beats.mod(steps + 2)
            canvas {
                if (at >= steps) {
                    // It goes up: one round burst of sparks, then the fire burns down.
                    val gone = (at - steps) + m.phase.toDouble()
                    val r = g.r * easeOut(gone * 0.8)
                    val rays = if (g.compact) 8 else 16
                    if (gone < 1.3) for (k in 0 until rays) for (tail in 0..(if (g.compact) 1 else 3)) {
                        val a = TAU * (k + 0.5 * (tail % 2) * (if (g.compact) 0 else 1)) / rays
                        val d = r - tail * (if (g.compact) 1.0 else 1.6)
                        if (d > g.s(2.0)) light((g.c + cos(a) * d).roundToInt(), (g.c - g.s(1.0) + sin(a) * d).roundToInt(), lv((1.3 - gone) * (1 - 0.22 * tail)))
                    }
                    val low = g.s(4.0 + 7.0 * m.pulse * v["fire"]) * (1.2 - 0.4 * gone)
                    for (x in 0 until size) fire(x, g.last, low * (1 - abs(x - mid) / (g.r + 1.0)), m)
                    return@canvas
                }
                paint(pic, 0, 0, m, lv(0.33 + 0.27 * m.pulse))
                // The fire stands in front of it, wide at the feet, its tongues climbing; a dark line keeps the two apart.
                val climb = (at + easeOut(m.phase.toDouble())) / steps * g.n * 0.62 + g.s(3.0) + g.s(3.0) * m.pulse * v["fire"]
                for (x in 0 until size) {
                    val high = climb * (1.0 - 0.75 * abs(x - mid) / g.r)
                    cut(x, size - tongue(x, high, m).roundToInt() - 1, 1, size)
                    fire(x, g.last, high, m)
                }
            }
        }
    }

    /** How high the fire stands in column [x] about [high]: tall and short tongues by turns, licking now and then. */
    private fun MatrixCanvas.tongue(x: Int, high: Double, m: MusicPulse): Double {
        val wide = if (surface.compact) 1 else 2
        val k = (x - mid + 60 * wide) / wide
        val lick = hash01(k, m.frame / 9 + k % 3)
        return (high * (if (k % 2 == 0) 1.0 else 0.72) + (lick - 0.5) * size * 0.14).coerceAtLeast(0.0)
    }

    /** One column of fire from row [foot] up to its [tongue]: bright at the tip, a shade deeper below. */
    private fun MatrixCanvas.fire(x: Int, foot: Int, high: Double, m: MusicPulse) {
        val top = size - tongue(x, high, m).roundToInt()
        for (y in max(0, top)..foot) light(x, y, if (y - top <= size / 6) lv(0.75 + 0.25 * m.pulse) else lv(0.42 + 0.18 * m.pulse))
    }
    */

    /** From the side, walking left: domed head, eye and tusk, a big ear drawn in dark, a cloth over the round back with a seat on it. Legs, trunk and tail move by themselves. */
    private val ELEPHANT = art("""
        ...........#######.....
        ...........#.#.#.#.....
        ....###....#.#.#.#.....
        ..#######.###########..
        .#########.ooooooo####.
        .##########-ooooooo####
        ##-####-###-ooooooo####
        #######-###-ooooooo####
        #######-###-ooooooo####
        ####-##-###-ooooooo####
        ###-.##--#-#ooooooo####
        ##.##.##--#############
        ##.#..#################
        ##....#################""")
    private val SMALL_ELEPHANT = art("""
        .###..ooo...
        ##########..
        #-##-######.
        ####-######.
        #.##-#######
        #..#########""")

    /** The elephant of the procession, stepping on the beat, its trunk swinging, a dressed seat on its back. */
    private val elephant = festive(
        "dussehra-elephant", "Procession elephant", "Dussehra: a dressed-up elephant leads the procession, a step on every beat and its trunk swinging along",
        INDIA, pct("trunk", "Trunk swing", 0.6f), toggle("lamps", "Procession lamps", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.45)
                val small = g.compact
                val pic = if (small) SMALL_ELEPHANT else ELEPHANT
                val x0 = 1; val y0 = if (small) 2 else 3
                if (v.flag("lamps")) for (x in (if (small) 0 else 1) until size step if (small) 3 else 4) {
                    // Strings of lamps passing by, every other one lit on a beat.
                    val at = Math.floorMod(x + m.beats, size)
                    light(at, if (small) 1 else (3 - 2 * sin(PI * at / g.last)).roundToInt(), if ((x + m.beats) % 2 == 0) b else MID)
                }
                // Dark round it, so it stands clear of the lamps.
                pic.forEachIndexed { k, row -> cut(x0 + row.indexOfFirst { it != '.' } - 1, y0 + k, row.trim('.').length + 2) }
                paint(pic, x0, y0, m, b)
                // Four legs, two in front and two behind, a dark gap between any two; they step by turns.
                val legs = if (small) SMALL_LEGS else LEGS
                val foot = y0 + pic.size
                legs.forEachIndexed { k, x ->
                    val lift = if (m.phase < 0.55f && k % 2 == m.clock.mod(2)) (if (small) 1 else 2) else 0
                    rect(x, foot, if (small) 1 else 3, (if (small) 3 else 4) - lift, b)
                }
                // The trunk hangs from the forehead and curls at the tip; the tail flicks the other way.
                val sway = swing(m) * v["trunk"]
                val trunk = if (small) 3 else 5
                for (k in 0 until trunk) {
                    val u = (k + 1.0) / trunk
                    val x = (1 + u * (if (small) 0.5 else 1.6) + (if (small) 1.0 else 1.8) * sway * u * u).roundToInt()
                    light(x, foot + k, b)
                    if (!small) { light(x + 1, foot + k, b); if (k == trunk - 1) light(x + 2, foot + k, b) }
                }
                val end = x0 + pic[0].length
                if (small) { light(end - 1, foot, MID) }
            }
        }
    }

    /** The left LED of each leg, front to back. */
    private val LEGS = listOf(7, 11, 15, 19)
    private val SMALL_LEGS = listOf(4, 6, 9, 11)

    // ------------------------------------------------------------------ Diwali

    private val DIYA = art("""
        ##.................##
        ####.............####
        .###################.
        .#-##-##-##-##-##-##.
        ..#################..
        ...###############...
        .....###########.....
        .......#######.......""")
    private val SMALL_DIYA = art("""
        #.........#
        ##.......##
        .#########.
        .#########.
        ...#####...""")

    /** A clay lamp: one clear flame that leaps with the beat, warm light standing round it. */
    private val diya = festive(
        "diwali-diya", "Diya", "Diwali: a clay lamp with one tall flame that leaps on every beat and fills the dark with light",
        INDIA, pct("flame", "Flame", 0.6f, MUSIC), choice("halo", "Light", listOf("Glow", "Rays", "None"), 0, LOOK),
    ) { g, v ->
        val high = Spring(0.2, stiffness = 0.12, damping = 0.72);
        { m ->
            high.target = 0.15 + v["flame"] * (0.25 * m.bass + 0.75 * m.pulse)
            val h = high.step().coerceIn(0.0, 1.05)
            canvas {
                val foot = if (g.compact) 8 else 15
                val cy = foot - g.s(5.0)
                when (v.int("halo")) {
                    0 -> if (g.compact) { circle(13, lv(0.1 + 0.5 * m.pulse)); cut(0, 6, size, 7) } else {
                        // Rings of light, dimmer the further out, wider on the beat.
                        val reach = 8.0 + 6.0 * m.pulse
                        leds(255) { dx, dy ->
                            val d = hypot(dx.toDouble(), dy + mid - cy)
                            if (d < reach) light(dx + mid, dy + mid, lv(0.34 * (1 - d / reach) * (0.6 + 0.4 * m.pulse)))
                            false
                        }
                    }
                    1 -> for (k in 0..6) {
                        val a = -PI + PI * k / 6
                        val r = if (g.compact) 5.0 else 8.5
                        val out = r + (if (g.compact) 1.6 else 3.6) * m.pulse
                        if (m.pulse > 0.12f) stick(g.c + cos(a) * r, cy + sin(a) * r, g.c + cos(a) * out, cy + sin(a) * out, lv(0.2 + 0.8 * m.pulse))
                    }
                }
                flame(g.c, foot, if (g.compact) 3.2 else 7.6, g.s(8.0 + 7.0 * h), m, beat(m, 0.7), heart = if (g.compact) -1 else MID)
                val pic = if (g.compact) SMALL_DIYA else DIYA
                val x = mid - pic[0].length / 2; val y = if (g.compact) 7 else 14
                paint(pic, x, y, m)
            }
        }
    }

    /* Taken out for now (too many flames: the one Diya says it better). To bring it back, uncomment this and its name in [all].

    private val LITTLE_DIYA = art("""
        #.....#
        #######
        .#####.
        ..###..""")

    /** Little lamps set out in rows, each flame a part of the music. */
    private val diyas = festive(
        "diwali-diyas", "Rows of diyas", "Diwali: little lamps in two rows, every flame dancing to its own part of the music",
        INDIA, count("lamps", "Lamps", 3, 5, 5), pct("flame", "Flames", 0.7f, MUSIC),
    ) { g, v ->
        val n = v.int("lamps")
        val high = List(n) { Spring(0.2, stiffness = 0.16, damping = 0.68) }
        // Two lamps over three would be a face on a small matrix: there the longer row is the upper one.
        val front = if (n == 4 || g.compact && n == 5) 2 else 3;
        { m ->
            canvas {
                for (k in 0 until n) {
                    val low = k < front
                    val inRow = if (low) front else n - front
                    val place = if (low) k else k - front
                    val step = if (g.compact) 4 else 8
                    val x = mid + ((place - (inRow - 1) / 2.0) * step).roundToInt()
                    val foot = if (n == 3) (if (g.compact) 8 else 15) else if (low) (if (g.compact) 10 else 19) else if (g.compact) 5 else 9
                    high[k].target = max(bandAt(m.bands, k / (n - 1.0)), 0.7 * m.pulse) * v["flame"]
                    val h = high[k].step().coerceIn(0.0, 1.0)
                    if (g.compact) {
                        // A bowl with its rim up on both sides, so that lamp and flame never read as a cross.
                        for (side in intArrayOf(-1, 1)) light(x + side, foot, beat(m)); rect(x - 1, foot + 1, 3, 1, beat(m))
                        rect(x, foot - 1 - (h * 2.4).roundToInt(), 1, 1 + (h * 2.4).roundToInt(), 255)
                    } else {
                        flame(x.toDouble(), foot - 1, 3.0, 3.0 + 4.0 * h, m, lv(0.65 + 0.35 * m.pulse))
                        paint(LITTLE_DIYA, x - 3, foot - 1, m)
                    }
                }
            }
        }
    }

    /** Lamps set out in a circle, seen from above, the light passed from one to the next. */
    private val diyaRing = festive(
        "diwali-diya-ring", "Circle of diyas", "Diwali: a circle of lamps round a flower of petals, light passed from one to the next on every beat",
        INDIA, count("lamps", "Lamps", 6, 12, 8), toggle("flower", "Flower in the middle", true, LOOK), turn = Turn.CLOCKWISE,
    ) { g, v ->
        val n = if (g.compact) (if (v.int("lamps") < 7) 6 else if (v.int("lamps") < 10) 8 else 12) else v.int("lamps");
        { m ->
            canvas {
                val lit = (m.beats * v.spinRate).toInt().mod(n)
                for (k in 0 until n) {
                    val a = TAU * k / n - PI / 2
                    val behind = (lit - k).mod(n)
                    // The one being lit flares; those behind it burn on, ever lower.
                    val b = if (behind == 0) 255 else lv(0.7 - 0.5 * behind / n + 0.2 * m.pulse)
                    if (g.compact) {
                        val x = (g.c + cos(a) * 5.0).roundToInt(); val y = (g.c + sin(a) * 5.0).roundToInt()
                        light(x, y, b)
                        if (behind == 0) light((g.c + cos(a) * 6.2).roundToInt(), (g.c + sin(a) * 6.2).roundToInt(), 255)
                    } else {
                        val r = 8.4
                        ball(3, b, (g.c + cos(a) * r).roundToInt(), (g.c + sin(a) * r).roundToInt())
                        val out = 10.0 + (if (behind == 0) 1.0 + 1.4 * m.pulse else 0.6 * bandAt(m.bands, k / (n - 1.0)))
                        stick(g.c + cos(a) * 10, g.c + sin(a) * 10, g.c + cos(a) * out, g.c + sin(a) * out, b)
                    }
                }
                if (v.flag("flower")) {
                    if (g.compact) { ball(if (m.pulse > 0.5f) 5 else 3, beat(m)); if (m.pulse > 0.5f) set(mid, mid, 0) }
                    else polar { d, a -> val petal = 2.6 + (1.4 + 1.2 * m.pulse) * abs(cos(a * 3)); if (d < 1.2) 0 else if (d <= petal) beat(m) else 0 }
                }
            }
        }
    }
    */

    /** Rangolis for a small matrix, for few, some and many petals: a flower ('1', '#' its middle) and dots of powder ('3') round it. */
    private val SMALL_RANGOLIS = listOf(
        art("""
            ....3...3....
            ......1......
            .....111.....
            .11..111..11.
            .111..1..111.
            ...11...11...
            3.....#.....3
            ...11...11...
            .111..1..111.
            .11..111..11.
            .....111.....
            ......1......
            ....3...3...."""),
        art("""
            ....3...3....
            ......1......
            ..11.111.11..
            ..11.111.11..
            3...1.1.1...3
            ..11.....11..
            .1111.#.1111.
            ..11.....11..
            3...1.1.1...3
            ..11.111.11..
            ..11.111.11..
            ......1......
            ....3...3...."""),
        art("""
            ....3.1.3....
            ...1..1..1...
            ....1.1.1....
            .1.........1.
            3.1..111..1.3
            ....1...1....
            111.1.#.1.111
            ....1...1....
            3.1..111..1.3
            .1.........1.
            ....1.1.1....
            ...1..1..1...
            ....3.1.3...."""),
    )

    /** One rangoli that slowly turns as a whole and opens wide on the beat; every eight beats the next one is laid over it from the middle. */
    private val rangoli = festive(
        "diwali-rangoli", "Rangoli", "Diwali: a rangoli of petals and dots turns slowly and opens wide on every beat, a new one laid from the middle every eight",
        INDIA, count("petals", "Symmetry", 6, 12, 8), toggle("changes", "New patterns", true, MUSIC), turn = Turn.CLOCKWISE,
    ) { g, v ->
        val sym = v.int("petals")
        var turned = 0.0;
        { m ->
            turned += v.spinRate * (if (g.compact) 0.02 + 0.02 * m.energy else 0.004 + 0.007 * m.energy)
            val look = if (v.flag("changes")) m.clock / 8 else 0
            // How far the new pattern has been laid over the last one.
            val front = if (v.flag("changes") && look > 0 && m.clock % 8 == 0) easeOut(m.phase.toDouble()) * (g.r + 2) else 99.0
            canvas {
                if (g.compact) {
                    // The flower and a ringed one by turns.
                    val kind = if (sym < 8) 0 else if (sym < 11) 1 else 2
                    fun lay(which: Int) {
                        carpet((if (which % 2 == 0) SMALL_RANGOLIS else SMALL_CARPETS)[kind], eighths(turned), 255) { k -> if (k > 3) 0 else if (k == 3 && which % 2 == 0) beat(m, 0.3) else beat(m, 0.5) }
                    }
                    if (front < 90) {
                        lay(look - 1)
                        val r = front.toInt()
                        val old = raw.copyOf()
                        clear()
                        lay(look)
                        for (i in raw.indices) if (hypot((i % size - mid).toDouble(), (i / size - mid).toDouble()) > r - 1) raw[i] = old[i]
                    } else lay(look)
                    return@canvas
                }
                val zoom = 0.86 + 0.14 * m.pulse
                // So much of it is lit that a stronger beat would count as a flash and be held back.
                val inner = beat(m, 0.7) / 255.0
                val outer = 0.55 + 0.15 * m.mids + 0.3 * m.pulse
                softPolar { d, a -> if (d in front - 1.2..front) 0.0 else pattern((if (d < front) look else look - 1).mod(3), sym, d / zoom, a - turned, inner, outer) }
            }
        }
    }

    /** How bright one of the three large rangolis is, [d] LEDs out and at angle [a]: bold petals and dots, no thin lines, so it keeps its shape at any turn. */
    private fun pattern(look: Int, n: Int, d: Double, a: Double, inner: Double, outer: Double): Double {
        val gap = PI / n
        /** The widest a petal can be [at] LEDs out and stay apart from the next. */
        fun room(at: Double, most: Double) = min(most, 2 * at * sin(gap) - 0.9 - 0.1 * (n - 6))
        fun dot(at: Double, r: Double, turn: Double): Boolean {
            val off = wrap(a + turn + gap, 2 * gap) - gap
            return hypot(d * cos(off) - at, d * sin(off)) < r
        }
        if (d < 1.6) return 1.0
        val scallop = abs(cos(a * n / 2.0))
        return when (look) {
            // One flower of long petals, a big dot of powder between any two tips.
            0 -> if (petal(d, a, n, 2.4, 11.6, room(8.2, 4.6)) > 0) inner else if (dot(10.4, 1.3, gap)) outer else 0.0
            // Two rows of petals, the outer ones over the gaps.
            1 -> if (petal(d, a, n, 2.4, 6.9, room(5.0, 3.2)) > 0) inner else if (petal(d, a + gap, n, 6.4, 12.4, room(9.6, 4.6)) > 0) outer else 0.0
            // A flower in a broad scalloped border.
            else -> if (petal(d, a, n, 2.4, 7.4, room(5.4, 3.4)) > 0) inner else if (d in 8.4..10.0 + 2.4 * scallop) outer else 0.0
        }
    }

    /** A flowerpot firework: a fountain of sparks roaring up on the beat and raining down in a dome. */
    private val anar = festive(
        "diwali-anar", "Anar fountain", "Diwali: a flowerpot firework roars up on every beat, its sparks arching over and raining down",
        INDIA, pct("height", "Height", 0.7f), pct("sparks", "Sparks", 0.6f), fadeMs = 320f,
    ) { g, v ->
        val sparks = Particles(if (g.compact) 50 else 240);
        { m ->
            val rate = (if (g.compact) 0.5 else 1.8) + v["sparks"] * (if (g.compact) 1.5 else 5.0) * (0.3 + 0.7 * m.pulse)
            for (k in 0 until (rate + hash01(m.frame, 9)).toInt()) {
                val a = -PI / 2 + (hash01(m.frame, k) - 0.5) * 0.75
                val sp = sqrt(g.s(1.0)) * (0.55 + 0.35 * v["height"]) * (0.62 + 0.4 * m.pulse) * (0.75 + 0.35 * hash01(k, m.frame)) * (if (g.compact) 0.95 else 1.0)
                sparks.spawn(g.c, g.n - g.s(5.0), cos(a) * sp, sin(a) * sp, tag = k)
            }
            sparks.step(0.014, 0.018)
            canvas {
                sparks.forEach { i ->
                    val crackle = if (hash01(i, m.frame / 3) < 0.25 * m.treble) 0.3 else 1.0
                    light(sparks.x[i].roundToInt(), sparks.y[i].roundToInt(), lv(sparks.life[i] * crackle * (0.45 + 0.55 * m.pulse) + 0.05))
                }
                // The pot.
                val y = if (g.compact) 10 else 20
                for (k in 0..(if (g.compact) 2 else 4)) rect(mid - 1 - k, y + k, 3 + 2 * k, 1, if (k == 2) MID else beat(m, 0.5))
            }
        }
    }

    /** The kandil's paper body: a cap, a diamond window over the lamp, and the rim its tails are tied to. */
    private val KANDIL = art("""
        ....#####....
        ...#######...
        ..#o..O..o#..
        .#...OOO...#.
        #...OOOOO...#
        #..OOOOOOO..#
        #.OOOOOOOOO.#
        #..OOOOOOO..#
        #...OOOOO...#
        .#...OOO...#.
        ..#o..O..o#..
        ..#########..
        ..#########..""")
    private val SMALL_KANDIL = art("""
        ...###...
        ..#...#..
        .#.OOO.#.
        #..OOO..#
        .#.OOO.#.
        ..#...#..
        .#######.""")

    /** An eight-sided paper sky lantern on its string: the lamp glows in its window, and a curtain of tails is tied along its lower rim. */
    private val kandil = festive(
        "diwali-kandil", "Akash kandil", "Diwali: an eight-sided paper sky lantern sways overhead, its lamp glowing with the bass and its tails swinging after it",
        INDIA, count("tails", "Tails", 3, 5, 5), pct("sway", "Sway", 0.6f),
    ) { g, v ->
        val sway = Spring(0.0, stiffness = 0.1, damping = 0.78)
        val past = DoubleArray(24);
        { m ->
            sway.target = if (m.clock % 2 == 0) 1.0 else -1.0 // off to the other side on the beat
            past.copyInto(past, 1, 0, past.size - 1)
            past[0] = sway.step() * v["sway"] * (if (g.compact) 1.4 else 3.0)
            canvas {
                val pic = if (g.compact) SMALL_KANDIL else KANDIL
                val top = if (g.compact) 1 else 2
                val b = beat(m, 0.5)
                val lamp = lv(0.3 + 0.7 * max(m.bass, m.pulse))
                val x = past[0].roundToInt()
                stick(g.c, 0.0, g.c + x, top.toDouble(), MID)
                val left = mid + x - pic[0].length / 2
                pic.forEachIndexed { dy, row -> row.forEachIndexed { dx, c -> when (c) { '#' -> light(left + dx, top + dy, b); 'O' -> light(left + dx, top + dy, lamp); 'o' -> light(left + dx, top + dy, lamp / 2) } } }
                // Tied to the rim: a tail starts right under it, where it is now, and each length follows a little later.
                val n = v.int("tails")
                val at = if (g.compact) (if (n == 3) intArrayOf(-2, 0, 2) else intArrayOf(-3, -1, 1, 3)) else when (n) { 3 -> intArrayOf(-4, 0, 4); 4 -> intArrayOf(-4, -1, 1, 4); else -> intArrayOf(-4, -2, 0, 2, 4) }
                val foot = top + pic.size
                val long = if (g.compact) (if (n == 5) 5 else 4) else 11
                val bend = if (g.compact) 3 else 4 // rows to a step sideways, so each tail stays one line
                for (j in 0 until long) {
                    val late = past[(j * (if (g.compact) 2 else 1) + 1).coerceAtMost(past.lastIndex)].roundToInt().coerceIn(x - j / bend, x + j / bend)
                    for (t in at) light(mid + t + (if (j == 0) x else late), foot + j, if (j == 0) b else b * 3 / 4)
                }
            }
        }
    }

    private val SMALL_PAPER = art("""
        ...###...
        .#######.
        #-##-##-#
        #-##-##-#
        #-##-##-#
        .#######.
        ...###...
        ....o....
        ....o....""")
    private val TINY_PAPER = art("""
        .###.
        #-#-#
        #-#-#
        #-#-#
        .###.
        ..o..
        ..o..""")

    /** Round paper lanterns on strings, ribs curving round them, a tassel below each. */
    private val lanterns = festive(
        "diwali-lanterns", "Paper lanterns", "Diwali: round paper lanterns hang in the dark, ribs and tassels swaying, each glowing with its own part of the music",
        INDIA, count("lanterns", "Lanterns", 1, 3, 1), pct("sway", "Sway", 0.25f),
    ) { g, v ->
        val n = if (g.compact) v.int("lanterns").coerceAtMost(2) else v.int("lanterns");
        { m ->
            canvas {
                for (k in 0 until n) {
                    val sway = cos(PI * m.t - k * 0.9) * v["sway"]
                    val glow = lv(0.25 + 0.6 * m.pulse + 0.2 * bandAt(m.bands, k / 2.0))
                    val home = if (n == 1) g.c else if (n == 2) g.c + (k * 2 - 1) * (if (g.compact) 3.0 else 6.0) else g.c + (k - 1) * 8.0
                    val x = (home + sway * (if (g.compact) (if (n == 1) 2.6 else 1.6) else if (n == 1) 3.0 else 1.6)).roundToInt()
                    val top = if (g.compact) (if (n == 1) 2 else 1 + k * 4) else if (n == 1) 4 else if (n == 2) 3 + k * 6 else intArrayOf(9, 2, 9)[k]
                    stick(home, -1.0, x.toDouble(), top.toDouble(), MID)
                    if (g.compact) { val pic = if (n == 1) SMALL_PAPER else TINY_PAPER; paint(pic, x - pic[0].length / 2, top, m, glow); continue }
                    val rx = intArrayOf(9, 5, 3)[n - 1]; val ry = intArrayOf(6, 5, 4)[n - 1]
                    val cy = top + ry + 1
                    for (dy in -ry..ry) {
                        val half = (rx + 0.4) * sqrt(1 - dy * dy / ((ry + 0.8) * (ry + 0.8)))
                        for (dx in -rx..rx) if (abs(dx) <= half) {
                            // Ribs: the same curve, narrower and narrower towards the middle.
                            val rib = (if (n == 1) doubleArrayOf(0.36, 0.72) else doubleArrayOf(0.5)).any { abs(dx) == (half * it).roundToInt() } && abs(dy) < ry
                            set(x + dx, cy + dy, if (rib) 0 else glow)
                        }
                    }
                    val cap = if (n == 1) 3 else 1
                    rect(x - cap, top, 2 * cap + 1, 1, 255); rect(x - cap, cy + ry + 1, 2 * cap + 1, 1, 255)
                    // The tassel trails the swing.
                    for (j in 0 until ry - 1) { val tx = x + (sway * -j * 0.35).roundToInt(); light(tx, cy + ry + 2 + j, MID + 50); if (n == 1 && j > 0) { light(tx - 1, cy + ry + 2 + j, MID); light(tx + 1, cy + ry + 2 + j, MID) } }
                }
            }
        }
    }

    /** By the calendar, from Pongal to Diwali. */
    val all: List<RingtoneEffect> = listOf(
        pongalPot, kites, harvestSun, splash, splash2, splash3, balloon, hands, pichkari, gulal, crescent, lantern, starTile,
        handi, flute, feather, dhol, modak, garland, pookalam, snakeBoat, parasol, dandiya, garba, garbo, dhunuchi, conch, dhak,
        bow, /* effigy, */ elephant,
        diya, /* diyas, diyaRing, */ rangoli, anar, kandil, lanterns,
    )
}
