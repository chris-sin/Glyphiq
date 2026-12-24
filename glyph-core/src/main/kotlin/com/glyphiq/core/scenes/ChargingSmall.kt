package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.along
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.window
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * [ChargingScene]'s looks for a small matrix, on the same timeline: liquid is counted in LEDs with
 * a bright surface over a half-lit body, the level's ring is the edge itself, and the number stands
 * sharp in the middle.
 */
internal object ChargingSmall {
    /** Just over half, so full Contrast lights the liquid whole instead of eating it beside the surface. */
    private const val BODY = 130
    private const val EDGE = 45
    private const val DOT_ROWS = 3

    private val SMALL_BOLT = listOf("...#.", "..##.", ".##..", "#####", "..##.", ".##..", ".#...")

    fun draw(c: MatrixCanvas, style: Int, t: Long, lv: Int, o: BatteryOptions) {
        val f = lv / 100.0
        when (style) {
            0 -> carryOn(c, t, lv, f, o)
            1 -> gather(c, t, lv, f, o)
            2 -> rise(c, t, lv, f, o)
            3 -> bolt(c, t, lv, f, o)
            4 -> converge(c, t, lv, f, o)
            else -> orbit(c, t, lv, f, o)
        }
    }

    /** Nothing's last frame: liquid by area at half brightness, [dots] (0..1) climbing above it. */
    private fun handoff(c: MatrixCanvas, f: Double, dots: Double, crest: Int = 0, skin: Double = 0.0) {
        c.fillByArea(f, crest, BODY, (BODY + (255 - BODY) * skin).roundToInt())
        val surface = surfaceRow(c, f)
        for (k in 0..DOT_ROWS) {
            // The higher rows leave first.
            val row = (dots * (DOT_ROWS + 1) - k).coerceIn(0.0, 1.0)
            val y = surface - k
            if (row > 0) for (x in 0 until c.size) if ((x + y) % 2 == 0 && c.get(x, y + 1) == 0 || k > 0 && (x + y) % 2 == 0) c.light(x, y, (BODY * row).roundToInt())
        }
    }

    /** The first row above the liquid's whole rows. */
    private fun surfaceRow(c: MatrixCanvas, f: Double): Int {
        var left = (f * c.surface.leds.size).roundToInt()
        for (y in c.size - 1 downTo 0) {
            left -= (0 until c.size).count { c.surface.isLed(it, y) }
            if (left < 0) return y
        }
        return -1
    }

    private fun carryOn(c: MatrixCanvas, t: Long, lv: Int, f: Double, o: BatteryOptions) {
        val drain = if (o.flag("drain")) smooth(window(t, 2600, 3600)) else 0.0
        val left = f * (1 - drain)
        val crest = if (t < 900) 0 else crestAt(t - 900)
        handoff(c, left, 1 - smooth(window(t, 350, 1100)), crest, smooth(window(t, 700, 1100)))
        val surface = surfaceRow(c, left)
        // The dots that leave drop into the liquid.
        for (i in 0 until 5) {
            val p = window(t, 400L + i * 150, 750L + i * 150)
            if (p > 0 && p < 1) c.light(2 + i * 5 % 9, (surface - 4 + 4 * p * p).roundToInt(), 255)
        }
        if (o.flag("bubbles")) bubbles(c, t - 1200, surface)
        c.numberWindow(lv, lv, if (o.number) 1 - window(t, 2500, 2900) else 1 - window(t, 0, 400), (BODY + (255 - BODY) * window(t, 150, 600)).roundToInt())
    }

    /** Single bubbles climbing to the [surface], near the sides where the number leaves them seen. */
    private fun bubbles(c: MatrixCanvas, t: Long, surface: Int) {
        if (t < 0) return
        for (i in 0 until 4) {
            val p = ((t + i * 430) % 1700) / 1700.0
            val x = intArrayOf(1, 11, 4, 8)[i]
            val y = (c.size - 1 - p * (c.size - 1 - surface)).roundToInt()
            if (y > surface + 1 && c.get(x, y) > 0) c.set(x, y, 255)
        }
    }

    private fun gather(c: MatrixCanvas, t: Long, lv: Int, f: Double, o: BatteryOptions) {
        val hollow = window(t, 500, 1300)
        if (hollow < 1) {
            handoff(c, f, 1 - window(t, 300, 900))
            c.numberWindow(lv, lv, if (o.number) 1 - window(t, 200, 600) else 1 - window(t, 0, 400), 255)
            if (hollow <= 0) return
            // The liquid is pushed out from the middle, behind a ring that ends as the edge.
            val d = 1 + 2 * (smooth(hollow) * (c.size / 2)).roundToInt()
            for (y in 0 until c.size) for (x in 0 until c.size) if (hypot(x - c.center, y - c.center) <= d / 2.0) c.set(x, y, 0)
            c.circle(d, (BODY + (255 - BODY) * hollow).roundToInt())
            return
        }
        // The ring empties down to the level, then a light runs along it, leaving it bright again.
        val settle = window(t, 1300, 1700)
        val lap = if (o.flag("lap")) window(t, 2000, 2900) else 0.0
        val rest = if (o.flag("lap")) 255 - ((255 - BODY) * window(t, 1800, 2000)).roundToInt() else 255
        c.along(c.circlePath(), f, rest, (255 * (1 - settle)).roundToInt())
        if (lap > 0) c.along(c.circlePath(), f * smooth(lap))
        if (o.number) c.levelNumber(lv, (255 * window(t, 1500, 1800)).roundToInt())
    }

    private fun rise(c: MatrixCanvas, t: Long, lv: Int, f: Double, o: BatteryOptions) {
        val p = window(t, 0, 1700)
        val level = f * easeOut(p)
        c.fillByArea(level, crestAt(t), BODY, 255)
        if (o.flag("bubbles")) bubbles(c, t, surfaceRow(c, level))
        if (o.flag("edge")) c.rim(EDGE)
        if (o.number) c.numberWindow(Bits.countUp(lv, p), lv, 1.0)
    }

    /** The edge swept to [p] (0..1) of the level, the number counting along. */
    private fun levelRing(c: MatrixCanvas, lv: Int, p: Double, number: Double) {
        c.along(c.circlePath(), lv / 100.0 * easeOut(p))
        if (number > 0) c.levelNumber(Bits.countUp(lv, p), (255 * number).roundToInt())
    }

    private fun bolt(c: MatrixCanvas, t: Long, lv: Int, f: Double, o: BatteryOptions) {
        val fade = 1 - window(t, 1100, 1400)
        if (fade > 0) {
            val rows = if (o.num("size", 1f) >= 0.5f) SmallSprites.BOLT else SMALL_BOLT
            val drawn = (rows.size * window(t, 0, 600)).roundToInt()
            val glow = if (t < 600) 1.0 else 0.75 + 0.25 * breathe(t - 250, 700)
            c.icon(rows.mapIndexed { i, r -> if (i < drawn) r else ".".repeat(r.length) }, brightness = (255 * glow * fade).roundToInt())
        }
        if (t > 1300) levelRing(c, lv, window(t, 1300, 2500), if (o.number) window(t, 1400, 1650) else 0.0)
    }

    private fun converge(c: MatrixCanvas, t: Long, lv: Int, f: Double, o: BatteryOptions) {
        if (t >= 1700) {
            val p = window(t, 1700, 2200)
            if (p < 1) c.circle(3 + 2 * (p * (c.size / 2 - 1)).roundToInt(), (255 * (1 - p * 0.6)).roundToInt())
            if (t > 2100) levelRing(c, lv, window(t, 2100, 3000), if (o.number) window(t, 2100, 2350) else 0.0)
            return
        }
        val sparks = o.num("sparks", SPARKS.toFloat()).toInt()
        var arrived = 0
        for (i in 0 until sparks) {
            val start = i * (70L * SPARKS / sparks)
            val p = window(t, start, start + 700)
            if (p >= 1) arrived++
            if (p <= 0 || p >= 1) continue
            // Golden-angle starts, curling in; one dimmer LED behind.
            for ((q, v) in listOf(p to 255, p - 0.14 to BODY)) {
                if (q <= 0) continue
                val (x, y) = c.pointAt(6.0 * (1 - q * q), i * 0.382 + q * 0.3)
                c.light(x.roundToInt(), y.roundToInt(), v)
            }
        }
        if (arrived > 0) c.ball(1 + 2 * (2.0 * arrived / sparks).roundToInt())
    }

    private fun orbit(c: MatrixCanvas, t: Long, lv: Int, f: Double, o: BatteryOptions) {
        // One run: its laps, then on to the level, slowing as it gets there and leaving the edge lit behind it.
        val laps = o.num("laps", 1f).toInt()
        val left = 1 - window(t, 0, 2300)
        val at = (laps + f) * (1 - left * left)
        val done = (at - laps).coerceAtLeast(0.0)
        val path = c.circlePath()
        if (left > 0) c.runner(path, at)
        c.along(path, done)
        if (o.number && at > laps) c.levelNumber((100 * done).roundToInt(), (255 * window(t, 1300, 1600)).roundToInt())
    }

    private const val SPARKS = 14
}
