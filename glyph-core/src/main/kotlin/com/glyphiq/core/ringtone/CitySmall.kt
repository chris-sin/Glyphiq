package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.art
import com.glyphiq.core.render.hash01
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The City section drawn for a small matrix (13×13): one bold subject each, on whole LEDs. Lit parts
 * are bright, a second part (a facade, a road) is at [DIM]. Same settings as in [CityEffects].
 */
internal object CitySmall {
    private const val DIM = 0.38

    /** Heights in whole LEDs that glide after their target: one per building or column. */
    private class Rise(n: Int) {
        private val at = DoubleArray(n)
        private val steady = Array(n) { Steady() }
        fun of(i: Int, target: Double): Int {
            at[i] += (target - at[i]) * 0.35
            return steady[i].of(at[i])
        }
    }

    private fun Field.block(x: Int, y: Int, w: Int, h: Int, v: Double) {
        for (yy in y until y + h) for (xx in x until x + w) put(xx, yy, v)
    }

    private fun Field.dark(x: Int, y: Int) {
        if (x in 0 until g.n && y in 0 until g.n) out[y * g.n + x] = 0f
    }

    /** Lights [rows] ('#') with its top left LED at ([x], [y]). */
    private fun Field.art(rows: List<String>, v: Double, x: Int = 0, y: Int = 0) =
        rows.forEachIndexed { dy, row -> row.forEachIndexed { dx, c -> if (c == '#') put(x + dx, y + dy, v) } }

    /** Three to five towers as an equaliser with bright roofs and dark windows; the train runs along the track below. */
    fun nightCity(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val widths = when (v.int("buildings")) { in 0..6 -> listOf(3, 3, 3); in 7..8 -> listOf(3, 2, 2, 3); else -> listOf(2, 2, 1, 2, 2) }
        val gap = (g.n - widths.sum()) / (widths.size - 1)
        val rail = v.flag("train")
        val floor = if (rail) 9 else 11
        val rise = Rise(widths.size)
        var train = 100.0
        return { m ->
            if (v.flag("moon")) art(MOON, 0.7, 6, 0)
            var x = 0
            widths.forEachIndexed { b, w ->
                val h = rise.of(b, 1.4 + (floor - 4.5) * bandAt(m.bands, b / (widths.size - 1.0)) + 2 * m.pulse).coerceIn(2, floor - 4)
                val top = floor - h + 1
                block(x, top, w, h, DIM)
                block(x, top, w, 1, 0.65 + 0.35 * m.pulse)
                if (w == 3) for (y in top + 2 until floor step 2) if (hash01(b * 31 + y, m.frame / 10) > 0.8 * m.treble) dark(x + 1, y) else put(x + 1, y, 1.0)
                x += w + gap
            }
            if (rail) {
                block(0, 11, g.n, 1, DIM)
                if (m.hit && m.beats % 4 == 0 && train > g.n) train = -8.0
                if (train <= g.n) train += 0.3
                for (k in 0 until 3) block(floor(train).toInt() + k * 3, 11, 2, 1, 1.0)
            }
        }
    }

    /** The road as two lines closing in on a low skyline, a dash running down it, lamps passing along its edges and the car ahead braking. */
    fun nightDrive(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val speed = v["speed"].toDouble()
        val lamps = v.flag("lamps")
        val car = v.flag("car")
        val rise = Rise(4)
        val mid = g.n / 2
        var z = 0.0
        return { m ->
            z += speed * (0.04 + 0.08 * m.energy + 0.22 * m.pulse)
            for (b in 0 until 4) {
                val h = rise.of(b, 0.8 + 2.4 * bandAt(m.bands, b / 3.0)).coerceIn(1, 3)
                block(1 + b * 3, 4 - h, 2, h, DIM + 0.15 * m.pulse)
            }
            val lamp = floor(z * 0.6).toInt().mod(4)
            for (k in 0 until 4) for (side in SIDES) put(mid + side * (2 + k), 5 + k, if (lamps && k == lamp) 1.0 else DIM)
            for (y in 5..if (car) 7 else 12) if ((y - floor(z).toInt()).mod(4) < 2) put(mid, y, 0.9)
            if (car) {
                art(CAR, DIM, mid - 2, 9)
                for (side in SIDES) block(mid + if (side < 0) -2 else 1, 10, 2, 1, 0.5 + 0.5 * max(m.bass, m.pulse))
            }
        }
    }

    /** The carriage window: towers drift by behind it, a post streaks past, the view rocks on the beat. */
    fun lateTrain(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val speed = v["speed"].toDouble()
        val window = v.flag("window")
        val rock = Spring(0.0, 0.12, 0.75)
        val lean = Steady()
        val rise = Rise(SLOTS)
        val view = if (window) 2..10 else 0..12
        var travel = 0.0
        return { m ->
            travel += speed * (0.12 + 0.3 * m.energy + 0.6 * m.pulse)
            if (m.hit) rock.kick(1.2 * v["rock"])
            val dy = lean.of(rock.step())
            val far = floor(travel * 0.16).toInt()
            for (i in far / 3..(far + g.last) / 3) {
                val slot = i % SLOTS
                val h = rise.of(slot, 1.5 + 2 * hash01(slot, 1, 11) + 3.5 * bandAt(m.bands, hash01(slot, 2, 11))).coerceIn(1, 6)
                block(i * 3 - far, 10 - h + dy, 2, h + 3, DIM)
                block(i * 3 - far, 10 - h + dy, 2, 1, 0.7 + 0.3 * m.pulse)
            }
            val post = g.n - floor(travel * 0.4).toInt() % 18
            for (y in 0..g.last) { dark(post - 1, y); dark(post + 1, y); put(post, y, 1.0) }
            if (window) {
                for (y in 0..g.last) for (x in 0..g.last) if (x !in view || y !in view) dark(x, y)
                block(2, 1, 9, 1, DIM); block(2, 11, 9, 1, DIM); block(1, 2, 1, 9, DIM); block(11, 2, 1, 9, DIM)
            }
        }
    }

    /** Beams one LED wide from the roofs, in clean slopes, one or two of them opening into a fan with the bass. */
    fun searchlights(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val from = when (v.int("beams")) { 1 -> listOf(6); 2 -> listOf(2, 10); 3 -> listOf(2, 6, 10); else -> listOf(1, 5, 7, 11) }
        val sweep = v["sweep"].toDouble()
        val skyline = v.flag("skyline")
        val slope = Array(from.size) { Steady() }
        val fan = Steady()
        val roof = Rise(3)
        val ground = if (skyline) 9 else 11
        var t = 0.0
        return { m ->
            t += 0.003 + 0.006 * m.energy + 0.012 * m.pulse
            val wide = from.size <= 2 && fan.of(1.6 * max(m.bass, m.pulse) - 0.3) > 0 // more beams stay thin, or they merge
            from.forEachIndexed { k, x0 ->
                val inward = (g.c - x0) * 0.12
                val s = slope[k].of(4 * (inward + sweep * 1.1 * sin(TAU * t + k * 2.1))).coerceIn(-5, 5) / 4.0
                for (y in ground downTo 0) {
                    val up = ground - y
                    val half = if (wide) 0.09 * up else 0.0
                    for (x in (x0 + s * up - half).roundToInt()..(x0 + s * up + half).roundToInt()) put(x, y, 0.45 + 0.45 * m.pulse)
                }
                put(x0, ground, 1.0)
            }
            if (skyline) for (b in 0 until 3) {
                val lift = if (b == 1) roof.of(b, 1.5 * m.mids).coerceIn(0, 1) else 0
                block(1 + b * 4, 10 - lift, 3, 3 + lift, DIM)
            }
        }
    }

    /** The street grid from above: bright cars run along it and stop at the lights, which flare at every crossing on the beat. */
    fun traffic(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val streets = when (v.int("blocks")) { 2 -> listOf(6); 3 -> listOf(4, 8); else -> listOf(3, 6, 9) }
        val cars = v.int("cars") / 2
        val trails = v.flag("trails")
        // A car runs across (even) or down (odd), sharing out the streets; every other street runs the other way.
        val street = IntArray(cars) { it / 2 % streets.size }
        val lanes = 2 * streets.size
        val space = ROUND / ((cars + lanes - 1) / lanes)
        val along = DoubleArray(cars) { (hash01(it % lanes, 3, 5) * ROUND + it / lanes * space) % ROUND }
        return { m ->
            for (s in streets) { block(s, 0, 1, g.n, 0.32); block(0, s, g.n, 1, 0.32) }
            for (sx in streets) for (sy in streets) put(sx, sy, 0.32 + 0.6 * m.pulse)
            val greenAcross = (m.beats / 2) % 2 == 0
            val step = 0.03 + 0.08 * m.energy + 0.28 * m.pulse
            for (c in 0 until cars) {
                val back = street[c] % 2 == 1
                fun place(p: Double) = floor(p).toInt().let { if (back) g.last - it else it }
                fun light(at: Int, v: Double) = if (c % 2 == 0) put(at, streets[street[c]], v) else put(streets[street[c]], at, v)
                val next = along[c] + step
                val stops = (c % 2 == 0) != greenAcross && place(next) in streets && place(along[c]) !in streets
                val queued = (0 until cars).any { it != c && it % lanes == c % lanes && (along[it] - next).mod(ROUND) < 2.5 }
                if (!stops && !queued) along[c] = next % ROUND
                light(place(along[c]), 1.0)
                if (trails) light(place(along[c]) + if (back) 1 else -1, 0.65)
            }
        }
    }

    /** A block of flats: three to five columns of windows between its walls, lit floor by floor. */
    fun apartments(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val cols = when (v.int("columns")) { in 0..5 -> 3; in 6..7 -> 4; else -> 5 }
        val tv = v.flag("tv")
        val beacon = v.flag("beacon")
        val mid = g.n / 2
        val rise = Rise(cols)
        return { m ->
            for (side in SIDES) block(mid + side * (cols + 1), 3, 1, 9, DIM)
            block(mid - cols - 1, 3, 2 * cols + 3, 1, DIM)
            for (c in 0 until cols) {
                val x = mid - cols + 1 + 2 * c
                val lit = rise.of(c, 0.6 + 3 * bandAt(m.bands, c / (cols - 1.0)) + 1.1 * m.pulse).coerceIn(1, 4)
                for (f in 0 until 4) {
                    val telly = tv && hash01(c * 31 + f, m.frame / 7, 9) < 0.1 + 0.25 * m.treble
                    put(x, 11 - 2 * f, if (f < lit) 0.7 + 0.3 * m.pulse else if (telly) DIM else 0.0)
                }
            }
            if (beacon) {
                block(mid, 1, 1, 2, DIM)
                put(mid, 0, 0.3 + 0.7 * m.pulse)
            }
        }
    }

    /** A mast on its hill; each hit sends arcs out to both sides, one after another. */
    fun radioTower(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val train = (v.int("rings") + 1) / 2 // arcs per hit
        val hill = v.flag("hill")
        val foot = if (hill) 10 else 11
        val top = (9 - 6 * v["height"]).roundToInt()
        val mid = g.n / 2
        val arcs = ArrayDeque<Double>()
        var due = 0
        return { m ->
            if (hill) { block(2, 11, 9, 1, DIM); block(4, 12, 5, 1, DIM) }
            for (y in top + 1..foot) {
                val leg = (y - top - 1) / 2
                for (side in SIDES) put(mid + side * leg, y, 0.55)
                if (leg == 1 && (y - top) % 2 == 0) put(mid, y, 0.55)
            }
            if (m.hit) due = train
            for (i in arcs.indices) arcs[i] += 0.07 + 0.24 * m.pulse
            while (arcs.isNotEmpty() && arcs.first() >= 7) arcs.removeFirst()
            if (due > 0 && (arcs.isEmpty() || arcs.last() >= 4)) { arcs += 2.0; due-- }
            for (r in arcs) sideArcs(r.toInt(), mid, top, 0.6 + 0.4 * m.pulse)
            put(mid, top, 0.5 + 0.5 * m.pulse)
        }
    }

    /** The left and right quarters of a circle [r] LEDs out from ([cx], [cy]). */
    private fun Field.sideArcs(r: Int, cx: Int, cy: Int, v: Double) {
        for (dy in -r..r) {
            val dx = (0..r).last { hypot(it.toDouble(), dy.toDouble()) <= r + 0.5 }
            if (abs(dy) <= dx) for (side in SIDES) put(cx + side * dx, cy + dy, v)
        }
    }

    /** One clean tube in the sign's shape, parts of it flickering, and a small one inside. */
    fun neonSign(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val (outer, inside) = SIGNS[v.int("shape")]
        val flicker = v["flicker"].toDouble()
        val inner = v.flag("inner")
        return { m ->
            val quiet = (1 - m.energy) * flicker
            art(outer, 0.5 + 0.5 * m.pulse)
            for (y in 0..g.last) for (x in 0..g.last) {
                val part = ((atan2(y - g.c, x - g.c) / PI + 1) * 5).toInt()
                if (hash01(part, m.frame / 5, 21) < quiet * 0.3) dark(x, y)
            }
            if (inner) art(inside, 0.3 + 0.7 * m.bass)
        }
    }

    private val SIDES = intArrayOf(-1, 1)
    private const val SLOTS = 32

    /** How far a car goes before it comes round again: across the matrix and a little off it. */
    private const val ROUND = 15.0


    private val MOON = art("""
        .##
        #..
        #..
        .##""")
    private val CAR = art("""
        .###.
        #####
        #####""")

    /** The signs: the outer tube on the whole matrix and the one inside it, in the order of the Shape setting. */
    private val SIGNS = listOf(
        art("""
            .............
            ..###...###..
            .#...#.#...#.
            .#....#....#.
            .#.........#.
            .#.........#.
            .#.........#.
            ..#.......#..
            ...#.....#...
            ....#...#....
            .....#.#.....
            ......#......""") to art("""
            .............
            .............
            .............
            .............
            .............
            ....##.##....
            ....#####....
            .....###.....
            ......#......"""),
        art("""
            ......#......
            .....#.#.....
            .....#.#.....
            ....#...#....
            #####...#####
            .#.........#.
            ..#.......#..
            ...#.....#...
            ...#.....#...
            ..#...#...#..
            ..#.#...#.#..
            ..##.....##..""") to art("""
            .............
            .............
            .............
            .............
            .............
            ......#......
            .....###.....
            ......#......"""),
        art("""
            ....#####....
            ..##.....##..
            .#.........#.
            .#.........#.
            #...........#
            #...........#
            #...........#
            #...........#
            #...........#
            .#.........#.
            .#.........#.
            ..##.....##..
            ....#####....""") to art("""
            .............
            .............
            .............
            .....###.....
            ....#...#....
            ...#.....#...
            ...#.....#...
            ...#.....#...
            ....#...#....
            .....###....."""),
        art("""
            .............
            .............
            .............
            ..##.....##..
            .#..#...#..#.
            #....#.#....#
            #.....#.....#
            #....#.#....#
            .#..#...#..#.
            ..##.....##..""") to art("""
            .............
            .............
            .............
            .............
            .............
            .............
            ..##.....##.."""),
    )
}
