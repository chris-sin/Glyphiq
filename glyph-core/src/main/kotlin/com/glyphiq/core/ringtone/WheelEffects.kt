package com.glyphiq.core.ringtone

import com.glyphiq.core.ringtone.EffectCategory.WHEELS
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The Car wheels section: a wheel seen from the side, driven by the music and pushed on by every beat.
 * Each is a rim ([Rim]) on the same tyre and hub. Nothing shows behind the spokes: a brake there read as a grey patch. Glyphiq's own rims, no maker's design.
 */
object WheelEffects {
    /** How bright a rim is at [d] (0 the hub .. 12 the tyre's edge) and angle [a] from its first spoke, with [n] spokes. */
    private fun interface Rim { fun at(d: Double, a: Double, n: Int): Double }

    /** LEDs from the nearest of [n] spokes at angle [a], [d] out. */
    private fun off(d: Double, a: Double, n: Int) = abs(sin(wrap(a + PI / n, TAU / n) - PI / n)) * d

    private const val LIP = 9.6

    private fun wheel(id: String, title: String, description: String, spokes: EffectParam, coasts: Boolean = false, small: SmallRim? = null, rim: Rim) = fieldEffect(
        id, title, description, WHEELS, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        spokes, p("speed", "Speed", 0.3f, 2f, 1f), toggle("tyre", "Tyre", true, LOOK),
        pct("push", "Push on beats", 0.6f, MUSIC), turn = Turn.CLOCKWISE,
    ) { g, v ->
        val n = v.int(spokes.key)
        var turned = 0.0 // the tyre
        var spun = 0.0 // the rim: the same, but for spinners
        var push = 0.0;
        { m ->
            push = push * 0.9 + (if (m.hit) 0.05 * v["push"] else 0.0)
            val rate = v["speed"] * v.spinRate
            val step = (0.012 + 0.03 * m.energy + push) * rate
            turned += step
            spun += if (coasts) (0.006 + 0.012 * m.energy + 2.2 * push) * rate else step
            val beat = 0.45 + 0.55 * m.pulse
            val k = 12 / g.r
            // Five points never sit straight on the small matrix, and in between they read as a cross: six do, in two poses.
            val star = g.compact && coasts && n == 5
            for (y in 0 until g.n) for (x in 0 until g.n) {
                var sum = 0.0
                if (star) sum = smallWheel(x - g.last / 2, y - g.last / 2, floor(spun / (PI / 6)).toInt().mod(2), turned, n, v, STAR, beat)
                else if (g.compact) sum = if (small != null) smallWheel(x - g.last / 2, y - g.last / 2, floor(spun / POSE).toInt().mod(4), turned, n, v, small, beat) else whole(hypot(x - g.c, y - g.c) * k, atan2(y - g.c, x - g.c), spun, turned, n, v, rim, beat, true)
                else for (sy in SUB) for (sx in SUB) {
                    val dx = x + sx - g.c; val dy = y + sy - g.c
                    sum += whole(hypot(dx, dy) * k, atan2(dy, dx), spun, turned, n, v, rim, beat, false) / 9
                }
                put(x, y, sum)
            }
        }
    }

    private val SUB = doubleArrayOf(-1.0 / 3, 0.0, 1.0 / 3)

    private fun whole(d: Double, a: Double, spun: Double, turned: Double, n: Int, v: EffectValues, rim: Rim, beat: Double, small: Boolean): Double {
        // The tyre: rubber with blocks of tread running round.
        if (d > (if (small) 11.0 else 10.6)) {
            if (d > (if (small) 13.0 else 12.6) || !v.flag("tyre")) return 0.0
            val blocks = if (small) 8 else 16
            return if (wrap(a - turned, TAU / blocks) < TAU / blocks * 0.62) 0.34 else 0.12
        }
        if (small && d > 9.0) return beat
        if (!small && abs(d - LIP) < 0.55) return beat
        if (d > LIP) return 0.0
        if (d < (if (small) 1.2 else 1.7)) return 1.0
        val lit = rim.at(d, a - spun, n)
        return lit * beat
    }

    /**
     * A rim on the small matrix, where turned shapes fall apart: how bright an LED [dx], [dy] from the hub
     * is in each of four poses, an eighth of a turn apart.
     */
    private fun interface SmallRim { fun at(dx: Int, dy: Int, pose: Int, n: Int): Double }

    private const val POSE = PI / 8

    private fun smallWheel(dx: Int, dy: Int, pose: Int, turned: Double, n: Int, v: EffectValues, rim: SmallRim, beat: Double): Double {
        val d = hypot(dx.toDouble(), dy.toDouble())
        if (d > 5.5) return if (!v.flag("tyre") || d > 6.5) 0.0 else if (wrap(atan2(dy.toDouble(), dx.toDouble()) - turned, TAU / 8) < TAU / 8 * 0.62) 0.34 else 0.12
        if (d > 4.5) return beat
        if (d < 0.5) return 1.0
        val lit = rim.at(dx, dy, pose, n)
        return lit * beat
    }

    /** Six slim points, upright and lying. */
    private val STAR = SmallRim { dx, dy, pose, _ ->
        val along = abs(if (pose == 0) dy else dx); val across = abs(if (pose == 0) dx else dy)
        if (across == 0 || along == (if (across == 1) 0 else (across + 1) / 2)) 1.0 else 0.0
    }

    /** The line through the hub that [pose] is about: LEDs from it, upright first, then clockwise. */
    private fun fromAxis(dx: Int, dy: Int, pose: Int) = abs(when (pose) { 0 -> dx; 1 -> dx + dy; 2 -> dy; else -> dx - dy })

    /** Wide straight spokes that open out towards the lip. */
    private val sport = wheel(
        "wheel-sport", "Sport rim", "A car wheel with bold straight spokes: it rolls with the music and every beat pushes it on",
        count("spokes", "Spokes", 4, 7, 5),
    ) { d, a, n -> if (off(d, a, n) < 0.75 + 0.07 * d) 1.0 else 0.0 }

    /** Pairs of thin spokes, a dark slot between the two. */
    private val twin = wheel(
        "wheel-twin", "Twin-spoke rim", "Pairs of slim spokes flicker by as the wheel rolls to the music",
        count("spokes", "Pairs of spokes", 3, 6, 5),
        small = { dx, dy, pose, n -> if (fromAxis(dx, dy, pose) == 1 || n >= 5 && fromAxis(dx, dy, (pose + 2) % 4) == 1) 1.0 else if (n >= 6 && (1..3 step 2).any { fromAxis(dx, dy, (pose + it) % 4) == 0 }) 0.36 else 0.0 },
    ) { d, a, n -> val o = off(d, a, n); if (d < 3 && o < 1.5 || abs(o - 0.5 - 0.11 * d) < 0.55) 1.0 else 0.0 }

    /** Curved blades like a turbine's, their hollow side leading the turn. */
    private val turbine = wheel(
        "wheel-turbine", "Turbine rim", "Curved blades like a jet engine's, winding up with the music and surging on the beat",
        count("spokes", "Blades", 6, 12, 9),
        // Eight blades that stay put while the light on them goes round.
        small = { dx, dy, pose, n ->
            if ((0..3).none { fromAxis(dx, dy, it) == 0 }) 0.0
            else { val lit = fromAxis(dx, dy, pose) == 0 || n >= 9 && fromAxis(dx, dy, (pose + 2) % 4) == 0; if (lit == n < 12) 1.0 else 0.36 }
        },
    ) { d, a, n -> val o = off(d, a + 0.075 * d, n); if (o < d * PI / n * 0.46) 1.0 - 0.45 * (o / (d * PI / n * 0.46)) else 0.0 }

    /** Two sets of spokes crossing, a classic mesh. */
    private val mesh = wheel(
        "wheel-mesh", "Mesh rim", "A classic crossed mesh rim: its diamonds shimmer as the wheel rolls with the music",
        count("spokes", "Crossings", 5, 10, 7),
        small = { dx, dy, pose, n ->
            // Diamonds that shift, or a diamond net and an upright one by turns.
            val at = if (n >= 8 && pose % 2 == 1) 0 else 2
            if (n < 6) (if (pose % 2 == 0) abs(dx) + abs(dy) == 4 || abs(dx) == abs(dy) else max(abs(dx), abs(dy)) == 3 || dx == 0 || dy == 0).let { if (it) 1.0 else 0.0 }
            else if (n >= 8 || pose % 2 == 0) (if ((dx + dy + at).mod(4) == 0 || (dx - dy + at).mod(4) == 0) 1.0 else 0.0)
            else if (abs(dx) == 2 || abs(dy) == 2) 1.0 else 0.0
        },
    ) { d, a, n -> if (d > 2.4 && (off(d, a + 0.06 * (d - 2), n) < 0.55 || off(d, a - 0.06 * (d - 2), n) < 0.55)) 1.0 else 0.0 }

    /** A pressed steel wheel: a plate with round holes and a ring of nuts. */
    private val steel = wheel(
        "wheel-steel", "Steel rim", "A plain steel wheel, round holes and wheel nuts circling as it rolls to the beat",
        count("spokes", "Holes", 5, 10, 6),
        // Four big holes, or eight small ones, in two poses; twelve in the second for the most holes.
        small = { dx, dy, pose, n ->
            val far = max(abs(dx), abs(dy)); val near = min(abs(dx), abs(dy))
            val hole = if (n < 6) (if (pose % 2 == 0) far == 3 && near <= 1 else far in 2..3 && near == 2)
            else if (pose % 2 == 0) far == 3 && near == 1 else if (n >= 8) far == 3 && near != 1 && near != 3 else far == 3 && near == 0 || far == 2 && near == 2
            if (hole) 0.0 else PLATE
        },
    ) { d, a, n ->
        val at = wrap(a + PI / n, TAU / n) - PI / n
        val hole = hypot(d * cos(at) - 6.4, d * sin(at)) < min(1.9, 6.4 * sin(PI / n) - 0.6)
        val nut = hypot(d * cos(at) - 3.2, d * sin(at)) < 0.7
        if (hole) 0.0 else if (nut) 1.0 else PLATE
    }

    /** The steel wheel's one shade, the same all over. */
    private const val PLATE = 0.42

    /** Pointed blades floating on the wheel: a beat flicks them round and they coast. */
    private val spinner = wheel(
        "wheel-spinner", "Spinner rim", "Pointed spinners that a beat flicks round and that keep on coasting while the tyre rolls under them",
        count("spokes", "Points", 3, 5, 5), coasts = true,
    ) { d, a, n -> if (off(d, a, n) < max(0.35, 2.9 - 0.3 * d)) 1.0 else 0.0 }

    val all: List<RingtoneEffect> = listOf(sport, twin, turbine, mesh, steel, spinner)
}
