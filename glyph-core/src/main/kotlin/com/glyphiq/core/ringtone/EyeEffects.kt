package com.glyphiq.core.ringtone

import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.onHoop
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Eyes section: the round matrix as an eye that watches the music. Glyphiq's own designs,
 * built from shared motifs (the comma swirl of Japanese crests, ripples, pinwheels, a cat's slit
 * pupil, a human iris, a hypnotic spiral), not copies of any show's artwork.
 *
 * Every eye is drawn by one kit ([Eye]) with the same parts and the same settings:
 * - Look: Rim (the outline), Iris fill (the background inside; 0 = plain dark, only the pattern
 *   and pupil light), Pupil (solid, ring or hidden), Lid curve (0 = straight lids), Lids close (top
 *   and bottom, or from the sides like a reptile's), plus the shared brightness, contrast, glow.
 * - Music sync: what it follows drives the pattern's brightness and size; hits whirl the pattern,
 *   make the eye glance around (Look around) and blink (Blink on beats); Pupil reacts sets how much
 *   the pupil widens with the music.
 *
 * Motion is modelled on real eyes where it helps: a glance is a fast saccade (about 50 ms) and a
 * blink closes in ~80 ms and opens in ~170 ms; blinks are at most one a second.
 * Shapes are soft distance fields, so they stay smooth on 25 x 25 dots; a small matrix draws its
 * own whole-LED versions from the same motion ([SmallEye]).
 */
object EyeEffects {
    private fun pupil(default: Float = 0.5f) = pct("pupil", "Pupil size", default)
    private fun spin(default: Float) = EffectParam("spin", "Spin", -1f, 1f, default)
    private fun gaze(default: Float) = pct("gaze", "Look around", default)
    private fun rim(default: Float) = pct("rim", "Rim", default, LOOK)
    private fun iris(default: Float) = EffectParam("iris", "Iris fill", 0f, 0.4f, default, group = LOOK, unit = "%")
    private fun pupilStyle(default: Int = 0) = EffectParam.choice("pupilStyle", "Pupil", listOf("Solid", "Ring", "Hidden"), default, LOOK)
    private fun dilate(default: Float) = pct("dilate", "Pupil reacts", default, MUSIC)
    private fun blink(default: Float) = pct("blink", "Blink on beats", default, MUSIC)
    // The lids only show while the eye blinks.
    private fun lidCurve() = pct("lidCurve", "Lid curve", 0.5f, LOOK).needing("blink")
    private fun lidStyle() = EffectParam.choice("lidStyle", "Lids close", listOf("Top and bottom", "From the sides"), 0, LOOK).needing("blink")
    private fun blinkStyle() = EffectParam.choice("blinkStyle", "Blink", listOf("Lids", "Squash"), 0, LOOK).needing("blink")
    private fun nerves() = pct("nerves", "Nerves", 0f, MUSIC)
    private fun whirl(default: Float) = pct("whirl", "Beat whirl", default, MUSIC)

    /** Contrast (0..1) up to which the outline is a soft ring, and from which it is whole LEDs. */
    private const val SOFT_RIM = 0.6f
    private const val CRISP_RIM = 0.85f

    /** The shared eye: rim, iris fill, pupil, gaze, blinks and spin. One per running effect. */
    internal class Eye(private val g: Grid, v: EffectValues) {
        val rim = v["rim"]
        val iris = v["iris"]
        /** Pupil style: 0 solid, 1 ring, 2 hidden. */
        val style = v["pupilStyle"].toInt()
        val dilate = v["dilate"]
        private val blink = v["blink"]
        val lidCurve = v["lidCurve"]
        /** Lids meeting in a vertical line from left and right, like a reptile's (a dragon's eye). */
        val sideLids = v["lidStyle"].toInt() == 1
        private val gaze = v["gaze"]
        val pupilSize = v.getOrNull("pupil") ?: 0.5f
        private val spin = v.getOrNull("spin") ?: 0f
        private val whirl = v.getOrNull("whirl") ?: 0f
        /** Blinks squash the whole eye flat, cartoon style, instead of closing lids over it. */
        val squash = v["blinkStyle"].toInt() == 1
        private val nerves = v["nerves"]
        /** Glances: held, then a quick dart on a hit (shared with the playful characters). */
        private val glances = Poser(if (g.compact) SmallEye.reach(gaze) else g.s(2.8) * gaze, minHold = 30, maxHold = 120, seed = 13)
        private val squashed = FloatArray(g.n * g.n)

        /** The followed music 0..1, and the beat pulse. */
        var level = 0.0; private set
        var flash = 0.0; private set
        /** Centre of the eye's inside (moves when it glances; the rim stays). */
        var ex = g.c; private set
        var ey = g.c; private set
        /** Spin angle of the pattern, radians. */
        var angle = 0.0; private set
        var pupilR = 0.0; private set

        private var kick = 0.0
        /** How closed the lids are, 0..1. */
        var lid = 0.0; private set
        private var closing = false
        private var sinceBlink = 999

        fun update(m: MusicPulse) {
            level = m.drive.toDouble()
            flash = m.pulse.toDouble()
            // Spin: the setting's speed, faster with the music, kicked by hits.
            if (m.hit) kick += whirl * 2.4
            kick *= 0.93
            val dir = if (spin < 0) -1 else 1
            angle += (spin * 1.0 + dir * (abs(spin) * level * 1.4 + kick)) * DT
            // Glance: held, then a dart on a hit; Nerves add a tremble with the treble.
            glances.step(m)
            val shake = nerves * m.treble * (if (g.compact) SmallEye.SHAKE else g.s(1.2))
            val tremble = if (g.compact) m.frame / SmallEye.SHAKE_FRAMES else m.frame
            ex = g.c + glances.x + (hash01(tremble, 3) - 0.5) * shake
            ey = g.c + glances.y + (hash01(tremble, 4) - 0.5) * shake
            // Blink: on a hit, after a cooldown of 4 s (Blink 0+) down to 1 s (Blink 1).
            sinceBlink++
            val cooldown = (240 - blink * 180).toInt()
            if (blink > 0f && m.hit && sinceBlink > cooldown && hash01(m.beats, 5) < 0.4 + 0.6 * blink) {
                closing = true
                sinceBlink = 0
            }
            if (closing) {
                lid = min(1.0, lid + 0.21)
                if (lid >= 1.0) closing = false
            } else {
                lid = max(0.0, lid - 0.1)
            }
            pupilR = g.s(1.3 + pupilSize * 1.8) * (0.8 + 0.6 * dilate * level + 0.12 * dilate * flash)
        }

        /** How far a high Contrast has turned the outline from a soft ring into whole LEDs: none as drawn, all of it from 85 %. */
        private val crispRim = ((v[BaseSettings.CONTRAST.key] - SOFT_RIM) / (CRISP_RIM - SOFT_RIM)).toDouble().coerceIn(0.0, 1.0)

        fun rimAt(x: Int, y: Int, dc: Double): Double {
            if (rim <= 0f) return 0.0
            val soft = ringAt(dc, g.r - 0.4, 1.0)
            val whole = if (onHoop(x - g.c, y - g.c, g.c)) 1.0 else 0.0
            return (soft + (whole - soft) * crispRim) * rim * (0.6 + 0.4 * level)
        }

        fun irisAt() = if (iris > 0f) iris * (0.7 + 0.3 * level) else 0.0

        /** The pupil at distance [de] from the eye centre, in the chosen style. */
        fun pupilAt(de: Double, r: Double = pupilR) = when (style) {
            0 -> soft(r, de)
            1 -> ringAt(de, r, 0.9)
            else -> 0.0
        }

        /** 1 inside the rim, fading to 0 at it: the inside's content stays clear of the outline. */
        fun inside(dc: Double) = soft(g.r - 1.3, dc, 1.0)

        /**
         * Draws the frame: for each LED the rim, then iris fill / [pupil] / [pattern] inside it
         * (`de` = distance from the eye centre), then the lids.
         */
        fun paint(
            out: FloatArray,
            pupil: (x: Int, y: Int, de: Double) -> Double = { _, _, de -> pupilAt(de) },
            pattern: (x: Int, y: Int, de: Double, pupil: Double) -> Double,
        ) {
            // Looking aside, the iris turns away: it narrows along the way it looks.
            val ox = ex - g.c
            val oy = ey - g.c
            val off = hypot(ox, oy)
            val narrow = 1 + 0.35 * off / g.s(2.8)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val dc = g.dist(x, y)
                val dx = x - ex
                val dy = y - ey
                val along = if (off > 1e-6) (dx * ox + dy * oy) / off else 0.0
                val de = if (off > 1e-6) hypot(along * narrow, (dx * -oy + dy * ox) / off) else hypot(dx, dy)
                val p = pupil(x, y, de)
                out[y * g.n + x] = max(rimAt(x, y, dc), max(max(irisAt(), p), pattern(x, y, de, p)) * inside(dc)).toFloat()
            }
            lids(out)
        }

        /**
         * Closes the lids over the frame (when blinking); their edge stays lit. With Lid curve the
         * opening is almond-shaped (narrower at the corners) and the closed eye sags into a soft
         * arc, as a real lid follows the eyeball; at 0 the lids are straight lines.
         */
        private fun lids(out: FloatArray) {
            if (lid < 0.01) return
            if (squash) return squashed(out)
            val open = (1 - lid) * (g.r + 0.5)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                // `along` runs along the lids' meeting line, `across` is the way they close.
                val along = if (sideLids) y else x
                val across = if (sideLids) x else y
                val u = (along - g.c) / (g.r + 0.5)
                val corner = u * u // 0 in the middle, 1 at the corners
                val openHere = max(0.0, open - lidCurve * g.s(4.0) * corner)
                val middle = g.c + lidCurve * lid * g.s(2.5) * (1 - corner) // closed lids sag into an arc
                val fromMiddle = abs(across - middle)
                val keep = soft(openHere, fromMiddle, 1.0)
                val edge = ringAt(fromMiddle, openHere, 0.9) * 0.75
                val i = y * g.n + x
                out[i] = max(out[i] * keep.toFloat(), if (g.dist(x, y) < g.r + 0.3) edge.toFloat() else 0f)
            }
        }

        /** A squash blink: the whole eye flattens towards its middle line (the lids' axis), then springs back. */
        private fun squashed(out: FloatArray) {
            val open = (1 - lid * 0.92).coerceAtLeast(0.08)
            out.copyInto(squashed)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val across = if (sideLids) x else y
                val from = g.c + (across - g.c) / open // where this LED's light comes from in the open eye
                val f = from.toInt()
                val k = (from - f).toFloat()
                fun at(a: Int) = if (a !in 0 until g.n) 0f else squashed[if (sideLids) y * g.n + a else a * g.n + x]
                out[y * g.n + x] = if (from < 0 || from > g.last) 0f else at(f) * (1 - k) + at(f + 1) * k
            }
        }
    }

    /**
     * An eye: its own settings [own], then the parts every eye shares (rim, iris fill, pupil style,
     * beat whirl when given, pupil reacts, blink and lids, nerves). [make]'s drawing runs with the
     * [Eye] already updated for the frame.
     */
    private fun eyeEffect(
        id: String, title: String, description: String, sync: SyncDefaults, look: LookDefaults, vararg own: EffectParam,
        rim: Float, iris: Float, dilate: Float, blink: Float, whirl: Float? = null,
        small: SmallEyeDraw,
        make: (Grid, EffectValues, Eye) -> EffectDraw,
    ) = effect(
        id, title, description, sync, look,
        *own, rim(rim), iris(iris), pupilStyle(), *listOfNotNull(whirl?.let { whirl(it) }).toTypedArray(),
        dilate(dilate), blink(blink), lidCurve(), lidStyle(), blinkStyle(), nerves(),
        category = EffectCategory.EYES, small = SmallEye.field(small),
    ) { g, v ->
        val eye = Eye(g, v)
        val draw = make(g, v, eye)
        EffectDraw { m, out -> eye.update(m); draw.draw(m, out) }
    }

    /** Comma marks orbiting the pupil, their tails trailing; they whirl on every beat. */
    val tomoe = eyeEffect(
        "tomoe", "Tomoe eye", "Comma marks circle the pupil and whirl forward on every beat",
        SyncDefaults(Follow.BEAT, fadeMs = 280f), LookDefaults(contrast = 1.2f),
        count("marks", "Marks", 1, 6, 3), EffectParam("tail", "Tail length", 0.3f, 1.5f, 0.9f), spin(0.3f), pupil(0.45f), gaze(0f),
        pct("orbit", "Orbit line", 0.35f, LOOK),
        rim = 0.6f, iris = 0.04f, dilate = 0.5f, blink = 0f, whirl = 0.65f, small = SmallEyes::tomoe,
    ) { g, v, e ->
        val marks = v["marks"].toInt()
        val orbit = g.s(6.4)
        val tail = v["tail"].toDouble()
        val orbitLine = v["orbit"]
        val samples = 10
        val px = DoubleArray(marks * (samples + 1))
        val py = DoubleArray(px.size)
        val pr = DoubleArray(px.size)
        EffectDraw { m, out ->
            val head = g.s(1.55) * (0.85 + 0.3 * e.level)
            // Head centres, then tail points along the orbit behind each, spiralling slightly outwards.
            for (k in 0 until marks) for (s in 0..samples) {
                val t = s.toDouble() / samples
                val ang = e.angle + 2 * PI * k / marks - t * tail * 1.6
                val rad = orbit + t * g.s(1.2)
                val i = k * (samples + 1) + s
                px[i] = e.ex + rad * cos(ang)
                py[i] = e.ey + rad * sin(ang)
                pr[i] = head * (1 - t * 0.9) * (if (s == 0) 1.0 else 0.75)
            }
            val markB = 0.55 + 0.45 * e.level + 0.3 * e.flash
            e.paint(out) { x, y, de, _ ->
                var b = if (orbitLine > 0f) ringAt(de, orbit, 0.5) * orbitLine * (0.4 + 0.6 * e.level) else 0.0
                for (i in px.indices) b = max(b, soft(pr[i], hypot(x - px[i], y - py[i])) * markB)
                b
            }
        }
    }

    /** Rings drifting out from the pupil; each lights with its own part of the spectrum, bass inside. */
    val ripple = eyeEffect(
        "ripple-eye", "Ripple eye", "Rings drift out from the pupil, each lit by its own part of the music; beats push them out",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(contrast = 1.3f),
        count("rings", "Rings", 3, 7, 5), EffectParam("width", "Ring width", 0.5f, 1.6f, 0.9f),
        EffectParam("flow", "Drift", 0f, 1f, 0.3f), pupil(0.4f), gaze(0f),
        pct("push", "Beat ripple", 0.6f, MUSIC),
        rim = 0.5f, iris = 0.03f, dilate = 0.5f, blink = 0f, small = SmallEyes::ripple,
    ) { g, v, e ->
        val rings = v["rings"].toInt()
        val width = v["width"].toDouble()
        val push = v["push"]
        var phase = 0.0
        val radius = DoubleArray(rings)
        val bright = DoubleArray(rings)
        EffectDraw { m, out ->
            phase = (phase + v["flow"] * 0.006 * (1 + 2 * m.energy)) % 1.0
            val gap = (g.r - 1.4 - e.pupilR) / rings
            for (k in 0 until rings) {
                val p = (k + phase) % rings // position from the pupil out, 0..rings
                radius[k] = e.pupilR + gap * (p + 0.6) + m.pulse * push * gap * 0.45
                val band = m.bands[(p / rings * m.bands.size).toInt().coerceIn(0, m.bands.size - 1)]
                val ends = min(1.0, min(p / 0.5, (rings - p) / 0.5)) // fade in at the pupil, out at the rim
                bright[k] = (0.2 + 0.8 * band) * ends
            }
            e.paint(out) { _, _, de, _ ->
                var b = 0.0
                for (k in 0 until rings) b = max(b, ringAt(de, radius[k], width) * bright[k])
                b
            }
        }
    }

    /** Curved blades from the pupil to the rim, turning; louder music, wider blades. */
    val pinwheel = eyeEffect(
        "pinwheel-eye", "Pinwheel eye", "Curved blades turn around the pupil, widen with the music and whirl on beats",
        SyncDefaults(Follow.ENERGY, fadeMs = 220f), LookDefaults(contrast = 1.2f),
        count("blades", "Blades", 3, 8, 5), EffectParam("curve", "Curve", -0.6f, 0.6f, 0.3f), spin(0.3f), pupil(0.4f), gaze(0f),
        pct("edge", "Blade edge", 0.45f, LOOK),
        rim = 0.5f, iris = 0.04f, dilate = 0.5f, blink = 0f, whirl = 0.5f, small = SmallEyes::pinwheel,
    ) { g, v, e ->
        val blades = v["blades"].toInt()
        val curve = v["curve"].toDouble()
        val edge = v["edge"]
        EffectDraw { m, out ->
            val sharp = (1.5 + 5 * edge) * (1.25 - 0.75 * e.level) // lower = wider blades
            val bladeB = 0.35 + 0.65 * e.level + 0.2 * e.flash
            e.paint(out) { x, y, de, _ ->
                if (de <= e.pupilR + 0.5) 0.0
                else ((cos(blades * (atan2(y - e.ey, x - e.ex) - curve * de - e.angle)) + 1) / 2).pow(sharp) * bladeB
            }
        }
    }

    /** A cat's eye: the slit pupil narrows as it gets louder, and it blinks on beats. */
    val slit = eyeEffect(
        "slit-eye", "Slit eye", "A cat's slit pupil narrows with loud music; it glances around and blinks on beats",
        SyncDefaults(Follow.ENERGY, fadeMs = 260f), LookDefaults(contrast = 1.2f),
        EffectParam("slit", "Slit width", 0.2f, 1f, 0.6f), gaze(0.35f),
        pct("streaks", "Iris streaks", 0.5f, LOOK),
        rim = 0.5f, iris = 0.08f, dilate = 0.45f, blink = 0.5f, small = SmallEyes::slit,
    ) { g, v, e ->
        val streaks = v["streaks"]
        EffectDraw { m, out ->
            val halfW = g.s(0.5) + g.s(3.0) * v["slit"] * (1 - 0.7 * v["dilate"] * e.level)
            val halfH = g.r * 0.8
            val slitPupil = { x: Int, y: Int, _: Double ->
                val dx = (x - e.ex) / halfW
                val dy = (y - e.ey) / halfH
                val inSlit = dx * dx + dy * dy
                when (e.style) {
                    0 -> soft(1.0, inSlit, 0.35)
                    1 -> ringAt(sqrt(inSlit), 1.0, 0.35)
                    else -> 0.0
                }
            }
            e.paint(out, slitPupil) { x, y, de, pupil ->
                if (streaks <= 0f) 0.0
                else streaks * (0.1 + 0.8 * e.level) * (0.55 + 0.45 * cos(22 * atan2(y - e.ey, x - e.ex))) *
                    (de / g.r).coerceAtMost(1.0) * (1 - pupil)
            }
        }
    }

    /** A lifelike iris: fibres that flare with the music, a collarette, a pupil that widens. */
    val iris = eyeEffect(
        "iris-eye", "Iris", "A lifelike iris: fibres flare with the music, the pupil widens, and it glances around on beats",
        SyncDefaults(Follow.ENERGY, fadeMs = 240f), LookDefaults(contrast = 1.3f),
        count("fibres", "Fibres", 8, 32, 16), pupil(0.5f), gaze(0.6f),
        pct("collarette", "Collarette", 0.5f, LOOK),
        rim = 0.6f, iris = 0.04f, dilate = 0.7f, blink = 0.35f, small = SmallEyes::iris,
    ) { g, v, e ->
        val fibres = v["fibres"].toInt()
        val collarette = v["collarette"]
        val irisR = g.r - 1.3
        EffectDraw { m, out ->
            e.paint(out) { x, y, de, _ ->
                var b = 0.0
                if (de > e.pupilR) {
                    val ang = atan2(y - e.ey, x - e.ex)
                    // Smooth radial fibres with a gentle swirl (fine texture only aliases on 25 dots).
                    val f = (0.5 + 0.5 * cos(ang * fibres + 0.9 * sin(de * 0.45))).pow(1.6)
                    val texture = 0.75 + 0.25 * hash01(floor((ang / (2 * PI) + 1) * fibres).toInt(), 3)
                    val t = ((de - e.pupilR) / (irisR - e.pupilR)).coerceIn(0.0, 1.0)
                    val strength = sin(PI * (0.15 + 0.85 * t)).pow(0.6)
                    b = f * texture * strength * (0.25 + 0.75 * e.level) + 0.2 * e.flash * strength
                    if (collarette > 0f) {
                        val rc = e.pupilR + (irisR - e.pupilR) * 0.35
                        b = max(b, ringAt(de, rc, 1.0) * collarette * (0.55 + 0.45 * e.level))
                    }
                }
                b
            }
        }
    }

    /** Spiral arms winding into the pupil; they turn with the music and push out on beats. */
    val spiral = eyeEffect(
        "spiral-eye", "Hypno eye", "Spiral arms wind into the pupil, turning with the music and pulsing outwards on every beat",
        SyncDefaults(Follow.BEAT, fadeMs = 300f), LookDefaults(contrast = 1.2f),
        count("arms", "Arms", 1, 4, 2), EffectParam("twist", "Twist", 0.3f, 1.5f, 0.8f), spin(0.5f), pupil(0.3f), gaze(0f),
        pct("width", "Arm width", 0.5f, LOOK),
        rim = 0.5f, iris = 0f, dilate = 0.4f, blink = 0f, whirl = 0.6f, small = SmallEyes::spiral,
    ) { g, v, e ->
        val arms = v["arms"].toInt()
        val twist = v["twist"] * 3.0
        val sharp = 1.0 + (1 - v["width"]) * 4
        var zoom = 0.0
        EffectDraw { m, out ->
            zoom += 0.004 * (1 + m.energy) + 0.025 * m.pulse
            val armB = 0.3 + 0.7 * max(e.level, m.energy * 0.6) + 0.15 * e.flash
            e.paint(out) { x, y, de, _ ->
                val ang = atan2(y - e.ey, x - e.ex)
                val s = (0.5 + 0.5 * cos(arms * (ang - e.angle) + twist * ln(1 + de) * 2.2 - zoom * 2 * PI)).pow(sharp)
                s * armB * min(1.0, de / (e.pupilR + 1.0))
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(tomoe, ripple, pinwheel, slit, iris, spiral)
}
