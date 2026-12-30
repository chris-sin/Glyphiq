package com.glyphiq.core.moments

import com.glyphiq.core.render.LetterRain
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arcStroke
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.comet
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.window
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.SHAPE
import com.glyphiq.core.ringtone.ParamGroup.TIMING
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Every look of the moment lights, in picker order (by [MomentSection]). Ids are saved: never
 * rename one. All are Glyphiq's own designs; each must stay calm (soft brightness, no hard
 * flashes: `EverydayScenesTest` checks the flash measure for every look).
 */
object MomentLooks {
    private const val TEXT = MomentFrame.TEXT
    private const val EMBLEM = MomentFrame.EMBLEM

    // ------------------------------------------------------------------ names

    val orbit = look(
        "orbit", "Orbit", "First name on the upper arc, the rest on the lower, the centrepiece in the middle",
        MomentSection.NAMES,
        EffectParam.toggle("glide", "Glide along the arcs", false, ParamGroup.TEXT),
        named = true, pass = { maxOf(3200, it.names.orbitMs()) },
    ) { c, t, m -> m.names.orbit(c, t, m.emblem, TEXT, EMBLEM) }

    val card = look(
        "card", "Card", "The centrepiece on top, the name stacked below it. The calmest and easiest to read",
        MomentSection.NAMES,
        EffectParam.toggle("edge", "Edge ring", true, LOOK),
        named = true, pass = { maxOf(3200, it.names.linesMs()) },
    ) { c, t, m -> m.names.card(c, t, m.emblem, m.pulse(), m.flag("edge"), TEXT, EMBLEM) }

    val scroll = look(
        "scroll", "Scroll", "The whole name glides across under the centrepiece",
        MomentSection.NAMES,
        EffectParam.choice("size", "Letters", listOf("Small", "Large"), 1, ParamGroup.TEXT),
        named = true, pass = { it.names.scrollMs(size(it)) },
    ) { c, t, m -> m.names.scroll(c, t, m.emblem, size(m), TEXT, EMBLEM) }

    val initials = look(
        "initials", "Initials", "Big initials in a halo that brightens with each ring or tap",
        MomentSection.NAMES,
        EffectParam.choice("letters", "Letters", listOf("One", "Two"), 1, ParamGroup.TEXT),
        EffectParam.toggle("halo", "Halo", true, LOOK),
        named = true, centre = false, pass = { 3200 },
    ) { c, t, m -> m.names.initials(c, t, m.pulse(), m.num("letters").toInt() + 1, m.flag("halo"), TEXT) }

    val waterfall = look(
        "waterfall", "Waterfall", "Centrepiece, name and the rest flow down the back, fading at the edges",
        MomentSection.NAMES,
        EffectParam("gap", "Spacing", 6f, 12f, 8f, 1f, group = SHAPE),
        named = true, pass = { it.names.waterfallMs(gap(it)) },
    ) { c, t, m -> m.names.waterfall(c, t, m.emblem, gap(m), TEXT, EMBLEM) }

    val typewriter = look(
        "typewriter", "Typewriter", "The name types itself out, letter by letter, under the centrepiece",
        MomentSection.NAMES,
        EffectParam("rate", "Typing speed", 3f, 16f, 7f, 1f, group = ParamGroup.TEXT, unit = "/s"),
        EffectParam.toggle("cursor", "Cursor", true, ParamGroup.TEXT),
        named = true, defaultCentre = Centre.NONE, pass = { it.names.typeMs(it.num("rate").toDouble()) },
    ) { c, t, m -> m.names.typewriter(c, t, m.emblem, m.num("rate").toDouble(), m.flag("cursor"), TEXT, EMBLEM) }

    val marquee = look(
        "marquee", "Marquee", "The name in a ring of chasing bulbs, like a theatre sign",
        MomentSection.NAMES,
        EffectParam("bulbs", "Bulbs", 12f, 36f, 24f, 3f, group = SHAPE),
        EffectParam("chase", "Chase", 2f, 12f, 6f, 1f, group = SHAPE, unit = "/s"),
        named = true, centre = false, pass = { maxOf(3200, it.names.marqueeMs()) },
    ) { c, t, m -> m.names.marquee(c, t, m.num("bulbs").toInt(), m.num("chase").toDouble(), TEXT) }

    val spotlight = look(
        "spotlight", "Spotlight", "A soft beam sweeps across and back, lighting up the name",
        MomentSection.NAMES,
        EffectParam("beam", "Beam width", 2f, 8f, 4f, group = SHAPE),
        EffectParam("sweep", "Sweep", 0.6f, 3f, 1.4f, group = TIMING, unit = " s"),
        named = true, defaultCentre = Centre.NONE, pass = { maxOf(sweep(it) * 2, it.names.linesMs()) },
    ) { c, t, m -> m.names.spotlight(c, t, m.emblem, m.num("beam").toDouble(), sweep(m), TEXT, EMBLEM) }

    val rain = look(
        "rain", "Rain", "The letters of the name stream down the back, then the name settles on top",
        MomentSection.NAMES,
        EffectParam.choice("order", "Letters", listOf("Mixed", "Spelled"), 1, ParamGroup.TEXT),
        EffectParam.toggle("reveal", "Show the name", true, ParamGroup.TEXT),
        EffectParam("density", "Streams", 0.3f, 1f, 0.7f, group = SHAPE, unit = "%"),
        // Spelled streams show the whole name: the trail is Mixed's.
        EffectParam("trail", "Trail", 2f, 8f, 4f, 1f, group = SHAPE).needingNot("order", 1f),
        named = true, centre = false, small = RainSmall::draw, pass = { maxOf(4000, it.names.linesMs() + 1200) },
    ) { c, t, m ->
        val reveal = if (m.flag("reveal", true)) smooth(window(t, 1000, 1600)) else 0.0
        LetterRain(
            c.size, "${m.moment.first} ${m.moment.second}", spelled = m.num("order", 1f) >= 0.5f,
            density = m.num("density", 0.7f).toDouble(), trail = m.num("trail", 4f).toInt(), seed = 7,
        ).draw(c, { t / 1000.0 * RAIN_ROWS_PER_S }, 230 * (1 - 0.7 * reveal))
        if (reveal > 0) m.names.card(c, t, null, 0.0, false, (TEXT * reveal).roundToInt(), EMBLEM)
    }

    // ------------------------------------------------------------------ centrepiece

    val iris = look(
        "iris", "Iris", "An iris opens on the centrepiece, a ring breathes around it, then it closes",
        MomentSection.CENTRE,
        EffectParam("size", "Size", 0.8f, 1.5f, 1.3f, group = SHAPE, unit = "×"),
        EffectParam.toggle("halo", "Halo", true, LOOK),
        small = MomentLooksSmall::iris, pass = { 3200 },
    ) { c, t, m ->
        val p = t % 3200
        // Opens gently from a dot (a big filled centrepiece must not flash), closes back to it at the end.
        val r = SEED + (13 - SEED) * minOf(smooth(window(p, 0, 800)), 1 - smooth(window(p, 2500, 3100)))
        val scratch = MatrixCanvas(c.surface)
        // Inside the halo the centrepiece is smaller, so the dark between them stays wide.
        val halo = m.flag("halo")
        m.emblem?.draw(scratch, c.center, c.center, m.num("size") * (if (halo) 0.68 else 1.0), EMBLEM)
        for (y in 0 until c.size) for (x in 0 until c.size) {
            if (hypot(x - c.center, y - c.center) <= (if (r < 12.5) r - 2.5 else r)) c.light(x, y, scratch.get(x, y)) // a dark ring inside the edge
        }
        if (r in 1.0..12.5) c.hoop(r, EMBLEM) // the iris's edge, as bright as the centrepiece
        // The open iris's edge becomes the halo, on the outline (a ring there would break up).
        if (halo && r >= 12.5) c.rim((110 + 60 * breathe(t, 900)).roundToInt())
    }

    val breathe = look(
        "breathe", "Breathe", "The centrepiece glows up and down slowly in one thin halo that widens with each breath",
        MomentSection.CENTRE,
        EffectParam("halo", "Halo", 0f, 1f, 0.6f, group = LOOK, unit = "%"),
        EffectParam("breath", "Breath", 1.5f, 6f, 2.6f, group = TIMING, unit = " s"),
        small = MomentLooksSmall::breathe, pass = { (breath(it) * 2) },
    ) { c, t, m ->
        val b = breathe(t, breath(m))
        val level = (70 + (EMBLEM - 70) * b).roundToInt()
        m.emblem?.draw(c, c.center, c.center, 0.75 + 0.05 * b, level)
        // One ring, breathing out and in with it. The stronger the halo, the more of the breath it stays for.
        val halo = m.num("halo")
        if (halo > 0) c.hoop(9.0 + 3 * b, (level * ((b - 0.8 + 1.5 * halo) * 3).coerceIn(0.0, 1.0)).roundToInt())
    }

    val heartbeat = look(
        "heartbeat", "Heartbeat", "A double beat, lub-dub, with echoes spreading out. For the people you love",
        MomentSection.CENTRE,
        EffectParam("bpm", "Beats a minute", 50f, 140f, 72f, 1f, group = TIMING),
        EffectParam.toggle("echo", "Echoes", true, LOOK),
        defaultCentre = Centre.HEART, small = MomentLooksSmall::heartbeat, pass = { (beat(it) * 4) },
    ) { c, t, m ->
        val period = beat(m)
        val p = (t % period).toDouble() / period
        fun bump(at: Double, width: Double) = exp(-((p - at) / width).pow(2))
        val k = 1 + 0.16 * bump(0.06, 0.05) + 0.1 * bump(0.3, 0.05)
        m.emblem?.draw(c, c.center, c.center, 0.85 * k, EMBLEM)
        if (m.flag("echo") && p in 0.08..0.8) {
            val e = ((p - 0.08) / 0.72).coerceIn(0.0, 1.0)
            c.hoop(9 + 3 * easeOut(e), (120 * (1 - e).pow(1.5)).roundToInt())
        }
    }

    val orbiters = look(
        "orbiters", "Orbiters", "Little moons circle the centrepiece on one orbit",
        MomentSection.CENTRE,
        EffectParam("moons", "Moons", 1f, 4f, 3f, 1f, group = SHAPE),
        EffectParam("turn", "Orbit speed", 0.1f, 1f, 0.35f, group = SHAPE, unit = "/s"),
        EffectParam.toggle("trails", "Trails", true, LOOK),
        small = MomentLooksSmall::orbiters, pass = { 3200 },
    ) { c, t, m ->
        m.emblem?.draw(c, c.center, c.center, 0.7, EMBLEM)
        val moons = m.num("moons").toInt()
        val turns = t / 1000.0 * m.num("turn")
        for (i in 0 until moons) {
            // All on one orbit, evenly apart: two orbits read as a doubled ring.
            val at = turns + i.toDouble() / moons
            if (m.flag("trails")) c.arcStroke(c.center, c.center, 10.0, at - 0.12, at, 230)
            val (x, y) = c.pointAt(10.0, at)
            c.disc(1.5, 230, x.roundToInt().toDouble(), y.roundToInt().toDouble())
        }
    }

    val sparkle = look(
        "sparkle", "Sparkle", "Twinkles come and go around the centrepiece",
        MomentSection.CENTRE,
        EffectParam("density", "Sparkles", 4f, 30f, 12f, 1f, group = SHAPE),
        EffectParam("twinkle", "Twinkle", 0.3f, 1.5f, 0.7f, group = TIMING, unit = " s"),
        small = MomentLooksSmall::sparkle, pass = { 3000 },
    ) { c, t, m ->
        m.emblem?.draw(c, c.center, c.center, 0.75, EMBLEM)
        val count = m.num("density").toInt()
        val life = (m.num("twinkle") * 1000).toLong()
        for (k in 0 until count) {
            // Each sparkle has its own offset; every life it moves to a new seeded spot.
            val offset = (hash01(k, 7) * life).toLong()
            val cycle = (t + offset) / life
            val p = ((t + offset) % life).toDouble() / life
            val a = 2 * PI * hash01(k, cycle.toInt())
            val r = (if (m.emblem != null) 7.5 else 2.0) + (11.6 - (if (m.emblem != null) 7.5 else 2.0)) * hash01(cycle.toInt(), k + 101)
            c.disc(0.6, (230 * sin(PI * p).pow(2)).roundToInt(), c.center + r * sin(a), c.center - r * cos(a))
        }
    }

    // ------------------------------------------------------------------ rings and edges

    val ripple = look(
        "ripple", "Ripple", "Rings spread out from the middle one at a time, slowing as they go",
        MomentSection.EDGES,
        EffectParam("rings", "Rings", 1f, 5f, 3f, 1f, group = SHAPE),
        EffectParam("width", "Ring width", 1f, 3f, 1f, group = SHAPE),
        small = MomentLooksSmall::ripple, defaultCentre = Centre.NONE, pass = { ripplePass(it.num("rings").toInt()) },
    ) { c, t, m ->
        val rings = m.num("rings").toInt()
        val period = ripplePass(rings)
        val p = t % period
        val from = if (m.emblem != null) 8.5 else 1.5
        if (m.emblem != null) {
            m.emblem.draw(c, c.center, c.center, 0.7, EMBLEM)
        } else {
            // A ping in the middle first, from the dot the last pass gathered (so it loops without a jump).
            val ping = window(p, 0, 350)
            if (ping < 1) c.disc(if (ping < 0.5) SEED + (2.2 - SEED) * sin(PI * ping) else 2.2 * sin(PI * ping), 255)
            // The next ping gathers as the rings fade: something stays lit for the Out to take away.
            val gather = window(p, period - 450, period)
            if (gather > 0) c.disc(SEED * smooth(gather), 255)
        }
        val k = ((p - RIPPLE_AT) / RIPPLE_MS).toInt()
        if (p < RIPPLE_AT || k >= rings) return@look
        // Each ring comes up gently: a wide ring at full at once would be a flash.
        val q = (p - RIPPLE_AT - k * RIPPLE_MS).toDouble() / RIPPLE_MS
        c.hoop(from + (12 - from) * easeOut(q), (255 * minOf(1.0, q / 0.25) * (1 - q).pow(1.2)).roundToInt(), m.num("width").toDouble())
    }

    val glow = look(
        "glow", "Glow", "The edge glows inward and fades, like a soft breath of light",
        MomentSection.EDGES,
        EffectParam("depth", "Depth", 1f, 4f, 3f, 1f, group = SHAPE),
        EffectParam.toggle("core", "Glowing core (no centrepiece)", true, LOOK),
        EffectParam("glow", "Glow", 0.8f, 3f, 1.3f, group = TIMING, unit = " s"),
        defaultCentre = Centre.NONE, small = MomentLooksSmall::glow, pass = { (it.num("glow") * 2000).toLong() },
    ) { c, t, m ->
        val period = (m.num("glow") * 1000).toLong()
        val v = sin(PI * (t % period) / period).pow(2)
        val depth = m.num("depth").toInt()
        // The glow fills inward ring by ring as it rises, and empties outward.
        for (k in 0 until depth) c.rim((255 * (v * depth - k).coerceIn(0.0, 1.0)).roundToInt(), k)
        if (m.emblem != null) m.emblem.draw(c, c.center, c.center, 0.8, (EMBLEM * (0.4 + 0.6 * v)).roundToInt())
        else if (m.flag("core")) c.disc(2.6, (170 * v).roundToInt())
    }

    val comet = look(
        "comet", "Comet", "Comets lap the edge, then the edge blooms",
        MomentSection.EDGES,
        EffectParam("comets", "Comets", 1f, 3f, 1f, 1f, group = SHAPE),
        EffectParam("tail", "Tail", 0.15f, 0.6f, 0.35f, group = SHAPE),
        EffectParam("laps", "Laps", 0.5f, 3f, 1.5f, 0.5f, group = SHAPE),
        EffectParam.toggle("bloom", "Bloom at the end", true, LOOK),
        defaultCentre = Centre.NONE, small = MomentLooksSmall::comet, pass = { lapMs(it) + 800 },
    ) { c, t, m ->
        val run = lapMs(m)
        val p = t % (run + 800)
        val q = window(p, 0, run)
        val comets = m.num("comets").toInt()
        if (q < 1) {
            for (k in 0 until comets) c.comet(11.0, m.num("laps") * smooth(q) + k.toDouble() / comets, m.num("tail").toDouble(), 255)
        }
        m.emblem?.draw(c, c.center, c.center, 0.8, EMBLEM)
        val bloom = window(p, run - 100, run + 700)
        if (m.flag("bloom") && bloom > 0) c.hoop(11.0, (255 * sin(PI * bloom)).roundToInt())
    }

    val radar = look(
        "radar", "Radar", "A beam sweeps round the centrepiece, leaving blips",
        MomentSection.EDGES,
        EffectParam("beams", "Beams", 1f, 3f, 1f, 1f, group = SHAPE),
        EffectParam("trail", "Trail", 0.1f, 0.5f, 0.25f, group = SHAPE),
        EffectParam.toggle("blips", "Blips", true, LOOK),
        small = MomentLooksSmall::radar, pass = { 3200 },
    ) { c, t, m ->
        val beams = m.num("beams").toInt()
        val turn = t / 1600.0
        val trail = m.num("trail").toDouble()
        val from = if (m.emblem != null) 7.0 else 1.0
        for (y in 0 until c.size) for (x in 0 until c.size) {
            val d = hypot(x - c.center, y - c.center)
            if (d < from || d > 12.4) continue
            val a = c.turnsAt(x, y)
            var best = 0.0
            for (b in 0 until beams) {
                val behind = wrap(turn + b.toDouble() / beams - a, 1.0)
                if (behind < trail) best = maxOf(best, (1 - behind / trail).pow(2))
            }
            if (best > 0) c.light(x, y, (170 * best).roundToInt())
        }
        if (m.flag("blips")) {
            for (k in 0 until 4) {
                val a = hash01(k, 3)
                val r = from + 1.5 + (11 - from - 1.5) * hash01(k, 9)
                val since = wrap(turn - a, 1.0) // turns since a beam passed
                if (since < 0.35) {
                    val (x, y) = c.pointAt(r, a)
                    c.disc(0.7, (240 * (1 - since / 0.35)).roundToInt(), x, y)
                }
            }
        }
        m.emblem?.draw(c, c.center, c.center, 0.8, EMBLEM)
    }

    val dots = look(
        "dots", "Dots", "Dots light in turn round the edge, like a loading circle",
        MomentSection.EDGES,
        EffectParam("count", "Dots", 6f, 16f, 10f, 1f, group = SHAPE),
        EffectParam("trail", "Trail", 1f, 6f, 3f, 1f, group = SHAPE),
        small = MomentLooksSmall::dots, pass = { 2400 },
    ) { c, t, m ->
        val count = m.num("count").toInt()
        val head = (t / 1200.0 * count).toInt()
        val trail = m.num("trail").toInt()
        for (i in 0 until count) {
            val behind = ((head - i) % count + count) % count
            val v = if (behind <= trail) 1 - behind / (trail + 1.0) else 0.0
            val (x, y) = c.pointAt(10.6, i.toDouble() / count)
            c.disc(1.0, if (v > 0) (40 + 200 * v).roundToInt() else m.shade(40), x, y) // unlit dots only when shaded
        }
        m.emblem?.draw(c, c.center, c.center, 0.8, EMBLEM)
    }

    val wave = look(
        "wave", "Wave", "A sound wave runs across the middle, swelling with each ring or tap",
        MomentSection.EDGES,
        EffectParam("waves", "Waves", 1f, 4f, 2f, 1f, group = SHAPE),
        EffectParam("height", "Height", 1f, 6f, 3.5f, group = SHAPE),
        defaultCentre = Centre.NONE, small = MomentLooksSmall::wave, pass = { 2600 },
    ) { c, t, m ->
        val waves = m.num("waves").toDouble()
        val amp = m.num("height") * (0.35 + 0.65 * m.pulse())
        val phase = t / 300.0
        val mid = if (m.emblem != null) 17.5 else c.center
        m.emblem?.draw(c, c.center, 7.0, 0.6, EMBLEM)
        for (x in 0 until c.size) {
            val edge = sin(PI * x / (c.size - 1)) // the wave tapers at the sides
            val y = mid + amp * edge * sin(2 * PI * waves * x / c.size - phase)
            for (row in (y - 1.5).toInt()..(y + 1.5).toInt() + 1) {
                val cover = (1.1 - abs(row - y)).coerceIn(0.0, 1.0)
                if (cover > 0) c.light(x, row, (230 * cover).roundToInt())
            }
        }
    }

    // ------------------------------------------------------------------ playful (their own file)

    val hourglass get() = PlayfulLooks.hourglass
    val vinyl get() = PlayfulLooks.vinyl

    /** Every look, in picker order. */
    val all: List<MomentLook> = listOf(
        orbit, card, scroll, initials, waterfall, typewriter, marquee, spotlight, rain,
        iris, breathe, heartbeat, orbiters, sparkle,
        ripple, glow, comet, radar, dots, wave,
        hourglass, vinyl,
    ).sortedBy { it.group.ordinal }

    /** A moment look, an event's own look ([OwnLooks]) or a library effect ([EffectLooks]) by its saved id. */
    fun byId(id: String): MomentLook? = all.firstOrNull { it.id == id } ?: OwnLooks.byId(id) ?: EffectLooks.byId(id)

    /** The look each kind starts with. */
    fun default(kind: MomentKind): MomentLook = if (kind == MomentKind.CALL) orbit else iris

    /** Looks saved by index before there were ids: notifications (Ripple, Glow, Comet, Icon, Scroll/Name, Orbit, Card, Initials, Waterfall). */
    val legacyNotify = listOf(ripple, glow, comet, iris, scroll, orbit, card, initials, waterfall)

    /** Call looks saved by index (Orbit, Card, Scroll, Initials, Waterfall, Ripple). */
    val legacyCall = listOf(orbit, card, scroll, initials, waterfall, ripple)

    // ------------------------------------------------------------------ helpers

    private const val RAIN_ROWS_PER_S = 12.0

    private fun size(m: MomentFrame) = m.num("size", 1f).toInt() + 1
    private fun gap(m: MomentFrame) = m.num("gap", 8f).toInt()
    private fun sweep(m: MomentFrame) = (m.num("sweep", 1.4f) * 1000).toLong()
    private fun breath(m: MomentFrame) = (m.num("breath", 2.6f) * 1000).toLong()
    private fun beat(m: MomentFrame) = (60_000 / m.num("bpm", 72f)).toLong()
    private fun lapMs(m: MomentFrame) = (m.num("laps", 1.5f) / 1.5 * 1700).toLong()

    /** One of Ripple's rings, from the middle to the edge: the next starts only once it has left. */
    internal const val RIPPLE_MS = 1050L
    internal const val RIPPLE_AT = 150L
    internal fun ripplePass(rings: Int) = RIPPLE_AT + RIPPLE_MS * rings + 400

    /** The dot Iris opens from and Ripple's ping starts from. */
    private const val SEED = 1.2

    internal fun look(
        id: String, title: String, description: String, section: MomentSection,
        vararg own: EffectParam,
        named: Boolean = false, centre: Boolean = true, defaultCentre: Centre = Centre.AUTO,
        small: SmallDraw? = null,
        pass: (MomentFrame) -> Long,
        draw: (MatrixCanvas, Long, MomentFrame) -> Unit,
    ): MomentLook = object : MomentLook(id, title, description, section, own.toList(), named, centre, defaultCentre) {
        override fun passMs(m: MomentFrame) = pass(m)
        override fun draw(canvas: MatrixCanvas, t: Long, m: MomentFrame) = draw(canvas, t, m)
        override fun drawSmall(canvas: MatrixCanvas, t: Long, m: MomentFrame) = small?.invoke(canvas, t, m) != null
    }
}

/** A look's drawing for a small matrix (13×13), in its own LEDs. */
internal typealias SmallDraw = (MatrixCanvas, Long, MomentFrame) -> Unit
