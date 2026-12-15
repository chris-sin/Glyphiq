package com.glyphiq.core.ringtone

import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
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
    private const val TAU = 2 * PI

    val radar = effect(
        "radar", "Radar", "A spoke sweeps round with a fading trail; it speeds up with the music, kicks on beats and leaves blips",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(contrast = 1.3f),
        p("arms", "Spokes", 1f, 4f, 1f, step = 1f),
        p("trail", "Trail", 0.1f, 1f, 0.5f, unit = "%"),
        p("speed", "Speed", 0f, 2f, 1f),
        p("hub", "Centre", 0f, 1f, 0.3f, group = LOOK, unit = "%"),
        p("kick", "Beat kick", 0f, 1f, 0.5f, group = MUSIC, unit = "%"),
        p("blips", "Blips on hits", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
        category = EffectCategory.MOTION,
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
        p("trail", "Trail", 0f, 1f, 0.45f, unit = "%"),
        p("speed", "Speed", 0f, 2f, 1f),
        EffectParam.choice("motion", "Motion", listOf("Sweep", "Bounce"), 1),
        p("eq", "Spectrum along the bar", 0f, 1f, 0.7f, group = MUSIC, unit = "%"),
        p("push", "Beat push", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
        EffectParam.toggle("turn", "Turn on beats", false, MUSIC),
        category = EffectCategory.MOTION,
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
        p("inner", "Inner rings", 0f, 1f, 0.6f, group = LOOK, unit = "%"),
        p("flash", "Beat flash", 0f, 1f, 0.4f, group = MUSIC, unit = "%"),
        category = EffectCategory.MOTION,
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

    val all: List<RingtoneEffect> = listOf(radar, scanner, halo)
}
