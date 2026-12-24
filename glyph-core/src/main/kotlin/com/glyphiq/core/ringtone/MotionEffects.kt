package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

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
        category = EffectCategory.MOTION,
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
            angle += (0.012 + 0.05 * m.energy) * v["speed"] * 2 + kick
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
        val bounce = v.int("motion") == 1
        val half = v["thickness"] / 2.0
        val eq = v["eq"].toDouble()
        val push = v["push"].toDouble()
        var phase = 0.0
        var surge = 0.0 // extra speed from hits, decaying
        var tilt = Math.toRadians(v["tilt"].toDouble())
        var tiltTarget = tilt
        EffectDraw { m, out ->
            if (m.hit) {
                surge += 0.012 * push
                if (v.flag("turn")) tiltTarget += PI / 4
            }
            surge *= 0.9
            tilt += (tiltTarget - tilt) * 0.12
            phase += (0.002 + 0.016 * m.energy) * v["speed"] + surge
            // Sweep: one way, wrapping. Bounce: there and back.
            val f = phase % 1.0
            val (t, dir) = if (!bounce) f to 1.0 else if (f < 0.5) f * 2 to 1.0 else (2 - f * 2) to -1.0
            val pos = -reach + t * 2 * reach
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

    val halo = effect(
        "halo", "Halo", "Only the outer ring lights: a spectrum around the edge, chasing comets, or ripples running round from each beat",
        SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.2f),
        EffectParam.choice("style", "Style", listOf("Spectrum", "Comets", "Ripples"), 1),
        p("width", "Ring width", 1f, 3f, 2f, step = 1f),
        p("comets", "Comets", 1f, 4f, 2f, step = 1f),
        p("spin", "Spin", -1f, 1f, 0.4f),
        pct("inner", "Inner rings", 0.6f, LOOK),
        pct("flash", "Beat flash", 0.4f, MUSIC),
        category = EffectCategory.MOTION,
        small = MotionSmall::halo,
    ) { g, v ->
        // Depth of each LED from the edge (1 = outermost), by steps to the nearest missing LED.
        val depth = IntArray(g.n * g.n)
        for (y in 0 until g.n) for (x in 0 until g.n) {
            if (!g.isLed(x, y)) continue
            var k = 1
            while (k < 4 && g.isLed(x - k, y) && g.isLed(x + k, y) && g.isLed(x, y - k) && g.isLed(x, y + k)) k++
            depth[y * g.n + x] = k
        }
        val width = v.int("width")
        val style = v.int("style")
        val comets = v.int("comets").coerceAtLeast(1)
        class Ripple(val at: Double, var age: Double)
        val ripples = ArrayList<Ripple>()
        var rot = 0.0
        EffectDraw { m, out ->
            rot += v["spin"] * (0.01 + 0.04 * m.energy) + (if (m.hit) 0.12 * v["spin"] else 0.0)
            if (m.hit && style == 2) {
                ripples += Ripple(rot + hash01(m.beats, 7) * TAU, 0.0)
                while (ripples.size > 6) ripples.removeAt(0)
            }
            ripples.forEach { it.age += DT }
            ripples.removeAll { it.age > 1.4 }
            val flash = v["flash"] * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val i = y * g.n + x
                val dep = depth[i]
                if (dep == 0 || dep > width) {
                    out[i] = 0f
                    continue
                }
                val a = g.angle(x, y)
                var b = when (style) {
                    0 -> { // spectrum: bass at the bottom, treble at the top, mirrored left and right
                        val fromBottom = abs(wrap(a - PI / 2 - rot + PI) - PI) / PI
                        (0.15 + 0.85 * bandAt(m.bands, fromBottom)) * (0.8 + 0.2 * m.pulse)
                    }
                    1 -> { // comets chasing round, tails behind them
                        val sector = TAU / comets
                        val behind = wrap(rot * 3 - a, sector) / sector
                        val tail = 0.5 + 0.35 * m.energy
                        (if (behind < tail) (1 - behind / tail).pow(2.0) else 0.0) * (0.7 + 0.3 * max(m.drive, m.energy))
                    }
                    else -> { // ripples: each beat sends light both ways round the ring
                        var r = 0.2 + 0.3 * m.energy
                        for (rp in ripples) {
                            val off = abs(wrap(a - rp.at + PI) - PI) // 0..π from the start
                            val front = rp.age * 4.5
                            r = max(r, exp(-(off - front).pow(2) / 0.08) * (1 - rp.age / 1.4))
                        }
                        r
                    }
                }
                b = max(b, flash * 0.6)
                if (dep > 1) b *= v["inner"] * (1 - 0.3 * (dep - 2))
                out[i] = b.coerceIn(0.0, 1.0).toFloat()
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
            boost = boost * 0.92 + if (m.hit) 0.25 * v["jump"] else 0.0
            while (stars.count() < stars.capacity) {
                val a = hash01(made, 41) * TAU
                val r = 0.5 + hash01(made, 42) * g.s(3.0)
                stars.spawn(g.c + cos(a) * r, g.c + sin(a) * r, cos(a), sin(a))
                made++
            }
            val speed = 0.03 + 0.05 * m.energy + boost
            stars.forEach { i ->
                val d = hypot(stars.x[i] - g.c, stars.y[i] - g.c)
                val step = speed * (0.3 + d * 0.15)
                val len = max(step * 4, 0.6) * v["streak"] // never under an LED or so, so the length shows when they drift too
                val x = stars.x[i]; val y = stars.y[i]
                line(x - stars.vx[i] * len, y - stars.vy[i] * len, x, y, (0.2 + d / g.r * 0.6) * (0.2 + 0.8 * m.pulse), 0.9)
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
        *own,
        draw = WholeLeds.hyperspace(swirl = own.isNotEmpty()),
    )
    val warp2 = hyperspace("warp-2", "Warp speed 2", "The whole sky streams past in long streaks, denser and faster with every hit")
    val warp3 = hyperspace("warp-3", "Warp speed 3", "The streaks wind round into a wormhole", pct("swirl", "Swirl", 0.5f))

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
            if (v.flag("outline")) for (k in 0 until 120) at(k / 120.0).let { (x, y) -> put(x.toInt(), y.toInt(), 0.1 + 0.1 * m.pulse) }
            val head = (m.clock + m.phase.toDouble()) / 4 // a lap a bar
            val trail = v["trail"] * (0.5 + m.energy)
            for (c in 0 until comets) {
                val h = head + c.toDouble() / comets
                for (k in 0..40) {
                    val t = h - trail * k / 40
                    val (x, y) = at(((t % 1) + 1) % 1)
                    dot(x, y, if (k == 0) 0.9 else 0.55, (1 - k / 41.0).pow(2) * (0.55 + 0.45 * m.pulse))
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
            val turn = (m.clock + m.phase.toDouble()) * 0.12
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
        p("spin", "Spin", 0f, 1f, 0.4f),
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
                    else -> px > 0
                }
                if (v.flag("dots") && (dUp < up * 0.28 || dDown < down * 0.28)) light = !light
                put(x, y, if (light) bright else 0.04)
            }
            ring(g.c, g.c, big, 0.3 + 0.3 * m.pulse, 0.9)
        }
    }

    val all: List<RingtoneEffect> = listOf(radar, scanner, halo, warp, warp2, warp3, trace, opArt, balance)
}
