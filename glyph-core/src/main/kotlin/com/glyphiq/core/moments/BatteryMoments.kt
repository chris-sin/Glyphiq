package com.glyphiq.core.moments

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.STAR_SPOTS
import com.glyphiq.core.render.arcStroke
import com.glyphiq.core.render.area
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.dot
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.hourglass
import com.glyphiq.core.render.insideFlame
import com.glyphiq.core.render.insideHeart
import com.glyphiq.core.render.insideStar
import com.glyphiq.core.render.outline
import com.glyphiq.core.render.outlined
import com.glyphiq.core.render.pointOn
import com.glyphiq.core.render.progressRing
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.stroke
import com.glyphiq.core.render.strokes
import com.glyphiq.core.render.unit
import com.glyphiq.core.render.window
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The battery lights' own moment looks (beside the scene-drawn [BatteryLooks]): each shows the
 * level it's given ([Moment.level]) and has "Show the level" plus a setting or two of its own.
 * Drawn in units with `render/Sketch.kt`; one brightness per part, shading parts through
 * [MomentFrame.shade] so Contrast always shows. A small matrix has drawings of its own
 * ([BatteryMomentsSmall]). Ids are saved: never rename one.
 */
internal object BatteryMoments {
    private const val FULL = 255
    private val NUMBER = BatteryLooks.NUMBER
    const val PASS = 3400L

    fun level(m: MomentFrame) = (m.moment.level ?: 50).coerceIn(0, 100)
    /** The level as 0..1. */
    fun fill(m: MomentFrame) = level(m) / 100.0
    fun shows(m: MomentFrame) = m.flag(NUMBER.key, true)

    /** The level as small text at row [y], when shown. */
    private fun MatrixCanvas.label(m: MomentFrame, y: Int, brightness: Int = FULL) {
        if (shows(m)) textCentered("${level(m)}%", y, brightness)
    }

    /** Drawings move down this far when the number is hidden, to sit in the middle. */
    private fun drop(m: MomentFrame) = if (shows(m)) 0.0 else 2.5

    private fun battery(id: String, title: String, description: String, section: MomentSection, vararg own: EffectParam, small: SmallDraw, draw: (MatrixCanvas, Long, MomentFrame) -> Unit) =
        OwnLooks.own(id, title, description, section, PASS, *own, small = small, draw = draw)

    // ------------------------------------------------------------------ plugging in

    val plug = battery(
        "plug", "Plug", "A plug slides into its socket with a spark, then a ring sweeps to your level", MomentSection.CHARGING,
        NUMBER, EffectParam.toggle("spark", "Spark", true, LOOK), small = BatteryMomentsSmall::plug,
    ) { c, t, m ->
        val f = fill(m)
        val slide = easeOut(window(t, 0, 900))
        val gone = smooth(window(t, 1400, 1800))
        val b = (FULL * (1 - gone)).roundToInt()
        if (b > 0) {
            c.strokes(listOf(6.0 to 3.0, 18.0 to 3.0, 18.0 to 8.0, 6.0 to 8.0), b, closed = true)
            c.dot(10.0, 5.5, 0.6, m.shade(b / 3)); c.dot(14.0, 5.5, 0.6, m.shade(b / 3))
            val top = 11.0 + (1 - slide) * 13
            c.stroke(10.0, top - 3, 10.0, top, b); c.stroke(14.0, top - 3, 14.0, top, b)
            c.area(b) { u, v -> u in 8.0..16.0 && v in top..top + 5 }
            c.stroke(12.0, top + 5, 12.0, 24.0, b)
        }
        if (m.flag("spark") && t in 900..1400) {
            val q = window(t, 900, 1400)
            for (i in 0 until 6) {
                val (ax, ay) = pointOn(12.0, 8.0, 1 + 3 * q, i / 6.0 + 1 / 12.0)
                val (bx, by) = pointOn(12.0, 8.0, 2.2 + 3 * q, i / 6.0 + 1 / 12.0)
                c.stroke(ax, ay, bx, by, (FULL * (1 - q)).roundToInt())
            }
        }
        if (t >= 1500) {
            val p = window(t, 1500, 2700)
            val b2 = (FULL * window(t, 1500, 1800)).roundToInt()
            c.arcStroke(12.0, 12.0, 11.0, 0.0, 1.0, m.shade(b2 / 5))
            c.arcStroke(12.0, 12.0, 11.0, 0.0, f * easeOut(p), b2)
            if (shows(m)) BigDigits.draw(c, level(m).toString(), 9, b2) else c.strokes(listOf(13.5 to 7.0, 10.0 to 12.5, 14.0 to 12.5, 10.5 to 18.0), b2, 1.2)
        }
    }

    val sprout = battery(
        "sprout", "Sprout", "A shoot grows as tall as your level, unfolding its leaves as it sways", MomentSection.CHARGING,
        NUMBER, EffectParam("leaves", "Leaves", 2f, 6f, 4f, 1f), small = BatteryMomentsSmall::sprout,
    ) { c, t, m ->
        val f = fill(m)
        val full = 3 + 12 * f
        val h = full * easeOut(window(t, 0, 1800))
        fun sway(v: Double) = 0.7 * sin(t / 700.0) * (22 - v) / 16
        c.stroke(6.0, 22.5, 18.0, 22.5, m.shade(70))
        val pts = (0..(h * 2).toInt()).map { i -> (22 - i / 2.0).let { v -> 12 + sway(v) to v } } + listOf((12 + sway(22 - h)) to 22 - h)
        if (pts.size > 1) c.strokes(pts, FULL)
        val n = m.num("leaves", 4f).toInt()
        for (i in 1..n) {
            val rise = full * i / (n + 1.0)
            val grown = ((h - rise) / 2.5).coerceIn(0.0, 1.0)
            if (grown <= 0) continue
            val v = 22 - rise
            val side = if (i % 2 == 0) -1 else 1
            c.stroke(12 + sway(v), v, 12 + sway(v) + side * 3 * grown, v - 1.6 * grown, FULL)
        }
        if (h >= full - 0.01) c.dot(12 + sway(22 - h), 22 - h - 0.8, 0.6 + 0.8 * f * smooth(window(t, 1800, 2400)), FULL)
        c.label(m, 2)
    }

    val coil = battery(
        "coil", "Coil", "Sparks leap between two poles while a bar charges to your level", MomentSection.CHARGING,
        NUMBER, EffectParam("arcs", "Sparks", 1f, 3f, 2f, 1f), small = BatteryMomentsSmall::coil,
    ) { c, t, m ->
        val f = fill(m)
        val b = (FULL * window(t, 0, 400)).roundToInt()
        c.area(b) { u, v -> (u in 4.5..6.5 || u in 17.5..19.5) && v in 8.0..16.0 }
        val n = m.num("arcs", 2f).toInt()
        if (t > 400) for (a in 0 until n) {
            val step = (t / 220).toInt()
            if (hash01(step, a, 0x51) < 0.2) continue
            val y0 = 9.0 + (a + 0.5) * 6.0 / n
            val pts = (0..5).map { i -> (6.5 + i * 2.2) to (if (i == 0 || i == 5) y0 else y0 + (hash01(step * 7 + i, a, 0x52) - 0.5) * 4) }
            c.strokes(pts, FULL)
        }
        c.stroke(6.0, 19.5, 18.0, 19.5, m.shade(60))
        val fill = f * easeOut(window(t, 600, 2000))
        if (fill > 0) c.stroke(6.0, 19.5, 6 + 12 * fill, 19.5, FULL)
        c.label(m, 2)
    }

    val tide = battery(
        "tide", "Tide", "Waves roll in and rise to your level, foam riding their crests", MomentSection.CHARGING,
        NUMBER, EffectParam("waves", "Wave height", 0f, 3f, 1.5f), EffectParam.toggle("foam", "Foam", true, LOOK), small = BatteryMomentsSmall::tide,
    ) { c, t, m ->
        val f = fill(m)
        val top = 23 - 15 * f * easeOut(window(t, 0, 1600))
        val amp = m.num("waves", 1.5f)
        fun front(u: Double) = top + amp * sin(u * 0.55 + t / 260.0)
        fun back(u: Double) = top - 1.2 + amp * sin(u * 0.45 - t / 330.0 + 1)
        c.area(FULL) { u, v -> v > front(u) }
        c.area(m.shade(90)) { u, v -> v > back(u) && v <= front(u) }
        if (m.flag("foam")) for (x in 2..22) {
            val u = x.toDouble()
            if (sin(u * 0.55 + t / 260.0) > 0.8) c.dot(u, front(u) - 1, 0.4, FULL)
        }
        c.label(m, 2)
    }

    // ------------------------------------------------------------------ low battery

    val fuel = battery(
        "fuel", "Fuel gauge", "A gauge's needle sinks from F towards E, stopping at your level", MomentSection.LOW,
        NUMBER, EffectParam.toggle("wobble", "Needle wobble", true, LOOK), small = BatteryMomentsSmall::fuel,
    ) { c, t, m ->
        val f = fill(m)
        val cy = 14.0
        val at = 0.25 - 0.5 * (1 - f) * easeOut(window(t, 0, 1400)) + if (m.flag("wobble")) 0.012 * sin(t / 110.0) else 0.0
        c.arcStroke(12.0, cy, 9.0, 0.75, 1.0 + at, FULL)
        c.arcStroke(12.0, cy, 9.0, 1.0 + at, 1.25, m.shade(70))
        val (nx, ny) = pointOn(12.0, cy, 7.0, at)
        c.stroke(12.0, cy, nx, ny, FULL, 1.1)
        c.dot(12.0, cy, 1.1, FULL)
        c.text("E", 2, 15, FULL)
        c.text("F", 20, 15, FULL)
        c.label(m, 17)
    }

    val wilt = battery(
        "wilt", "Wilting flower", "A flower droops on its stem and lets a petal fall", MomentSection.LOW,
        NUMBER, EffectParam.toggle("petal", "Falling petal", true, LOOK), small = BatteryMomentsSmall::wilt,
    ) { c, t, m ->
        val droop = smooth(window(t, 200, 2200)) * 0.9
        val hx = 12 + 6 * droop
        val hy = 10 + 6 * droop.pow(1.3)
        val pts = (0..12).map { i ->
            val s = i / 12.0
            val x = (1 - s) * (1 - s) * 12 + 2 * (1 - s) * s * 12 + s * s * hx
            val y = (1 - s) * (1 - s) * 22 + 2 * (1 - s) * s * 11 + s * s * hy
            x to y
        }
        c.strokes(pts, FULL)
        c.stroke(12.0, 18.0, 9.5, 16.5, FULL)
        c.stroke(6.0, 22.5, 18.0, 22.5, m.shade(70))
        c.dot(hx, hy, 1.3, FULL)
        val falls = m.flag("petal") && t > 1500
        for (i in 0 until 5) {
            if (falls && i == 0) continue
            val (px, py) = pointOn(hx, hy, 2.6, i / 5.0 + droop * 0.3)
            c.dot(px, py, 0.8, FULL)
        }
        if (falls) {
            val q = (t - 1500) / 1000.0
            c.dot(hx + 1.5 + sin(q * 4) * 1.2, hy + 2.6 + q * 5, 0.6, FULL)
        }
        c.label(m, 2)
    }

    val candle = battery(
        "candle", "Candle", "A candle burned down to your level, its flame flickering", MomentSection.LOW,
        NUMBER, EffectParam("flicker", "Flicker", 0f, 1f, 0.6f, unit = "%"), small = BatteryMomentsSmall::candle,
    ) { c, t, m ->
        val f = fill(m)
        val top = 22 - (3 + 11 * f) - 2 * (1 - smooth(window(t, 0, 1400)))
        c.area(FULL) { u, v -> u in 9.5..14.5 && v in top..22.0 }
        c.stroke(14.5, top + 0.5, 14.5, top + 3, m.shade(90))
        c.stroke(12.0, top - 1, 12.0, top, FULL)
        val amt = m.num("flicker", 0.6f)
        val step = (t / 90).toInt()
        val fx = 12 + amt * (hash01(step, 1, 0x77) - 0.5) * 1.2
        val h = 3.6 + amt * (hash01(step, 2, 0x77) - 0.5) * 1.4
        c.area(FULL) { u, v -> insideFlame(u, v, fx, top - 1.2, h, 1.3) }
        c.area(m.shade(50)) { u, v -> hypot(u - 12, v - (top - 3)) < 3.6 }
        c.label(m, 2)
    }

    val dusk = battery(
        "dusk", "Sinking sun", "The sun sinks into the sea until only your level is left above it", MomentSection.LOW,
        NUMBER, EffectParam.toggle("rays", "Rays", true, LOOK), small = BatteryMomentsSmall::dusk,
    ) { c, t, m ->
        val f = fill(m)
        val sink = easeOut(window(t, 0, 2200))
        val cy = 7 + (16 - 6 * f - 7) * sink
        c.stroke(1.0, 16.0, 23.0, 16.0, FULL)
        c.area(FULL) { u, v -> v < 16 && hypot(u - 12, v - cy) <= 3.5 }
        if (m.flag("rays")) for (i in 0 until 8) {
            val a = i / 8.0 + t / 9000.0
            val (ax, ay) = pointOn(12.0, cy, 5.0, a)
            val (bx, by) = pointOn(12.0, cy, 5 + 1.8 * (1 - sink * 0.7), a)
            if (ay < 15.5 && by < 15.5) c.stroke(ax, ay, bx, by, FULL)
        }
        c.area(m.shade(45)) { _, v -> v > 16.6 }
        c.label(m, 18)
    }

    val heart = battery(
        "fading-heart", "Fading heart", "A heart drains to your level and beats slowly", MomentSection.LOW,
        NUMBER, EffectParam.toggle("beat", "Heartbeat", true, LOOK), small = BatteryMomentsSmall::heart,
    ) { c, t, m ->
        val f = fill(m)
        val p = (t % 1400).toDouble()
        val bump = if (m.flag("beat")) maxOf(sin(PI * (p / 160).coerceIn(0.0, 1.0)), 0.7 * sin(PI * ((p - 240) / 160).coerceIn(0.0, 1.0))) else 0.0
        val r = 7.0 * (1 + 0.06 * bump)
        val cy = 9.5 + drop(m)
        val surface = cy + 7 - 14 * (1 - (1 - f) * easeOut(window(t, 0, 1500)))
        c.outlined(m.shade(60)) { u, v -> insideHeart(u, v, 12.0, cy, r) }
        c.area(FULL) { u, v -> v >= surface && insideHeart(u, v, 12.0, cy, r) }
        c.label(m, 18)
    }

    val sleepy = battery(
        "sleepy", "Sleepy face", "A tired face yawns while z's drift up", MomentSection.LOW,
        NUMBER, LookParams.ZZZ, small = BatteryMomentsSmall::sleepy,
    ) { c, t, m ->
        val cy = 10.0 + drop(m)
        val cx = 10.5
        c.arcStroke(cx, cy, 6.5, 0.0, 1.0, FULL)
        c.stroke(cx - 4, cy - 1.5, cx - 1.5, cy - 1.0, FULL)
        c.stroke(cx + 1.5, cy - 1.0, cx + 4, cy - 1.5, FULL)
        val yawn = sin(PI * window(t % 2400, 600, 1900))
        val ry = 0.6 + 1.4 * yawn
        c.outline(FULL) { u, v -> ((u - cx) / 1.5).pow(2) + ((v - cy - 2.8) / ry).pow(2) <= 1 }
        c.dot(cx - 4, cy + 1.8, 0.9, m.shade(70)); c.dot(cx + 4, cy + 1.8, 0.9, m.shade(70))
        if (m.flag("zzz")) for (i in 0 until 2) {
            val q = ((t + i * 900) % 1800) / 1800.0
            c.text("Z", (c.unit * (17.5 + 2 * q)).roundToInt(), (c.unit * (cy - 5 - 5 * q)).roundToInt(), (FULL * sin(PI * q)).roundToInt())
        }
        c.label(m, 18)
    }

    val lastSand = battery(
        "last-sand", "Last sand", "An hourglass with only your level of sand left, still trickling", MomentSection.LOW,
        LookParams.GLASS, small = BatteryMomentsSmall::lastSand,
    ) { c, t, m ->
        val f = fill(m)
        val left = f * (1 + 0.4 * (1 - easeOut(window(t, 0, 1500))))
        c.hourglass(left.coerceAtMost(1.0), 1 - f, t, falling = true, glass = if (m.flag("glass")) 110 else 0)
    }

    val bulb = battery(
        "bulb", "Flickering bulb", "A light bulb whose filament flickers as the power runs low", MomentSection.LOW,
        EffectParam.toggle("flicker", "Flicker", true, LOOK), small = BatteryMomentsSmall::bulb,
    ) { c, t, m ->
        val f = fill(m)
        c.arcStroke(12.0, 9.0, 6.5, 0.58, 1.42, FULL)
        c.stroke(8.5, 14.0, 9.5, 17.0, FULL); c.stroke(15.5, 14.0, 14.5, 17.0, FULL)
        c.stroke(9.5, 17.5, 14.5, 17.5, FULL); c.stroke(9.5, 19.0, 14.5, 19.0, FULL); c.stroke(10.5, 20.5, 13.5, 20.5, FULL)
        val off = m.flag("flicker") && hash01((t / 110).toInt(), 3, 0x99) < 0.3
        c.strokes(listOf(10.0 to 14.0, 10.5 to 8.0, 12.0 to 10.0, 13.5 to 8.0, 14.0 to 14.0), if (off) m.shade(90) else FULL)
        c.area(m.shade((40 + 180 * f).roundToInt())) { u, v -> hypot(u - 12, v - 9) < 5.4 }
    }

    val warning = battery(
        "warning", "Warning", "A warning sign pulses slowly inside a ring drained to your level", MomentSection.LOW,
        NUMBER, LookParams.RING, small = BatteryMomentsSmall::warning,
    ) { c, t, m ->
        val f = fill(m)
        val s = 1 + 0.06 * breathe(t, 1600)
        val oy = drop(m)
        fun p(x: Double, y: Double) = 12 + (x - 12) * s to 11 + oy + (y - 11) * s
        c.strokes(listOf(p(12.0, 3.5), p(19.0, 15.5), p(5.0, 15.5)), FULL, closed = true)
        val (ax, ay) = p(12.0, 7.5); val (bx, by) = p(12.0, 11.5)
        c.stroke(ax, ay, bx, by, FULL, 1.2)
        val (dx, dy) = p(12.0, 13.5)
        c.dot(dx, dy, 0.6, FULL)
        if (m.flag("ring")) {
            val shown = 1 - (1 - f) * easeOut(window(t, 0, 1400))
            c.progressRing(shown, FULL, m.shade(60))
        }
        c.label(m, 17)
    }

    // ------------------------------------------------------------------ charged

    val moon = battery(
        "full-moon", "Full moon", "A crescent fills out into a full moon among twinkling stars", MomentSection.CHARGED,
        NUMBER, LookParams.STARS, small = BatteryMomentsSmall::moon,
    ) { c, t, m ->
        val cy = 9.0 + drop(m)
        val off = 2 + 11 * smooth(window(t, 0, 2000))
        c.area(FULL) { u, v -> hypot(u - 12, v - cy) <= 6 && hypot(u - 12 + off, v - cy) > 6 }
        c.area(m.shade(60)) { u, v -> hypot(u - 12, v - cy) <= 6 }
        if (m.flag("stars")) STARS.forEachIndexed { i, (sx, sy) -> if (breathe(t + i * 310L, 1300) > 0.35) c.dot(sx, sy + drop(m), 0.4, FULL) }
        c.label(m, 18)
    }

    val cup = battery(
        "brimming-cup", "Brimming cup", "A cup fills to the brim and starts to steam", MomentSection.CHARGED,
        NUMBER, EffectParam.toggle("steam", "Steam", true, LOOK), small = BatteryMomentsSmall::cup,
    ) { c, t, m ->
        val oy = drop(m)
        fun inCup(u: Double, v: Double) = v in 7.0 + oy..16.0 + oy && abs(u - 11) <= 5 - (v - 7 - oy) * 0.15
        c.outlined(m.shade(60)) { u, v -> inCup(u, v) }
        c.arcStroke(17.0, 10.5 + oy, 2.2, 0.0, 0.5, FULL)
        val surface = 16 + oy - 9 * easeOut(window(t, 0, 1600))
        c.area(FULL) { u, v -> inCup(u, v) && v >= surface }
        if (m.flag("steam") && t > 1400) for (i in 0 until 3) {
            val q = ((t + i * 500) % 1500) / 1500.0
            val x = 8.0 + i * 3 + sin(q * 6 + i) * 0.8
            c.dot(x, 5 + oy - 4 * q, 0.5, (FULL * sin(PI * q)).roundToInt())
        }
        c.label(m, 18)
    }

    val rocket = battery(
        "rocket", "Rocket", "A rocket fires up and launches, leaving a trail of smoke", MomentSection.CHARGED,
        NUMBER, EffectParam.toggle("trail", "Smoke trail", true, LOOK), small = BatteryMomentsSmall::rocket,
    ) { c, t, m ->
        val lift = smooth(window(t, 1300, 2700)).pow(1.6) * 22
        val shake = if (t in 600..1300) 0.3 * sin(t / 25.0) else 0.0
        val x = 12 + shake
        fun body(u: Double, v: Double): Boolean {
            val y = v + lift
            return when {
                y in 5.0..8.0 -> abs(u - x) <= (y - 5) * 0.65
                y in 8.0..15.0 -> abs(u - x) <= 1.9 && hypot(u - x, y - 10.5) > 0.8
                y in 13.0..16.0 -> abs(u - x) in 1.9..1.9 + (y - 13) * 0.6
                else -> false
            }
        }
        c.area(FULL) { u, v -> body(u, v) }
        val fl = 2.0 + 1.5 * hash01((t / 80).toInt(), 5, 0x31) + lift * 0.1
        c.area(FULL) { u, v -> insideFlame(u, 2 * (15.5 - lift) - v, x, 15.5 - lift - 0.1, fl, 0.9) && v > 15.5 - lift }
        if (m.flag("trail") && lift > 0 && t < 2300) for (i in 0 until 6) {
            val y = 18.5 - lift + i * 2.6
            if (y < 22) c.dot(12 + sin(i * 1.7) * 0.6, y, 0.5 + i * 0.12, FULL)
        }
        c.stroke(7.0, 21.5, 17.0, 21.5, m.shade(60))
        if (shows(m) && t > 2300) BigDigits.draw(c, level(m).toString(), 9, (FULL * window(t, 2300, 2700)).roundToInt())
    }

    val check = battery(
        "check", "Check", "A ring closes round and a check mark draws itself", MomentSection.CHARGED,
        NUMBER, LookParams.RING, small = BatteryMomentsSmall::check,
    ) { c, t, m ->
        val oy = drop(m) - 2
        val p = easeOut(window(t, 0, 900))
        if (m.flag("ring")) {
            if (shows(m)) {
                // Open at the bottom for the number: from bottom left, clockwise over the top, to bottom right.
                val swept = 0.76 * p
                c.arcStroke(12.0, 12.0, 11.0, 0.62, minOf(1.0, 0.62 + swept), FULL)
                if (swept > 0.38) c.arcStroke(12.0, 12.0, 11.0, 0.0, swept - 0.38, FULL)
            } else c.arcStroke(12.0, 12.0, 11.0, 0.0, p, FULL)
        }
        c.dot(12.0, 12.0, 9.0, m.shade(40))
        val q = window(t, 900, 1600)
        val a = 7.0 to 12.5 + oy; val b = 10.5 to 16.0 + oy; val e = 17.5 to 8.5 + oy
        val first = (q / 0.35).coerceAtMost(1.0)
        if (q > 0) c.stroke(a.first, a.second, a.first + (b.first - a.first) * first, a.second + (b.second - a.second) * first, FULL, 1.3)
        val second = ((q - 0.35) / 0.65).coerceIn(0.0, 1.0)
        if (second > 0) c.stroke(b.first, b.second, b.first + (e.first - b.first) * second, b.second + (e.second - b.second) * second, FULL, 1.3)
        c.label(m, 17)
    }

    val bloom = battery(
        "bloom", "Bloom", "A flower opens fully and slowly turns", MomentSection.CHARGED,
        NUMBER, EffectParam("petals", "Petals", 4f, 8f, 6f, 1f), small = BatteryMomentsSmall::bloom,
    ) { c, t, m ->
        val cy = 9.5 + drop(m)
        val n = m.num("petals", 6f).toInt()
        val open = easeOut(window(t, 0, 1800))
        val len = 1.5 + 4.5 * open
        val rot = t / 5000.0
        c.area(FULL) { u, v ->
            (0 until n).any { i ->
                val (dx, dy) = pointOn(0.0, 0.0, 1.0, i.toDouble() / n + rot)
                val along = (u - 12) * dx + (v - cy) * dy
                val across = (u - 12) * dy - (v - cy) * dx
                val mid = 2 + len / 2
                ((along - mid) / (len / 2)).pow(2) + (across / 1.4).pow(2) <= 1
            }
        }
        c.dot(12.0, cy, 1.3, FULL)
        c.area(m.shade(80)) { u, v -> hypot(u - 12, v - cy) <= 2.2 }
        c.label(m, 18)
    }

    val noon = battery(
        "noon-sun", "Noon sun", "A bright sun with its rays stretching out and turning", MomentSection.CHARGED,
        NUMBER, LookParams.RAYS, small = BatteryMomentsSmall::noon,
    ) { c, t, m ->
        val cy = 9.5 + drop(m)
        val n = m.num("rays", 8f).toInt()
        val open = easeOut(window(t, 0, 1500))
        c.dot(12.0, cy, 3.4, FULL)
        c.arcStroke(12.0, cy, 4.6, 0.0, 1.0, m.shade(70))
        for (i in 0 until n) {
            val a = i.toDouble() / n + t / 8000.0
            val len = (if (i % 2 == 0) 3.0 else 2.0) * open
            val (ax, ay) = pointOn(12.0, cy, 5.6, a)
            val (bx, by) = pointOn(12.0, cy, 5.6 + len, a)
            if (len > 0.2) c.stroke(ax, ay, bx, by, FULL)
        }
        c.label(m, 19)
    }

    val smile = battery(
        "smile", "Smile", "A face breaks into a wide smile and blinks", MomentSection.CHARGED,
        NUMBER, EffectParam.toggle("wink", "Wink", false, LOOK), small = BatteryMomentsSmall::smile,
    ) { c, t, m ->
        val cy = 9.5 + drop(m)
        c.arcStroke(12.0, cy, 7.5, 0.0, 1.0, FULL)
        val p = t % 1800
        val shut = p in 1500..1640
        if (shut && !m.flag("wink")) c.stroke(8.0, cy - 1.5, 10.0, cy - 1.5, FULL) else c.dot(9.0, cy - 1.5, 0.9, FULL)
        if (shut) c.stroke(14.0, cy - 1.5, 16.0, cy - 1.5, FULL) else c.dot(15.0, cy - 1.5, 0.9, FULL)
        val spread = 0.04 + 0.16 * easeOut(window(t, 200, 1000))
        c.arcStroke(12.0, cy, 4.3, 0.5 - spread, 0.5 + spread, FULL)
        c.dot(8.0, cy + 2.5, 1.0, m.shade(70)); c.dot(16.0, cy + 2.5, 1.0, m.shade(70))
        c.label(m, 18)
    }

    val starburst = battery(
        "starburst", "Star burst", "A star pops out and bursts into rays", MomentSection.CHARGED,
        NUMBER, EffectParam("points", "Points", 4f, 8f, 5f, 1f), small = BatteryMomentsSmall::starburst,
    ) { c, t, m ->
        val cy = 9.5 + drop(m)
        val n = m.num("points", 5f).toInt()
        val r = 6.5 * easeOut(window(t, 0, 600))
        val turn = t / 9000.0
        c.outlined(m.shade(80)) { u, v -> insideStar(u, v, 12.0, cy, r, n, turn) }
        if (t in 500..1300) {
            val q = window(t, 500, 1300)
            for (i in 0 until 2 * n) {
                val a = (i + 0.5) / (2 * n)
                val (ax, ay) = pointOn(12.0, cy, 7 + 3 * q, a)
                val (bx, by) = pointOn(12.0, cy, 8 + 3 * q, a)
                c.stroke(ax, ay, bx, by, (FULL * (1 - q)).roundToInt())
            }
        }
        c.label(m, 18)
    }

    val trophy = battery(
        "trophy", "Trophy", "A trophy gleams as confetti falls round it", MomentSection.CHARGED,
        NUMBER, EffectParam.toggle("confetti", "Confetti", true, LOOK), small = BatteryMomentsSmall::trophy,
    ) { c, t, m ->
        val oy = drop(m)
        fun bowl(u: Double, v: Double) = v in 3.5 + oy..11.0 + oy && abs(u - 12) <= 5 - (v - 3.5 - oy) * 0.4
        val sweep = (t % 1600) / 1600.0 * 16 - 2
        c.outlined(m.shade(70)) { u, v -> bowl(u, v) }
        c.area(FULL) { u, v -> bowl(u, v) && (u + (v - oy) * 0.6 - 6 - sweep) in 0.0..1.2 }
        c.arcStroke(6.5, 6.5 + oy, 1.8, 0.5, 1.0, FULL)
        c.arcStroke(17.5, 6.5 + oy, 1.8, 0.0, 0.5, FULL)
        c.stroke(12.0, 11.0 + oy, 12.0, 13.5 + oy, FULL, 1.2)
        c.stroke(9.5, 14.5 + oy, 14.5, 14.5 + oy, FULL)
        c.stroke(8.5, 15.8 + oy, 15.5, 15.8 + oy, FULL)
        if (m.flag("confetti") && t > 500) for (i in 0 until 10) {
            val fall = ((t - 500) / 1000.0 * (4 + 3 * hash01(i, 1, 0x44)) + hash01(i, 2, 0x44) * 20) % 22
            val x = 3 + 18 * hash01(i, 3, 0x44) + sin(fall + i) * 0.7
            c.dot(x, fall + 1, 0.45, FULL)
        }
        c.label(m, 18)
    }

    private val STARS = STAR_SPOTS.take(6)

    val charging = listOf(plug, sprout, coil, tide)
    val low = listOf(fuel, wilt, candle, dusk, heart, sleepy, lastSand, bulb, warning)
    val charged = listOf(moon, cup, rocket, check, bloom, noon, smile, starburst, trophy)
}
