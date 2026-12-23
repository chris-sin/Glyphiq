package com.glyphiq.core.moments

import com.glyphiq.core.moments.MomentLooks.look
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arcStroke
import com.glyphiq.core.render.area
import com.glyphiq.core.render.bell
import com.glyphiq.core.render.dot
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.insideFlame
import com.glyphiq.core.render.insideStar
import com.glyphiq.core.render.outline
import com.glyphiq.core.render.pointOn
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.stroke
import com.glyphiq.core.render.strokes
import com.glyphiq.core.render.turnsOf
import com.glyphiq.core.render.unit
import com.glyphiq.core.render.window
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Torch and Shake's own looks. Torch is held: its looks loop while the torch is on, steady and
 * warm (no blinking); Shake plays once: things are shaken, then settle. Drawn in units
 * (`render/Sketch.kt`, `render/Drawings.kt`); one brightness per part, shading through
 * [MomentFrame.shade]. Glyphiq's own designs. Ids are saved: never rename one.
 */
internal object DeviceLooks {
    private const val FULL = 255

    private fun own(id: String, title: String, description: String, section: MomentSection, pass: Long, vararg params: EffectParam, draw: (MatrixCanvas, Long, MomentFrame) -> Unit) =
        look(id, title, description, section, *params, centre = false, pass = { pass }, draw = draw)

    /** A slow wobble in -1..1, its own for each [seed]: the sum of two sines, so it never repeats exactly. */
    private fun drift(t: Long, seed: Int, ms: Double = 1700.0): Double {
        val a = hash01(seed, 1) * 2 * PI
        val b = hash01(seed, 2) * 2 * PI
        return 0.6 * sin(2 * PI * t / ms + a) + 0.4 * sin(2 * PI * t / (ms * 0.61) + b)
    }

    // ------------------------------------------------------------------ torch (held)

    val beam = own(
        "torch-beam", "Torch", "A torch at the bottom, waves of light travelling up its beam", MomentSection.TORCH, 3000,
        EffectParam("waves", "Waves", 1f, 4f, 2f, 1f),
        EffectParam.toggle("sweep", "Sweep", false, LOOK),
    ) { c, t, m ->
        val sway = if (m.flag("sweep")) 0.05 * sin(2 * PI * t / 3000.0) else 0.0
        // The body, the head, then the cone's two edges.
        c.area(FULL) { u, v -> abs(u - 12) <= 1.6 && v in 18.0..23.5 }
        c.area(FULL) { u, v -> abs(u - 12) <= 2.8 && v in 16.0..17.4 }
        c.area(m.shade(80)) { u, v -> hypot(u - 12, v - 16) <= 11.5 && abs(wrap(turnsOf(u, v, 12.0, 16.0) - sway + 0.5, 1.0) - 0.5) < 0.08 }
        for (side in listOf(-1, 1)) {
            val (x, y) = pointOn(12.0, 16.0, 13.0, sway + side * 0.08)
            c.stroke(12 + side * 2.0, 16.0, x, y, FULL)
        }
        val n = m.num("waves", 2f).toInt()
        for (k in 0 until n) {
            val r = 3 + ((t % 1500) / 1500.0 + k.toDouble() / n) % 1.0 * 9
            c.arcStroke(12.0, 16.0, r, sway - 0.07, sway + 0.07, FULL)
        }
    }

    val lighthouse = own(
        "lighthouse", "Lighthouse", "A lighthouse whose beam turns round and round", MomentSection.TORCH, 3000,
        EffectParam("beams", "Beams", 1f, 2f, 1f, 1f),
        EffectParam.toggle("sea", "Sea", true, LOOK),
    ) { c, t, m ->
        fun tower(u: Double, v: Double) = v in 12.5..21.0 && abs(u - 12) <= 1.6 + (v - 12.5) * 0.18
        c.outline(FULL) { u, v -> tower(u, v) }
        c.area(m.shade(60)) { u, v -> tower(u, v) }
        c.dot(12.0, 10.5, 1.6, FULL)
        val beams = m.num("beams", 1f).toInt()
        val turn = t / 3000.0
        c.area(FULL) { u, v ->
            val d = hypot(u - 12, v - 10.5)
            d in 3.0..12.0 && !tower(u, v) && v < 22 && (0 until beams).any { b -> abs(wrap(turnsOf(u, v, 12.0, 10.5) - turn - b.toDouble() / beams + 0.5, 1.0) - 0.5) < 0.025 + 0.012 * d / 12 }
        }
        if (m.flag("sea")) for (x in 0 until 4) {
            val x0 = 2.0 + x * 6 + 2 * sin(2 * PI * t / 2400.0)
            c.arcStroke(x0 + 1.5, 23.5, 1.5, 0.75, 1.25, FULL)
        }
    }

    val lantern = own(
        "lantern", "Lantern", "A flame flickering gently inside a lantern", MomentSection.TORCH, 3000,
        EffectParam("flicker", "Flicker", 0f, 1f, 0.5f, group = LOOK, unit = "%"),
    ) { c, t, m ->
        fun glass(u: Double, v: Double) = abs(u - 12) <= 5.5 && v in 7.5..19.5
        c.outline(FULL) { u, v -> glass(u, v) }
        c.area(m.shade(50)) { u, v -> glass(u, v) }
        c.arcStroke(12.0, 7.0, 3.0, 0.75, 1.25, FULL)
        c.stroke(8.0, 20.5, 16.0, 20.5, FULL)
        val k = m.num("flicker", 0.5f)
        val h = 6.5 + k * 1.5 * drift(t, 7, 900.0)
        val lean = k * 0.6 * drift(t, 8, 1300.0)
        c.area(FULL) { u, v -> insideFlame(u - lean * (17 - v) / h, v, 12.0, 17.0, h, 2.2) }
    }

    val candle = own(
        "torch-candle", "Candle", "A tall candle, its flame swaying and a glow around it", MomentSection.TORCH, 3000,
        EffectParam.toggle("halo", "Glow", true, LOOK),
    ) { c, t, m ->
        c.outline(FULL) { u, v -> abs(u - 12) <= 2.5 && v in 13.0..23.0 }
        c.area(m.shade(50)) { u, v -> abs(u - 12) <= 2.5 && v in 13.0..23.0 }
        c.stroke(12.0, 12.8, 12.0, 11.8, FULL)
        val lean = 0.5 * drift(t, 3, 1500.0)
        c.area(FULL) { u, v -> insideFlame(u - lean * (11.5 - v) / 6, v, 12.0, 11.5, 6.0 + 0.6 * drift(t, 4, 800.0), 1.8) }
        if (m.flag("halo")) c.arcStroke(12.0, 8.5, 6.5 + 0.6 * sin(2 * PI * t / 2000.0), 0.0, 1.0, FULL)
    }

    val bulb = own(
        "torch-bulb", "Bulb", "A light bulb sending out rays that grow and shrink", MomentSection.TORCH, 3000,
        EffectParam("rays", "Rays", 4f, 12f, 8f, 1f),
    ) { c, t, m ->
        fun glass(u: Double, v: Double) = hypot(u - 12, v - 10) <= 5.0 || (abs(u - 12) <= 2.6 && v in 10.0..16.0)
        c.outline(FULL) { u, v -> glass(u, v) }
        c.area(m.shade(60)) { u, v -> glass(u, v) }
        for (y in listOf(17.0, 18.5)) c.stroke(10.0, y, 14.0, y, FULL)
        c.strokes(listOf(10.8 to 12.5, 11.6 to 10.5, 12.4 to 12.5, 13.2 to 10.5), FULL)
        val n = m.num("rays", 8f).toInt()
        val len = 1.5 + 1.2 * (0.5 + 0.5 * sin(2 * PI * t / 1600.0))
        for (i in 0 until n) {
            val at = -0.3 + 0.6 * i / (n - 1)
            val (ax, ay) = pointOn(12.0, 10.0, 6.8, at)
            val (bx, by) = pointOn(12.0, 10.0, 6.8 + len, at)
            c.stroke(ax, ay, bx, by, FULL)
        }
    }

    val spot = own(
        "torch-spot", "Searchlight", "A round spot of light roaming the circle", MomentSection.TORCH, 3000,
        EffectParam("size", "Size", 3f, 7f, 5f, 1f),
    ) { c, t, m ->
        val r = m.num("size", 5f).toDouble()
        val reach = 11.5 - r
        val x = 12 + reach * 0.8 * sin(2 * PI * t / 4100.0)
        val y = 12 + reach * 0.8 * sin(2 * PI * t / 2900.0 + 1.0)
        c.dot(x, y, r, FULL)
        c.rim(m.shade(60))
    }

    val fireflies = own(
        "fireflies", "Fireflies", "Fireflies drifting about, each glowing in its own time", MomentSection.TORCH, 3000,
        EffectParam("count", "Fireflies", 4f, 12f, 7f, 1f),
    ) { c, t, m ->
        val n = m.num("count", 7f).toInt()
        for (i in 0 until n) {
            val x = 12 + 8 * drift(t, 20 + i, 5000.0)
            val y = 12 + 8 * drift(t, 40 + i, 6300.0)
            // A slow glow: lit for most of its cycle, out briefly; fading, not blinking.
            val glow = (0.5 + 0.5 * sin(2 * PI * t / (1800.0 + i * 170) + i)).coerceIn(0.0, 1.0)
            c.dot(x, y, 0.4 + 0.6 * glow, FULL)
        }
        c.rim(m.shade(50))
    }

    val star = own(
        "torch-star", "Star", "A star turning slowly, its points stretching as it twinkles", MomentSection.TORCH, 3000,
        EffectParam("points", "Points", 4f, 8f, 5f, 1f),
    ) { c, t, m ->
        val p = m.num("points", 5f).toInt()
        val turns = t / 12000.0
        val r = 9.0 + 1.2 * sin(2 * PI * t / 1800.0)
        c.outline(FULL) { u, v -> insideStar(u, v, 12.0, 12.0, r, p, turns, 0.42) }
        c.area(m.shade(60)) { u, v -> insideStar(u, v, 12.0, 12.0, r, p, turns, 0.42) }
        c.dot(12.0, 12.0, 1.5, FULL)
    }

    val floodlight = own(
        "floodlight", "Floodlight", "Rings of light flowing steadily out from the middle", MomentSection.TORCH, 3000,
        EffectParam("rings", "Rings", 2f, 5f, 3f, 1f),
    ) { c, t, m ->
        val n = m.num("rings", 3f).toInt()
        c.dot(12.0, 12.0, 2.0, FULL)
        for (k in 0 until n) {
            val r = 3.5 + ((t % 2400) / 2400.0 + k.toDouble() / n) % 1.0 * 8
            c.arcStroke(12.0, 12.0, r, 0.0, 1.0, FULL)
        }
        c.area(m.shade(40)) { u, v -> hypot(u - 12, v - 12) > 3 }
    }

    val campfire = own(
        "campfire", "Campfire", "Flames dancing over crossed logs, sparks drifting up", MomentSection.TORCH, 3000,
        EffectParam("flames", "Flames", 1f, 3f, 3f, 1f),
        EffectParam.toggle("sparks", "Sparks", true, LOOK),
    ) { c, t, m ->
        c.stroke(6.0, 21.5, 18.0, 18.5, FULL, 1.4)
        c.stroke(6.0, 18.5, 18.0, 21.5, FULL, 1.4)
        val n = m.num("flames", 3f).toInt()
        val xs = when (n) { 1 -> listOf(12.0); 2 -> listOf(10.5, 13.5); else -> listOf(9.5, 12.0, 14.5) }
        xs.forEachIndexed { i, x ->
            val h = (if (x == 12.0) 9.5 else 7.0) + 1.2 * drift(t, 60 + i, 700.0)
            c.outline(FULL) { u, v -> insideFlame(u - 0.4 * drift(t, 70 + i, 1100.0) * (19 - v) / h, v, x, 19.0, h, 2.0) }
        }
        if (m.flag("sparks")) for (k in 0 until 3) {
            val q = ((t + k * 700) % 2100) / 2100.0
            c.dot(12 + 4 * drift(t, 80 + k, 2000.0), 9 - 7 * q, 0.5, FULL)
        }
        c.area(m.shade(50)) { u, v -> v < 19 && xs.any { x -> insideFlame(u, v, x, 19.0, 8.0, 2.0) } }
    }

    // ------------------------------------------------------------------ shake (once)

    /** How hard it is being shaken: fierce at first, dying away by 1.3 s. */
    private fun shaking(t: Long) = 1 - smooth(window(t, 150, 1300))

    val snowGlobe = own(
        "snow-globe", "Snow globe", "Snow whirls round a globe, then settles at the bottom", MomentSection.SHAKE, 2400,
        EffectParam("flakes", "Flakes", 6f, 20f, 12f, 1f),
    ) { c, t, m ->
        c.arcStroke(12.0, 10.5, 8.5, 0.0, 1.0, FULL)
        c.area(m.shade(50)) { u, v -> hypot(u - 12, v - 10.5) <= 7.5 }
        c.strokes(listOf(6.5 to 17.5, 5.5 to 21.5, 18.5 to 21.5, 17.5 to 17.5), FULL)
        val n = m.num("flakes", 12f).toInt()
        val fall = smooth(window(t, 500, 1900))
        for (i in 0 until n) {
            val a = hash01(i, 5) + t / 1500.0 * (1 - fall)
            val (sx, sy) = pointOn(12.0, 10.5, 1.5 + 5.5 * hash01(i, 6), a)
            val px = 6.5 + 11.0 * (i + 0.5) / n
            val py = 17.0 - 1.2 * hash01(i, 7)
            c.dot(sx + (px - sx) * fall, sy + (py - sy) * fall, 0.5, FULL)
        }
    }

    val dice = own(
        "shake-dice", "Dice", "Dice rattle and tumble, then land on a number", MomentSection.SHAKE, 2400,
        EffectParam("dice", "Dice", 1f, 2f, 2f, 1f),
    ) { c, t, m ->
        val n = m.num("dice", 2f).toInt()
        val s = shaking(t)
        for (d in 0 until n) {
            val cx = if (n == 1) 12.0 else 6.0 + 12 * d
            val cy = 12.0 + s * 2.5 * drift(t, 90 + d, 260.0)
            val angle = s * 0.6 * drift(t, 95 + d, 330.0)
            val half = if (n == 1) 5.5 else 4.5
            val face = if (s > 0.15) 1 + (hash01((t / 140).toInt(), d) * 6).toInt() else 1 + (hash01(17, d) * 6).toInt()
            val co = cos(angle); val si = sin(angle)
            fun local(u: Double, v: Double) = (co * (u - cx) + si * (v - cy)) to (-si * (u - cx) + co * (v - cy))
            c.outline(FULL) { u, v -> val (x, y) = local(u, v); abs(x) <= half && abs(y) <= half }
            c.area(m.shade(50)) { u, v -> val (x, y) = local(u, v); abs(x) <= half && abs(y) <= half }
            for ((px, py) in PIPS[face - 1]) {
                val ox = px * half * 0.5; val oy = py * half * 0.5
                c.dot(cx + co * ox - si * oy, cy + si * ox + co * oy, if (n == 1) 1.0 else 0.7, FULL)
            }
        }
    }

    val jelly = own(
        "jelly", "Jelly", "A blob of jelly wobbles and jiggles, then settles", MomentSection.SHAKE, 2400,
        EffectParam("wobble", "Wobble", 0.1f, 0.4f, 0.25f, group = LOOK, unit = "%"),
        EffectParam.toggle("face", "Face", true, LOOK),
    ) { c, t, m ->
        val k = m.num("wobble", 0.25f) * shaking(t) + 0.02
        fun inside(u: Double, v: Double): Boolean {
            val a = turnsOf(u, v, 12.0, 14.0) * 2 * PI
            val r = 7.5 * (1 + k * sin(3 * a + t * 0.03) + k * 0.6 * sin(2 * a - t * 0.021))
            return hypot(u - 12, (v - 14) * 1.25) <= r && v <= 20
        }
        c.outline(FULL) { u, v -> inside(u, v) }
        c.area(m.shade(60)) { u, v -> inside(u, v) }
        if (m.flag("face")) {
            val dx = 6 * k * sin(t * 0.03)
            c.dot(9.5 + dx, 12.5, 0.9, FULL); c.dot(14.5 + dx, 12.5, 0.9, FULL)
            c.arcStroke(12.0 + dx, 14.0, 2.0, 0.37, 0.63, FULL)
        }
    }

    val maraca = own(
        "maraca", "Maraca", "A maraca rattling, beads leaping inside it", MomentSection.SHAKE, 2400,
        EffectParam("beads", "Beads", 3f, 8f, 5f, 1f),
    ) { c, t, m ->
        val s = shaking(t)
        val angle = 0.5 * s * sin(t * 0.035)
        val co = cos(angle); val si = sin(angle)
        // Its own frame: the handle's end at (12, 22), the head above it.
        fun local(u: Double, v: Double) = (co * (u - 12) + si * (v - 22)) to (-si * (u - 12) + co * (v - 22))
        fun world(x: Double, y: Double) = (12 + co * x - si * y) to (22 + si * x + co * y)
        c.outline(FULL) { u, v -> val (x, y) = local(u, v); hypot(x / 5.5, (y + 14) / 7.0) <= 1 }
        c.area(m.shade(50)) { u, v -> val (x, y) = local(u, v); hypot(x / 5.5, (y + 14) / 7.0) <= 1 }
        val (h0x, h0y) = world(0.0, 0.0); val (h1x, h1y) = world(0.0, -7.0)
        c.stroke(h0x, h0y, h1x, h1y, FULL, 1.4)
        val n = m.num("beads", 5f).toInt()
        for (i in 0 until n) {
            val bx = -3.5 + 7.0 * (i + 0.5) / n
            val by = -10.5 - s * 5 * abs(sin(t * 0.03 + i * 1.7))
            val (x, y) = world(bx, by)
            c.dot(x, y, 0.6, FULL)
        }
    }

    val seismo = own(
        "seismograph", "Seismograph", "A trace scribbles wildly as you shake, then calms to a line", MomentSection.SHAKE, 2400,
        EffectParam("lines", "Traces", 1f, 3f, 1f, 1f),
    ) { c, t, m ->
        val n = m.num("lines", 1f).toInt()
        for (line in 0 until n) {
            val base = if (n == 1) 12.0 else 7.0 + 10.0 * line / (n - 1)
            val amp = if (n == 1) 8.0 else 3.5
            // The newest reading is on the right; older ones scroll left.
            val pts = (0..24).map { x ->
                val at = t - (24 - x) * 45L
                val s = if (at < 0) 0.0 else shaking(at)
                x.toDouble() to base + amp * s * (hash01(((at / 45) + line * 997).toInt(), 11) * 2 - 1)
            }
            c.strokes(pts, FULL)
        }
        c.rim(m.shade(60))
    }

    val soda = own(
        "soda", "Fizz", "A shaken bottle fizzes, bubbles racing up and out of the top", MomentSection.SHAKE, 2400,
        EffectParam("bubbles", "Bubbles", 4f, 14f, 8f, 1f),
    ) { c, t, m ->
        fun bottle(u: Double, v: Double) = (abs(u - 12) <= 4.5 && v in 10.0..22.0) || (abs(u - 12) <= 1.8 && v in 4.0..10.0) || (abs(u - 12) <= 4.5 - (10 - v) && v in 7.0..10.0)
        c.outline(FULL) { u, v -> bottle(u, v) }
        c.area(m.shade(50)) { u, v -> bottle(u, v) }
        val n = m.num("bubbles", 8f).toInt()
        val fizz = window(t, 100, 1500)
        for (i in 0 until n) {
            val speed = 0.6 + hash01(i, 12)
            val q = (fizz * speed * 2 + hash01(i, 13)) % 1.0
            val y = 21 - q * 22
            val x = 12 + (if (y > 10) 3.0 else 1.0) * (hash01(i, 14) * 2 - 1) + 0.5 * sin(y + i)
            if (t < 1700 && y > 0) c.dot(x, y, 0.5, FULL)
        }
    }

    val jingle = own(
        "jingle", "Jingle", "A bell rings out with every shake, then hangs still", MomentSection.SHAKE, 2400,
        EffectParam.toggle("waves", "Sound waves", true, LOOK),
    ) { c, t, m ->
        val s = shaking(t)
        val swing = sin(t * 0.022)
        c.bell(12.0, 5.0, 0.5 * s * swing, FULL, -0.3 * s * swing)
        if (m.flag("waves") && s > 0.25) for (k in 0 until 2) {
            val r = 9.0 + k * 1.8
            c.arcStroke(12.0, 11.0, r, 0.18, 0.32, FULL)
            c.arcStroke(12.0, 11.0, r, 0.68, 0.82, FULL)
        }
        c.rim(m.shade(60))
    }

    val scatter = own(
        "scatter", "Scatter", "A ring of dots is shaken apart, then springs back together", MomentSection.SHAKE, 2400,
        EffectParam("dots", "Dots", 8f, 20f, 12f, 1f),
    ) { c, t, m ->
        val n = m.num("dots", 12f).toInt()
        val s = shaking(t)
        for (i in 0 until n) {
            val (x, y) = pointOn(12.0, 12.0, 6.0, i.toDouble() / n)
            val dir = hash01(i, 21) * 2 * PI
            val push = 4.5 * s * abs(sin(t * 0.02 + i))
            c.dot(x + push * cos(dir), y + push * sin(dir), 0.8, FULL)
        }
        c.dot(12.0, 12.0, 1.2 * smooth(window(t, 1100, 1600)), FULL)
        c.rim(m.shade(60))
    }

    val spring = own(
        "spring", "Spring", "A weight bounces on a spring, the bounces dying away", MomentSection.SHAKE, 2400,
        EffectParam("coils", "Coils", 2f, 5f, 3f, 1f),
    ) { c, t, m ->
        val s = shaking(t)
        val bottom = 15.0 + 3.5 * s * sin(t * 0.02)
        c.stroke(7.0, 3.5, 17.0, 3.5, FULL, 1.2)
        val n = m.num("coils", 5f).toInt()
        val pts = (0..n * 2).map { k -> (if (k == 0 || k == n * 2) 12.0 else if (k % 2 == 1) 8.0 else 16.0) to 3.5 + (bottom - 3.5) * k / (n * 2) }
        c.strokes(pts, FULL, 0.8)
        c.outline(FULL) { u, v -> abs(u - 12) <= 3.5 && v in bottom..bottom + 5 }
        c.area(m.shade(60)) { u, v -> abs(u - 12) <= 3.5 && v in bottom..bottom + 5 }
    }

    val word = own(
        "shake-word", "Shaken word", "SHAKE jitters all over, then settles", MomentSection.SHAKE, 2400,
        EffectParam("jitter", "Jitter", 0.3f, 1f, 0.7f, group = LOOK, unit = "%"),
    ) { c, t, m ->
        val k = m.num("jitter", 0.7f) * shaking(t) * 3
        var x = ((c.size - com.glyphiq.core.render.PixelFont.width("SHAKE")) / 2.0).roundToInt()
        "SHAKE".forEachIndexed { i, ch ->
            val dx = (k * (hash01((t / 70).toInt(), i) * 2 - 1)).roundToInt()
            val dy = (k * (hash01((t / 70).toInt(), i + 50) * 2 - 1)).roundToInt()
            c.text(ch.toString(), x + dx, (c.unit * 10).roundToInt() + dy, FULL)
            x += com.glyphiq.core.render.PixelFont.width(ch.toString()) + 1
        }
        c.rim(m.shade(60))
    }

    private val PIPS = listOf(
        listOf(0.0 to 0.0),
        listOf(-1.0 to -1.0, 1.0 to 1.0),
        listOf(-1.0 to -1.0, 0.0 to 0.0, 1.0 to 1.0),
        listOf(-1.0 to -1.0, 1.0 to -1.0, -1.0 to 1.0, 1.0 to 1.0),
        listOf(-1.0 to -1.0, 1.0 to -1.0, 0.0 to 0.0, -1.0 to 1.0, 1.0 to 1.0),
        listOf(-1.0 to -1.0, 1.0 to -1.0, -1.0 to 0.0, 1.0 to 0.0, -1.0 to 1.0, 1.0 to 1.0),
    )

    val torch = listOf(beam, lighthouse, lantern, candle, bulb, spot, fireflies, star, floodlight, campfire)
    val shake = listOf(snowGlobe, dice, jelly, maraca, seismo, soda, jingle, scatter, spring, word)
}
