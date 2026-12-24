package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.art
import com.glyphiq.core.render.hash01
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** An album-art effect on a small matrix: sets it up, then draws each frame into [SmallCover]. */
internal typealias SmallCoverDraw = (EffectValues, SmallCover) -> (MusicPulse) -> Unit

/**
 * A cover as a small matrix (13×13) can show it: a poster of [FULL], [HALF] and dark areas, cut
 * where this picture's own shades part, its detail lifted first and never more than about half of it
 * lit. Effects write [level]s per LED; the Outline style then keeps only the areas' edges.
 */
internal class SmallCover(private val g: Grid, cover: Cover, private val style: Int) {
    private val mid = g.n / 2
    private val poster = poster(cover)
    private val levels = IntArray(g.n * g.n)

    /** The poster's level for the LED [dx], [dy] LEDs from the middle (anywhere in between too): what most of the LED covers. */
    fun at(dx: Double, dy: Double): Int {
        val votes = IntArray(3)
        for (sy in -1..1) for (sx in -1..1) {
            val x = ((dx + mid) * PER_LED + 1 + sx).roundToInt()
            val y = ((dy + mid) * PER_LED + 1 + sy).roundToInt()
            votes[if (x in 0 until side && y in 0 until side) poster[y * side + x].toInt() else 0]++
        }
        val lit = if (votes[FULL] >= votes[HALF]) FULL else HALF
        return if (votes[lit] > votes[0]) lit else 0
    }

    fun at(dx: Int, dy: Int) = at(dx.toDouble(), dy.toDouble())

    /** Sets every LED's level, given its place from the middle. */
    inline fun draw(level: (dx: Int, dy: Int) -> Int) {
        for (y in 0 until g.n) for (x in 0 until g.n) levels[y * g.n + x] = level(x - mid, y - mid)
    }

    private fun show(field: Field, brightness: Double) {
        fun lit(x: Int, y: Int) = !g.isLed(x, y) || levels[y * g.n + x] > 0
        for (y in 0 until g.n) for (x in 0 until g.n) {
            val l = levels[y * g.n + x]
            if (style == Cover.OUTLINE && lit(x - 1, y) && lit(x + 1, y) && lit(x, y - 1) && lit(x, y + 1)) continue
            field.put(x, y, LEVELS[l] * brightness)
        }
    }

    private val side get() = g.n * PER_LED

    private fun poster(cover: Cover): ByteArray {
        val shades = FloatArray(side * side) { i ->
            fun at(k: Int) = ((k - 1.0) / PER_LED / mid) - 1
            cover.at(at(i % side), at(i / side), 0).toFloat()
        }
        // Detail against its surroundings counts for more than how light a whole area is.
        val near = blurred(shades, PER_LED * 3)
        val fine = blurred(shades, 1)
        val lifted = FloatArray(shades.size) { fine[it] + DETAIL * (fine[it] - near[it]) }
        val inside = shades.indices.filter { g.isLed(it % side / PER_LED, it / side / PER_LED) }.map { lifted[it] }.sorted()
        fun share(dark: Double) = inside[(inside.size * dark).toInt()]
        val (low, high) = cuts(inside, style == 0)
        val full = maxOf(high, share(1 - MAX_FULL))
        val half = if (style == 0) maxOf(low, share(1 - MAX_LIT)) else full
        return ByteArray(shades.size) { (if (lifted[it] > full) FULL else if (lifted[it] > half) HALF else 0).toByte() }
    }

    private fun blurred(x: FloatArray, r: Int) = FloatArray(x.size) { i ->
        var sum = 0f; var n = 0
        for (y in maxOf(0, i / side - r)..minOf(side - 1, i / side + r)) for (c in maxOf(0, i % side - r)..minOf(side - 1, i % side + r)) { sum += x[y * side + c]; n++ }
        sum / n
    }

    companion object {
        const val HALF = 1
        const val FULL = 2
        private val LEVELS = doubleArrayOf(0.0, 0.42, 1.0)
        private const val PER_LED = 3
        private const val DETAIL = 0.6f
        private const val MAX_FULL = 0.42
        private const val MAX_LIT = 0.62
        private const val BINS = 24

        /** Where [sorted] shades part best into two groups, or [three] (Otsu's method): the lower and upper cut. */
        private fun cuts(sorted: List<Float>, three: Boolean): Pair<Float, Float> {
            val lo = sorted.first(); val step = (sorted.last() - lo).coerceAtLeast(1e-3f) / BINS
            val count = DoubleArray(BINS + 1); val sum = DoubleArray(BINS + 1) // running totals per bin
            for (s in sorted) { val b = ((s - lo) / step).toInt().coerceAtMost(BINS - 1) + 1; count[b] += 1.0; sum[b] += s.toDouble() }
            for (b in 1..BINS) { count[b] += count[b - 1]; sum[b] += sum[b - 1] }
            fun group(a: Int, b: Int): Double { val n = count[b] - count[a]; return if (n == 0.0) 0.0 else (sum[b] - sum[a]).let { it * it / n } }
            var best = -1.0; var cut = 1 to 1
            for (a in 1 until BINS) for (b in (if (three) a + 1 until BINS else a..a)) {
                val apart = group(0, a) + group(a, b) + group(b, BINS)
                if (apart > best) { best = apart; cut = a to b }
            }
            return lo + step * cut.first to lo + step * cut.second
        }

        /** The stand-in without a cover, drawn LED by LED: the sun over the sea. */
        private val PLACEHOLDER: Cover by lazy {
            val art = art("""
                .............
                ......#......
                ..#...#...#..
                ...#.....#...
                .....###.....
                ....#####....
                .##.#####.##.
                ....#####....
                .....###.....
                .............
                .oo..ooo..oo.
                ...oo...oo...
                .............""")
            Cover.of(FloatArray(art.size * art.size) { when (art[it / art.size][it % art.size]) { '#' -> 1f; 'o' -> 0.5f; else -> 0f } }, art.size)
        }

        /** [draw] as an effect's small version, in the cover style of setting [style]. */
        fun field(style: String, draw: SmallCoverDraw): FieldDraw = { g, v ->
            val cover = SmallCover(g, v.cover ?: PLACEHOLDER, v.int(style))
            val frame = draw(v, cover);
            { m -> frame(m); cover.show(this, 0.6 + 0.4 * m.pulse) }
        }
    }
}

/** The four album-art effects on a small matrix. */
internal object SmallCovers {
    /** Which whole ring round a middle an LED [dx], [dy] away is on: 0 is the middle, 6 the edge of 13×13. */
    private fun ringOf(dx: Int, dy: Int) = ceil(hypot(dx.toDouble(), dy.toDouble()) - 0.5).toInt()

    /** The picture at LED ([dx], [dy]), pushed [by] LEDs away from a point ([ox], [oy] from it to the LED): gaps keep their width. */
    private fun SmallCover.pushed(dx: Int, dy: Int, ox: Int, oy: Int, by: Int): Int {
        val away = hypot(ox.toDouble(), oy.toDouble())
        val k = if (away > by) by / away else if (away > 0) 1.0 else 0.0
        return at(dx - ox * k, dy - oy * k)
    }

    /** The cover swells by whole LEDs on the kick; a ring runs out through it every few beats. */
    fun pulse(v: EffectValues, cover: SmallCover): (MusicPulse) -> Unit {
        val grown = Steady()
        var ring = 100.0
        return { m ->
            ring += 0.3
            if (m.hit && v.flag("rings") && m.beats % 4 == 0) ring = 0.0
            val out = grown.of(m.pulse * v["zoom"] * 2.0)
            cover.draw { dx, dy ->
                val on = ringOf(dx, dy) == ring.toInt()
                val level = cover.pushed(dx, dy, dx, dy, out)
                // A light line on the dark, a dark one across what is lit.
                if (!on) level else if (level == 0) SmallCover.FULL else 0
            }
        }
    }

    /** The cover turning in eight clean poses; Grooves makes it a record: a spindle hole and a rim set off by a dark groove. */
    fun spin(v: EffectValues, cover: SmallCover): (MusicPulse) -> Unit {
        val spin = RecordSpin(v)
        val pose = Steady()
        return { m ->
            val a = pose.of(spin.step(m) * POSES) * 2 * PI / POSES
            val ca = cos(a); val sa = sin(a)
            cover.draw { dx, dy ->
                val ring = ringOf(dx, dy)
                when {
                    ring == 0 -> 0
                    v.flag("grooves") && ring == 5 -> 0
                    v.flag("grooves") && ring == 6 -> SmallCover.HALF
                    else -> cover.at(dx * ca + dy * sa, -dx * sa + dy * ca)
                }
            }
        }
    }

    private const val POSES = 8

    /** The cover pulled apart into tiles round the middle one: quiet ones a level down, popped ones lit whole. */
    fun tiles(v: EffectValues, cover: SmallCover): (MusicPulse) -> Unit {
        val pitch = v.int("tile")
        val gap = if (v.flag("gaps")) 1 else 0
        val width = pitch - gap
        val from = if (width % 2 == 1) width / 2 else -gap // a tile in the middle, or a gap there
        return { m ->
            cover.draw { dx, dy ->
                val x = dx + from; val y = dy + from
                val tx = x.floorDiv(pitch); val ty = y.floorDiv(pitch)
                if (x.mod(pitch) >= width || y.mod(pitch) >= width) return@draw 0
                val id = ty * 64 + tx
                val level = cover.at(dx - tx * gap, dy - ty * gap)
                when {
                    m.pulse > 0.3f && hash01(id, m.beats) < 0.35 * v["pop"] -> SmallCover.FULL
                    bandAt(m.bands, hash01(id, 5)) > 0.35 -> level
                    else -> level.coerceAtMost(SmallCover.HALF)
                }
            }
        }
    }

    /** A whole ring spreads from each hit; just behind it the picture stands bent outwards. */
    fun ripple(v: EffectValues, cover: SmallCover): (MusicPulse) -> Unit {
        val bend = (v["depth"] * 1.3).roundToInt()
        var x = 0; var y = 0; var r = 100.0
        return { m ->
            r += 0.4
            if (m.hit) {
                r = 0.0
                x = if (v.flag("centre")) 0 else place(m.beats, 1)
                y = if (v.flag("centre")) 0 else place(m.beats, 2)
            }
            cover.draw { dx, dy ->
                val ox = dx - x; val oy = dy - y
                when (r.toInt() - ringOf(ox, oy)) {
                    0 -> if (r < 5) SmallCover.FULL else SmallCover.HALF
                    -1, 1 -> 0
                    2, 3 -> cover.pushed(dx, dy, ox, oy, bend)
                    else -> cover.at(dx, dy)
                }
            }
        }
    }

    private fun place(beat: Int, axis: Int) = ((hash01(beat, axis) - 0.5) * 8).roundToInt()
}
