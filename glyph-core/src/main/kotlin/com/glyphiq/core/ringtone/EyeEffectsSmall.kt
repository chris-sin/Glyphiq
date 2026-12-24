package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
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
     */
    fun paint(c: MatrixCanvas, bias: Double = 0.0, gap: Int = 2, rim: Double = rimBeat(), pupil: MatrixCanvas.() -> Unit = { round(bias) }, pattern: MatrixCanvas.() -> Unit) = with(c) {
        x = gazeX.of(e.ex)
        y = gazeY.of(e.ey)
        pattern()
        val depth = surface.depth
        for (i in raw.indices) if (depth[i] < gap) raw[i] = 0
        if (e.style != HIDDEN) pupil()
        if (e.iris > 0f) iris()
        if (e.rim > 0f && rim > 0) rim(lit(rim))
        lids()
    }

    /** The round pupil: a dot, a plus, 3×3 or a 5-wide ball, growing with the music (Pupil reacts); or as an outline. */
    private fun MatrixCanvas.round(bias: Double) {
        val size = pupil.of(0.25 + bias + e.pupilSize * 2.2 + e.dilate * maxOf(e.level, e.flash) * 1.3).coerceIn(0, 3)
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

/** The six eyes on a small matrix ([SmallEye] draws what they share). */
internal object SmallEyes {
    private const val TURN = 2 * PI

    /** The track the comma marks run on, clockwise from its top left: five LEDs a quarter, a dark LED clear of the rim. */
    private val TRACK = quarters(listOf(-1 to -4, 0 to -4, 1 to -4, 2 to -3, 3 to -2))

    /** A comma's solid 2×2 head in its 12 poses, by quarter turn (its top left LED), and where on the [TRACK] the tail starts behind it. */
    private val HEADS = (0 until 4).flatMap { q ->
        listOf(-1 to -4, 0 to -4, 2 to -3).mapIndexed { k, (hx, hy) ->
            Comma(listOf(hx to hy, hx + 1 to hy, hx to hy + 1, hx + 1 to hy + 1).map { turned(it, q) }, 5 * q + intArrayOf(-1, 0, 2)[k])
        }
    }

    private class Comma(val head: List<Pair<Int, Int>>, val tail: Int)

    /** A faint line's setting as a second level: hidden at its default, clear at the top. */
    private fun line(setting: Float) = 0.4f * setting.pow(5)

    private fun turned(p: Pair<Int, Int>, quarters: Int) = (0 until quarters).fold(p) { (x, y), _ -> -y to x }
    private fun quarters(first: List<Pair<Int, Int>>) = (0 until 4).flatMap { q -> first.map { turned(it, q) } }

    /** One to four commas (more wouldn't stay apart), each a solid head and a curved tail of the same light. */
    fun tomoe(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val marks = v.int("marks").coerceAtMost(4)
        val tail = if (v["tail"] < 0.6f) 1 else if (v["tail"] < 1.2f || marks == 4) 2 else 3
        val pose = Steady()
        return {
            val turn = pose.of(eye.e.angle / TURN * HEADS.size)
            eye.paint(this, bias = -0.85, rim = eye.rimLevel * 0.8) {
                for ((dx, dy) in TRACK) light(eye.x + dx, eye.y + dy, eye.second(line(v["orbit"])))
                for (k in 0 until marks) {
                    val comma = HEADS[(turn + HEADS.size * k / marks).mod(HEADS.size)]
                    for ((dx, dy) in comma.head + (0 until tail).map { TRACK[(comma.tail - it).mod(TRACK.size)] }) light(eye.x + dx, eye.y + dy, eye.beat(0.75))
                }
            }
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

    /** Three, six or eight equal blades, one LED wide, reaching out to the edge when it is loud. Never four: four bent arms on a square grid read as another sign. */
    fun pinwheel(v: EffectValues, eye: SmallEye): MatrixCanvas.(MusicPulse) -> Unit {
        val blades = when (v.int("blades")) { in 0..4 -> 3; in 5..6 -> 6; else -> 8 }
        val curve = v["curve"] * 0.8
        val poses = arms(blades, curve, 3.0, BLADE_POSES)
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
}
