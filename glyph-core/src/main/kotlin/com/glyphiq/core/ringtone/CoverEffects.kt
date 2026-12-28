package com.glyphiq.core.ringtone

import com.glyphiq.core.render.RECORD_GROOVES
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.art
import com.glyphiq.core.render.hash01
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.abs
import kotlin.math.atan2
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
    /** Clockwise like any record, or backwards with Spin below 0; Spin either way adds speed. */
    private val way = v.way
    private val rate = v.spinRate
    private val jog = Spring(stiffness = 0.12, damping = 0.72)
    /** Whole turns so far. */
    var turns = 0.0; private set

    fun step(m: MusicPulse): Double {
        if (m.hit) jog.kick(-0.05 * scratch)
        jog.step()
        turns += way * ((rpm ?: (m.bpm * 0.375)) / 60 / FPS * rate + jog.speed) // 120 BPM spins at 45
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
 * [Cover.PLACEHOLDER] without one), moved by the music. All share the cover's Style and what it
 * does on a beat ([PictureMove]). [mine] shows a picture of the user's own instead.
 */
object CoverEffects {
    private val STYLE = choice("coverStyle", "Style", Cover.STYLES, 0, LOOK)

    /** An album-art effect: [make] gets the cover and its chosen style. */
    private fun coverEffect(
        id: String, title: String, description: String, sync: SyncDefaults, vararg own: EffectParam,
        small: SmallCoverDraw, turn: Turn = Turn.STILL,
        make: (Grid, EffectValues, (u: Double, v: Double) -> Double) -> Field.(MusicPulse) -> Unit,
    ) = fieldEffect(id, title, description, EffectCategory.COVER, sync, LookDefaults(), *own, *PictureMove.params(), STYLE, small = SmallCover.field(STYLE.key, small), turn = turn) { g, v ->
        val cover = v.cover ?: Cover.PLACEHOLDER
        val style = v.int(STYLE.key)
        val move = PictureMove(v, false)
        val draw = make(g, v) { u, w -> cover.at(move.u(u, w), move.w(u, w), style) };
        { m -> move.step(m); draw(m) }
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
            val bright = 0.35 + 0.65 * m.pulse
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
        RecordSpin.SPEED, toggle("grooves", "Grooves", true, LOOK), RecordSpin.SCRATCH, small = SmallCovers::spin, turn = Turn.ITSELF,
    ) { g, v, cover ->
        val spin = RecordSpin(v)
        val k = g.n / 25.0;
        { m ->
            val a = spin.step(m) * 2 * Math.PI
            val ca = cos(a); val sa = sin(a)
            val bright = 0.35 + 0.65 * m.pulse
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
        choice("order", "Tiles light up", listOf("Scattered", "Left to right", "From the middle"), 0), toggle("gaps", "Gaps between tiles", true, LOOK),
        pct("pop", "Pop on hits", 0.6f, MUSIC), small = SmallCovers::tiles,
    ) { g, v, cover ->
        val tile = v.int("tile")
        val gaps = v.flag("gaps");
        { m ->
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val tx = x / tile; val ty = y / tile
                if (gaps && (x % tile == tile - 1 || y % tile == tile - 1)) continue
                val id = ty * 64 + tx
                val level = bandAt(m.bands, tilePlace(v.int("order"), id, (tx + 0.5) * tile / g.n * 2 - 1, (ty + 0.5) * tile / g.n * 2 - 1))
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

    /** Which part of the music (0 bass .. 1 treble) lights the tile [id] at ([x], [y]), -1..1 across. */
    internal fun tilePlace(order: Int, id: Int, x: Double, y: Double): Double = when (order) {
        0 -> hash01(id, 5)
        1 -> (x + 1) / 2
        else -> hypot(x, y).coerceAtMost(1.0)
    }.coerceIn(0.0, 1.0)

    private val FRAMES = listOf("None", "Ring", "Sound ring")

    /** The user's own picture: what it does, on which part of the music and how it is framed are all settings. */
    val mine = fieldEffect(
        "my-picture", "My picture", "Your own picture, moved by the music: pick any image, then choose what sets it off and what it does",
        EffectCategory.COVER, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(),
        *PictureMove.params(default = 1), p("size", "Picture size", 0.6f, 1.6f, 1f),
        STYLE, toggle("negative", "Swap light and dark", false, LOOK), choice("frame", "Frame", FRAMES, 0, LOOK), pct("flash", "Brighter on beats", 0.6f, MUSIC),
        small = SmallCovers::mine, turn = Turn.ITSELF, ownPicture = true,
    ) { g, v ->
        val cover = (v.cover ?: SAMPLE).let { if (v.flag("negative")) it.negative else it }
        val style = v.int(STYLE.key)
        val move = PictureMove(v, false)
        val turn = PictureTurn(v)
        val size = v["size"].toDouble();
        { m ->
            move.turned = turn.step(m)
            move.step(m)
            val bright = 1 - 0.65 * v["flash"] * (1 - m.pulse)
            val frame = v.int("frame")
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                // The same on both sides, bass at the foot; a dark line keeps the picture off it.
                val up = abs(atan2(x - g.c, y - g.c)) / Math.PI
                val thick = when (frame) { 0 -> -9.0; 1 -> 1.0; else -> 0.6 + 4.0 * bandAt(m.bands, up) }
                if (d > g.r + 0.4 - thick) put(x, y, 0.45 + 0.55 * m.pulse)
                if (d > g.r - 0.8 - thick) continue
                val u = (x - g.c) / g.r / size; val w = (y - g.c) / g.r / size
                put(x, y, cover.at(move.u(u, w), move.w(u, w), style) * bright)
            }
        }
    }

    /** Turns a picture by the shared Spin setting, at a record's pace and pushed on by hits. */
    internal class PictureTurn(v: EffectValues) {
        private val spin = v[Spin.KEY].toDouble()
        private var kick = 0.0
        private var angle = 0.0
        fun step(m: MusicPulse): Double {
            kick = kick * 0.9 + if (m.hit) 0.012 else 0.0
            angle += spin * (0.012 + 0.018 * m.energy + kick)
            return angle
        }
    }

    /** What My picture shows until one is picked: a cat too cool for the camera. Glyphiq's own. */
    val SAMPLE: Cover by lazy { drawn("""
        .........................
        ...##...............##...
        ...###.............###...
        ...####...........####...
        ...#oo##.........##oo#...
        ...#oo#############oo#...
        ...###################...
        ..#####################..
        ..#####################..
        .#######################.
        ..--------------------...
        .#----------#----------#.
        .#--oo------#--oo------#.
        .#-oo------###-oo------#.
        .##-------#####-------##.
        .###-----#######-----###.
        ..#########---#########..
        ..##########-##########..
        o.########-#-#-########.o
        .oo########-#-########oo.
        ...###################...
        ....#################....
        ......#############......
        .........#######.........
        .........................""", margin = 4) }

    /** The same cat for a small matrix: solid, with a dark LED round it so it can swell on the beat. */
    internal val SMALL_SAMPLE: Cover by lazy { drawn("""
        .............
        ..##.....##..
        ..###...###..
        ..#########..
        .###########.
        .#....#....#.
        .#....#....#.
        .##..###..##.
        .###########.
        ..####.####..
        ...#######...
        ....#####....
        .............""").apply { drawn = true } }

    /** A cover from a drawing, with [margin] dark LEDs added round it (its corners would fall off the round matrix). */
    private fun drawn(rows: String, margin: Int = 0): Cover = art(rows).let { a ->
        val n = a.size + 2 * margin
        Cover.of(FloatArray(n * n) { when (a.getOrNull(it / n - margin)?.getOrNull(it % n - margin)) { '#' -> 1f; 'o' -> 0.5f; else -> 0f } }, n)
    }

    val all: List<RingtoneEffect> = listOf(pulse, spin, tiles, ripple, mine)
}
