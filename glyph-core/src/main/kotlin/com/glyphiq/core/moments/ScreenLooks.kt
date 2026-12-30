package com.glyphiq.core.moments

import com.glyphiq.core.moments.OwnLooks.own
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.STAR_SPOTS
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.arcStroke
import com.glyphiq.core.render.area
import com.glyphiq.core.render.bell
import com.glyphiq.core.render.dot
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.eye
import com.glyphiq.core.render.moon
import com.glyphiq.core.render.outline
import com.glyphiq.core.render.outlined
import com.glyphiq.core.render.padlock
import com.glyphiq.core.render.pointOn
import com.glyphiq.core.render.power
import com.glyphiq.core.render.progressRing
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.soundWave
import com.glyphiq.core.render.spell
import com.glyphiq.core.render.stroke
import com.glyphiq.core.render.strokes
import com.glyphiq.core.render.sun
import com.glyphiq.core.render.turnsOf
import com.glyphiq.core.render.unit
import com.glyphiq.core.render.waveAt
import com.glyphiq.core.render.window
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.TrendKit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Screen lights' own looks: Unlock (opening, welcoming), Lock (closing, winding down) and Alarm
 * and timer (held: loops while it rings, insistent but calm). Drawn in units (`render/Sketch.kt`,
 * `render/Drawings.kt`); one brightness per part, shading through [MomentFrame.shade]. Glyphiq's
 * own designs. Ids are saved: never rename one.
 */
internal object ScreenLooks {
    private const val FULL = 255
    internal val WORDS = listOf("WAKE", "UP!", "RISE", "TIME")

    /** Half the closed curtains' seam, in LEDs. */
    private const val SEAM = 0.6

    // ------------------------------------------------------------------ shared motions

    /**
     * Camera-shutter blades: an aperture [open] (0 = shut, 1 = gone) with [n] blades turning as it
     * opens. The blades' edges and the aperture are lines; the blades themselves only shading.
     */
    private fun MatrixCanvas.shutter(open: Double, n: Int, m: MomentFrame) {
        val a = 11.5 * open
        val rot = open * 0.15
        fun blade(u: Double, v: Double): Boolean {
            val local = (wrap((turnsOf(u, v, 12.0, 12.0) - rot) * n, 1.0) - 0.5) * 2 * PI / n
            return hypot(u - 12, v - 12) * cos(local) > a
        }
        area(m.shade(70)) { u, v -> blade(u, v) }
        rim(FULL)
        if (a > 9) return // nearly gone: its lines would only double the rim
        outline(FULL) { u, v -> !blade(u, v) }
        val corner = (a / cos(PI / n)).coerceAtMost(11.5)
        for (i in 0 until n) {
            // Each blade's edge, from the aperture's corner to the rim; it shrinks away as the blades open.
            val at = rot + (i + 0.5) / n
            val (x0, y0) = pointOn(12.0, 12.0, corner, at)
            val (x1, y1) = pointOn(12.0, 12.0, 11.5, at + 0.12 * (1 - open))
            stroke(x0, y0, x1, y1, FULL)
        }
    }

    /** A sun at height [cy] over the horizon with [rays] rays [rayLength] long, slowly turning; the sea below shaded. */
    private fun MatrixCanvas.sunOverSea(cy: Double, rays: Int, rayLength: Double, t: Long, m: MomentFrame) {
        stroke(1.0, 17.0, 23.0, 17.0, FULL)
        sun(12.0, cy, 3.5, rays, rayLength, t / 12000.0, FULL, horizon = 16.5)
        area(m.shade(45)) { _, v -> v > 17.6 }
    }

    /** A screen of scan lines squashed to [h] (1 = whole, 0 = a line) and [w] wide (1 = whole, 0 = a dot). */
    private fun MatrixCanvas.screen(h: Double, w: Double) {
        if (h > 0.06) area(FULL) { u, v -> abs(v - 12) <= 11 * h && ((v - 12) / h).roundToInt() % 2 == 0 && hypot((u - 12), (v - 12) / h) <= 11.5 }
        else if (w > 0.05) stroke(12 - 11 * w, 12.0, 12 + 11 * w, 12.0, FULL)
    }

    /** The disc folded along its middle: the top half squashed to [top], the bottom to [bottom] (0..1). */
    private fun MatrixCanvas.folded(top: Double, bottom: Double, m: MomentFrame) {
        fun inside(u: Double, v: Double): Boolean {
            val k = if (v < 12) top else bottom
            if (k <= 0.02) return false
            val y = 12 + (v - 12) / k
            return hypot(u - 12, y - 12) <= 10.5
        }
        outlined(m.shade(60)) { u, v -> inside(u, v) }
        val w = 10.5 * (0.3 + 0.7 * maxOf(top, bottom))
        stroke(12 - w, 12.0, 12 + w, 12.0, FULL)
    }

    // ------------------------------------------------------------------ unlock

    val shutterOpen = own(
        "unlock-shutter", "Shutter", "Camera blades twist open from the middle", MomentSection.UNLOCK, 1800,
        LookParams.BLADES,
        small = ScreenLooksSmall::shutterOpen,
    ) { c, t, m -> c.shutter(easeOut(window(t, 200, 1400)), m.num("blades", 6f).toInt(), m) }

    val padlockOpen = own(
        "unlock-padlock", "Padlock", "The shackle pops up and swings open", MomentSection.UNLOCK, 2000,
        LookParams.KEYHOLE,
        small = ScreenLooksSmall::padlockOpen,
    ) { c, t, m ->
        c.padlock(11.0, 2.2 * easeOut(window(t, 300, 700)), smooth(window(t, 700, 1300)), FULL, m.flag("keyhole"))
        c.rim(m.shade(70))
    }

    val keyhole = own(
        "keyhole", "Keyhole", "A key turns in the keyhole and light floods out of it", MomentSection.UNLOCK, 2200,
        EffectParam.toggle("flood", "Light floods out", true, LOOK),
        small = ScreenLooksSmall::keyhole,
    ) { c, t, m ->
        val turn = smooth(window(t, 300, 900)) * 0.25
        val flood = if (m.flag("flood")) easeOut(window(t, 1000, 1900)) * 12 else 0.0
        fun hole(u: Double, v: Double) = hypot(u - 12, v - 9) <= 3.5 || (v in 9.0..17.0 && abs(u - 12) <= 1 + (v - 11) * 0.34)
        // The key is a dark slot turning in the lit keyhole.
        val (kx, ky) = pointOn(12.0, 9.0, 2.0, turn)
        c.area(m.shade(60)) { u, v -> hole(u, v) }
        c.area(FULL) { u, v -> hole(u, v) && PathShape.toSegment(u, v, 24 - kx, 18 - ky, kx, ky) > 0.56 }
        if (flood > 9) c.arcStroke(12.0, 12.0, flood, 0.0, 1.0, FULL)
    }

    val sunrise = own(
        "sunrise", "Sunrise", "The sun climbs over the horizon and fans out its rays", MomentSection.UNLOCK, 2400,
        LookParams.RAYS,
        small = ScreenLooksSmall::sunrise,
    ) { c, t, m ->
        val rise = easeOut(window(t, 0, 1400))
        val cy = 20 - 9 * rise
        c.sunOverSea(cy, m.num("rays", 8f).toInt(), 2.5 * smooth(window(t, 900, 1700)), t, m)
    }

    /** The flower as it opens, whole drawings: a bud, then three, five and seven petals. */
    private val LOTUS by lazy { listOf(
        TrendKit.half("""
            ............#
            ...........##
            ...........##
            ..........###
            ..........###
            .........####
            .........####
            .........####
            .........####
            ........#.###
            ........#.###
            ........##.##
            ........##.##
            ........###.#
            .........##.#
            ........##...
            ........#####"""),
        TrendKit.half("""
            ............#
            ...........##
            ...........##
            ......#...###
            .....###..###
            .....###.####
            .....###.####
            .....###.####
            .....###.####
            .....####.###
            ......###.###
            ......####.##
            .......###.##
            ........###.#
            .........##.#
            ......####...
            ........#####"""),
        TrendKit.half("""
            ............#
            ...........##
            ...........##
            ......#...###
            .....###..###
            .....###.####
            .....###.####
            .#...###.####
            .##..###.####
            .###.####.###
            .####.###.###
            ..###.####.##
            ..####.###.##
            ...####.###.#
            ....####.##.#
            ......####...
            ........#####"""),
        TrendKit.half("""
            ............#
            ...........##
            ...........##
            ......#...###
            .....###..###
            .....###.####
            .....###.####
            .#...###.####
            .##..###.####
            .###.####.###
            .####.###.###
            ..###.####.##
            ..####.###.##
            ...####.###.#
            ....####.##.#
            .##...####...
            ..###...#####
            ....###......"""),
    ) }

    val lotus = own(
        "lotus", "Lotus", "Petals fan open from the bottom like a lotus waking", MomentSection.UNLOCK, 2200,
        EffectParam("petals", "Petals", 3f, 7f, 5f, 2f),
        small = ScreenLooksSmall::lotus,
    ) { c, t, m ->
        val open = minOf((m.num("petals", 5f).toInt() - 1) / 2, (t / 450).toInt()).coerceIn(LOTUS.indices)
        // New petals come up in a shade first.
        val fresh = open > 0 && t < open * 450 + 130
        LOTUS[open].forEachIndexed { y, row -> row.forEachIndexed { x, ch ->
            if (ch == '#') c.dot(x.toDouble(), y + 5.0, 0.5, if (fresh && LOTUS[open - 1].getOrNull(y)?.get(x) != '#') m.shade(110) else FULL)
        } }
    }

    val curtainOpen = own(
        "curtain-open", "Curtain", "Two curtains draw apart onto a bright ring", MomentSection.UNLOCK, 2000,
        EffectParam.choice("direction", "Opens", listOf("Sideways", "Up and down"), 0, LOOK),
        small = ScreenLooksSmall::curtainOpen,
    ) { c, t, m ->
        // The seam shows while closed, so opening moves its edges rather than lighting new ones at once.
        val gap = SEAM + (12.5 - SEAM) * easeOut(window(t, 300, 1400))
        val upDown = m.num("direction") >= 0.5f
        fun cloth(u: Double, v: Double) = abs(if (upDown) v - 12 else u - 12) >= gap
        c.outlined(m.shade(70)) { u, v -> cloth(u, v) }
        c.dot(12.0, 12.0, 1.5 * smooth(window(t, 900, 1600)), FULL)
        c.rim(FULL)
    }

    val boot = own(
        "boot", "Boot", "Dots switch on along a spiral, then a ring closes round them", MomentSection.UNLOCK, 2200,
        EffectParam("dots", "Dots", 12f, 40f, 24f, 1f),
        small = ScreenLooksSmall::boot,
    ) { c, t, m ->
        val n = m.num("dots", 24f).toInt()
        for (i in 0 until n) {
            val at = 100L + i * 1200L / n
            if (t < at) continue
            val (x, y) = pointOn(12.0, 12.0, 1.0 + 9.0 * i / n, i * 0.38196)
            c.dot(x, y, 0.5, FULL)
        }
        c.arcStroke(12.0, 12.0, 11.0, 0.0, easeOut(window(t, 1300, 1900)), FULL)
        c.rim(m.shade(60))
    }

    val waveHello = own(
        "wave-hello", "Wave hello", "A hand waves hello", MomentSection.UNLOCK, 2200,
        EffectParam("waves", "Waves", 1f, 3f, 2f, 1f),
        small = ScreenLooksSmall::waveHello,
    ) { c, t, m ->
        val waves = m.num("waves", 2f)
        val q = window(t, 200, 1800)
        val a = 0.35 * sin(2 * PI * waves * q) * (1 - q * 0.3)
        val s = sin(a); val co = cos(a)
        fun hand(u: Double, v: Double): Boolean {
            val x = co * (u - 12) + s * (v - 19)
            val y = -s * (u - 12) + co * (v - 19)
            val palm = abs(x) <= 3.2 && y in -8.0..-2.0
            val fingers = (0 until 4).any { k -> abs(x - (-2.4 + k * 1.6)) <= 0.6 && y in -12.5 + abs(k - 1.5) * 0.8..-7.5 }
            val thumb = abs(x - 4.2 + (y + 4) * 0.6) <= 0.6 && y in -6.5..-3.0
            val wrist = abs(x) <= 2.2 && y in -2.0..0.5
            return palm || fingers || thumb || wrist
        }
        c.outlined(m.shade(60)) { u, v -> hand(u, v) }
    }

    val wakeEye = own(
        "wake-eye", "Waking eye", "An eye opens, looks around and blinks", MomentSection.UNLOCK, 2400,
        EffectParam.toggle("blink", "Blink", true, LOOK),
        small = ScreenLooksSmall::wakeEye,
    ) { c, t, m ->
        var open = easeOut(window(t, 100, 800))
        if (m.flag("blink") && t in 1700..1950) open *= abs(cos(PI * (t - 1700) / 250.0))
        val look = sin(2 * PI * window(t, 800, 1700)) * 0.8
        c.eye(12.0, 12.0, 9.0, open, look, FULL)
        c.rim(m.shade(60))
    }

    val powerOn = own(
        "power-on", "Power on", "A ring closes in from the edge and becomes the power symbol", MomentSection.UNLOCK, 2000,
        LookParams.RING,
        small = ScreenLooksSmall::powerOn,
    ) { c, t, m ->
        // The one ring there is becomes the symbol's own; without it the symbol draws itself.
        val ring = m.flag("ring")
        val r = if (ring) 12 - (12 - POWER_R) * smooth(window(t, 150, 950)) else POWER_R
        if (r > POWER_R) c.arcStroke(12.0, 12.0, r, 0.0, 1.0, FULL)
        else c.power(12.0, 12.0, POWER_R, if (ring) 1.0 else easeOut(window(t, 100, 800)), easeOut(if (ring) window(t, 950, 1350) else window(t, 600, 1000)), FULL)
        c.area(m.shade(40)) { u, v -> hypot(u - 12, v - 12) <= 4.2 }
    }

    // ------------------------------------------------------------------ lock

    val shutterClose = own(
        "lock-shutter", "Shutter", "Camera blades twist shut over the middle", MomentSection.LOCK, 1600,
        LookParams.BLADES,
        small = ScreenLooksSmall::shutterClose,
    ) { c, t, m -> c.shutter(1 - easeOut(window(t, 100, 1000)), m.num("blades", 6f).toInt(), m) }

    val padlockSnap = own(
        "lock-padlock", "Padlock", "The open shackle swings round and snaps shut", MomentSection.LOCK, 1800,
        LookParams.KEYHOLE,
        small = ScreenLooksSmall::padlockSnap,
    ) { c, t, m ->
        val shut = smooth(window(t, 200, 800))
        val snap = easeOut(window(t, 800, 1000))
        val jolt = if (t in 1000..1150) 0.5 * sin(PI * (t - 1000) / 150.0) else 0.0
        c.padlock(11.0 + jolt, 2.2 * (1 - snap), 1 - shut, FULL, m.flag("keyhole"))
        c.rim(m.shade(70))
    }

    val sunset = own(
        "sunset", "Sunset", "The sun slips under the horizon and the stars come out", MomentSection.LOCK, 2400,
        LookParams.STARS,
        small = ScreenLooksSmall::sunset,
    ) { c, t, m ->
        val cy = 10 + 11 * smooth(window(t, 0, 1500))
        c.sunOverSea(cy, 0, 0.0, t, m)
        if (m.flag("stars")) STAR_SPOTS.forEachIndexed { i, (x, y) -> if (t > 1200 + i * 120L) c.dot(x, y, 0.4, FULL) }
    }

    val tvOff = own(
        "tv-off", "TV off", "The picture squashes into a line, then a dot, like an old TV", MomentSection.LOCK, 1600,
        EffectParam.toggle("dot", "Last dot", true, LOOK),
        small = ScreenLooksSmall::tvOff,
    ) { c, t, m ->
        val h = 1 - smooth(window(t, 250, 700))
        val w = 1 - smooth(window(t, 700, 1000))
        c.screen(h, w)
        if (m.flag("dot") && t >= 950) c.dot(12.0, 12.0, 1.2, FULL)
        c.rim(m.shade(60))
    }

    val goodnight = own(
        "goodnight", "Goodnight", "A crescent moon while the stars go out one by one", MomentSection.LOCK, 2400,
        EffectParam("stars", "Stars", 3f, 8f, 6f, 1f),
        small = ScreenLooksSmall::goodnight,
    ) { c, t, m ->
        c.moon(10.0, 12.0, 6.0, 3.2, FULL)
        c.area(m.shade(60)) { u, v -> hypot(u - 10, v - 12) <= 6 }
        val n = m.num("stars", 6f).toInt()
        for (i in 0 until n) {
            val (x, y) = STAR_SPOTS[i % STAR_SPOTS.size]
            if (t < 900 + i * 220L) c.dot(x, y, 0.45, FULL)
        }
    }

    val sleepyEye = own(
        "sleepy-eye", "Sleepy eye", "An eye grows heavy and closes, then z's drift up", MomentSection.LOCK, 2400,
        LookParams.ZZZ,
        small = ScreenLooksSmall::sleepyEye,
    ) { c, t, m ->
        val open = 1 - smooth(window(t, 200, 1300)) + 0.25 * sin(PI * window(t, 500, 800))
        c.eye(12.0, 13.0, 9.0, open.coerceIn(0.0, 1.0), 0.0, FULL)
        if (m.flag("zzz") && t > 1300) for (i in 0 until 2) {
            val q = ((t - 1300 + i * 500) % 1000) / 1000.0
            c.text("Z", (c.unit * (15 + 3 * q)).roundToInt(), (c.unit * (8 - 5 * q)).roundToInt(), (FULL * sin(PI * q)).roundToInt())
        }
        c.rim(m.shade(60))
    }

    val spiralIn = own(
        "spiral-in", "Spiral in", "Dots swirl into the middle and vanish", MomentSection.LOCK, 1800,
        EffectParam("arms", "Arms", 1f, 4f, 3f, 1f),
        small = ScreenLooksSmall::spiralIn,
    ) { c, t, m ->
        val arms = m.num("arms", 3f).toInt()
        for (a in 0 until arms) for (k in 0 until 5) {
            val q = window(t, k * 120L, 900L + k * 120L)
            if (q >= 1) continue
            val r = 1.5 + 9.5 * (1 - easeOut(q))
            val (x, y) = pointOn(12.0, 12.0, r, a.toDouble() / arms + k * 0.04 + q * 0.6)
            c.dot(x, y, 0.5 + 0.3 * (1 - q), FULL)
        }
        if (t in 700..1700) c.dot(12.0, 12.0, 0.5, FULL) // one dot is left, then it goes out too; any wider it was a plus
        c.rim(m.shade(60))
    }

    val fold = own(
        "fold", "Fold", "The circle folds in half, then in half again, and is gone", MomentSection.LOCK, 1800,
        EffectParam.toggle("crease", "Crease first", true, LOOK).onBigOnly(),
        small = ScreenLooksSmall::fold,
    ) { c, t, m ->
        val start = if (m.flag("crease")) 350L else 0L
        c.folded(1 - smooth(window(t, start, start + 500)), 1 - smooth(window(t, start + 500, start + 1000)), m)
    }

    val shield = own(
        "shield", "Shield", "A shield draws itself and a check mark seals it", MomentSection.LOCK, 2000,
        EffectParam.toggle("check", "Check mark", true, LOOK),
        small = ScreenLooksSmall::shield,
    ) { c, t, m ->
        fun inside(u: Double, v: Double) = v in 4.0..20.0 && abs(u - 12) <= if (v < 12) 7.0 else 7.0 * (1 - ((v - 12) / 8.0).pow(1.6))
        val reveal = easeOut(window(t, 0, 900))
        c.outline(FULL) { u, v -> inside(u, v) && v <= 4 + 17 * reveal }
        c.area(m.shade(60)) { u, v -> inside(u, v) }
        if (m.flag("check")) {
            val q = window(t, 900, 1400)
            if (q > 0) c.strokes(listOf(8.5 to 12.0, 11.0 to 14.5, 11.0 + 4.5 * q to 14.5 - 5.5 * q), FULL, 1.2)
        }
    }

    val powerDown = own(
        "power-down", "Power down", "The power symbol's line sinks away, its ring opens out to the edge and is gone", MomentSection.LOCK, 1800,
        LookParams.RING,
        small = ScreenLooksSmall::powerDown,
    ) { c, t, m ->
        // The ring that leaves is the symbol's own; without it the symbol unwinds.
        val ring = m.flag("ring")
        val out = if (ring) smooth(window(t, 650, 1350)) else 0.0
        if (out > 0) c.arcStroke(12.0, 12.0, POWER_R + (12 - POWER_R) * out, 0.0, 1.0, (FULL * (1 - window(t, 1200, 1400))).roundToInt())
        else c.power(12.0, 12.0, POWER_R, if (ring) 1.0 else 1 - smooth(window(t, 300, 1100)), 1 - smooth(if (ring) window(t, 250, 650) else window(t, 900, 1300)), FULL)
        if (t >= if (ring) 650 else 1150) c.dot(12.0, 12.0, 1.5, FULL)
        c.area(m.shade(40)) { u, v -> hypot(u - 12, v - 12) <= 4.2 }
    }

    // ------------------------------------------------------------------ alarm and timer (held: loops)

    val bellSwing = own(
        "bell-swing", "Bell", "A bell swings to and fro, sound waves rippling off each side", MomentSection.ALARM, 1200,
        LookParams.SOUND_WAVES,
        small = AlarmLooksSmall::bell,
    ) { c, t, m ->
        val phase = sin(2 * PI * t / 1200.0)
        c.bell(12.0, 4.0, 0.4 * phase, FULL, -0.25 * phase)
        if (m.flag("waves")) {
            if (abs(phase) > 0.6) c.soundWave(12.0, 10.0, 11.0, FULL, right = phase > 0, left = phase <= 0)
        }
        c.rim(m.shade(60))
    }

    val alarmClock = own(
        "alarm-clock", "Alarm clock", "A twin-bell clock rattles on the spot", MomentSection.ALARM, 1000,
        EffectParam("rattle", "Rattle", 0f, 1f, 0.6f, unit = "%"),
        small = AlarmLooksSmall::alarmClock,
    ) { c, t, m ->
        val k = m.num("rattle", 0.6f)
        val dx = k * 0.9 * (if ((t / 60) % 2 == 0L) 1 else -1)
        val cx = 12 + dx
        c.arcStroke(cx, 13.0, 6.5, 0.0, 1.0, FULL)
        c.area(FULL) { u, v -> hypot(u - (cx - 5), v - 6) <= 2.3 && v < 6.8 || hypot(u - (cx + 5), v - 6) <= 2.3 && v < 6.8 }
        c.stroke(cx, 13.0, cx, 9.0, FULL)
        c.stroke(cx, 13.0, cx + 3, 14.5, FULL)
        c.stroke(cx - 4, 19.0, cx - 5.5, 21.0, FULL); c.stroke(cx + 4, 19.0, cx + 5.5, 21.0, FULL)
        c.area(m.shade(50)) { u, v -> hypot(u - cx, v - 13) <= 5.5 }
    }

    val beacon = own(
        "beacon", "Beacon", "A siren light turns, its beam sweeping round", MomentSection.ALARM, 1400,
        EffectParam("beams", "Beams", 1f, 2f, 1f, 1f),
        small = AlarmLooksSmall::beacon,
    ) { c, t, m ->
        val beams = m.num("beams", 1f).toInt()
        val turn = t / 1400.0
        // A dome on a base, the lamp inside it shaded.
        fun dome(u: Double, v: Double) = hypot(u - 12, v - 15) <= 4.2 && v <= 15
        c.outlined(m.shade(60)) { u, v -> dome(u, v) }
        c.area(FULL) { u, v -> abs(u - 12) <= 5.5 && v in 15.5..17.5 }
        // Each beam: two thin lines from the dome out to the edge, never down through the base.
        for (b in 0 until beams) {
            val at = turn + b.toDouble() / beams
            for (side in listOf(-0.03, 0.03)) {
                val (x0, y0) = pointOn(12.0, 15.0, 5.2, at + side * 0.4)
                val (x1, y1) = pointOn(12.0, 15.0, 13.0, at + side)
                if (y0 < 15) c.stroke(x0, y0, x1, y1, FULL)
            }
        }
        c.rim(m.shade(60))
    }

    val wakeSun = own(
        "wake-sun", "Slow sunrise", "A sun rises slowly over and over, its rays brightening", MomentSection.ALARM, 4000,
        LookParams.RAYS,
        small = AlarmLooksSmall::wakeSun,
    ) { c, t, m ->
        val q = (t % 4000) / 4000.0
        val cy = 20 - 10 * smooth(q * 1.4)
        c.sunOverSea(cy, m.num("rays", 8f).toInt(), 2.5 * smooth((q - 0.4) / 0.4), t, m)
    }

    val timerSweep = own(
        "timer-sweep", "Timer", "A hand sweeps round the dial, the ring filling behind it", MomentSection.ALARM, 2000,
        EffectParam.toggle("ticks", "Hour marks", true, LOOK),
        small = AlarmLooksSmall::timer,
    ) { c, t, m ->
        val q = (t % 2000) / 2000.0
        c.progressRing(q, FULL, m.shade(60))
        val (x, y) = pointOn(12.0, 12.0, 8.0, q)
        c.stroke(12.0, 12.0, x, y, FULL, 1.1)
        c.dot(12.0, 12.0, 1.0, FULL)
        if (m.flag("ticks")) for (k in 0 until 12 step 3) {
            val (ax, ay) = pointOn(12.0, 12.0, 8.3, k / 12.0)
            c.dot(ax, ay, 0.5, FULL)
        }
    }

    val kitchenTimer = own(
        "kitchen-timer", "Kitchen timer", "A dial ticks round step by step", MomentSection.ALARM, 2400,
        EffectParam("steps", "Steps", 4f, 12f, 8f, 1f),
        small = AlarmLooksSmall::kitchenTimer,
    ) { c, t, m ->
        val n = m.num("steps", 8f).toInt()
        val step = (t % 2400) * n / 2400
        val at = step.toDouble() / n
        for (k in 0 until n) {
            val (x, y) = pointOn(12.0, 12.0, 11.0, k.toDouble() / n)
            c.dot(x.roundToInt().toDouble(), y.roundToInt().toDouble(), 0.5, if (k <= step) FULL else m.shade(80))
        }
        // The knob, solid, a dark notch where it points: a ring in the ring of dots would be a double halo.
        val (px, py) = pointOn(12.0, 12.0, 6.5, at)
        c.area(FULL) { u, v -> hypot(u - 12, v - 12) <= 7.5 && PathShape.toSegment(u, v, 12.0, 12.0, px, py) > 0.8 }
    }

    /** Edge pulse, each second: how far inward its one ring has run (0..1), and how bright it is. */
    internal fun inward(t: Long) = smooth(window(t % 1000, 250, 850))
    internal fun edgeGlow(t: Long) = minOf(window(t % 1000, 0, 200), 1 - window(t % 1000, 800, 1000))

    val edgePulse = own(
        "edge-pulse", "Edge pulse", "The edge lights up and one ring runs inward from it, every second", MomentSection.ALARM, 1000,
        EffectParam("rings", "Rings", 1f, 3f, 3f, 1f),
        small = AlarmLooksSmall::edgePulse,
    ) { c, t, m ->
        val n = m.num("rings", 3f).toInt()
        c.hoop(12 - 4 * (n - 1) * inward(t), (FULL * edgeGlow(t)).roundToInt())
        c.area(m.shade(40)) { u, v -> hypot(u - 12, v - 12) <= 12 - n * 3 }
    }

    val bouncingWord = own(
        "bouncing-word", "Bouncing word", "Its letters hop one after another", MomentSection.ALARM, 1600,
        EffectParam.choice("word", "Word", WORDS, 0, LOOK),
        small = AlarmLooksSmall::word,
    ) { c, t, m ->
        val word = WORDS[m.num("word").toInt().coerceIn(0, WORDS.size - 1)]
        c.spell(word, FULL) { i ->
            val hop = abs(sin(PI * ((t % 1600) / 1600.0 * word.length - i).coerceIn(0.0, 1.0)))
            0 to (c.unit * (10 - 3 * hop)).roundToInt()
        }
        c.stroke(4.0, 16.5, 20.0, 16.5, m.shade(70))
    }

    val soundWaves = own(
        "sound-waves", "Sound waves", "A bell in the middle sends waves out to both sides, one after another", MomentSection.ALARM, 1200,
        EffectParam("waves", "Waves", 2f, 4f, 3f, 1f),
        small = AlarmLooksSmall::soundWaves,
    ) { c, t, m ->
        c.bell(12.0, 6.0, 0.0, FULL, size = 0.8)
        val n = m.num("waves", 3f).toInt()
        c.soundWave(12.0, 12.0, 7.5 + 5 * waveAt(t, WAVES_MS / n, 0, 1), FULL)
        c.rim(m.shade(60))
    }

    val raysBurst = own(
        "rays-burst", "Wake-up burst", "A sun whose rays burst out on every beat", MomentSection.ALARM, 1200,
        LookParams.RAYS,
        small = AlarmLooksSmall::burst,
    ) { c, t, m ->
        val q = (t % 600) / 600.0
        c.dot(12.0, 12.0, 3.2, FULL)
        val n = m.num("rays", 8f).toInt()
        for (i in 0 until n) {
            val r0 = 4.5 + 4 * easeOut(q)
            val (ax, ay) = pointOn(12.0, 12.0, r0, i.toDouble() / n)
            val (bx, by) = pointOn(12.0, 12.0, r0 + 2.2, i.toDouble() / n)
            c.stroke(ax, ay, bx, by, (FULL * (1 - q * 0.6)).roundToInt())
        }
        c.rim(m.shade(60))
    }

    /** The power symbol's radius. */
    private const val POWER_R = 7.0

    /** Sound waves: a wave takes this long over the number of Waves. */
    internal const val WAVES_MS = 2400L

    val unlock = listOf(shutterOpen, padlockOpen, keyhole, sunrise, lotus, curtainOpen, boot, waveHello, wakeEye, powerOn)
    val lock = listOf(shutterClose, padlockSnap, sunset, tvOff, goodnight, sleepyEye, spiralIn, fold, shield, powerDown)
    val alarm = listOf(bellSwing, alarmClock, beacon, wakeSun, timerSweep, kitchenTimer, edgePulse, bouncingWord, soundWaves, raysBurst)
}
