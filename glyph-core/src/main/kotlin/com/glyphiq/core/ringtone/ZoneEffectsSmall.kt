package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** A zone effect's own layout for a small matrix: places whole LEDs on the plan, turned by `turn` radians. */
internal typealias SmallLayout = ZonePlan.(v: EffectValues, turn: Double) -> Unit

/** The part of the spectrum, 0 = 35 Hz .. 1 = 12 kHz, an LED of a [ZonePlan] listens to. */
internal data class Heard(val from: Double, val to: Double) {
    val low: Double get() = hz(from)
    val high: Double get() = hz(to)

    companion object {
        val KICK = Heard(0.0, 0.2)
        /** Band [i] of [count], bass first. */
        fun band(i: Int, count: Int) = Heard(i.toDouble() / count, (i + 1.0) / count)
        private fun hz(t: Double) = 35.0 * (12_000.0 / 35.0).pow(t)
    }
}

/**
 * Which LEDs of a small matrix light when: each LED is dark for good, or turns fully on once its part
 * of the music reaches a level. Positions count from the middle LED.
 */
internal class ZonePlan(private val g: Grid) {
    val mid = g.n / 2
    val heard = arrayOfNulls<Heard>(g.n * g.n)
    val at = FloatArray(g.n * g.n)
    /** How much of the level a louder sound gains a frame: lower for shapes of many LEDs, which would flash. */
    var rise = 0.1f
    /** How bright it stays between hits: LEDs that are only on or off hid the beat wherever a shape stays lit. */
    var rest = 0.65f

    fun isLed(dx: Int, dy: Int) = g.isLed(mid + dx, mid + dy)

    /** The LED at ([dx], [dy]) lights at level [at] of [heard]; where shapes overlap the first to light counts. */
    fun put(dx: Int, dy: Int, heard: Heard, at: Double) {
        if (!isLed(dx, dy)) return
        val i = (mid + dy) * g.n + mid + dx
        if (this.heard[i] != null && this.at[i] <= at) return
        this.heard[i] = heard
        this.at[i] = at.toFloat()
    }

    /** Every LED [shape] draws, as offsets from the middle. */
    fun shape(shape: MatrixCanvas.() -> Unit): List<Pair<Int, Int>> {
        val c = MatrixCanvas(MatrixSurface(g.n)).apply(shape)
        return each().filter { (x, y) -> c.get(mid + x, mid + y) > 0 }
    }

    /** Every LED, as offsets from the middle. */
    fun each(): List<Pair<Int, Int>> =
        (-mid..mid).flatMap { y -> (-mid..mid).map { x -> x to y } }.filter { (x, y) -> isLed(x, y) }
}

/** The level [t] (0..1 of the way through a shape) lights at: the first part in any music, the last on the hits. */
private fun reach(t: Double) = 0.1 + 0.76 * t

/**
 * Plays a [SmallLayout] on a small matrix: LEDs are on or off, never shaded. A louder sound runs out
 * through its shape in a few frames instead of popping, and what goes off leaves a short, dimmer trail.
 * The beat punch pushes every level up on the hits, so shapes jump with the beat. Spin steps through
 * [POSES] turned drawings, each on whole LEDs.
 */
internal class SmallZones(g: Grid, v: EffectValues, layout: SmallLayout) : EffectDraw {
    private val spin = v["spin"]
    private val plans = List(if (spin == 0f) 1 else POSES) { ZonePlan(g).apply { layout(v, 2 * PI * it / POSES) } }
    private val ranges = plans.flatMap { it.heard.filterNotNull() }.distinct()
    private val range = plans.map { p -> IntArray(p.heard.size) { i -> p.heard[i]?.let(ranges::indexOf) ?: -1 } }
    private val bins = ranges.map { r -> FineSpectrum.binOf(r.low).let { it..max(it, FineSpectrum.binOf(r.high)) } }
    /** Bass ↔ treble: up to ±12 dB across the spectrum, never so little that a part stays dark. */
    private val gain = FloatArray(ranges.size) { 10f.pow(v["tilt"] * (((bins[it].first + bins[it].last) / 2f / FineSpectrum.BINS) - 0.55f) * 1.2f).coerceAtLeast(0.5f) }
    private val rise = plans[0].rise
    private val rest = plans[0].rest
    private val keep = fadeKeep(v[MusicSync.FADE.key]).toFloat()
    private val punch = v["punch"]
    private val level = FloatArray(ranges.size)
    private val goal = FloatArray(ranges.size)
    private val edge = FloatArray(ranges.size)
    /** [level] as drawn: follows once it really moved, so LEDs at their threshold don't flicker. */
    private val drawn = FloatArray(ranges.size)

    override fun draw(m: MusicPulse, out: FloatArray) {
        val push = ROOM + PUNCH * punch * m.pulse
        for (r in level.indices) {
            val heard = min(1f, m.spectrum.maxIn(bins[r]) * gain[r]) * push
            if (heard > level[r]) goal[r] = max(goal[r], heard)
            if (goal[r] > level[r]) {
                level[r] = min(goal[r], level[r] + rise)
                edge[r] = min(goal[r], level[r] + rise)
            } else {
                goal[r] = 0f
                level[r] = keep * level[r] + (1 - keep) * heard
                edge[r] = max(level[r], min(edge[r] - 0.01f, level[r] + TRAIL))
            }
            if (abs(level[r] - drawn[r]) > 0.03f) drawn[r] = level[r]
        }
        val pose = if (spin == 0f) 0 else Math.floorMod(floor(m.frame * spin * POSES / TURN_FRAMES).toInt(), POSES)
        val at = plans[pose].at
        val range = range[pose]
        val bright = rest + (1 - rest) * m.pulse
        for (i in range.indices) {
            val r = range[i]
            out[i] = if (r < 0) 0f else if (drawn[r] >= at[i]) bright else if (edge[r] >= at[i]) DIM * bright else 0f
        }
    }

    private companion object {
        const val POSES = 16
        /** Fastest spin: a turn in 10 s. */
        const val TURN_FRAMES = 600
        /** Full level without a hit; the rest is the beat punch's. */
        const val ROOM = 0.72f
        const val PUNCH = 0.8f
        const val TRAIL = 0.13f
        /** A trail before Contrast: about 40 % once sharpened. */
        const val DIM = 0.66f
    }
}

/**
 * Glyphiq's zone layouts redrawn for a small matrix (the Phone (4a) Pro's 13×13): one-LED lines, dots
 * and rings with dark LEDs between them, the same ideas and settings as [ZoneLayouts].
 */
internal object ZoneLayoutsSmall {
    private fun hash(a: Int, b: Int) = hash01(a, b, seed = 0x3c6ef372)

    /** [r], [a] in polar coordinates as the nearest LED. */
    private fun led(r: Double, a: Double) = (r * cos(a)).roundToInt() to (r * sin(a)).roundToInt()

    /**
     * Arms winding out of a big round kick core, dark sky between, thinner to the tips, where Hypno eye
     * has lines round a dot and Pinwheel eye loose blades. Bass runs along their inner half, treble to the tips, and only a hit
     * reaches the tips.
     */
    fun dotGalaxy(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        // One fewer than set: two arms fall evenly on the grid, three crowd it; set to two they are short and broad. Never four: bent
        // they read as another sign.
        val broad = v.int("arms") == 2
        val arms = when (v.int("arms")) { 2, 3 -> 2; 4 -> 3; else -> 5 }
        val climb = (if (broad) 1.7 else 1.2) * (arms / 2.0).pow(0.9) * (0.85 / v["twist"]).pow(0.5) // LEDs outwards per radian
        rest = 0.5f
        rise = 0.18f // out to the tips within four frames of a hit
        for ((x, y) in each()) {
            val r = hypot(x.toDouble(), y.toDouble())
            if (r <= 2.3) { put(x, y, Heard.KICK, 0.03 + 0.05 * r); continue }
            val lean = r / hypot(r, climb) // from a distance along the radius to one across the arm
            for (arm in 0 until 2 * arms) { // each arm may pass an angle twice
                val spine = 2 + climb * (wrap(0.3 + turn + 2 * PI * arm / arms - atan2(y.toDouble(), x.toDouble()), 2 * PI) + if (arm < arms) 0.0 else 2 * PI)
                if (spine < 6.9 && abs(r - spine) * lean <= (if (broad) 1.2 else 0.85) - 0.055 * (spine - 2)) {
                    val t = (spine - 2) / 4.9
                    put(x, y, if (t < 0.55) Heard(0.0, 0.45) else Heard(0.45, 1.0), 0.05 + 0.7 * t)
                }
            }
        }
    }

    /** Rays one LED wide round a kick core, mirrored left and right, one band each. */
    fun glyphBurst(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val side = when (v.int("spokes")) { in 0..6 -> 3; in 7..10 -> 4; else -> 6 }
        val core = when { v["core"] < 0.15f -> 0; v["core"] < 0.27f -> 1; else -> 2 }
        for ((x, y) in shape { ball(core * 2 + 1) }) if (core != 1 || x == 0 || y == 0) put(x, y, Heard.KICK, 0.1 + 0.2 * hypot(x.toDouble(), y.toDouble()))
        for (k in 0 until side * 2) {
            val a = turn - PI / 2 + PI * k / side
            // Whole steps along the longer axis: a clean line at any angle.
            val major = max(abs(cos(a)), abs(sin(a)))
            // One dark LED round the core; of twelve rays every other one starts further out, clear of its neighbours.
            val from = max(2, ceil((core + 1.7) * major).toInt()) + if (side == 6) k % 2 else 0
            val ray = (from..mid).map { led(it / major, a) }.filter { (x, y) -> isLed(x, y) }
            ray.forEachIndexed { i, (x, y) -> put(x, y, Heard.band(min(k, side * 2 - k), side + 1), reach(i / (ray.size - 1.0).coerceAtLeast(1.0))) }
        }
    }

    /**
     * One whole circle at the edge and eight narrow petals opening in it, dark all round: rings inside rings with petals between them
     * left hardly an LED dark. Rings adds the middle, then a pearl between the petals; the lowest symmetry has four broad petals, from
     * six on they reach in to the middle.
     */
    fun roseWindow(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val broad = v.int("symmetry") == 3
        val rings = v.int("rings")
        rest = 0.5f
        for ((x, y) in shape { circle(13) }) put(x, y, Heard.KICK, 0.02)
        if (rings > 2) put(0, 0, Heard.KICK, 0.1)
        val step = if (broad) PI / 2 else PI / 4
        repeat(if (broad) 4 else 8) { k ->
            // Broad ones stand on the diagonals: upright they are a cross.
            val a = turn - PI / 2 + step * (if (broad) k + 0.5 else k.toDouble())
            if (broad) {
                for ((x, y) in each()) {
                    val r = hypot(x.toDouble(), y.toDouble())
                    if (r in 1.0..4.0 && hypot(x - 2.83 * cos(a), y - 2.83 * sin(a)) < 1.45) put(x, y, PETAL, 0.1 + 0.25 * (r - 1.4))
                }
            } else {
                // Two LEDs each: with the upright ones longer it was a cross.
                led(3.0, a).let { (x, y) -> put(x, y, PETAL, 0.1) }
                led(4.0, a).let { (x, y) -> put(x, y, PETAL, 0.62) }
                if (v.int("symmetry") > 5) led(2.0, a).let { (x, y) -> put(x, y, PETAL, 0.1) }
            }
            if (rings > 3) led(if (broad) 4.0 else 4.5, a + step / 2).let { (x, y) -> put(x, y, Heard(0.6, 1.0), 0.3) }
        }
    }

    /** What the petals open with: all but the lowest bass and the air. */
    private val PETAL = Heard(0.1, 0.7)

    /** Where bars or stripes run at any angle: which line an LED is on and how far along it. Lines are whole at every angle. */
    private class Lanes(angle: Double) {
        private val a = wrap(angle + PI / 4, PI) - PI / 4 // -45°..135°
        private val sign = if (wrap(angle + PI / 4) >= PI) -1 else 1
        private val upright = a <= PI / 4 + 1e-6
        private val slope = if (upright) tan(a) else tan(PI / 2 - a)
        /** Slanted lines need one more LED between them. */
        val slant = abs(slope) > 0.7
        fun across(x: Int, y: Int) = sign * if (upright) x + (y * slope).roundToInt() else y + (x * slope).roundToInt()
        fun along(x: Int, y: Int) = (sign * if (upright) y - x * slope else -(x - y * slope)) * if (slant) 0.75 else 1.0
    }

    /** [turn] in steps of 45°: close lines are only straight there. */
    private fun eighth(turn: Double) = floor(turn / (PI / 4) + 1e-6) * PI / 4

    /** Bars [width] wide, [pitch] apart, [count] of them round the middle. */
    private class Bars(val count: Int, val width: Int, val pitch: Int) {
        /** The bar at [across] from the middle, or -1 in a gap. */
        fun at(across: Int): Int {
            val u = across + ((count - 1) * pitch + width) / 2
            return if (u >= 0 && u % pitch < width && u / pitch < count) u / pitch else -1
        }
    }

    /** Four wide bars, five thin ones or seven close ones. */
    private fun bars(size: Int, lanes: Lanes) = when (size) {
        0 -> Bars(4, 2, 3)
        1 -> Bars(5, 1, 3)
        else -> Bars(7, 1, if (lanes.slant) 3 else 2)
    }

    /** Bars growing up and down from the middle row, bass left: on every column from 13 bars up, as on a big matrix; fewer stand apart. */
    fun mirrorBars(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val lanes = Lanes(eighth(turn))
        val wanted = v.int("bars")
        if (wanted >= 13) {
            val half = if (lanes.slant) 8 else 6
            val count = (wanted * 13 / 25.0).roundToInt()
            for ((x, y) in each()) {
                val column = (lanes.across(x, y) + half).coerceIn(0, half * 2)
                put(x, y, Heard.band(column * count / (half * 2 + 1), count), reach(abs(lanes.along(x, y)) / 6))
            }
            return@with
        }
        val bars = bars(if (wanted <= 8) 0 else 1, lanes)
        for ((x, y) in each()) {
            val bar = bars.at(lanes.across(x, y))
            if (bar >= 0) put(x, y, Heard.band(bar, bars.count), reach(abs(lanes.along(x, y)) / 6))
        }
    }

    /** A disc growing size by size with the kick, then a halo round it; with Steps, ring by ring. Spin turns gaps in the halo. */
    fun bassBloom(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val steps = when (v.int("steps")) { 0 -> 0; 1, 2 -> 2; 3, 4 -> 3; else -> 4 }
        val low = Heard(0.0, 0.2)
        rise = 0.07f // a disc is many LEDs: each size gets its moment
        if (steps == 0) for (d in 1..7 step 2) for ((x, y) in shape { ball(d) }) put(x, y, low, reach((d - 1) / 10.0))
        for (k in 0 until steps) {
            val d = 13 - (steps - 1 - k) * if (steps == 2) 8 else if (steps == 3) 5 else 4
            for ((x, y) in shape { if (k == 0) ball(d or 1) else circle(d or 1) }) put(x, y, low, reach(k / steps.toDouble()))
        }
        if (steps == 0) halo(v, turn, 11) { x, y -> put(x, y, low, reach(0.9)) }
    }

    /** The LEDs of a circle [d] wide; when it spins, with gaps that turn (a plain ring would stand still). */
    private inline fun ZonePlan.halo(v: EffectValues, turn: Double, d: Int, at: (Int, Int) -> Unit) {
        for ((x, y) in shape { circle(d) }) {
            val a = wrap(atan2(y.toDouble(), x.toDouble()) - turn, PI / 2)
            if (v["spin"] == 0f || abs(a - PI / 4) > 0.3) at(x, y)
        }
    }

    /** Bars with gaps, rising from the bottom edge. */
    fun dotEq(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val lanes = Lanes(eighth(turn))
        val n = v.int("bars")
        val bars = when (n) { 3 -> Bars(3, 3, 5); 4 -> bars(0, lanes); 5 -> bars(1, lanes); else -> bars(2, lanes) }
        val columns = each().groupBy { (x, y) -> lanes.across(x, y) }
        for ((across, leds) in columns) {
            val bar = if (v.flag("gaps")) bars.at(across) else ((across + mid) * n / (2 * mid + 1)).coerceIn(0, n - 1)
            if (bar < 0) continue
            val top = leds.minOf { (x, y) -> lanes.along(x, y) }
            val foot = leds.maxOf { (x, y) -> lanes.along(x, y) }
            // More bars than fit: they share the columns, over a wider range.
            val heard = if (v.flag("gaps") && n > bars.count) Heard(bar / 7.0 * 0.9, (bar + 1) / 7.0) else Heard.band(bar, if (v.flag("gaps")) bars.count else n)
            for ((x, y) in leds) put(x, y, heard, reach((foot - lanes.along(x, y)) / (foot - top).coerceAtLeast(1.0)))
        }
    }

    /** Where the spot [x], [y] LEDs from the middle lands, turned by [turn]. */
    private fun ZonePlan.turned(x: Int, y: Int, turn: Double) = led(hypot(x.toDouble(), y.toDouble()), atan2(y.toDouble(), x.toDouble()) + turn)

    /** A screen of round dots, each swelling with its own band, bass in the middle. */
    fun halftone(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val (spots, size) = when (v.int("cell")) {
            in 0..3 -> (-6..6 step 2) to 1
            in 4..5 -> (-4..4 step 4) to 3
            else -> (-3..3 step 6) to 5
        }
        val dots = spots.flatMap { y -> spots.map { x -> x to y } }.sortedBy { (x, y) -> x * x + y * y }
            .filter { (x, y) -> hypot(x.toDouble(), y.toDouble()) <= 6.3 }
        dots.forEachIndexed { i, (x, y) ->
            val (cx, cy) = turned(x, y, turn)
            for ((dx, dy) in shape { ball(size) }) {
                val d = hypot(dx.toDouble(), dy.toDouble())
                put(cx + dx, cy + dy, Heard.band(i, dots.size), if (size == 1) 0.35 else reach(d / (size / 2 * 1.5)))
            }
        }
    }

    /**
     * Up to [count] spots shuffled by [seed], the biggest first: the k-th at least the mean of both
     * [gap]s from any other and within [inside] of the middle, so it is whole.
     */
    private fun ZonePlan.scatter(count: Int, seed: Int, inside: (Int) -> Double, gap: (Int) -> Double): List<Pair<Int, Int>> {
        val spots = each().sortedBy { (x, y) -> hash(x * 13 + seed, y * 7 + 5) }
        val taken = ArrayList<Pair<Int, Int>>()
        for (k in 0 until count) {
            taken += spots.firstOrNull { (x, y) ->
                hypot(x.toDouble(), y.toDouble()) <= inside(k) &&
                    taken.withIndex().all { (o, at) -> hypot((at.first - x).toDouble(), (at.second - y).toDouble()) >= (gap(o) + gap(k)) / 2 }
            } ?: continue
        }
        return taken
    }

    /** Single stars, never touching; the three biggest flare into crosses. */
    fun nightSky(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        scatter((v["stars"] * 40).roundToInt() + 2, 3, { if (it < 3) 5.0 else 6.5 }) { if (it < 3) 4.0 else 2.2 }.forEachIndexed { i, (sx, sy) ->
            val (x, y) = turned(sx, sy, turn)
            val from = hash(i, 17) * 0.9
            val heard = Heard(from, from + 0.1)
            val at = 0.12 + hash(i, 5) * 0.4
            put(x, y, heard, at)
            if (i < 3) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) put(x + dx, y + dy, heard, at + 0.2)
        }
    }

    /** Slabs with dark rows between, each broken at its own place, snapping on and off. */
    fun glitch(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val lanes = Lanes(eighth(turn) + PI / 2)
        val height = v.int("height")
        val split = v.int("split")
        val slabs = Bars(when (height) { 1 -> 7; 2 -> 4; 3 -> 3; else -> 2 }, height, height + 1)
        val order = (0 until slabs.count).sortedBy { hash(it, 99) }
        for ((x, y) in each()) {
            val slab = slabs.at(lanes.across(x, y))
            if (slab < 0) continue
            val along = lanes.along(x, y).roundToInt() + ((hash(slab, 41) - 0.5) * 7).roundToInt()
            val cuts = when (split) { 1 -> emptyList(); 2 -> listOf(0); else -> listOf(-3, 3) }
            if (along in cuts) continue
            val piece = cuts.count { along > it }
            put(x, y, Heard.band(order[slab] * split + piece, slabs.count * split), 0.45 + hash(slab, 3 + piece) * 0.2)
        }
    }

    /** Whole stripes at any angle, one band each, bass first. */
    fun stripes(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val lanes = Lanes(Math.toRadians(v["angle"].toDouble()) - PI / 2 + turn)
        val apart = if (lanes.slant) 1 else 0
        val stripes = when (v.int("bands")) { in 0..8 -> Bars(3, 3, 5 + apart); in 9..18 -> Bars(5, 1, 3 + apart); else -> Bars(7, 1, 2 + apart) }
        for ((x, y) in each()) {
            val stripe = stripes.at(lanes.across(x, y))
            if (stripe >= 0) put(x, y, Heard.band(stripe, stripes.count), 0.4)
        }
    }

    /** Bubbles of three sizes, each popping with its own sliver of the spectrum. */
    fun fizz(p: ZonePlan, v: EffectValues, turn: Double) = with(p) {
        val seed = v.int("pattern") * 101
        scatter(24, seed, { if (it < 3) 4.8 else if (it < 7) 5.1 else 6.5 }) { if (it < 3) 4.6 else if (it < 7) 3.6 else 2.0 }.forEachIndexed { i, (sx, sy) ->
            val (x, y) = turned(sx, sy, turn)
            val from = hash(i + seed, 23) * 0.92
            val at = (if (i < 7) 0.3 else 0.12) + hash(i, 11 + seed) * 0.45 // the big ones pop on louder sounds
            val leds = when { i < 3 -> shape { circle(3) }; i < 7 -> listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1); else -> listOf(0 to 0) }
            for ((dx, dy) in leds) put(x + dx, y + dy, Heard(from, from + 0.08), at)
        }
    }
}
