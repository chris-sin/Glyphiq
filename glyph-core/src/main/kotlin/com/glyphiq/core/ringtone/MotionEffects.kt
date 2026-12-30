package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.ringtone.Festive.t
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** How the Scanner's bar travels: on with the music, a leap on every hit, and an eighth of a turn with "Turn on beats". */
internal class ScanTravel(private val v: EffectValues) {
    private val bounce = v.int("motion") == 1
    private var phase = 0.0
    private var surge = 0.0 // extra speed from hits, dying away
    private var target = Math.toRadians(v["tilt"].toDouble())
    /** The way it travels, in radians. */
    var tilt = target; private set
    /** How far across it is, 0..1. */
    var at = 0.0; private set
    /** 1 on the way there, -1 on the way back. */
    var way = 1; private set

    fun step(m: MusicPulse) {
        if (m.hit) {
            surge += 0.012 * v["push"]
            if (v.flag("turn")) target += PI / 4
        }
        surge *= 0.9
        tilt += (target - tilt) * 0.12
        phase += (0.002 + 0.016 * m.energy) * v["speed"] + surge
        // Sweep: one way, wrapping. Bounce: there and back.
        val f = phase % 1.0
        way = if (bounce && f >= 0.5) -1 else 1
        at = if (!bounce) f else if (f < 0.5) f * 2 else 2 - f * 2
    }
}

/** What runs in the Halo's ring, for every matrix size: [at] gives the light at an angle, 0 where only the ring itself shows. */
internal class HaloLight(private val v: EffectValues) {
    private val style = v.int("style")
    private val sector = TAU / v.int("comets").coerceAtLeast(1)
    private val way = if (v["spin"] < 0) -1 else 1
    private class Ripple(val from: Double, var age: Double = 0.0)
    private val ripples = ArrayList<Ripple>()
    private val leap = Spring(0.0, stiffness = 0.12, damping = 0.75)
    private var rot = 0.0
    private var peak = 0.0
    private lateinit var m: MusicPulse

    fun step(m: MusicPulse) {
        this.m = m
        if (m.hit) leap.target += 0.28 * v["spin"]
        rot += v["spin"] * (0.012 + 0.05 * m.energy)
        val before = leap.value
        rot += leap.step() - before
        if (m.hit && style == RIPPLES) ripples += Ripple(rot + m.beats * 0.9)
        ripples.forEach { it.age += DT }
        ripples.removeAll { it.age > RIPPLE_S }
        peak = max(max(m.drive, m.energy).toDouble(), peak - 0.02)
    }

    fun at(a: Double): Double {
        val bright = 0.55 + 0.45 * m.pulse
        // 0 in the middle of a sector, 1 half way to the next.
        fun off(from: Double) = abs(wrap(a - from + sector / 2, sector) - sector / 2) / (sector / 2)
        return when (style) {
            SPECTRUM -> bandAt(m.bands, off(PI / 2 + rot)) * (0.7 + 0.3 * m.pulse)
            COMETS -> {
                val behind = wrap((rot * 2 - a) * way, sector) / sector
                val tail = 0.5 + 0.4 * m.energy
                if (behind < tail) (1 - behind / tail).pow(1.8) * bright else 0.0
            }
            RIPPLES -> ripples.maxOfOrNull { r -> // both ways round from where it starts, and gone as the two meet
                val u = r.age / RIPPLE_S
                exp(-((off(r.from) - easeOut(u)) * sector * 1.6).pow(2) * 4) * (1 - u * u)
            } ?: 0.0
            LEVEL -> { // fills up both sides from its foot with the loudness
                val o = off(PI / 2 + rot)
                if (o <= peak) bright * (0.5 + 0.5 * o / peak.coerceAtLeast(0.1)) else 0.0
            }
            else -> { // beads on the ring, a stretch of dark between
                val gap = sector / 4
                val o = abs(wrap(a - rot * 1.5 + gap / 2, gap) - gap / 2)
                val k = floor(wrap(a - rot * 1.5 + gap / 2, TAU) / gap).toInt()
                if (o < gap * 0.27) 0.35 + 0.65 * (if ((k + m.beats) % 2 == 0) m.pulse.toDouble() else 0.2 * m.energy) else 0.0
            }
        }
    }

    companion object {
        val STYLES = listOf("Spectrum", "Comets", "Ripples", "Level", "Beads")
        const val SPECTRUM = 0
        private const val COMETS = 1
        private const val RIPPLES = 2
        private const val LEVEL = 3
        private const val RIPPLE_S = 0.9
    }
}

/**
 * Motion effects: the developer page's Spinner, Row sweep and Edge test patterns grown into
 * music-synced effects. Radar (a sweeping spoke with a trail and blips on hits), Scanner (a bar
 * sweeping across the matrix, its length lit by the spectrum) and Halo (only the outer ring:
 * spectrum, comets or ripples).
 */
object MotionEffects {
    val radar = effect(
        "radar", "Radar", "A spoke sweeps round with a fading trail; it speeds up with the music, kicks on beats and leaves blips",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(contrast = 1.3f),
        p("arms", "Spokes", 1f, 4f, 1f, step = 1f),
        p("trail", "Trail", 0.1f, 1f, 0.5f, unit = "%"),
        p("speed", "Speed", 0f, 2f, 1f),
        pct("hub", "Centre", 0.3f, LOOK),
        pct("kick", "Beat kick", 0.5f, MUSIC),
        pct("blips", "Blips on hits", 0.6f, MUSIC),
        category = EffectCategory.MOTION, turn = Turn.CLOCKWISE,
        small = MotionSmall::radar,
    ) { g, v ->
        val arms = v.int("arms").coerceAtLeast(1)
        val sector = TAU / arms
        val trail = v["trail"].toDouble()
        class Blip(val x: Double, val y: Double, var life: Double)
        val blips = ArrayList<Blip>()
        var angle = -PI / 2
        var kick = 0.0
        EffectDraw { m, out ->
            if (m.hit) {
                kick += 0.18 * v["kick"]
                // Blips appear just behind the spoke, at seeded radii: deterministic.
                val count = floor(v["blips"] * 3 + 0.5).toInt()
                for (k in 0 until count) {
                    val r = 3 + hash01(m.beats, k) * (g.r - 4)
                    val a = angle - 0.15 - hash01(k, m.beats) * 0.3
                    blips += Blip(g.c + cos(a) * r, g.c + sin(a) * r, 1.0)
                }
                while (blips.size > 12) blips.removeAt(0)
            }
            kick *= 0.88
            angle += ((0.012 + 0.05 * m.energy) * v["speed"] * 2 + kick) * v.spinRate
            val decay = exp(-DT / 0.9)
            blips.forEach { it.life *= decay }
            blips.removeAll { it.life < 0.03 }
            val strength = 0.3 + 0.7 * max(m.drive, m.energy)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                // How far behind the nearest spoke this LED is, 0..1 of a sector.
                val behind = wrap(angle - g.angle(x, y), sector) / sector
                var b = if (behind < trail) (1 - behind / trail).pow(1.6) * strength else 0.0
                if (behind < 0.05 || behind > 0.985) b = max(b, 0.5 + 0.5 * m.pulse) // the spoke itself
                b *= (0.55 + 0.45 * (d / g.r).coerceAtMost(1.0)).coerceAtMost(1.0)
                b = max(b, v["hub"] * soft(g.s(1.2) + g.s(1.5) * m.pulse, d, 1.2))
                for (bl in blips) b = max(b, bl.life * soft(0.6, g.dist(x, y, bl.x, bl.y), 0.9))
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    /**
     * A bar sweeping across the matrix that is plainly driven by the music: its thickness along its
     * length traces the spectrum (bass at one end, treble at the other), it is dim between hits and
     * flares thick and bright on each one, and every hit shoves it forward. In silence it only creeps.
     */
    val scanner = effect(
        "scanner", "Scanner", "A sweeping bar shaped by the spectrum along its length; it flares and leaps forward on every beat",
        SyncDefaults(Follow.BEAT, fadeMs = 200f), LookDefaults(contrast = 1.4f),
        p("tilt", "Angle", 0f, 165f, 0f, step = 15f, unit = "°"),
        p("thickness", "Thickness", 1f, 5f, 2f, step = 1f),
        pct("trail", "Trail", 0.45f),
        p("speed", "Speed", 0f, 2f, 1f),
        EffectParam.choice("motion", "Motion", listOf("Sweep", "Bounce"), 1),
        pct("eq", "Spectrum along the bar", 0.7f, MUSIC),
        pct("push", "Beat push", 0.6f, MUSIC),
        EffectParam.toggle("turn", "Turn on beats", false, MUSIC),
        category = EffectCategory.MOTION,
        small = MotionSmall::scanner,
    ) { g, v ->
        val reach = g.r + 1.5
        val travel = ScanTravel(v)
        val half = v["thickness"] / 2.0
        val eq = v["eq"].toDouble()
        val push = v["push"].toDouble()
        EffectDraw { m, out ->
            travel.step(m)
            val tilt = travel.tilt
            val dir = travel.way
            val pos = -reach + travel.at * 2 * reach
            val trailLen = v["trail"] * reach
            val dx = -sin(tilt)
            val dy = cos(tilt) // direction of travel; at 0° the bar is a row moving down
            val flash = 0.3 + 0.7 * m.pulse // dim between hits, full on them
            val flare = g.s(1.5) * push * m.pulse // the bar thickens on hits
            val strength = 0.35 + 0.65 * max(m.drive, m.energy)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val px = x - g.c
                val py = y - g.c
                val along = px * dx + py * dy
                val across = (px * dy - py * dx) / (2 * g.r) + 0.5 // 0..1 along the bar
                val level = bandAt(m.bands, across.coerceIn(0.0, 1.0))
                val w = half + flare + eq * g.s(3.0) * level // loud bands make the bar thick there
                var b = soft(w, abs(along - pos), 0.8) * flash
                val back = (pos - along) * dir
                if (trailLen > 0 && back > w && back < trailLen) b = max(b, (1 - back / trailLen).pow(1.5) * 0.8 * strength)
                b *= (1 - eq) + eq * (0.25 + 0.75 * level)
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    /** Only the edge: one whole ring that is always there, faintly, and swells inwards on the beat, with light running in it. */
    val halo = effect(
        "halo", "Halo", "One clean ring of light round the edge that swells on every beat, with comets, the spectrum, ripples, a level or beads running in it",
        SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.2f),
        EffectParam.choice("style", "Style", HaloLight.STYLES, 1),
        p("width", "Ring width", 1f, 3f, 2f, step = 1f),
        p("comets", "How many", 1f, 4f, 2f, step = 1f),
        p("spin", "Spin", -1f, 1f, 0.4f),
        pct("flash", "Swell on beats", 0.6f, MUSIC),
        category = EffectCategory.MOTION,
        small = MotionSmall::halo,
    ) { g, v ->
        val light = HaloLight(v)
        // Which whole ring each LED is on, by steps to the nearest missing LED (0 = the edge).
        val depth = MatrixSurface(g.n).depth
        EffectDraw { m, out ->
            light.step(m)
            val thick = v["width"] + 2.2 * v["flash"] * m.pulse
            val bars = if (v.int("style") == HaloLight.SPECTRUM) 4.0 else 0.0 // the spectrum also stands inwards from the ring
            val rest = 0.1 + 0.08 * m.energy + 0.22 * v["flash"] * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val i = y * g.n + x
                if (depth[i] !in 0..7) { out[i] = 0f; continue }
                val b = light.at(g.angle(x, y))
                val shown = (thick + bars * b - depth[i]).coerceIn(0.0, 1.0)
                // Softer towards the inside, so the edge stays the ring and the rest its glow.
                out[i] = if (shown == 0.0) 0f else (max(rest, b) * shown * (1 - (if (bars > 0) 0.1 else 0.2) * depth[i])).coerceIn(0.0, 1.0).toFloat()
            }
        }
    }

    /** Stars streaming out from the middle: faster with the energy, a jump to full speed on hits. */
    val warp = fieldEffect(
        "warp", "Warp speed 1", "Stars stream out from the middle, faster with the music; every hit jumps to full speed with long streaks",
        EffectCategory.MOTION, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        EffectParam.count("stars", "Stars", 10, 40, 24),
        p("streak", "Streak length", 0.5f, 3f, 1.5f),
        pct("jump", "Jump on hits", 0.6f, MUSIC),
        small = MotionSmall::warp,
    ) { g, v ->
        val stars = Particles(v.int("stars"))
        var boost = 0.0 // extra speed from hits, dying away (it used to build up for good and fill the matrix)
        var made = 0;
        { m ->
            boost = boost * 0.86 + if (m.hit) 0.7 * v["jump"] else 0.0
            while (stars.count() < stars.capacity) {
                val a = hash01(made, 41) * TAU
                val r = 0.5 + hash01(made, 42) * g.s(3.0)
                stars.spawn(g.c + cos(a) * r, g.c + sin(a) * r, cos(a), sin(a))
                made++
            }
            val speed = 0.02 + 0.03 * m.energy + boost
            stars.forEach { i ->
                val d = hypot(stars.x[i] - g.c, stars.y[i] - g.c)
                val step = speed * (0.3 + d * 0.15)
                val len = max(step * 4, 0.6) * v["streak"] // never under an LED or so, so the length shows when they drift too
                val x = stars.x[i]; val y = stars.y[i]
                line(x - stars.vx[i] * len, y - stars.vy[i] * len, x, y, (0.45 + d / g.r * 0.55) * (0.3 + 0.7 * m.pulse), 1.2)
                stars.x[i] += stars.vx[i] * step; stars.y[i] += stars.vy[i] * step
                if (d > g.r + 2) stars.kill(i)
            }
        }
    }

    private fun hyperspace(id: String, title: String, description: String, vararg own: EffectParam) = wholeEffect(
        id, title, description,
        EffectCategory.MOTION, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        EffectParam.count("rays", "Streaks", 20, 48, 32),
        pct("streak", "Streak length", 0.5f),
        pct("jump", "Jump on hits", 0.6f, MUSIC),
        *own, turn = if (own.isEmpty()) Turn.STILL else Turn.CLOCKWISE,
        draw = WholeLeds.hyperspace(swirl = own.isNotEmpty()),
    )
    val warp2 = hyperspace("warp-2", "Warp speed 2", "The whole sky leaps past you in long streaks, a new wave on every beat")
    val warp3 = hyperspace("warp-3", "Warp speed 3", "The streaks wind round into a wormhole that hurls you on with every beat", pct("swirl", "Swirl", 0.5f))

    /** A comet running a path (infinity, heart, star, circle) once a bar, in time with the beat. */
    val trace = fieldEffect(
        "trace", "Trace", "Comets run along a shape, an infinity, a heart or a star, in time with the beat; louder music, longer trails",
        EffectCategory.MOTION, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.1f),
        EffectParam.choice("path", "Path", PathShape.entries.map { it.label }, 0),
        EffectParam.count("comets", "Comets", 1, 3, 2),
        p("trail", "Trail", 0.1f, 0.5f, 0.25f, unit = "%"),
        EffectParam.toggle("outline", "Show the path", true, LOOK),
        small = MotionSmall::trace,
    ) { g, v ->
        val path = PathShape.entries[v.int("path")]
        val comets = v.int("comets")
        val scale = g.r * 0.82
        fun at(t: Double) = path.at(t).let { (x, y) -> g.c + x * scale to g.c + y * scale };
        { m ->
            if (v.flag("outline")) for (k in 0 until 120) at(k / 120.0).let { (x, y) -> put(x.roundToInt(), y.roundToInt(), 0.16 + 0.14 * m.pulse) }
            val head = m.t / 4 // a lap a bar
            val trail = v["trail"] * (0.5 + m.energy)
            for (c in 0 until comets) {
                val h = head + c.toDouble() / comets
                for (k in 0..40) {
                    val t = h - trail * k / 40
                    val (x, y) = at(((t % 1) + 1) % 1)
                    dot(x, y, if (k == 0) 1.4 else 0.9, (1 - k / 41.0).pow(1.5) * (0.4 + 0.6 * m.pulse))
                }
            }
        }
    }

    /** Hypnotic line patterns: moiré, zebra stripes or a tunnel, bent by the bass and turning in tempo. */
    val opArt = fieldEffect(
        "op-art", "Op art", "Hypnotic lines that shimmer as they move: moiré, zebra stripes or a tunnel, bent by the bass and turning in tempo",
        EffectCategory.MOTION, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.2f),
        EffectParam.choice("pattern", "Pattern", listOf("Moiré", "Zebra", "Tunnel"), 0),
        p("density", "Line density", 0.5f, 1.5f, 1f),
        pct("bend", "Bend on bass", 0.6f, MUSIC),
        small = MotionSmall::opArt,
    ) { g, v ->
        val pattern = v.int("pattern")
        val k = v["density"] * 1.2 * 25.0 / g.n;
        { m ->
            val turn = m.t * 0.12
            val bend = v["bend"] * m.bass * 2.5
            val bright = 0.45 + 0.55 * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dx = x - g.c; val dy = y - g.c
                val w = when (pattern) {
                    0 -> { // two gratings, one turning: their beat makes the moiré
                        val a = turn
                        val l1 = sin(dx * k * 1.4)
                        val l2 = sin((dx * cos(a) + dy * sin(a)) * k * 1.4 + bend * 0.5)
                        l1 * l2
                    }
                    1 -> sin((dx + sin(dy * 0.35 + turn * 3) * (1.5 + bend)) * k * 1.3 + turn * 4)
                    else -> { // rings rushing in, twisted into a spiral
                        val d = hypot(dx, dy) + 0.5
                        sin(kotlin.math.ln(d) * 6 * k - turn * 8 + kotlin.math.atan2(dy, dx) * (1 + bend))
                    }
                }
                put(x, y, ((w + 0.2) * 2.5).coerceIn(0.0, 1.0) * bright)
            }
        }
    }

    /** Two swirling halves where the bass and the treble fight for room. */
    val balance = fieldEffect(
        "balance", "Balance", "Two swirling halves where the bass and the treble fight for room: a bass-heavy song grows one side, bright parts the other",
        EffectCategory.MOTION, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        pct("swing", "How far it swings", 0.7f),
        p("spin", "Spin", -1f, 1f, -0.4f),
        EffectParam.toggle("dots", "Dots", true, LOOK),
        small = MotionSmall::balance,
    ) { g, v ->
        var angle = 0.0
        var lean = 0.0
        var spinKick = 0.0 // extra turn from hits, dying away (it used to build up with every hit)
        val big = g.r - 0.5;
        { m ->
            spinKick = spinKick * 0.9 + if (m.hit) 0.08 else 0.0
            angle += v["spin"] * (0.01 + 0.03 * m.energy) + spinKick * v["spin"]
            lean += ((m.bass - m.treble) * v["swing"] * 0.6 - lean) * (0.02 + 0.1 * m.pulse)
            val up = big / 2 * (1 + lean) // the bright half's head grows with the bass
            val down = big - up
            val ca = cos(angle); val sa = sin(angle)
            val bright = 0.15 + 0.85 * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val px = (x - g.c) * ca + (y - g.c) * sa
                val py = -(x - g.c) * sa + (y - g.c) * ca
                val d = hypot(px, py)
                if (d > big + 0.5) continue
                val dUp = hypot(px, py + down)
                val dDown = hypot(px, py - up)
                var light = when {
                    dUp < up -> true
                    dDown < down -> false
                    else -> px * v.way < 0 // each half swims head first, whichever way they turn
                }
                if (v.flag("dots") && (dUp < up * 0.28 || dDown < down * 0.28)) light = !light
                put(x, y, if (light) bright else 0.04)
            }
            ring(g.c, g.c, big, 0.3 + 0.3 * m.pulse, 0.9)
        }
    }

    val all: List<RingtoneEffect> = listOf(radar, scanner, halo, warp, warp2, warp3, trace, opArt, balance)
}
