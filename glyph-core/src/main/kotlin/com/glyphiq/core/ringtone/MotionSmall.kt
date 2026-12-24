package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tan

/** The [MotionEffects] drawn for a small matrix (13×13): whole LEDs, clean poses, one dim level for second parts. */
internal object MotionSmall {
    /** The one dim level: trails, echoes and paths. */
    private const val DIM = 0.38
    /** Clean directions a turning thing stops at. */
    private const val POSES = 16
    private const val TURN = TAU / POSES

    /** A whole shape's brightness: always plain to see, full on a hit. */
    private fun beat(m: MusicPulse) = 0.6 + 0.4 * m.pulse

    /** The step of pose [k] (0 = up, clockwise): straight, diagonal or a clean 2:1. */
    private fun step(k: Int): Pair<Double, Double> {
        fun part(a: Int) = when (val i = a.mod(POSES)) { // a sine with only 0, 1/2 and 1 in it
            in 0..8 -> doubleArrayOf(0.0, 0.5, 1.0, 1.0, 1.0, 1.0, 1.0, 0.5, 0.0)[i]
            else -> -doubleArrayOf(0.5, 1.0, 1.0, 1.0, 1.0, 1.0, 0.5)[i - 9]
        }
        return part(k) to -part(k + POSES / 4)
    }

    private val STEPS = List(POSES, ::step)

    /** Lights LED [r] out from the middle in pose [k]. */
    private fun Field.ray(k: Int, r: Int, v: Double) {
        val (dx, dy) = STEPS[k.mod(POSES)]
        put(g.n / 2 + (dx * r).toInt(), g.n / 2 + (dy * r).toInt(), v)
    }

    /** A bright spoke, a dim wedge behind it, and a blip or two left on each hit. */
    fun radar(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val arms = v.int("arms").coerceAtLeast(1)
        val wedge = v["trail"] * TAU / arms / 3
        val hub = if (v["hub"] <= 0) -1.0 else 0.2 + v["hub"] * 2
        val count = (v["blips"] * 3).roundToInt()
        val blips = Particles(12)
        val pose = Steady()
        var angle = 0.0
        var kick = 0.0
        return { m ->
            if (m.hit) {
                kick += 0.18 * v["kick"]
                for (k in 0 until count) {
                    val r = 2.5 + hash01(m.beats, k) * 3
                    val a = angle - 0.3 - hash01(k, m.beats) * 0.9 - PI / 2
                    blips.spawn((g.c + cos(a) * r).roundToInt().toDouble(), (g.c + sin(a) * r).roundToInt().toDouble())
                }
            }
            kick *= 0.88
            angle += (0.012 + 0.05 * m.energy) * v["speed"] * 2 + kick
            blips.step(DT)
            val at = pose.of(angle / TURN)
            for (arm in 0 until arms) {
                val k = at + arm * POSES / arms
                val (dx, dy) = STEPS[k.mod(POSES)]
                val front = atan2(dy, dx)
                for (y in 0 until g.n) for (x in 0 until g.n) if (wrap(front - g.angle(x, y) - 0.01) < wedge) put(x, y, DIM)
                for (r in 0..g.n / 2) ray(k, r, beat(m))
            }
            // The middle: a ball that swells on the hits.
            area(g.c, g.c, 3.0) { x, y -> if (g.dist(x, y) <= hub + 0.6 * m.pulse) beat(m) else 0.0 }
            blips.forEach { put(blips.x[it].toInt(), blips.y[it].toInt(), blips.life[it] * 1.6) }
        }
    }

    /** A sweeping line with the spectrum standing on its front as teeth, and dim echoes of it behind. */
    fun scanner(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val bounce = v.int("motion") == 1
        val thickness = v.int("thickness")
        val echoes = (v["trail"] * 3).roundToInt()
        val mid = g.n / 2
        val turn = Steady()
        val place = Steady()
        var phase = 0.0
        var surge = 0.0 // extra speed from hits, dying away
        var tilt = Math.toRadians(v["tilt"].toDouble())
        var target = tilt
        return { m ->
            if (m.hit) {
                surge += 0.012 * v["push"]
                if (v.flag("turn")) target += PI / 4
            }
            surge *= 0.9
            tilt += (target - tilt) * 0.12
            phase += (0.002 + 0.016 * m.energy) * v["speed"] + surge
            val f = phase % 1.0
            val (t, dir) = if (!bounce) f to 1 else if (f < 0.5) f * 2 to 1 else (2 - f * 2) to -1
            // The way it travels; the line itself is one LED per column (or per row, when steep).
            val (sx, sy) = STEPS[turn.of(tilt / TURN).mod(POSES)]
            val dx = -sx
            val dy = -sy
            val steep = abs(dx) > abs(dy)
            val major = if (steep) dx else dy
            val lean = (if (steep) dy else dx) / major
            // Bouncing, it turns at the edge; sweeping, it leaves whole.
            val reach = mid * (1 + 0.4 * abs(lean)) + if (bounce) 0 else thickness + echoes
            val pos = place.of(-reach + t * 2 * reach)
            val rows = thickness + if (v["push"] * m.pulse > 0.3) 1 else 0
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val across = if (steep) y - mid else x - mid
                val along = (if (steep) x - mid else y - mid) + (across * lean).toInt()
                val ahead = (along * sign(major).toInt() - pos) * dir
                val band = bandAt(m.bands, 0.5 + across * (if (steep) -sign(major) else sign(major)) / (g.n - 1))
                val tooth = if (across % 2 == 0) (v["eq"] * 5 * band).roundToInt() else 0
                val behind = -ahead - rows + 1 // LEDs behind the line
                when {
                    ahead in 1 - rows..tooth -> put(x, y, beat(m))
                    behind in 2..echoes * 2 && behind % 2 == 0 -> put(x, y, DIM)
                }
            }
        }
    }

    /** The edge, and inside it one or two more tracks with a dark ring between: spectrum, comets or ripples. */
    fun halo(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val depth = MatrixSurface(g.n).depth
        val width = v.int("width")
        val comets = v.int("comets").coerceAtLeast(1)
        val style = v.int("style")
        val way = if (v["spin"] < 0) -1 else 1
        class Ripple(val at: Double, var age: Double = 0.0)
        val ripples = ArrayList<Ripple>()
        var rot = 0.0
        return { m ->
            rot += v["spin"] * (0.01 + 0.04 * m.energy) + (if (m.hit) 0.12 * v["spin"] else 0.0)
            if (m.hit && style == 2) ripples += Ripple(rot + hash01(m.beats, 7) * TAU)
            ripples.forEach { it.age += DT }
            ripples.removeAll { it.age > 0.8 }
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dep = depth[y * g.n + x]
                if (dep < 0 || dep % 2 != 0 || dep / 2 >= width) continue
                val track = dep / 2
                val a = g.angle(x, y)
                val b = when (style) {
                    0 -> { // bass at the bottom, treble at the top; the louder a band, the more of its tracks light
                        val fromBottom = (abs(wrap(a - PI / 2 - rot + PI) - PI) / PI * 6).toInt() / 6.0 // in whole pieces
                        if (bandAt(m.bands, fromBottom) > 0.35 + 0.2 * track) beat(m) else if (track == 0) DIM else 0.0
                    }
                    1 -> { // a solid head, a dim tail
                        val sector = TAU / comets
                        // The inner comets fill the outer ones' gaps, and have no tail.
                        val behind = wrap((rot * 3 - a) * way + track * sector / 2, sector) / sector
                        val tail = 0.4 + 0.35 * m.energy
                        if (behind < tail * 0.55) beat(m) else if (behind < tail && track == 0) DIM else 0.0
                    }
                    else -> { // each beat runs both ways round and meets itself on the far side
                        val lit = ripples.any { abs(abs(wrap(a - it.at + PI) - PI) - it.age * 4.4) < 0.3 }
                        if (lit) 1.0 else if (track == 0) DIM else 0.0
                    }
                }
                put(x, y, if (track == 0) max(b, v["flash"] * m.pulse * 1.2) else b * v["inner"] * 1.4)
            }
        }
    }

    /** A few stars running out along clean rays: dots between the hits, streaks on them. */
    fun warp(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val stars = Particles((v["stars"] * 0.42f).roundToInt()) // x = how far out, tag = its ray
        var boost = 0.0
        var made = 0
        return { m ->
            boost = boost * 0.92 + if (m.hit) 0.25 * v["jump"] else 0.0
            while (stars.count() < stars.capacity) {
                stars.spawn(0.5 + hash01(made, 42) * 2.5, 0.0, tag = made * 7) // neighbours far apart
                made++
            }
            val speed = 0.03 + 0.05 * m.energy + boost
            val tail = (v["streak"] * (0.7 + 9 * boost)).roundToInt()
            stars.forEach { i ->
                val head = stars.x[i].toInt()
                for (r in max(2, head - tail) until head) ray(stars.tag[i], r, DIM + 0.2 * m.pulse)
                if (head >= 2) ray(stars.tag[i], head, beat(m))
                stars.x[i] += speed * (0.5 + stars.x[i] * 0.2)
                if (head - tail > g.n / 2) stars.kill(i)
            }
        }
    }

    /** Each path LED by LED: where it starts, then a step per digit (0 = up, clockwise in eighths). */
    private fun path(shape: PathShape): List<Pair<Int, Int>> {
        val (x0, y0, steps) = when (shape) {
            PathShape.INFINITY -> Triple(6, 6, "1112334455677777765544332111")
            PathShape.HEART -> Triple(6, 4, "112334455555777770011233")
            PathShape.STAR -> Triple(6, 0, "34432222555434477766555001077722221001")
            PathShape.CIRCLE -> Triple(6, 1, "2233344445556666777000011122")
        }
        var x = x0
        var y = y0
        return steps.map { s ->
            (x to y).also {
                val a = (s - '0') * PI / 4
                x += sin(a).roundToInt(); y -= cos(a).roundToInt()
            }
        }
    }

    /** Solid comets running a one-LED path, a lap a bar. */
    fun trace(@Suppress("UNUSED_PARAMETER") g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val path = path(PathShape.entries[v.int("path")])
        val comets = v.int("comets")
        return { m ->
            if (v.flag("outline")) for ((x, y) in path) put(x, y, DIM)
            val head = floor((m.clock + m.phase.toDouble()) / 4 * path.size).toInt()
            val length = 1 + (v["trail"] * (0.25 + 0.6 * m.energy) * path.size).roundToInt()
            for (c in 0 until comets) for (k in 0 until length) {
                val (x, y) = path[(head + c * path.size / comets - k).mod(path.size)]
                put(x, y, beat(m))
            }
        }
    }

    /** Even stripes, lit or dark, that step on every beat: a mirrored weave, waves or rings. */
    fun opArt(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val pattern = v.int("pattern")
        val period = (5 / v["density"]).roundToInt().coerceIn(3, 7)
        val mid = g.n / 2
        return { m ->
            val beats = m.clock + m.phase.toDouble()
            val flow = (2 * (m.clock + easeOut(m.phase * 1.5))).toInt() // two LEDs on the beat, then it holds
            val bend = v["bend"] * m.bass
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dx = x - mid
                val dy = y - mid
                val at = when (pattern) {
                    // Curtains sheared row by row, mirrored: they lean into diamonds, back, and into crosses.
                    0 -> abs(dx) + (abs(dy) * (0.6 + 0.4 * bend) * sin(beats * PI / 8)).roundToInt() - flow
                    1 -> dx + ((1 + 1.5 * bend) * sin(dy * 0.45 + beats * PI / 4)).roundToInt() - flow
                    else -> hypot(dx.toDouble(), dy.toDouble()).roundToInt() - flow - (bend * 2).roundToInt()
                }
                if (at.mod(period) < period / 2) put(x, y, 0.65 + 0.35 * m.pulse)
            }
        }
    }

    /** The two halves inside the matrix's edge, turning pose by pose. */
    fun balance(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val depth = MatrixSurface(g.n).depth
        val pose = Steady()
        val size = Steady()
        val big = g.n / 2.0
        var angle = 0.0
        var lean = 0.0
        var kick = 0.0
        return { m ->
            kick = kick * 0.9 + if (m.hit) 0.08 else 0.0
            angle += v["spin"] * (0.01 + 0.03 * m.energy + kick)
            lean += ((m.bass - m.treble) * v["swing"] * 0.6 - lean) * (0.02 + 0.1 * m.pulse)
            val up = size.of(big * (1 + lean)) / 2.0 // the bright head's radius, in half LEDs
            val down = big - up
            val a = pose.of(angle / TURN) * TURN
            val ca = cos(a)
            val sa = sin(a)
            fun led(along: Double) = (g.c - along * sa).roundToInt() to (g.c + along * ca).roundToInt()
            val dots = if (v.flag("dots")) listOf(led(-down), led(up)) else emptyList()
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dep = depth[y * g.n + x]
                if (dep < 0) continue
                val px = (x - g.c) * ca + (y - g.c) * sa
                val py = -(x - g.c) * sa + (y - g.c) * ca
                val light = when {
                    dep == 0 -> true
                    hypot(px, py + down) < up -> true
                    hypot(px, py - up) < down -> false
                    else -> px > 0.01
                }
                if (light != (x to y in dots)) put(x, y, beat(m))
            }
        }
    }
}
