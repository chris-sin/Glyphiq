package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.comet
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.window
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.render.transition
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.MatrixScene
import com.glyphiq.core.scene.OneShotScene
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Trigger lights: short one-shot scenes the app plays when something happens (plugged in, battery
 * low or charged, a notification). Each is [OneShotScene.durationMs] long, fades out and ends dark.
 * Brightness always rises over at least 150 ms, so none is a hard flash.
 */

/**
 * A battery look's settings, read with fallbacks so a scene made without any ([values] null, as
 * the toys, previewer and tests do) draws as it always did. Speed runs its time faster or slower;
 * Brightness scales the whole light.
 */
internal class BatteryOptions(private val values: EffectValues?, ends: List<EffectParam>) {
    fun num(key: String, default: Float): Float = values?.getOrNull(key) ?: default
    fun flag(key: String, default: Boolean = true): Boolean = num(key, if (default) 1f else 0f) >= 0.5f
    val speed: Double = num("speed", 1f).toDouble()
    val brightness: Double = num("brightness", 1f).toDouble()
    private val contrast: Float = num(BaseSettings.CONTRAST.key, BaseSettings.AS_DRAWN)

    /** Contrast on a finished frame (as drawn by default, so a look without settings draws as before). */
    fun sharpen(canvas: MatrixCanvas) = BaseSettings.sharpen(canvas, contrast)

    /** "Show the level": the number. */
    val number: Boolean = flag("number")

    /** In and out: as set, else the look's own fade. */
    val ends = Transitions.Spec(values, ends)
}

/**
 * Plugged in: the battery level arrives with a charging look ([styles]).
 *
 * Nothing OS always plays its own charging light first (a Glyph Toy, about 3 s, that outranks app
 * lights and ends with a hard cut): the circle filled with "liquid" to the level by area, bottom
 * up, at half brightness, the level in small digits in a dark window, and dots climbing above the
 * surface. The first two looks ([HANDOFF] ones) pick up from that last frame instead of counting up
 * from zero again, so the two read as one animation. The others are full animations of their own.
 */
class ChargingScene(private val level: Int = 64, style: Int = 0, values: EffectValues? = null) : MatrixScene(), OneShotScene {
    override val id = "charging"
    override val title = "Charging"
    override val frameIntervalMs = 33L
    private val style = style.mod(styles.size)
    private val o = BatteryOptions(values, if (this.style < HANDOFF) BatteryLooks.HANDOFF_ENDS else BatteryLooks.ENDS)
    private val baseMs = if (this.style < HANDOFF) 3600L else 4200L
    override val durationMs = (baseMs / o.speed).toLong()

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val t = (timeMs.coerceIn(0, durationMs) * o.speed).toLong().coerceIn(0, baseMs)
        val lv = level.coerceIn(0, 100)
        val f = lv / 100.0
        when (style) {
            0 -> carryOn(canvas, t, lv)
            1 -> gather(canvas, t, lv, f)
            2 -> rise(canvas, t, lv, f)
            3 -> bolt(canvas, t, lv, f)
            4 -> converge(canvas, t, lv, f)
            else -> orbit(canvas, t, lv, f)
        }
        o.sharpen(canvas)
        canvas.transition(o.ends, t, baseMs - t, o.brightness)
    }

    /** The LEDs, bottom row first and left to right in a row: the order Nothing fills its liquid in. */
    private fun fillOrder(canvas: MatrixCanvas): List<Pair<Int, Int>> = buildList {
        for (y in canvas.size - 1 downTo 0) for (x in 0 until canvas.size) if (canvas.surface.isLed(x, y)) add(x to y)
    }

    /**
     * Nothing's last frame, redrawn: [lit] LEDs of liquid, the number in a dark window, and dots
     * (a checkerboard) in the rest of the surface row and the [dotRows] rows above it.
     * [wave] (0..1) turns the flat surface into a moving one, [skin] brightens its top LED, and
     * [label] is the number shown (the fill [lv] may already be draining).
     */
    private fun handoffFrame(canvas: MatrixCanvas, t: Long, lv: Int, dots: Double, wave: Double, skin: Double, digits: Double, label: Int = lv) {
        val order = fillOrder(canvas)
        val total = order.size
        val lit = (lv / 100.0 * total).roundToInt().coerceIn(0, total)
        val n = canvas.size
        val partial = order.getOrNull(lit)?.second ?: -1 // the row the surface is in
        // The surface as a height per column: whole rows below it, then the partial row from the left.
        val filled = BooleanArray(n * n)
        for (i in 0 until lit) { val (x, y) = order[i]; filled[y * n + x] = true }
        for (x in 0 until n) {
            var top = n
            for (y in 0 until n) if (filled[y * n + x]) { top = y; break }
            if (top >= n) continue
            // A wave moves the surface by up to a row either way; the skin is its top LED.
            val shift = if (wave > 0) (wave * (0.55 * sin(t / 240.0 + x * 0.62) + 0.3 * sin(t / 390.0 - x * 0.37))).roundToInt() else 0
            val surfaceY = top - shift
            for (y in surfaceY until n) {
                val v = if (y == surfaceY) BASE + (255 - BASE) * skin else BASE.toDouble()
                canvas.light(x, y, v.roundToInt())
            }
        }
        // Dots above the surface, the climbing checkerboard of Nothing's light.
        if (dots > 0 && partial >= 0) {
            for (y in (partial - DOT_ROWS).coerceAtLeast(0)..partial) for (x in 0 until n) {
                if ((x + y) % 2 != 0 || filled[y * n + x]) continue
                if (canvas.get(x, y) > 0) continue
                // The higher rows leave first.
                val rowFade = (dots * (DOT_ROWS + 1) - (partial - y)).coerceIn(0.0, 1.0)
                if (rowFade > 0) canvas.light(x, y, (BASE * rowFade).roundToInt())
            }
        }
        // The number in its dark window, where Nothing shows it.
        if (digits > 0) {
            val text = "$label%"
            val w = PixelFont.width(text)
            val x0 = ((n - w) / 2.0).roundToInt()
            for (y in WINDOW_Y until WINDOW_Y + 7) for (x in x0 - 2 until x0 + w + 2) {
                if (canvas.get(x, y) > 0) canvas.set(x, y, (canvas.get(x, y) * (1 - digits)).roundToInt())
            }
            canvas.text(text, x0, WINDOW_Y + 1, (BASE * digits + (255 - BASE) * digits * skin).roundToInt())
        }
    }

    /**
     * Continue (default): takes over Nothing's last frame as it was, then brings it to life: the dots
     * fall back into the liquid, the surface starts to move with a bright skin, bubbles rise, and the
     * liquid drains away at the end. No count from zero: Nothing has just shown the level.
     */
    private fun carryOn(canvas: MatrixCanvas, t: Long, lv: Int) {
        val dots = 1 - smooth(window(t, 350, 1100))
        val wave = smooth(window(t, 700, 1600))
        val skin = smooth(window(t, 900, 1700)) * (1 - window(t, 2700, 3200))
        val drain = if (o.flag("drain")) smooth(window(t, 2600, 3600)) else 0.0
        val shown = (lv * (1 - drain)).roundToInt()
        val digits = if (o.number) 1 - window(t, 2500, 2900) else 1 - window(t, 0, 400)
        handoffFrame(canvas, t, shown, dots, wave * (1 - drain * 0.5), skin, digits = digits, label = lv)
        // Each dot that leaves drops into the liquid as a falling spark.
        val n = canvas.size
        val surfaceY = n - 0.5 - surfaceRows(canvas, lv)
        if (t in 350..1400) {
            for (i in 0 until 7) {
                val start = 350L + i * 120
                val p = window(t, start, start + 380)
                if (p <= 0 || p >= 1) continue
                val x = 5 + (i * 5) % 15
                val y = (surfaceY - 4 + 4 * p * p).roundToInt()
                canvas.light(x, y, (255 * (1 - p * 0.4)).roundToInt())
            }
        }
        // Bubbles rising through the liquid, brighter than it, avoiding the number.
        if (o.flag("bubbles") && t in 1300..2900) {
            for (i in 0 until 4) {
                val start = 1300L + i * 330
                val p = window(t, start, start + 1100)
                if (p <= 0 || p >= 1) continue
                val x = intArrayOf(6, 17, 9, 15)[i]
                val y = (n - 2 - p * (n - 2 - surfaceY)).roundToInt()
                if (y in WINDOW_Y until WINDOW_Y + 7 && digitsOn(t) && o.number) continue
                if (canvas.get(x, y) > 0) canvas.set(x, y, 255)
            }
        }
    }

    private fun digitsOn(t: Long) = t < 2900

    /** How many rows of liquid [lv] fills, as a height (fractional), for where the surface is. */
    private fun surfaceRows(canvas: MatrixCanvas, lv: Int): Double {
        val order = fillOrder(canvas)
        val lit = (lv / 100.0 * order.size).roundToInt().coerceIn(0, order.size)
        val y = order.getOrNull(lit)?.second ?: return 0.0
        return (canvas.size - 1 - y).toDouble()
    }

    /**
     * Gather: takes over Nothing's last frame, then the liquid hollows out from the middle and gathers
     * into a ring around the edge, lit to the level, with the number large in the middle.
     */
    private fun gather(canvas: MatrixCanvas, t: Long, lv: Int, f: Double) {
        val hollow = smooth(window(t, 500, 1500))
        if (hollow < 1) {
            handoffFrame(canvas, t, lv, dots = 1 - window(t, 300, 900), wave = 0.0, skin = 0.0, digits = 1 - window(t, if (o.number) 500 else 0, if (o.number) 800 else 400))
            // Clear from the centre out, leaving the edge.
            val r = 11.0 * hollow
            val c = canvas.center
            for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
                val d = hypot(x - c, y - c)
                if (d < r) canvas.set(x, y, 0) else if (d < r + 1.5) canvas.set(x, y, maxOf(canvas.get(x, y), (255 * hollow).roundToInt()))
            }
        }
        if (t >= 1100) {
            val q = window(t, 1100, 1700)
            canvas.arc(11.0, f, (BASE + (255 - BASE) * q).roundToInt(), track = (18 * q).roundToInt())
            if (o.number) BigDigits.draw(canvas, lv.toString(), 9, (255 * window(t, 1300, 1700)).roundToInt())
            // One lap of light along the lit part of the ring.
            val lap = window(t, 1800, 2900)
            if (o.flag("lap") && lap > 0 && lap < 1) canvas.comet(11.0, f * easeOut(lap), 0.12, 255)
        }
    }

    /** Rise: liquid fills to the level with bubbles; the number, cut out of it, counts up as it rises. */
    private fun rise(canvas: MatrixCanvas, t: Long, lv: Int, f: Double) {
        val p = window(t, 0, 1700)
        Bits.liquid(canvas, f * easeOut(p), 0.0, t, 220, bubbles = o.flag("bubbles"))
        if (o.flag("edge")) canvas.ring(12.0, 30)
        if (o.number) Bits.cutOut(canvas, Bits.countUp(lv, p).toString(), 9, 255)
    }

    /** Bolt: a bolt draws itself top to bottom, glows, then gives way to the ring sweeping to the level. */
    private fun bolt(canvas: MatrixCanvas, t: Long, lv: Int, f: Double) {
        val reveal = window(t, 0, 600)
        val boltFade = 1 - window(t, 1100, 1500)
        if (boltFade > 0) {
            val glow = 0.75 + 0.25 * breathe(t, 700)
            val rows = Bits.BOLT
            val scale = if (o.num("size", 1f) >= 0.5f) 2 else 1
            val x0 = (canvas.size - rows[0].length * scale) / 2
            val y0 = (canvas.size - rows.size * scale) / 2
            val shownRows = rows.size * scale * reveal
            rows.forEachIndexed { r, row ->
                row.forEachIndexed { cIdx, ch ->
                    if (ch != '#') return@forEachIndexed
                    for (sy in 0 until scale) for (sx in 0 until scale) {
                        val y = r * scale + sy
                        if (y > shownRows) continue
                        // The newest rows burn brightest, like a pen drawing it.
                        val edge = if (shownRows - y < 2 && reveal < 1) 1.0 else glow
                        canvas.light(x0 + cIdx * scale + sx, y0 + y, (255 * edge * boltFade).roundToInt())
                    }
                }
            }
        }
        if (t > 1100) {
            val p = window(t, 1100, 2400)
            val sweep = f * easeOut(p)
            canvas.arc(11.0, sweep, 255, track = 18)
            if (p < 1) canvas.comet(11.0, sweep, 0.1, 255)
            if (o.number) BigDigits.draw(canvas, Bits.countUp(lv, p).toString(), 9, (255 * window(t, 1300, 1600)).roundToInt())
        }
    }

    /** Converge: sparks spiral in from the edge into a growing core, which bursts out into the level ring. */
    private fun converge(canvas: MatrixCanvas, t: Long, lv: Int, f: Double) {
        val c = canvas.center
        if (t < 1700) {
            var arrived = 0
            val sparks = o.num("sparks", SPARKS.toFloat()).toInt()
            for (i in 0 until sparks) {
                val start = i * (70L * SPARKS / sparks)
                val p = window(t, start, start + 900)
                if (p <= 0) continue
                if (p >= 1) {
                    arrived++
                    continue
                }
                val r = 11.5 * (1 - easeOut(p))
                val a = i * 2.399 + p * 2.2 // golden-angle starts, curling in
                canvas.disc(0.7, (120 + 135 * p).roundToInt(), c + r * sin(a), c - r * cos(a))
            }
            canvas.disc(0.8 + 2.2 * arrived / sparks, 255)
        } else {
            val p = window(t, 1700, 2300)
            if (p < 1) canvas.ring(1 + 10 * easeOut(p), (255 * (1 - p)).roundToInt(), 1.8)
            val q = window(t, 2000, 3000)
            canvas.arc(11.0, f * easeOut(q), (255 * window(t, 2000, 2200)).roundToInt(), track = 18)
            if (o.number) BigDigits.draw(canvas, Bits.countUp(lv, q).toString(), 9, (255 * window(t, 2000, 2300)).roundToInt())
        }
    }

    /** Orbit: a comet laps the edge once, then runs on to the level, leaving the ring lit behind it. */
    private fun orbit(canvas: MatrixCanvas, t: Long, lv: Int, f: Double) {
        val lap = window(t, 0, 1100)
        val run = window(t, 1100, 2300)
        val laps = o.num("laps", 1f)
        val head = if (t < 1100) (easeOut(lap) * laps * 0.999) % 1.0 else f * easeOut(run)
        if (t >= 1100) canvas.arc(11.0, head, 255, track = 18)
        if (t < 2300) canvas.comet(11.0, head, if (t < 1100) 0.3 else 0.12, 255)
        if (t >= 1100 && o.number) BigDigits.draw(canvas, Bits.countUp(lv, run).toString(), 9, (255 * window(t, 1100, 1400)).roundToInt())
    }

    companion object {
        val styles = listOf("Continue", "Gather", "Rise", "Bolt", "Converge", "Orbit")

        /** Looks below this index pick up from Nothing's own charging light. */
        const val HANDOFF = 2

        /** Nothing's liquid is at half brightness (raw 2047 of 4095). */
        private const val BASE = 128
        private const val DOT_ROWS = 4
        private const val WINDOW_Y = 9
        private const val SPARKS = 14
    }
}

/**
 * Battery low (the cell draws itself, drains, then beats like a heart) or charged (the cell
 * fills, a shine runs along it and sparks twinkle round it).
 */
class BatteryAlertScene(private val level: Int = 15, private val low: Boolean = true, values: EffectValues? = null) : MatrixScene(), OneShotScene {
    override val id = "battery-alert"
    override val title = "Battery alert"
    override val frameIntervalMs = 33L
    private val o = BatteryOptions(values, BatteryLooks.ENDS)
    override val durationMs = (BASE_MS / o.speed).toLong()

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val t = (timeMs.coerceIn(0, durationMs) * o.speed).toLong().coerceIn(0, BASE_MS)
        val f = level.coerceIn(0, 100) / 100.0
        Bits.cellOutline(canvas, easeOut(window(t, 0, 600)), 150)
        if (low) {
            val drain = 1 - (1 - f.coerceAtLeast(0.09)) * easeOut(window(t, 500, 1300))
            // Lub-dub: two quick soft beats each second.
            val beat = if (t > 1300 && o.flag("beat")) {
                val m = (t - 1300) % 1000
                maxOf(pulse(m, 0), pulse(m, 220) * 0.7)
            } else {
                0.0
            }
            Bits.cell(canvas, drain, 0, (150 + 105 * beat).roundToInt(), drawOutline = false)
            if (o.number) canvas.textCentered(if (o.flag("word")) "LOW" else "$level%", 18, (200 * window(t, 900, 1200)).roundToInt())
        } else {
            val fill = f * easeOut(window(t, 500, 1400))
            Bits.cell(canvas, fill, 0, 200, drawOutline = false)
            if (t > 1400 && o.flag("shine")) {
                val shine = ((t - 1400) % 1100) / 1100.0 * 16
                for (y in Bits.CELL_Y + 2..Bits.CELL_Y + 6) canvas.light(Bits.CELL_X + 1 + shine.roundToInt(), y, 255)
            }
            if (t > 1400 && o.flag("sparks")) {
                for (k in 0 until 8) {
                    val (x, y) = SPARKS[k]
                    val tw = breathe(t + k * 170, 900)
                    if (tw > 0.4) canvas.light(x, y, (255 * tw).roundToInt())
                }
            }
            if (o.number) canvas.textCentered(if (level >= 100) "FULL" else "$level%", 18, (200 * window(t, 1200, 1500)).roundToInt())
        }
        o.sharpen(canvas)
        canvas.transition(o.ends, t, BASE_MS - t, o.brightness)
    }

    /** A soft 0..1..0 bump 180 ms wide starting at [at]. */
    private fun pulse(m: Long, at: Long): Double {
        val x = (m - at) / 180.0
        return if (x in 0.0..1.0) sin(PI * x) else 0.0
    }

    private companion object {
        const val BASE_MS = 3800L
        val SPARKS = listOf(3 to 5, 9 to 4, 16 to 5, 21 to 6, 2 to 13, 22 to 12, 6 to 19, 19 to 18)
    }
}
