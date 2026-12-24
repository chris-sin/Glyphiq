package com.glyphiq.core.ringtone

import com.glyphiq.core.render.RECORD_GROOVES
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.hash01
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * A record's spin, shared by everything that turns like one (Turntable, Cover spin): a speed
 * (33, 45, 78 rpm, or the song's tempo) and a jog back on each beat, like a scratch.
 */
internal class RecordSpin(v: EffectValues) {
    private val rpm = RPM.getOrNull(v.int(SPEED.key))
    private val scratch = v[SCRATCH.key].toDouble()
    private val jog = Spring(stiffness = 0.12, damping = 0.72)
    /** Whole turns so far. */
    var turns = 0.0; private set

    fun step(m: MusicPulse): Double {
        if (m.hit) jog.kick(-0.05 * scratch)
        jog.step()
        turns += (rpm ?: (m.bpm * 0.375)) / 60 / FPS + jog.speed // 120 BPM spins at 45
        return turns
    }

    companion object {
        private val RPM = listOf(33.3, 45.0, 78.0)
        val SPEED = choice("rpm", "Speed", listOf("33", "45", "78", "Tempo"), 1)
        val SCRATCH = pct("scratch", "Scratch on beats", 0.5f, MUSIC)
    }
}

/**
 * The Album art section: the playing song's cover ([EffectValues.cover]; the built-in
 * [Cover.PLACEHOLDER] without one), moved by the music. All share the cover's Style.
 */
object CoverEffects {
    private val STYLE = choice("coverStyle", "Style", Cover.STYLES, 0, LOOK)

    /** An album-art effect: [make] gets the cover and its chosen style. */
    private fun coverEffect(
        id: String, title: String, description: String, sync: SyncDefaults, vararg own: EffectParam,
        small: SmallCoverDraw,
        make: (Grid, EffectValues, (u: Double, v: Double) -> Double) -> Field.(MusicPulse) -> Unit,
    ) = fieldEffect(id, title, description, EffectCategory.COVER, sync, LookDefaults(), *own, STYLE, small = SmallCover.field(STYLE.key, small)) { g, v ->
        val cover = v.cover ?: Cover.PLACEHOLDER
        val style = v.int(STYLE.key)
        make(g, v) { u, w -> cover.at(u, w, style) }
    }

    /** The cover breathing with the kick; drops send a ring of light out through it. */
    val pulse = coverEffect(
        "cover-pulse", "Cover pulse", "The song's cover zooms in on every kick, and every few beats a ring of light runs out through it",
        SyncDefaults(Follow.BEAT, fadeMs = 240f),
        pct("zoom", "Zoom on beats", 0.6f, MUSIC),
        toggle("rings", "Rings on the beat", true, MUSIC), small = SmallCovers::pulse,
    ) { g, v, cover ->
        val zoom = Spring(1.0, 0.2, 0.7)
        val rings = DoubleArray(3) { -10.0 };
        { m ->
            if (m.hit) {
                zoom.kick(0.12 * v["zoom"])
                if (v.flag("rings") && m.beats % 4 == 0) rings[m.beats / 4 % rings.size] = 0.0
            }
            val z = zoom.step()
            for (i in rings.indices) if (rings[i] >= 0) rings[i] += g.s(0.45)
            val bright = 0.5 + 0.5 * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                var b = cover((x - g.c) / (g.r * z), (y - g.c) / (g.r * z)) * bright
                for (r in rings) if (r >= 0 && r < g.r + 2) b = max(b, ringAt(d, r, 1.6) * (1 - r / (g.r + 2)))
                put(x, y, b)
            }
        }
    }

    /** The cover as a record turning on the deck, grooves catching the light. */
    val spin = coverEffect(
        "cover-spin", "Cover spin", "The song's cover pressed into a record that turns with the music; every beat jogs it back",
        SyncDefaults(Follow.BEAT, fadeMs = 240f),
        RecordSpin.SPEED, toggle("grooves", "Grooves", true, LOOK), RecordSpin.SCRATCH, small = SmallCovers::spin,
    ) { g, v, cover ->
        val spin = RecordSpin(v)
        val k = g.n / 25.0;
        { m ->
            val a = spin.step(m) * 2 * Math.PI
            val ca = cos(a); val sa = sin(a)
            val bright = 0.55 + 0.45 * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dx = x - g.c; val dy = y - g.c
                val d = hypot(dx, dy)
                if (d < 0.8 * k) continue // the spindle hole
                var b = cover((dx * ca + dy * sa) / g.r, (-dx * sa + dy * ca) / g.r)
                if (v.flag("grooves")) for (r in RECORD_GROOVES) b *= 1 - 0.55 * ringAt(d / k, r, 0.5)
                put(x, y, b * bright)
            }
        }
    }

    /** The cover cut into tiles, each lit by its own part of the music; hits pop some forward. */
    val tiles = coverEffect(
        "cover-tiles", "Cover tiles", "The cover in tiles, each lit by its own part of the music; every hit pops a few forward",
        SyncDefaults(Follow.BEAT, fadeMs = 260f),
        count("tile", "Tile size", 2, 6, 4),
        toggle("gaps", "Gaps between tiles", true, LOOK),
        pct("pop", "Pop on hits", 0.6f, MUSIC), small = SmallCovers::tiles,
    ) { g, v, cover ->
        val tile = v.int("tile")
        val gaps = v.flag("gaps");
        { m ->
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val tx = x / tile; val ty = y / tile
                if (gaps && (x % tile == tile - 1 || y % tile == tile - 1)) continue
                val id = ty * 64 + tx
                val level = bandAt(m.bands, hash01(id, 5))
                val popped = hash01(id, m.beats) < 0.25 * v["pop"]
                val b = cover((x - g.c) / g.r, (y - g.c) / g.r) * (0.3 + 0.5 * level + (if (popped) 0.6 * m.pulse else 0.0))
                put(x, y, b)
            }
        }
    }

    /** Hits drop into the cover like stones into water: rings of ripples bend the picture. */
    val ripple = coverEffect(
        "cover-ripple", "Cover ripple", "Every hit drops into the cover like a stone into water, and ripples bend the picture as they spread",
        SyncDefaults(Follow.BEAT, fadeMs = 260f),
        p("depth", "Ripple depth", 0.2f, 1.5f, 0.8f),
        toggle("centre", "From the middle", false), small = SmallCovers::ripple,
    ) { g, v, cover ->
        val drops = Array(4) { doubleArrayOf(0.0, 0.0, -1.0) } // x, y, age in frames
        var next = 0;
        { m ->
            if (m.hit) {
                val c = v.flag("centre")
                drops[next] = doubleArrayOf(
                    if (c) g.c else g.c + (hash01(m.beats, 1) - 0.5) * g.r, if (c) g.c else g.c + (hash01(m.beats, 2) - 0.5) * g.r, 0.0,
                )
                next = (next + 1) % drops.size
            }
            for (d in drops) if (d[2] >= 0) d[2] += 1.0
            for (y in 0 until g.n) for (x in 0 until g.n) {
                var ox = 0.0; var oy = 0.0; var glint = 0.0
                for (d in drops) {
                    val age = d[2]
                    if (age < 0 || age > 90) continue
                    val dx = x - d[0]; val dy = y - d[1]
                    val r = hypot(dx, dy) + 1e-6
                    val front = age * g.s(0.35)
                    val wave = sin((r - front) * 1.3) * exp(-abs(r - front) / 2.5) * (1 - age / 90)
                    ox += dx / r * wave * v["depth"]; oy += dy / r * wave * v["depth"]
                    glint = max(glint, wave * 0.5)
                }
                put(x, y, cover((x + ox - g.c) / g.r, (y + oy - g.c) / g.r) * (0.5 + 0.35 * m.pulse) + glint * m.pulse)
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(pulse, spin, tiles, ripple)
}
