package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** An eye's pattern on a small matrix: sets it up, then draws each frame with [SmallEye.paint]. */
internal typealias SmallEyeDraw = (EffectValues, SmallEye) -> MatrixCanvas.(MusicPulse) -> Unit

/**
 * The eye kit for a small matrix (13×13): the same motion and settings as [EyeEffects.Eye], drawn in
 * whole LEDs. A one-LED rim, a dark gap, the pattern, a dark gap, the pupil. The gaze jumps by whole
 * LEDs, a blink has three poses (open, half, closed) and Iris fill lights the free space inside at a
 * second level.
 */
internal class SmallEye(val e: EyeEffects.Eye, v: EffectValues) {
    private val curve = BaseSettings.curve(v[MusicSync.CONTRAST.key])
    private val gazeX = Steady()
    private val gazeY = Steady()
    private val pupil = Steady(0.55)

    /** The LED the eye looks at. */
    var x = 0; private set
    var y = 0; private set

    /** Brightness (0..255) of the pattern: up with the music and on each hit. */
    fun beat(rest: Double = 0.6) = lit(rest + (1 - rest) * maxOf(e.level, e.flash))

    /** Brightness of a second level, [b] above the point where a light counts as haze, whatever the Contrast. One too faint to read only glints on a hit, so the gaps stay dark. */
    fun second(b: Float) = if (b < 0.03f && e.flash < 0.95) 0 else lit((0.102 + b).pow(1.0 / curve))

    /** The rim's own level, always under the pattern's, and the same up and down with the beat. */
    val rimLevel = 0.12 + 0.5 * e.rim
    fun rimBeat() = rimLevel * (0.7 + 0.5 * maxOf(e.level, e.flash))

    /**
     * Draws the frame: [pattern] inside the rim (cut [gap] LEDs from it), the [pupil] with a dark ring
     * round it ([bias] makes it bigger or smaller than usual), the iris, the [rim] at its brightness (0 = none) and the lids.
     * A [bare] eye has neither rim nor iris fill.
     */
    fun paint(c: MatrixCanvas, bias: Double = 0.0, gap: Int = 2, bare: Boolean = false, rim: Double = rimBeat(), plus: Boolean = true, pupil: MatrixCanvas.() -> Unit = { round(bias, plus) }, pattern: MatrixCanvas.() -> Unit) = with(c) {
        x = gazeX.of(e.ex)
        y = gazeY.of(e.ey)
        pattern()
        val depth = surface.depth
        for (i in raw.indices) if (depth[i] < gap) raw[i] = 0
        if (e.style != HIDDEN) pupil()
        if (e.iris > 0f && !bare) iris()
        if (e.rim > 0f && rim > 0 && !bare) rim(lit(rim))
        lids()
    }

    /** Every LED of [c] with its distance to where the eye looks and its angle there (0 = right, clockwise). */
    inline fun around(c: MatrixCanvas, at: (x: Int, y: Int, d: Double, a: Double) -> Unit) {
        for (y in 0 until c.size) for (x in 0 until c.size) {
            val dx = (x - this.x).toDouble(); val dy = (y - this.y).toDouble()
            at(x, y, hypot(dx, dy), atan2(dy, dx))
        }
    }

    /** The round pupil: a dot, a plus, 3×3 or a 5-wide ball, growing with the music (Pupil reacts); or as an outline. Without [plus] it skips that size. */
    private fun MatrixCanvas.round(bias: Double, plus: Boolean) {
        val step = pupil.of(0.25 + bias + e.pupilSize * 2.2 + e.dilate * maxOf(e.level, e.flash) * 1.3)
        val size = (if (!plus && step >= 1) step + 1 else step).coerceIn(0, 3)
        clearRound(PUPIL_SPACE[size])
        val solid = e.style == SOLID
        val d = if (size == 3 || (!solid && size == 2)) 5 else if (size == 0 && solid) 1 else 3
        if (solid) ball(d, FULL, x, y) else circle(d, FULL, x, y)
        if (size == 1 || (size == 0 && !solid)) for (dx in listOf(-1, 1)) for (dy in listOf(-1, 1)) cut(x + dx, y + dy)
    }

    /** Darkens a round space [d] LEDs wide where the eye looks. */
    private fun MatrixCanvas.clearRound(d: Int) {
        val r = d / 2
        for (dy in -r..r) for (dx in -r..r) if (hypot(dx.toDouble(), dy.toDouble()) <= d / 2.0) cut(x + dx, y + dy)
    }

    /** Iris fill: every free LED inside the rim with nothing bright beside it, at a second level. */
    private fun MatrixCanvas.iris() {
        val depth = surface.depth
        val n = size
        val free = raw.indices.filter { i -> depth[i] >= 2 && raw[i] == 0 && maxOf(raw[i - 1], raw[i + 1], raw[i - n], raw[i + n]) < BRIGHT }
        val b = second(1.9f * e.iris * e.iris)
        for (i in free) raw[i] = b
    }

    /** The blink's half and closed poses over the finished eye; Lid curve bends them, side lids turn them. */
    private fun MatrixCanvas.lids() {
        if (e.lid < HALF) return
        val closed = e.lid > CLOSED
        val eye = raw.copyOf()
        val n = size
        fun cell(along: Int, across: Int) = if (e.sideLids) (mid + along) * n + mid + across else (mid + across) * n + mid + along
        clear()
        for (a in -mid..mid) {
            val corner = (a / mid.toDouble()).let { it * it } // 0 in the middle, 1 at the corners
            for (b in -mid..mid) {
                val i = cell(a, b)
                val lit = when {
                    e.squash && closed -> if (abs(b) == (if (abs(a) <= 4) 1 else 0)) FULL else 0
                    // The whole eye at half its height: two rows make one, so the rim stays whole.
                    e.squash -> if (abs(b) > mid / 2) 0 else maxOf(eye[cell(a, 2 * b)], if (b == 0) 0 else eye[cell(a, 2 * b - (if (b > 0) 1 else -1))])
                    closed -> if (b == (e.lidCurve * 4 * (1 - corner)).roundToInt()) FULL else 0
                    else -> {
                        val open = (3 - e.lidCurve * 6 * corner).roundToInt()
                        if (open < 0) 0 else if (abs(b) == open) FULL else if (abs(b) < open - 1) eye[i] else 0
                    }
                }
                if (surface.isLed(i)) raw[i] = lit
            }
        }
    }

    companion object {
        const val FULL = 255
        const val SOLID = 0
        const val RING = 1
        const val HIDDEN = 2
        /** The dark space round each pupil size, LEDs across. */
        private val PUPIL_SPACE = intArrayOf(3, 5, 5, 7)
        /** From here on a light is a shape to keep clear of; dimmer is a second level. */
        private const val BRIGHT = 150
        private const val HALF = 0.15
        private const val CLOSED = 0.55

        /** How far Nerves shake the eye, in LEDs, and how long it holds each place, in frames. */
        const val SHAKE = 3.5
        const val SHAKE_FRAMES = 6

        /** How far a [gaze] looks away, in LEDs: at least one, or it wouldn't show. */
        fun reach(gaze: Float) = if (gaze > 0f) 0.9 + 1.3 * gaze else 0.0

        fun lit(b: Double) = (b * FULL).roundToInt().coerceIn(0, FULL)

        /** [draw] as an effect's small version. */
        fun field(draw: SmallEyeDraw): FieldDraw = { g, v ->
            val eye = SmallEye(EyeEffects.Eye(g, v), v)
            val frame = draw(v, eye);
            { m -> eye.e.update(m); canvas { frame(m) } }
        }
    }
}

/** The eyes on a small matrix ([SmallEye] draws what they share). */
internal object SmallEyes {
    private const val TURN = 2 * PI

    /** A faint line's setting as a second level: hidden at its default, clear at the top. */
    private fun line(setting: Float) = 0.4f * setting.pow(5)

    private fun turned(p: Pair<Int, Int>, quarters: Int) = (0 until quarters).fold(p) { (x, y), _ -> -y to x }
    private fun quarters(first: List<Pair<Int, Int>>) = (0 until 4).flatMap { q -> first.map { turned(it, q) } }

    /**
     * One to four commas (more wouldn't stay apart) gliding round a single dot: a round head and a
     * tail that starts in its middle and thins out behind it. Their edges are shaded by how much of each LED they cover, so
     * the turn is smooth instead of jumping from LED to LED.
     */
    fun tomoe(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val marks = v.int("marks").coerceAtMost(4)
        // The tail runs on the heads' own circle, so it stops short of the next head.
        val comma = Comma(v.way * min(v["tail"] / 0.9, TURN / marks - 0.95))
        val steady = Steady()
        return {
            val turn = steady.of(eye.e.angle / TURN * Comma.POSES)
            // The dot in the middle: a little brighter as the pupil opens, a small ball once it is wide open.
            val open = eye.e.pupilSize + 0.6 * eye.e.dilate * maxOf(eye.e.level, eye.e.flash)
            eye.paint(this, gap = 0, bare = true, pupil = {
                when {
                    eye.e.style == SmallEye.RING -> softRound(eye.x, eye.y, 0.7 + 0.4 * open, hole = true)
                    open > 0.95 -> softRound(eye.x, eye.y, 1.0, hole = false)
                    else -> light(eye.x, eye.y, SmallEye.lit(0.7 + 0.4 * open))
                }
            }) {
                val b = eye.beat(0.85)
                for (k in 0 until marks) comma.draw(this, turn + Comma.POSES * k / marks, eye.x, eye.y, b)
            }
        }
    }

    /** A round dot or ring three LEDs wide: its corners are dim, or it would be a square. */
    private fun MatrixCanvas.softRound(x: Int, y: Int, b: Double, hole: Boolean) {
        for (dy in -1..1) for (dx in -1..1) if (!hole || dx != 0 || dy != 0) light(x + dx, y + dy, SmallEye.lit(if (dx != 0 && dy != 0) 0.55 * b else b))
    }

    /** A comma whose tail trails [tail] radians behind its head, in [POSES] poses round the middle, each worked out once. */
    private class Comma(private val tail: Double) {
        private val poses = arrayOfNulls<FloatArray>(POSES)

        /** Lights pose [turn] round [x], [y], at brightness [b] where an LED is wholly covered. */
        fun draw(c: MatrixCanvas, turn: Int, x: Int, y: Int, b: Int) {
            val at = turn.mod(POSES)
            val mask = poses[at] ?: cover(TURN * at / POSES).also { poses[at] = it }
            for (i in mask.indices) if (mask[i] > 0f) c.light(x + i % WIDE - REACH, y + i / WIDE - REACH, (b * mask[i]).roundToInt())
        }

        /** How much of each LED round the middle the comma at [angle] covers, 0 where that is too little to see. */
        private fun cover(angle: Double): FloatArray {
            // The head, then discs from its middle back along the circle, thinner and thinner.
            val discs = (0..TAIL_DISCS).map { k ->
                val u = k / TAIL_DISCS.toDouble()
                val a = angle - u * tail
                Triple(ORBIT * cos(a), ORBIT * sin(a), if (k == 0) HEAD else 1 - 0.7 * u)
            }
            return FloatArray(WIDE * WIDE) { i ->
                var hits = 0
                for (sy in 0 until FINE) for (sx in 0 until FINE) {
                    val px = i % WIDE - REACH + (sx + 0.5) / FINE - 0.5
                    val py = i / WIDE - REACH + (sy + 0.5) / FINE - 0.5
                    if (discs.any { (x, y, r) -> (px - x) * (px - x) + (py - y) * (py - y) <= r * r }) hits++
                }
                val share = hits / (FINE * FINE).toDouble()
                if (share < 0.18) 0f else share.pow(0.96).toFloat()
            }
        }

        companion object {
            const val POSES = 120
            private const val ORBIT = 4.2
            private const val HEAD = 1.42
            private const val TAIL_DISCS = 16
            /** LEDs drawn each way from the middle: past the matrix's edge, for when the eye looks aside. */
            private const val REACH = 7
            private const val WIDE = 2 * REACH + 1
            /** Points tried across each LED. */
            private const val FINE = 8
        }
    }

    /** Whole rings stepping out from the pupil, one dark LED apart by default; one that arrives lights the rim. */
    fun ripple(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val apart = when (v.int("rings")) { 3 -> 4; 4 -> 3; else -> 2 }
        val trail = v["width"] > 1.25f || v.int("rings") > 5
        val step = Steady()
        var out = 0.0
        var kick = 0.0
        return { m ->
            if (m.hit) kick += 0.36 * v["push"]
            kick *= 0.85
            out += v["flow"] * 0.03 * (1 + 2 * m.energy) + kick
            val radii = (2 + step.of(out).mod(apart)..6 step apart).toList()
            eye.paint(this, bias = -0.9, rim = eye.rimBeat() + (if (radii.last() == 6) 0.25 else 0.0)) {
                for (r in radii) if (r < 5) {
                    val b = SmallEye.lit(0.45 + 0.55 * bandAt(m.bands, (r - 2) / 4.0))
                    circle(2 * r + 1, b, eye.x, eye.y)
                    if (trail) circle(2 * r - 1, b * 2 / 5, eye.x, eye.y)
                    if (v["width"] < 0.7f) for (i in raw.indices) if ((i % size + i / size) % 2 == 1) raw[i] = 0
                }
            }
        }
    }

    /** Three, six or eight solid blades like a paper windmill's, filled where [spiral]'s arms are lines; they reach the edge when it is loud. Never four: four bent arms on a square grid read as another sign. */
    fun pinwheel(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val blades = when (v.int("blades")) { in 0..4 -> 3; in 5..6 -> 6; else -> 8 }
        val curve = -v.way * v["curve"] * 0.35
        val poses = List(BLADE_POSES) { pose ->
            (-6..6).flatMap { y -> (-6..6).map { x -> x to y } }.filterTo(LinkedHashSet()) { (x, y) ->
                val r = hypot(x.toDouble(), y.toDouble())
                r > 1.9 && wrap((atan2(y.toDouble(), x.toDouble()) - curve * r) / TURN * blades - (pose + 0.02) / BLADE_POSES, 1.0) < 0.5
            }
        }
        val pose = Steady()
        return {
            val turn = pose.of(eye.e.angle / TURN * blades * BLADE_POSES).mod(BLADE_POSES)
            val loud = maxOf(eye.e.level, eye.e.flash) > 0.6 + 1.2 * (v["edge"] - 0.45)
            eye.paint(this, bias = -0.7, gap = if (loud) 0 else 1, rim = 0.0) { wind(eye, poses[turn], eye.beat(0.2)) }
        }
    }

    /**
     * [n] arms winding out from [from] LEDs to the edge, bent [curve] radians an LED, as unbroken
     * lines one LED wide, in each of the [poses] an arm goes through before it stands where the next one stood.
     */
    private fun arms(n: Int, curve: Double, from: Double, poses: Int): List<Set<Pair<Int, Int>>> = List(poses) { pose ->
        (0 until n).flatMapTo(LinkedHashSet()) { k ->
            val start = TURN * (k + (pose + 0.02) / poses) / n
            val line = ArrayList<Pair<Int, Int>>()
            for (step in 0..((EDGE - from) * 50).toInt()) {
                val a = start + curve * step / 50.0
                val r = from + step / 50.0
                val led = (r * cos(a)).roundToInt() to (r * sin(a)).roundToInt()
                if (led == line.lastOrNull()) continue
                // A corner LED between two that touch anyway would only thicken the line.
                line.getOrNull(line.size - 2)?.let { if (maxOf(abs(it.first - led.first), abs(it.second - led.second)) <= 1) line.removeLast() }
                line += led
            }
            line
        }
    }

    /** Lights [arms]; they take the rim's place, so Rim sets how bright their ends on the edge are. */
    private fun MatrixCanvas.wind(eye: SmallEye, arms: Set<Pair<Int, Int>>, brightness: Int) {
        for ((dx, dy) in arms) {
            val x = eye.x + dx; val y = eye.y + dy
            val edge = x in 0 until size && y in 0 until size && surface.depth[y * size + x] == 0
            light(x, y, if (edge) (brightness * (0.5 + 0.5 * eye.e.rim)).roundToInt() else brightness)
        }
    }

    private const val EDGE = 6.3
    private const val BLADE_POSES = 4

    /** A slit up to five LEDs wide, with lines of the iris on either side. */
    fun slit(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val width = Steady()
        return {
            val half = width.of(v["slit"] * 2.9 * (1 - 1.4 * v["dilate"] * eye.e.level)).coerceIn(0, 2)
            eye.paint(this, pupil = { slitPupil(eye, half) }) {
                val b = SmallEye.lit(v["streaks"] * (0.1 + 1.1 * eye.e.level))
                for (dy in -4..4 step 2) for (dx in -5..5) light(eye.x + dx, eye.y + dy, b)
            }
        }
    }

    private fun MatrixCanvas.slitPupil(eye: SmallEye, half: Int) {
        val ring = eye.e.style == SmallEye.RING
        val w = if (ring) half.coerceAtLeast(1) else half
        for (dy in -4..4) {
            val r = when (w) { 0 -> 0; 1 -> if (abs(dy) <= 2) 1 else 0; else -> if (abs(dy) <= 1) 2 else if (abs(dy) <= 3) 1 else 0 }
            cut(eye.x - r - 1, eye.y + dy, 2 * r + 3)
            for (dx in -r..r) if (!ring || abs(dx) == r) light(eye.x + dx, eye.y + dy, SmallEye.lit(0.4 + 0.6 * eye.e.level))
        }
    }

    /** Fibres as short rays round the pupil, each pair across the eye flaring with its own band; the collarette is the ring of their inner ends. */
    fun iris(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val rays = when (v.int("fibres")) { in 0..11 -> EIGHT; in 12..23 -> TWELVE; else -> TWELVE + EIGHT }
        val inner = SmallEye.lit(0.15 + 0.6 * v["collarette"])
        return { m ->
            eye.paint(this, bias = 0.35, gap = 1) {
                rays.forEachIndexed { k, ray ->
                    val flares = bandAt(m.bands, hash01(k % (rays.size / 2), 3)) > 0.45
                    ray.forEachIndexed { i, (dx, dy) ->
                        light(eye.x + dx, eye.y + dy, if (flares) eye.beat(0.75) else if (i == 0) inner else SmallEye.lit(0.4))
                    }
                }
            }
        }
    }

    /** Rays by quarter turn, from inside out. */
    private val EIGHT = rays(listOf(0 to -3, 0 to -4, 0 to -5), listOf(3 to -3, 4 to -4))
    private val TWELVE = rays(listOf(0 to -3, 0 to -4, 0 to -5), listOf(2 to -4, 2 to -5), listOf(4 to -2, 5 to -2))
    private fun rays(vararg first: List<Pair<Int, Int>>) = (0 until 4).flatMap { q -> first.map { ray -> ray.map { turned(it, q) } } }

    /** One to three unbroken arms winding from the pupil out to the edge, dark between them. */
    fun spiral(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val arms = v.int("arms").coerceAtMost(3)
        val poses = arms(arms, -(v["twist"] * 2.5).coerceIn(1.0, 2.5) / arms, 2.0, SPIRAL_POSES)
        val pose = Steady()
        var zoom = 0.0
        return { m ->
            zoom += 0.004 * (1 + m.energy) + 0.025 * m.pulse
            val turn = pose.of((arms * eye.e.angle / TURN + zoom) * SPIRAL_POSES).mod(SPIRAL_POSES)
            eye.paint(this, bias = -0.75, gap = 0, rim = 0.0) {
                val b = eye.beat(0.6)
                wind(eye, poses[turn], b)
                // Arm width: thin arms dim towards the edge, wide ones carry a second level beside them.
                val width = v["width"]
                if (width < 0.35f) for (i in raw.indices) if (surface.depth[i] in 0..1) raw[i] /= 2
                if (width > 0.65f) for ((dx, dy) in poses[(turn - 1).mod(SPIRAL_POSES)]) light(eye.x + dx, eye.y + dy, b * 2 / 5)
            }
        }
    }

    private const val SPIRAL_POSES = 8

    /**
     * A camera's shutter as its icon has it: dim blades from edge to edge, each with one straight bright side that touches the
     * round hole and runs on to the edge. The hole has three sizes. Whole bright blades read as a swirl, dark seams as crumbs.
     */
    fun aperture(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val blades = v.int("blades")
        val hole = Steady()
        val point = Steady()
        val dim = 1 - 1.15 * v["shade"]
        // Per size of the hole, the LEDs of the blades' bright sides, from the middle.
        val sides = SHUTTER.map { r ->
            buildSet {
                for (k in 0 until blades) {
                    val a = TURN * k / blades - PI / 12
                    val major = maxOf(abs(sin(a)), abs(cos(a))) // whole steps along the longer way: one LED wide
                    for (i in 0..12) add((r * cos(a) - sin(a) / major * i).roundToInt() to (r * sin(a) + cos(a) / major * i).roundToInt())
                }
            }
        }
        return { m ->
            val size = hole.of(3.2 * (0.2 + 0.8 * v["open"]) * maxOf(eye.e.flash, 0.4 * eye.e.level)).coerceIn(0, 2)
            // The pupil: a dot that jumps to 3×3 on the beat, small enough to leave the hole a hole.
            val dot = point.of(3 * (eye.e.pupilSize + eye.e.dilate * maxOf(eye.e.flash, eye.e.level))).coerceIn(0, 2)
            eye.paint(this, gap = 0, rim = eye.rimBeat() * 0.7, pupil = { if (dot > 0) if (dot == 2 && eye.e.style != SmallEye.SOLID) circle(3, 255, eye.x, eye.y) else ball(dot * 2 - 1, 255, eye.x, eye.y) }) {
                val b = eye.beat(0.55)
                eye.around(this) { x, y, d, _ ->
                    if (x - eye.x to y - eye.y in sides[size]) light(x, y, b) else if (d >= SHUTTER[size]) light(x, y, (b * dim).roundToInt())
                }
            }
        }
    }

    /** How far the shutter's blades stand from the middle: shut, half open, open. */
    private val SHUTTER = doubleArrayOf(2.2, 3.0, 3.6)

    /** The black moon, seven LEDs wide, in the sun's thin ring; a thick crescent creeps round it, and on the beat short rays stand out. */
    fun eclipse(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val rays = v.int("rays") / 8 * 8
        val pose = Steady()
        val long = Steady()
        return { m ->
            val a = pose.of(eye.e.angle / TURN * 16) * TURN / 16
            val half = 0.5 + 1.1 * (1 - v["cover"]) // of the crescent, in radians
            val reach = long.of(2.4 * v["corona"] * (0.25 + 0.9 * eye.e.flash)).coerceIn(0, 2)
            eye.paint(this, bias = -0.5, gap = 0, plus = false) { // a plus in a ring would read as a cross
                eye.around(this) { x, y, d, at ->
                    val off = abs(wrap(at - a + PI, TURN) - PI)
                    if (d in 3.5..4.5) light(x, y, if (off <= half + 0.45) eye.beat(0.75) else eye.beat(0.3) / 2)
                    else if (d in 4.5..5.5 && off <= half) light(x, y, eye.beat(0.75))
                }
                for (k in 0 until rays) {
                    val at = TURN * k / rays
                    for (r in 5 until 5 + reach) light(eye.x + (r * cos(at)).roundToInt(), eye.y + (r * sin(at)).roundToInt(), eye.beat(if (bandAt(m.bands, minOf(k, rays - k) * 2.0 / rays) > 0.4) 0.35 else 0.2) / 2)
                }
            }
        }
    }

    /** A solid burning iris with a dark slit cut in it, its edge broken into tongues. */
    fun dragon(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val width = Steady()
        return { m ->
            val e = eye.e
            val half = width.of(v["slit"] * 1.05 * (1 - 0.9 * v["dilate"] * maxOf(e.level, e.flash))).coerceIn(0, 2)
            // Shorter for a narrow setting, and on the beat as the pupil reacts: one LED can't get thinner.
            val reach = (if (v["slit"] < 0.35f) 2 else 3) - (1.8 * v["dilate"] * maxOf(e.level, e.flash)).toInt()
            eye.paint(this, gap = 0, pupil = {
                for (dy in -reach..reach) {
                    val w = if (abs(dy) == 3) 0 else if (abs(dy) == 2) minOf(half, 1) else half
                    if (e.style == SmallEye.RING) cut(eye.x - w - 1, eye.y + dy, 2 * w + 3)
                    if (e.style == SmallEye.RING) for (s in intArrayOf(-w, w)) light(eye.x + s, eye.y + dy, SmallEye.FULL)
                    else cut(eye.x - w, eye.y + dy, 2 * w + 1)
                }
            }) {
                eye.around(this) { x, y, d, a ->
                    val lick = hash01((a / TURN * 12 + 12).toInt(), m.frame / 7)
                    if (d <= 3.6) light(x, y, eye.beat(0.5))
                    else if (d <= 3.8 + v["flames"] * (0.6 + 2.2 * e.flash) * lick) light(x, y, eye.beat(0.5) * 3 / 5)
                }
            }
        }
    }

    /** The almond's upper edge by how far open it is: LEDs above the middle, from the middle out. */
    private val LIDS = listOf(listOf(3, 3, 3, 2, 2, 1, 0), listOf(4, 4, 4, 3, 2, 1, 0), listOf(5, 5, 4, 4, 3, 2, 0))

    /** Two lids meeting in the corners, a round iris darting between them, three lashes. */
    fun watching(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val dart = EyeEffects.Darts(0.8 + 2.0 * v["dart"])
        val side = Steady()
        val open = Steady()
        return { m ->
            val at = if (v["dart"] > 0f) side.of(dart.step(m)).coerceIn(-2, 2) else 0
            val lid = LIDS[open.of(2.4 * v["wide"] * (0.35 + 0.65 * eye.e.level) + 0.5 * eye.e.flash).coerceIn(0, if (v.flag("lashes") && v["wide"] < 0.85f) 1 else 2)]
            eye.paint(this, gap = 0, pupil = {}) {
                val x0 = eye.x + at
                ball(5, eye.beat(0.35) / 2, x0, eye.y)
                if (eye.e.style != SmallEye.HIDDEN) {
                    val big = eye.e.pupilR > 1.15
                    cut(x0 - 1, eye.y - 1, 3, 3)
                    if (eye.e.style == SmallEye.RING) circle(3, SmallEye.FULL, x0, eye.y)
                    else { light(x0, eye.y, SmallEye.FULL); if (big) { rect(x0 - 1, eye.y, 3, 1, SmallEye.FULL); rect(x0, eye.y - 1, 1, 3, SmallEye.FULL) } }
                }
                for (dx in -mid..mid) {
                    val h = lid[abs(dx)]
                    val next = lid.getOrElse(abs(dx) + 1) { 0 }
                    for (s in intArrayOf(-1, 1)) for (k in minOf(h, next + 1)..h) light(mid + dx, mid + s * k, eye.beat(0.5))
                }
                if (v.flag("lashes")) for (k in -1..1) light(mid + 3 * k + k * (if (eye.e.flash > 0.4) 1 else 0), mid - lid[abs(3 * k)] - 2, eye.beat(0.3))
            }
        }
    }

    /** One or two broken rings closing in on the pupil on the beat, and four ticks as a crosshair. */
    fun lockOn(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val rings = v.int("rings")
        val pose = Steady()
        val near = Steady()
        return {
            val a = pose.of(eye.e.angle / TURN * 24) * TURN / 24
            val close = near.of(1.2 * eye.e.flash).coerceIn(0, 1)
            eye.paint(this, bias = -0.8, gap = 0) {
                for (k in 0 until rings) {
                    // On the beat the outer ring closes in, over the inner one.
                    if (k == 1 && close == 1) continue
                    val d = (if (rings == 3) 11 else 9) - 4 * k - 2 * close
                    if (d < 5) { circle(3, eye.beat(0.3) / 2, eye.x, eye.y); continue }
                    circle(d, 1, eye.x, eye.y)
                    val pieces = 4
                    for (y in 0 until size) for (x in 0 until size) if (get(x, y) == 1) {
                        val part = wrap(atan2((y - eye.y).toDouble(), (x - eye.x).toDouble()) - a * (if (k == 0) 1 else -1), TURN / pieces) / (TURN / pieces)
                        set(x, y, if (part > v["gap"] * 0.8 + 0.05) eye.beat(0.5) else 0)
                    }
                }
                if (v.flag("cross")) for ((dx, dy) in listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0)) light(eye.x + dx * 6, eye.y + dy * 6, eye.beat(0.5))
            }
        }
    }
}
