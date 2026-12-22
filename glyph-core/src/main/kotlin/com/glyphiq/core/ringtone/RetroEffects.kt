package com.glyphiq.core.ringtone

import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Solid
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.record
import com.glyphiq.core.ringtone.EffectCategory.RETRO
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Retro section: old hi-fi, tape, screens and neon, each played by the music rather than
 * looping. All drawn with the shared [Field] kit and props (the record, wireframes, springs).
 */
object RetroEffects {
    private const val TAU = 2 * PI

    /** The shared record, spun by the music: grooves are the spectrum, the shine turns with it, beats jog it back. */
    val turntable = fieldEffect(
        "turntable", "Turntable", "A spinning record whose grooves light with the spectrum; every beat jogs it back like a scratch",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.2f),
        RecordSpin.SPEED,
        toggle("arm", "Tonearm", true, LOOK),
        toggle("rim", "Outline", true, LOOK),
        toggle("grooves", "Grooves follow the music", true, MUSIC),
        RecordSpin.SCRATCH,
    ) { _, v ->
        val spin = RecordSpin(v)
        val follow = v.flag("grooves")
        val arm = v.flag("arm")
        val rim = v.flag("rim");
        { m ->
            val turns = spin.step(m)
            val beat = 0.6 + 0.4 * m.pulse
            canvas {
                record(
                    turns,
                    { i, _ -> if (follow) beat * (0.45 + 0.55 * bandAt(m.bands, i / 4.0)) else beat },
                    shine = 0.7 + 0.3 * m.pulse,
                    sheen = turns * 0.5,
                    arm = if (arm) 0.35 + 0.08 * m.pulse else null,
                    t = m.frame * 1000L / FPS,
                    rim = if (rim) (90 + 120 * m.pulse).toInt() else 0,
                )
            }
        }
    }

    /** A cassette: reels turn with the energy, tape winds from one to the other, a beat wobbles the shell. */
    val mixtape = object : RingtoneEffect(
        "mixtape", "Mixtape", "A cassette: the reels turn with the music, the tape winds across and the tape turns over from side A to B",
        listOf(
            p("speed", "Reel speed", 0.2f, 2f, 1f),
            count("spokes", "Spokes", 2, 6, 3),
            p("wobble", "Wobble on beats", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
        ),
        RETRO, sync = SyncDefaults(Follow.BEAT, fadeMs = 220f),
    ) {
        override fun draw(grid: Grid, v: EffectValues): EffectDraw {
            val g = grid
            val field = Field(g)
            val shake = Spring(stiffness = 0.2, damping = 0.7)
            var spin = 0.0
            val spokes = v.int("spokes")
            val w = g.s(9.5); val h = g.s(6.0)
            return EffectDraw { m, out ->
                field.out = out
                if (m.hit) shake.kick(0.35 * v["wobble"])
                val dy = shake.step()
                spin += v["speed"] * (0.02 + 0.08 * m.energy) * 2
                val cy = g.c + dy
                val beat = 0.5 + 0.5 * m.pulse
                // The shell: a rounded outline, brighter on the beat.
                field.area(g.c, cy, w + 1.5) { x, y ->
                    val ex = max(abs(x - g.c) - (w - 2), 0.0); val ey = max(abs(y - cy) - (h - 2), 0.0)
                    0.55 * beat * ringAt(hypot(ex, ey), 2.0, 0.9)
                }
                // Tape left on each reel: winds from left to right over 40 s, then the tape turns over.
                val wound = (m.frame / (40.0 * FPS)) % 1.0
                val label = if ((m.frame / (40 * FPS)) % 2 == 0) "A" else "B"
                for ((side, full) in listOf(-1 to 1 - wound, 1 to wound)) {
                    val rx = g.c + side * g.s(4.2); val ry = cy + g.s(1.0)
                    val r = g.s(1.6) + g.s(1.4) * full
                    field.ring(rx, ry, r, 0.35 + 0.35 * m.energy, 1.0)
                    for (k in 0 until spokes) {
                        val a = spin * side + k * TAU / spokes
                        field.line(rx, ry, rx + cos(a) * g.s(1.3), ry + sin(a) * g.s(1.3), 0.7 * beat)
                    }
                }
                // The tape between the reels, and the label with the words.
                field.line(g.c - g.s(4.2), cy + g.s(3.4), g.c + g.s(4.2), cy + g.s(3.4), 0.3 + 0.4 * m.energy)
                field.canvas { text(label, ((size - com.glyphiq.core.render.PixelFont.width(label)) / 2.0).toInt(), (cy - g.s(4.6)).toInt(), (120 + 120 * beat).toInt()) }
            }
        }
    }

    /** A hi-fi level meter: the needle overshoots on hits and settles; the red zone glows when it gets there. */
    val vuMeter = fieldEffect(
        "vu-meter", "VU meter", "A hi-fi needle meter: it overshoots on every hit and settles; the red zone glows when the music peaks",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 300f), LookDefaults(contrast = 1.1f),
        choice("meters", "Meters", listOf("One", "Bass and treble"), 0),
        p("weight", "Needle weight", 0f, 1f, 0.5f, unit = "%"),
        toggle("ticks", "Scale", true, LOOK),
        p("kick", "Kick on hits", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
    ) { g, v ->
        val pair = v.int("meters") == 1
        val stiff = 0.04 + 0.16 * (1 - v["weight"])
        val needles = List(2) { Spring(0.0, stiff, 0.78) }
        val sweep = PI * 0.62 // the scale's width
        fun Field.meter(cx: Double, cy: Double, r: Double, level: Double, m: MusicPulse) {
            if (v.flag("ticks")) for (k in 0..10) {
                val a = -PI / 2 - sweep / 2 + sweep * k / 10
                val hot = k >= 7
                val near = if (level > (k - 0.5) / 10) 1.0 else 0.0
                dot(cx + cos(a) * r, cy + sin(a) * r, 0.35, (if (hot) 0.25 + 0.6 * near else 0.3) * (0.6 + 0.4 * m.pulse), 0.7)
            }
            val a = -PI / 2 - sweep / 2 + sweep * level.coerceIn(-0.05, 1.08)
            line(cx, cy, cx + cos(a) * (r - 1.2), cy + sin(a) * (r - 1.2), 0.9, 1.1)
            dot(cx, cy, 0.9, 0.7)
        };
        { m ->
            val levels = if (pair) listOf(m.bass, m.treble) else listOf(max(m.energy, m.drive))
            levels.forEachIndexed { i, l ->
                needles[i].target = l.toDouble()
                if (m.hit) needles[i].kick(0.12 * v["kick"])
                needles[i].step()
            }
            if (pair) {
                meter(g.c - g.s(5.5), g.c + g.s(3.5), g.s(6.0), needles[0].value, m)
                meter(g.c + g.s(5.5), g.c + g.s(3.5), g.s(6.0), needles[1].value, m)
            } else {
                meter(g.c, g.c + g.s(7.0), g.s(12.5), needles[0].value, m)
            }
            // The peak lamp, top right.
            dot(g.c + g.s(7.5), g.c - g.s(6.5), 1.0, 0.15 + 0.85 * m.pulse * m.energy.coerceAtLeast(0.4f))
        }
    }

    /** A striped sun over a grid rolling towards you a line per beat; bass parts the sun's stripes. */
    val synthwave = fieldEffect(
        "synthwave", "Synthwave sun", "A striped sun over a neon grid that rolls towards you on the beat; bass parts the stripes",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.2f),
        count("horizon", "Horizon", -3, 5, 2),
        count("lines", "Grid lines", 3, 9, 5),
        toggle("mountains", "Mountains", true, LOOK),
        p("dip", "Dip on drops", 0f, 1f, 0.5f, group = MUSIC, unit = "%"),
    ) { g, v ->
        val dip = Spring(stiffness = 0.15, damping = 0.75)
        val verticals = v.int("lines");
        { m ->
            if (m.hit) dip.kick(0.4 * v["dip"])
            val horizon = g.c + g.s(v["horizon"].toDouble()) + dip.step()
            val beat = 0.45 + 0.55 * m.pulse
            // The sun: a disc above the horizon, its lower half cut by stripes that widen with the bass.
            val sunR = g.s(7.5)
            val sunY = horizon - g.s(1.0)
            area(g.c, sunY, sunR + 1) { x, y ->
                if (y > horizon) return@area 0.0
                val inside = soft(sunR, hypot(x - g.c, y - sunY), 0.8)
                val below = (y - (sunY - sunR * 0.2)) / (sunR * 1.2)
                val stripe = if (below > 0 && ((y - sunY).toInt() % 3 == 0) && below > 0.4 - 0.5 * m.bass) 0.1 else 1.0
                inside * stripe * (0.5 + 0.5 * beat)
            }
            if (v.flag("mountains")) for (x in 0 until g.n) {
                val peak = horizon - g.s(1.5) * (0.5 + 0.5 * sin(x * 0.9) * hash01(x / 3, 7))
                for (y in floor(peak).toInt()..horizon.toInt()) put(x, y, 0.22)
            }
            // The grid: lines coming forward, one each beat, and rails meeting at the horizon.
            val travel = m.clock + m.phase.toDouble()
            for (k in 0 until 6) {
                val z = 6 - ((travel + k) % 6) // 6 far .. 0 near
                val y = horizon + (g.n - horizon) / (1 + z * 0.9)
                line(0.0, y, g.last.toDouble(), y, (0.35 + 0.65 * (1 - z / 6)) * beat)
            }
            for (i in 0 until verticals) {
                val spread = (i - (verticals - 1) / 2.0) / ((verticals - 1) / 2.0).coerceAtLeast(1.0)
                line(g.c + spread * g.s(1.5), horizon, g.c + spread * g.n, g.last + g.s(3.0), 0.6 * beat)
            }
        }
    }

    /** Wax heated by the bass: blobs rise when it's loud, merge on the beat and sink when it's quiet. */
    val lavaLamp = fieldEffect(
        "lava-lamp", "Lava lamp", "Blobs of wax heated by the bass: they rise and merge when it's loud and sink when it's quiet",
        RETRO, SyncDefaults(Follow.BASS, fadeMs = 360f), LookDefaults(contrast = 1.3f),
        choice("lamp", "Lamp", listOf("Classic", "Globe", "None"), 0),
        count("blobs", "Blobs", 3, 8, 5),
        p("goo", "Gooeyness", 0f, 1f, 0.5f, unit = "%"),
    ) { g, v ->
        val n = v.int("blobs")
        val lamp = v.int("lamp")
        val height = DoubleArray(n) { hash01(it, 3) }
        val speed = DoubleArray(n) { 0.5 + hash01(it, 5) }
        var heat = 0.0
        val edge = 0.15 + 0.6 * v["goo"]
        fun inLamp(x: Int, y: Int): Double = when (lamp) {
            0 -> { // a bottle narrowing upwards
                val t = y.toDouble() / g.last
                soft(g.s(3.5) + g.s(4.5) * t, abs(x - g.c), 0.8)
            }
            1 -> soft(g.s(9.0), g.dist(x, y), 0.8)
            else -> 1.0
        };
        { m ->
            heat += (m.bass * 1.2 + 0.25 * m.pulse - heat) * 0.08
            for (i in 0 until n) height[i] = (height[i] + (heat - 0.35) * 0.006 * speed[i]).let { if (it > 1.1) -0.1 else if (it < -0.1) 1.1 else it }
            val swell = 1 + 0.25 * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val wall = inLamp(x, y)
                if (wall <= 0) continue
                var sum = 0.0
                for (i in 0 until n) {
                    val bx = g.c + sin(i * 2.1 + m.frame * 0.004 * speed[i]) * g.s(3.0)
                    val by = g.last * (1 - height[i])
                    val r = g.s(2.2 + 1.3 * hash01(i, 9)) * swell
                    val d2 = (x - bx).pow(2) + (y - by).pow(2)
                    sum += r * r / (d2 + 0.5)
                }
                val wax = ((sum - 1 + edge) / (2 * edge)).coerceIn(0.0, 1.0)
                put(x, y, wall * max(0.06, wax * (0.55 + 0.45 * heat.coerceAtMost(1.0))))
            }
        }
    }

    /** A turning mirror ball: the light comes from where the music is, tiles sparkle with the treble, specks fly round on hits. */
    val discoBall = fieldEffect(
        "disco-ball", "Disco ball", "A turning mirror ball lit from where the music is loudest; tiles sparkle with the treble and specks race round on hits",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(),
        count("tiles", "Tile size", 1, 3, 2),
        p("spin", "Spin", 0f, 1f, 0.4f),
        toggle("beams", "Specks round the edge", true, LOOK),
        p("sparkle", "Sparkle", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
    ) { g, v ->
        val tile = v.int("tiles")
        val r = g.s(7.5)
        val cy = g.c + g.s(1.0)
        var turn = 0.0
        val specks = DoubleArray(6) { -1.0 };
        { m ->
            turn += v["spin"] * (0.01 + 0.03 * m.energy)
            // Light from the loudest part: bass from below, treble from above.
            val tilt = (m.treble - m.bass).toDouble()
            val lx = -0.45; val ly = -0.55 * tilt.coerceIn(-1.0, 1.0)
            area(g.c, cy, r + 1) { x, y ->
                val dx = x - g.c; val dy = y - cy
                val shade = PathShape.sphere(dx, dy, r, lx, ly)
                if (shade <= 0 && hypot(dx, dy) > r) return@area 0.0
                val nz = sqrt(max(0.0, 1 - (dx * dx + dy * dy) / (r * r)))
                val lon = atan2(dx / r, nz) + turn * TAU
                val lat = asinSafe(dy / r)
                val fx = floor(lon * 4 / tile).toInt(); val fy = floor(lat * 4 / tile).toInt()
                val grout = if (((lon * 4 / tile) % 1.0 + 1) % 1.0 < 0.18 || ((lat * 4 / tile) % 1.0 + 1) % 1.0 < 0.18) 0.5 else 1.0
                val spark = if (hash01(fx * 31 + fy, m.beats) > 1 - 0.25 * v["sparkle"] * (0.3 + m.treble)) m.pulse.toDouble() else 0.0
                ((0.2 + 0.75 * shade) * grout * (0.65 + 0.35 * m.pulse) + spark).coerceAtMost(1.0)
            }
            line(g.c, 0.0, g.c, cy - r, 0.25) // the chain
            if (v.flag("beams")) {
                if (m.hit) specks[m.beats % specks.size] = hash01(m.beats, 11) * TAU
                for (k in specks.indices) if (specks[k] >= 0) {
                    specks[k] += 0.06
                    val a = specks[k]
                    dot(g.c + cos(a) * g.s(11.0), g.c + sin(a) * g.s(11.0), 0.7, 0.5 + 0.5 * m.pulse)
                }
            }
        }
    }

    /** The sound itself as a glowing trace: a line, a ring or mirrored, with an afterglow that lingers in quiet parts. */
    val oscilloscope = fieldEffect(
        "oscilloscope", "Oscilloscope", "The sound itself as a glowing trace, like an old scope: a line, a ring or mirrored, with an afterglow",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 200f), LookDefaults(contrast = 1.1f),
        choice("style", "Style", listOf("Line", "Ring", "Mirror"), 0),
        p("width", "Trace width", 0.8f, 2.5f, 1.2f),
        p("afterglow", "Afterglow", 0f, 0.9f, 0.6f, group = LOOK, unit = "%"),
        p("gain", "Height", 0.3f, 1.5f, 1f),
    ) { g, v ->
        val style = v.int("style")
        val trail = FloatArray(g.n * g.n)
        var peak = 0.05
        val size = AudioFeatures.WAVE_SIZE;
        { m ->
            var top = 0.0
            for (s in m.wave) top = max(top, abs(s.toDouble()))
            peak = max(max(top, 0.02), peak * 0.996)
            val amp = v["gain"] / peak
            val keep = (v["afterglow"] + 0.08f * (1 - m.energy)).coerceIn(0f, 0.95f)
            for (i in trail.indices) out[i] = trail[i] * keep
            val bright = 0.3 + 0.7 * max(m.pulse, m.energy * 0.6f)
            fun sample(k: Double) = m.wave[k.toInt().coerceIn(0, size - 1)] * amp
            val steps = g.n * 2
            var px = 0.0; var py = 0.0
            for (k in 0..steps) {
                val t = k.toDouble() / steps
                val s = sample(t * (size - 1)).coerceIn(-1.2, 1.2)
                val (x, y) = when (style) {
                    1 -> { val a = t * TAU; val rr = g.r * (0.55 + 0.3 * s); g.c + cos(a) * rr to g.c + sin(a) * rr }
                    else -> t * g.last to g.c - s * g.r * 0.7
                }
                if (k > 0) {
                    line(px, py, x, y, bright, v["width"].toDouble())
                    if (style == 2) line(px, 2 * g.c - py, x, 2 * g.c - y, bright * 0.7, v["width"].toDouble())
                }
                px = x; py = y
            }
            out.copyInto(trail)
        }
    }

    /** A wireframe object turning in space: beats knock it into a quick spin, bass makes it grow. */
    val wireframe = fieldEffect(
        "wireframe", "Wireframe", "A glowing 3D shape turning in space: beats knock it into a spin and bass makes it grow",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.1f),
        choice("shape", "Shape", listOf("Cube", "Pyramid", "Diamond", "Coin"), 0),
        p("spin", "Spin", 0f, 1.5f, 0.6f),
        p("width", "Edge width", 0.8f, 2f, 1.1f),
        p("knock", "Knock on beats", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
    ) { g, v ->
        val solid = listOf(Solid.cube, Solid.pyramid, Solid.diamond, Solid.coin()).getOrElse(v.int("shape")) { Solid.cube }
        val knock = Spring(stiffness = 0.0, damping = 0.9)
        var yaw = 0.0
        var pitch = 0.4;
        { m ->
            if (m.hit) knock.kick(0.12 * v["knock"])
            knock.step()
            yaw += v["spin"] * (0.01 + 0.03 * m.energy) + knock.speed
            pitch = 0.4 + 0.25 * sin(yaw * 0.37)
            val scale = g.s(6.3) * (1 + 0.15 * m.bass + 0.08 * m.pulse)
            wireframe(solid, yaw, pitch, 0.1 * sin(yaw * 0.21), scale, 0.5 + 0.5 * m.pulse, v["width"].toDouble())
        }
    }

    private fun asinSafe(x: Double) = kotlin.math.asin(x.coerceIn(-1.0, 1.0))

    /** A boombox: two speakers pump with the bass, the tape deck's meters dance between them. */
    val boombox = fieldEffect(
        "boombox", "Boombox", "A 90s boombox: its two speakers pump with the bass and the tape deck's meters dance between them",
        RETRO, SyncDefaults(Follow.BASS, fadeMs = 220f), LookDefaults(contrast = 1.15f),
        p("pump", "Speaker pump", 0f, 1f, 0.7f, group = MUSIC, unit = "%"),
        toggle("handle", "Handle", true, LOOK),
        toggle("meters", "Meters", true, LOOK),
    ) { g, v ->
        val pump = v["pump"].toDouble()
        val handle = v.flag("handle")
        val meters = v.flag("meters")
        val cones = List(2) { Spring(0.0, 0.25, 0.6) }
        val x0 = g.s(2.0); val x1 = g.s(22.0); val y0 = g.s(8.0); val y1 = g.s(18.5)
        fun Field.box(a: Double, b: Double, c: Double, d: Double, v: Double) {
            line(a, b, c, b, v); line(a, d, c, d, v); line(a, b, a, d, v); line(c, b, c, d, v)
        };
        { m ->
            box(x0, y0, x1, y1, 0.35)
            if (handle) {
                line(g.s(6.0), y0, g.s(7.5), g.s(4.5), 0.3); line(g.s(7.5), g.s(4.5), g.s(16.5), g.s(4.5), 0.3); line(g.s(16.5), g.s(4.5), g.s(18.0), y0, 0.3)
            }
            for ((i, cone) in cones.withIndex()) {
                val side = if (i == 0) 1 - m.pan else 1 + m.pan
                cone.target = pump * m.bass * side
                if (m.hit) cone.kick(0.5 * pump)
                val push = cone.step().coerceIn(-0.5, 1.5)
                val cx = if (i == 0) g.s(7.0) else g.s(17.0)
                val cy = g.s(13.5)
                ring(cx, cy, g.s(3.0) + g.s(0.9) * push, 0.45 + 0.45 * m.pulse)
                dot(cx, cy, g.s(0.8) * (1 + 0.6 * push), 0.5 + 0.4 * m.bass)
            }
            if (meters) for (k in 0 until 3) {
                val x = g.c - 1 + k
                val h = g.s(5.0) * bandAt(m.bands, 0.15 + 0.35 * k)
                line(x, y1 - 1.5, x, y1 - 1.5 - h, 0.6, 0.8)
            }
        }
    }

    /** An old CRT flicking through channels on the beat: test bars, a bouncing ball, a waveform, snow. */
    val channelSurf = fieldEffect(
        "channel-surf", "Channel surf", "An old CRT flicking through channels on the beat: test bars, a bouncing ball, a waveform and snow, with scanlines",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.1f),
        choice("every", "Change every", listOf("1 beat", "2 beats", "4 beats", "8 beats"), 2),
        p("snow", "Snow", 0f, 1f, 0.3f, unit = "%"),
        toggle("scanlines", "Scanlines", true, LOOK),
    ) { g, v ->
        val every = 1 shl v.int("every")
        val snow = v["snow"].toDouble()
        val scan = v.flag("scanlines")
        val lo = g.s(4.0); val hi = g.s(20.0); val top = g.s(5.0); val bottom = g.s(19.0)
        var channel = 0
        var switching = 0
        var ballY = 0.0
        var ballV = 0.0
        val inside = { x: Int, y: Int -> x > lo && x < hi && y > top && y < bottom };
        frame@{ m ->
            if (m.hit && m.beats % every == 0) { channel = (channel + 1) % 4; switching = 6 }
            line(lo, top, hi, top, 0.3); line(lo, bottom, hi, bottom, 0.3); line(lo, top, lo, bottom, 0.3); line(hi, top, hi, bottom, 0.3)
            if (switching > 0) {
                switching--
                val w = (hi - lo) * switching / 6.0
                line(g.c - w / 2, g.c, g.c + w / 2, g.c, 1.0, 1.2)
                return@frame
            }
            when (channel) {
                0 -> area(g.c, g.c, g.c) { x, y ->
                    if (!inside(x, y)) 0.0 else 0.15 + 0.6 * ((x - lo) / (hi - lo)).let { bandAt(m.bands, it) } * (0.6 + 0.4 * m.pulse)
                }
                1 -> {
                    ballV += 0.06
                    ballY += ballV
                    if (ballY > bottom - top - 2) { ballY = bottom - top - 2; ballV = -ballV * 0.8 }
                    if (m.hit) ballV = -0.9 - 0.6 * m.energy
                    ballY = ballY.coerceAtLeast(0.0)
                    val bx = lo + 2 + (m.frame * 0.15) % (hi - lo - 4)
                    dot(bx, top + 1 + ballY, 1.1, 0.6 + 0.4 * m.pulse)
                }
                2 -> {
                    var last = 0.0 to 0.0
                    for (k in 0..24) {
                        val x = lo + 1 + k * (hi - lo - 2) / 24
                        val y = g.c + m.wave[k * (m.wave.size - 1) / 24] * (bottom - top) * 0.45
                        if (k > 0) line(last.first, last.second, x, y, 0.5 + 0.5 * m.pulse)
                        last = x to y
                    }
                }
                else -> area(g.c, g.c, g.c) { x, y -> if (inside(x, y) && hash01(x * 29 + y, m.frame, 17) < 0.3 + 0.4 * m.energy) 0.2 + 0.6 * m.pulse else 0.0 }
            }
            if (snow > 0) area(g.c, g.c, g.c) { x, y -> if (inside(x, y) && hash01(x * 13 + y, m.frame, 23) < snow * 0.25) 0.3 else 0.0 }
            if (scan) for (y in 0 until g.n) if (y % 2 == 1) for (x in 0 until g.n) if (inside(x, y)) out[y * g.n + x] *= 0.55f
        }
    }

    /** A shape drifting round the screen with a trail: faster with the music, flashing when it hits the edge. */
    val screensaver = fieldEffect(
        "screensaver", "Screensaver", "A shape drifting round an old screen with a trail behind it: faster with the music, flashing when it bounces off the edge",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        choice("shape", "Shape", listOf("Box", "Ring", "Diamond"), 0),
        count("trail", "Trail", 0, 8, 4),
        p("speed", "Speed", 0.3f, 2f, 1f),
    ) { g, v ->
        val shape = v.int("shape")
        val trail = v.int("trail")
        val speed = v["speed"].toDouble()
        val size = g.s(2.6)
        val past = ArrayDeque<Pair<Double, Double>>()
        var x = g.c - g.s(3.0); var y = g.c + g.s(2.0)
        var vx = 0.71; var vy = -0.7
        var flash = 0.0
        fun Field.shape(cx: Double, cy: Double, v: Double) = when (shape) {
            0 -> { line(cx - size, cy - size, cx + size, cy - size, v); line(cx - size, cy + size, cx + size, cy + size, v); line(cx - size, cy - size, cx - size, cy + size, v); line(cx + size, cy - size, cx + size, cy + size, v) }
            1 -> ring(cx, cy, size, v)
            else -> { line(cx, cy - size, cx + size, cy, v); line(cx + size, cy, cx, cy + size, v); line(cx, cy + size, cx - size, cy, v); line(cx - size, cy, cx, cy - size, v) }
        };
        { m ->
            val step = speed * (0.12 + 0.25 * m.energy + 0.5 * m.pulse)
            x += vx * step; y += vy * step
            val reach = g.r - size - 1.2
            val dx = x - g.c; val dy = y - g.c
            val d = hypot(dx, dy)
            if (d > reach) {
                // Bounce off the round edge: mirror the heading about the edge's normal.
                val nx = dx / d; val ny = dy / d
                val dot = vx * nx + vy * ny
                vx -= 2 * dot * nx; vy -= 2 * dot * ny
                x = g.c + nx * reach; y = g.c + ny * reach
                flash = 1.0
            }
            if (m.frame % 3 == 0) { past.addFirst(x to y); while (past.size > trail) past.removeLast() }
            past.forEachIndexed { i, (px, py) -> shape(px, py, 0.4 * (1 - (i + 1.0) / (trail + 1))) }
            shape(x, y, 0.5 + 0.5 * max(m.pulse.toDouble(), flash))
            flash *= 0.85
        }
    }

    val all: List<RingtoneEffect> = listOf(turntable, mixtape, vuMeter, synthwave, lavaLamp, discoBall, oscilloscope, wireframe, boombox, channelSurf, screensaver)
}
