package com.glyphiq.core.moments

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arcStroke
import com.glyphiq.core.render.area
import com.glyphiq.core.render.dot
import com.glyphiq.core.render.outline
import com.glyphiq.core.render.outlined
import com.glyphiq.core.render.pointOn
import com.glyphiq.core.render.progressRing
import com.glyphiq.core.render.stroke
import com.glyphiq.core.render.strokes
import com.glyphiq.core.render.unit
import com.glyphiq.core.render.waveAt
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * In a call's own looks: held for the whole call, which can be long, so they are quiet: slow,
 * even motion, nothing that pops. Drawn in units (`render/Sketch.kt`); one brightness per part,
 * shading through [MomentFrame.shade]. Glyphiq's own designs. Ids are saved: never rename one.
 */
internal object CallLooks {
    private const val FULL = 255

    private fun own(id: String, title: String, description: String, vararg params: EffectParam, small: SmallDraw, draw: (MatrixCanvas, Long, MomentFrame) -> Unit) =
        OwnLooks.own(id, title, description, MomentSection.IN_CALL, 4000, *params, small = small, draw = draw)

    /** Gently up and down, 0..1, once every [ms]. */
    private fun sway(t: Long, ms: Double, phase: Double = 0.0) = 0.5 + 0.5 * sin(2 * PI * t / ms + phase)

    private fun MatrixCanvas.receiver(cx: Double, cy: Double, scale: Double) =
        Centrepieces.draw(this, Centre.RECEIVER, null, cx * unit, cy * unit, scale, 0.0, FULL)

    val timer = own(
        "call-timer", "Call timer", "The edge fills round as the call goes on, a dot for each full round",
        EffectParam.choice("round", "One round", listOf("10 s", "30 s", "1 min"), 2, LOOK),
        EffectParam.toggle("hand", "Hand", true, LOOK),
        small = CallLooksSmall::timer,
    ) { c, t, m ->
        val ms = listOf(10_000L, 30_000L, 60_000L)[m.num("round", 2f).toInt().coerceIn(0, 2)]
        val q = (t % ms).toDouble() / ms
        c.progressRing(q, FULL, m.shade(60))
        if (m.flag("hand")) {
            val (x, y) = pointOn(12.0, 12.0, 7.5, q)
            c.stroke(12.0, 12.0, x, y, FULL)
        }
        // Full rounds, up to twelve, as a ring of dots inside.
        val rounds = (t / ms).toInt().coerceAtMost(12)
        for (i in 0 until rounds) {
            val (x, y) = pointOn(12.0, 12.0, 9.0, i / 12.0)
            c.dot(x, y, 0.5, FULL)
        }
        c.dot(12.0, 12.0, 1.0, FULL)
    }

    val chat = own(
        "call-chat", "Chat", "Two speech bubbles taking turns to swell",
        EffectParam.toggle("dots", "Dots inside", true, LOOK),
        small = CallLooksSmall::chat,
    ) { c, t, m ->
        for (side in 0..1) {
            val s = sway(t, 3000.0, side * PI)
            val cx = if (side == 0) 9.0 else 15.0
            val cy = if (side == 0) 8.0 else 16.5
            val rx = 5.0 + 0.8 * s
            val ry = 3.0 + 0.5 * s
            val tail = if (side == 0) -1 else 1
            fun bubble(u: Double, v: Double) = hypot((u - cx) / rx, (v - cy) / ry) <= 1 ||
                (abs(u - (cx + tail * 2.5) - tail * (v - cy - ry) * 0.6) <= 0.9 && (v - cy - ry) * 1.0 in -0.5..1.8)
            c.outlined(m.shade(50)) { u, v -> bubble(u, v) }
            if (m.flag("dots") && s > 0.5) for (k in -1..1) c.dot(cx + k * 2.0, cy, 0.5, FULL)
        }
    }

    val handset = own(
        "call-handset", "Handset", "A receiver with sound waves flowing gently out of it",
        EffectParam("waves", "Waves", 1f, 3f, 2f, 1f),
        small = CallLooksSmall::handset,
    ) { c, t, m ->
        c.receiver(12.0, 13.0, 0.9)
        val n = m.num("waves", 2f).toInt()
        for (k in 0 until n) {
            val r = 7.5 + waveAt(t, 3000, k, n) * 3.5
            c.arcStroke(12.0, 12.0, r, 0.05, 0.2, FULL)
            c.arcStroke(12.0, 12.0, r, 0.55, 0.7, FULL)
        }
        c.rim(m.shade(60))
    }

    val voice = own(
        "call-voice", "Voice line", "A soft wave across the middle, like a voice speaking",
        EffectParam("height", "Height", 2f, 6f, 4f, 1f),
        small = CallLooksSmall::voice,
    ) { c, t, m ->
        val h = m.num("height", 4f).toDouble()
        val pts = (0..24).map { x ->
            val env = sin(PI * x / 24)
            x.toDouble() to 12 + h * env * (0.6 * sin(x * 0.7 - t * 0.004) + 0.4 * sin(x * 1.3 + t * 0.0027)) * sway(t, 4000.0)
        }
        c.strokes(pts, FULL)
        c.stroke(1.0, 12.0, 23.0, 12.0, m.shade(60))
    }

    val duet = own(
        "call-duet", "Duet", "Two dots circling each other, as two voices do",
        EffectParam("apart", "Distance", 3f, 8f, 5f, 1f),
        EffectParam.toggle("trail", "Trails", true, LOOK),
        small = CallLooksSmall::duet,
    ) { c, t, m ->
        val r = m.num("apart", 5f).toDouble()
        val a = t / 5000.0
        for (k in 0..1) {
            val (x, y) = pointOn(12.0, 12.0, r, a + k * 0.5)
            c.dot(x, y, 1.4, FULL)
            if (m.flag("trail")) c.arcStroke(12.0, 12.0, r, a + k * 0.5 - 0.12, a + k * 0.5 - 0.02, FULL)
        }
        c.arcStroke(12.0, 12.0, r, 0.0, 1.0, m.shade(50))
    }

    val tinCans = own(
        "call-string", "Tin cans", "Two tin cans joined by a string that hums as you talk",
        EffectParam("hum", "Hum", 0f, 1f, 0.5f, group = LOOK, unit = "%"),
        small = CallLooksSmall::tinCans,
    ) { c, t, m ->
        for (cx in listOf(4.5, 19.5)) {
            c.outlined(m.shade(50)) { u, v -> abs(u - cx) <= 2.5 && v in 9.0..15.0 }
        }
        val k = m.num("hum", 0.5f) * 1.5
        val pts = (7..17).map { x -> x.toDouble() to 12 + k * sin(PI * (x - 7) / 10) * sin(t * 0.006 + x * 0.4) }
        c.strokes(pts, FULL)
    }

    val onAir = own(
        "call-on-air", "On air", "ON AIR, its frame glowing slowly brighter and dimmer",
        EffectParam.toggle("frame", "Frame", true, LOOK),
        small = CallLooksSmall::onAir,
    ) { c, t, m ->
        c.textCentered("ON", (c.unit * 7).roundToInt())
        c.textCentered("AIR", (c.unit * 13).roundToInt())
        val r = 7.0 + 2.0 * sway(t, 3000.0)
        if (m.flag("frame")) c.outline(FULL) { u, v -> abs(u - 12) <= r && abs(v - 12) <= r && hypot(u - 12, v - 12) <= 11.5 }
        c.area(m.shade(50)) { u, v -> abs(u - 12) <= 6 && abs(v - 12) <= 6 }
    }

    val signal = own(
        "call-signal", "Signal", "Signal bars filling up one by one, over and over",
        EffectParam("bars", "Bars", 3f, 5f, 4f, 1f),
        small = CallLooksSmall::signal,
    ) { c, t, m ->
        val n = m.num("bars", 4f).toInt()
        val lit = 1 + ((t % 3200) * n / 3200).toInt()
        val w = 14.0 / n
        for (i in 0 until n) {
            val x0 = 5.0 + i * w
            val h = 3 + (i + 1) * 10.0 / n
            val on = i < lit
            c.area(if (on) FULL else m.shade(70)) { u, v -> u in x0..x0 + w - 1.2 && v in 18.5 - h..18.5 }
        }
    }

    val satellite = own(
        "call-satellite", "Satellite", "A satellite circling the globe, carrying your call",
        EffectParam("orbits", "Satellites", 1f, 2f, 1f, 1f),
        small = CallLooksSmall::satellite,
    ) { c, t, m ->
        c.outlined(m.shade(60)) { u, v -> hypot(u - 12, v - 12) <= 5.0 }
        c.stroke(7.5, 12.0, 16.5, 12.0, FULL)
        c.arcStroke(12.0, 12.0, 9.0, 0.0, 1.0, m.shade(50))
        val n = m.num("orbits", 1f).toInt()
        for (k in 0 until n) {
            val (x, y) = pointOn(12.0, 12.0, 9.0, t / 6000.0 + k * 0.5)
            c.dot(x, y, 1.1, FULL)
        }
    }

    val equaliser = own(
        "call-eq", "Voice bars", "A row of bars rising and falling softly with the voice",
        EffectParam("bars", "Bars", 5f, 9f, 7f, 1f),
        small = CallLooksSmall::equaliser,
    ) { c, t, m ->
        val n = m.num("bars", 7f).toInt()
        for (i in 0 until n) {
            // One LED wide, every other column.
            val x = 12.0 + (i - (n - 1) / 2.0) * 2
            val h = 1.0 + 5.5 * sin(PI * (i + 0.5) / n) * sway(t, 1400.0 + i * 230, i * 1.3)
            c.stroke(x, 12 - h, x, 12 + h, FULL)
        }
        c.rim(m.shade(60))
    }

    val all = listOf(timer, chat, handset, voice, duet, tinCans, onAir, signal, satellite, equaliser)
}
