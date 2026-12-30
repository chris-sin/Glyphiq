package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The music video circle: a ring that swells on the kick, the spectrum standing out of it all the way
 * round, the same on both sides. What makes it read as one on so few LEDs, and with no colour:
 * - the outline is one smooth curve ([Outline]): a voice per direction, softened with its neighbours,
 *   so it bulges and spikes instead of flickering LED by LED;
 * - echoes: the outline as it was a moment ago, drawn dimmer behind, where a video has its coloured layers;
 * - sparks that drift out from the middle and are thrown by every hit.
 */
object SoundCircle {
    /** How loud the music is in each direction, 0 = straight down and round clockwise, and the ring it stands on. */
    private class Outline { val level = DoubleArray(WAYS); var ring = 0.0 }

    val circle: RingtoneEffect = fieldEffect(
        "sound-circle", "Sound circle", "A ring that kicks with the bass, the whole spectrum standing out round it, with echoes behind and sparks flying from the middle",
        EffectCategory.MUSIC, SyncDefaults(Follow.BEAT, fadeMs = 230f), LookDefaults(contrast = 1.1f),
        p("size", "Circle size", 0.7f, 1.3f, 1f),
        pct("reach", "How far it stands out", 0.75f),
        choice("bassAt", "Bass at", listOf("All round", "Bottom", "Top", "Sides"), 0),
        choice("middle", "Middle", listOf("Open", "Solid", "Dot"), 0, LOOK),
        count("echoes", "Echoes", 0, 3, 2, LOOK),
        pct("sparks", "Sparks", 0.6f, LOOK),
        pct("kick", "Kick on beats", 0.7f, MUSIC),
        small = ::small,
    ) { g, v ->
        val shape = Shape(v, if (g.compact) 4 else 5)
        val swell = Spring(0.0, stiffness = 0.16, damping = 0.7)
        val sparks = Particles(46);
        { m ->
            if (m.hit) swell.kick(0.16 * v["kick"])
            val base = g.s(5.6) * v["size"]
            val ring = base * (1 + swell.step().coerceIn(-0.2, 0.45) + 0.12 * v["kick"] * m.bass)
            shape.step(m, ring)
            throwSparks(sparks, m, g, v["sparks"])
            val room = g.r + 0.4
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dx = x - g.c; val dy = y - g.c
                val d = hypot(dx, dy); val a = atan2(dy, dx)
                var b = 0.0
                for (k in v.int("echoes") downTo 1) {
                    val o = shape.ago(k * ECHO_FRAMES)
                    val edge = o.ring + (room - o.ring) * o.at(a) + 0.7 * k
                    if (d > o.ring - 1) b = max(b, soft(edge, d, 1.0) * (0.34 - 0.08 * k) * (0.5 + 0.5 * m.pulse))
                }
                val now = shape.ago(0)
                val edge = max(ring + 0.5, ring + (room - ring) * now.at(a))
                // Brightest at the ring, a little dimmer towards the tips.
                if (d > ring - 1.4) {
                    val inner = soft(d, ring - 0.9, 0.8)
                    b = max(b, inner * soft(edge, d, 0.7) * (1 - 0.35 * ((d - ring) / (room - ring)).coerceIn(0.0, 1.0)) * (0.5 + 0.5 * m.pulse))
                } else when (v.int("middle")) {
                    1 -> b = max(b, 0.12 + 0.6 * m.pulse)
                    2 -> b = max(b, soft(g.s(1.2) + g.s(1.8) * m.pulse, d, 0.9))
                }
                put(x, y, b)
            }
            sparks.forEach { i ->
                val d = hypot(sparks.x[i], sparks.y[i])
                val edge = ring - 1.6
                // They pass behind the ring and show again beyond it.
                if (d < edge || d > shape.ago(0).let { it.ring + (room - it.ring) * it.at(atan2(sparks.y[i], sparks.x[i])) } + 1)
                    dot(g.c + sparks.x[i], g.c + sparks.y[i], 0.35, (0.35 + 0.5 * m.pulse) * (sparks.life[i] * 2).coerceAtMost(1.0), 0.9)
            }
        }
    }

    /** The small matrix's: a one-LED ring in whole sizes, whole rays out of it, one echo shade. */
    private fun small(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val shape = Shape(v, if (g.compact) 4 else 5)
        val size = Steady()
        val sparks = Particles(12)
        return { m ->
            val ring = size.of(3.0 * v["size"] - 0.35 + 1.6 * v["kick"] * m.pulse).coerceIn(2, 4).toDouble()
            shape.step(m, ring)
            throwSparks(sparks, m, g, v["sparks"])
            val bright = 0.5 + 0.5 * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dx = x - g.c; val dy = y - g.c
                val d = hypot(dx, dy); val a = atan2(dy, dx)
                val now = shape.ago(0)
                val edge = ring + (6.6 - ring) * now.at(a)
                // Rays stand on every other way, so there is a dark LED between two.
                val way = ((a / TAU + 1) * RAYS).roundToInt().mod(RAYS)
                val onRay = abs(sin(a - way * TAU / RAYS)) * d < 0.62
                val echo = (1..v.int("echoes")).any { k -> shape.ago(k * ECHO_FRAMES).let { d <= it.ring + (6.6 - it.ring) * it.at(a) + 0.3 * k } }
                val b = when {
                    abs(d - ring) < 0.5 -> bright
                    d < ring -> when (v.int("middle")) { 1 -> 0.36 * bright; 2 -> if (d.compareTo(if (m.pulse > 0.5f) 1.2 else 0.5) <= 0) 1.0 else 0.0; else -> 0.0 }
                    onRay && d <= edge -> bright
                    onRay && echo -> 0.36
                    else -> 0.0
                }
                put(x, y, b)
            }
            sparks.forEach { i ->
                if (hypot(sparks.x[i], sparks.y[i]) < ring - 1) put((g.c + sparks.x[i]).roundToInt(), (g.c + sparks.y[i]).roundToInt(), 0.4 + 0.4 * m.pulse)
            }
        }
    }

    private const val WAYS = 96
    private const val RAYS = 16
    private const val ECHO_FRAMES = 5
    private const val KEPT = 3 * ECHO_FRAMES + 1

    private fun Outline.at(a: Double): Double {
        val p = (a - PI / 2) / TAU * WAYS
        val i = kotlin.math.floor(p); val f = p - i
        return level[i.toInt().mod(WAYS)] * (1 - f) + level[(i.toInt() + 1).mod(WAYS)] * f
    }

    /** The outline now and over the last frames. */
    private class Shape(v: EffectValues, private val points: Int) {
        private val reach = v["reach"].toDouble()
        private val bassAt = v.int("bassAt")
        private val kept = Array(KEPT) { Outline() }
        private var newest = 0
        private val raw = DoubleArray(WAYS)

        fun ago(frames: Int) = kept[(newest - frames).mod(KEPT)]

        fun step(m: MusicPulse, ring: Double) {
            val before = ago(0)
            newest = (newest + 1) % KEPT
            val o = kept[newest]
            o.ring = ring
            for (i in 0 until WAYS) {
                // 0 straight down, 1 straight up, on either side.
                val up = abs(((i + WAYS / 2) % WAYS) - WAYS / 2) / (WAYS / 2.0)
                val pos = when (bassAt) { 0 -> 1 - abs(wrap(up * points, 2.0) - 1); 1 -> up; 2 -> 1 - up; else -> abs(up - 0.5) * 2 }
                raw[i] = bandAt(m.bands, pos * 0.92).pow(1.2)
            }
            // What stands out is what is louder than the rest: an even sound would only make the ring fatter.
            val floor = 0.6 * raw.average()
            for (i in 0 until WAYS) raw[i] = ((raw[i] - floor) * 1.7).coerceIn(0.0, 1.0)
            for (i in 0 until WAYS) {
                val soft = 0.5 * raw[i] + 0.25 * (raw[(i + 1) % WAYS] + raw[(i + WAYS - 1) % WAYS])
                // Up at once, down smoothly.
                o.level[i] = max(soft * reach * (0.55 + 0.45 * m.pulse), before.level[i] * 0.86)
            }
        }
    }

    /** Sparks from the middle: a slow drift with the music, a burst on every hit. Their places are from the middle. */
    private fun throwSparks(sparks: Particles, m: MusicPulse, g: Grid, amount: Float) {
        fun one(seed: Int, fast: Double) {
            val a = TAU * hash01(m.frame, seed)
            sparks.spawn(cos(a) * g.s(0.8), sin(a) * g.s(0.8), cos(a) * g.s(fast), sin(a) * g.s(fast), tag = seed)
        }
        if (hash01(m.frame, 1) < amount * (0.05 + 0.35 * m.energy) * (if (g.compact) 0.4 else 1.0)) one(2, 0.07 + 0.1 * hash01(m.frame, 3))
        if (m.hit) for (k in 0 until (amount * (if (g.compact) 4 else 14)).roundToInt()) one(10 + k, 0.16 + 0.2 * hash01(k, m.frame))
        sparks.step(0.012)
    }
}
