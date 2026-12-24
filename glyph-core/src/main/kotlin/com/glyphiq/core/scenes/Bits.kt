package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/*
 * Drawing pieces shared by the toys and the trigger lights.
 *
 * The everyday toys (battery, clock, focus timer, now playing; one file each) show outside data,
 * which reaches them only as events ([GlyphEvent.Battery], [GlyphEvent.Clock], [GlyphEvent.Media])
 * so they stay replayable: the toy service sends them, previews and tests make them up. Every look
 * and detail is a [ToyOption] the user can change.
 */
internal object Bits {
    val BOLT = listOf("...##", "..##.", ".####", "..##.", ".##..", "##...")
    val PLAY = listOf("#..", "##.", "###", "##.", "#..")
    val PAUSE = listOf("#.#", "#.#", "#.#", "#.#", "#.#")
    val NOTE = listOf("..#####", "..#...#", "..#...#", "..#...#", "###.###", "###.###")

    /** TILT between two arrows, as wide as a small matrix. */
    private val TILT = listOf(
        "......#......", ".....#.#.....", ".............",
        "###.#.#...###", ".#..#.#....#.", ".#..#.#....#.", ".#..#.#....#.", ".#..#.###..#.",
        ".............", ".....#.#.....", "......#......",
    )

    /** How to start a toy that waits for a nod, filling the matrix: TILT / OR / SHAKE (on a small one TILT, up and down). */
    fun tiltHint(canvas: MatrixCanvas, brightness: Int) {
        if (canvas.surface.compact) return canvas.icon(TILT, brightness = brightness)
        canvas.textCentered("TILT", 5, brightness)
        canvas.textCentered("OR", 10, (brightness * 0.45).roundToInt())
        canvas.textCentered("SHAKE", 15, brightness)
    }

    /** A number counting up to [to] as [p] goes 0..1, slowing at the end. */
    fun countUp(to: Int, p: Double): Int = (to * easeOut(p)).roundToInt()

    /** A sprite centred horizontally. */
    fun centred(canvas: MatrixCanvas, rows: List<String>, y: Int, brightness: Int, scale: Int = 1) {
        canvas.sprite(rows, ((canvas.size - rows[0].length * scale) / 2.0).roundToInt(), y, brightness, scale)
    }

    /** A hand from the centre at [turns], [length] LEDs long. */
    fun hand(canvas: MatrixCanvas, turns: Double, length: Double, brightness: Int, from: Double = 0.0) {
        var d = from
        while (d <= length) {
            val (x, y) = canvas.pointAt(d, turns)
            canvas.light(x.roundToInt(), y.roundToInt(), brightness)
            d += 0.35
        }
    }

    /** Twelve hour marks around the edge (the quarters brighter). */
    fun hourMarks(canvas: MatrixCanvas, dim: Int, bright: Int) {
        for (q in 0 until 12) {
            val (x, y) = canvas.pointAt(11.5, q / 12.0)
            canvas.light(x.roundToInt(), y.roundToInt(), if (q % 3 == 0) bright else dim)
        }
    }

    /** Liquid in the circle up to [level] (0..1 of the height), its surface tipped by [angle] radians. */
    fun liquid(canvas: MatrixCanvas, level: Double, angle: Double, timeMs: Long, brightness: Int, bubbles: Boolean) {
        val n = canvas.size
        val c = canvas.center
        val surface = n - 0.5 - level * n
        val slope = tan(angle.coerceIn(-0.9, 0.9))
        for (x in 0 until n) {
            val wave = 0.35 * sin(timeMs / 260.0 + x * 0.7) + 0.2 * sin(timeMs / 410.0 - x * 0.4)
            val top = surface + slope * (x - c) + wave
            for (y in 0 until n) {
                val depth = y - top
                if (depth < 0) continue
                // A bright skin on top, then deeper liquid a little darker.
                val v = when {
                    depth < 1 -> brightness.toDouble()
                    depth < 2.5 -> brightness * 0.62
                    else -> brightness * 0.48
                }
                canvas.light(x, y, v.roundToInt())
            }
        }
        if (bubbles) {
            for (i in 0 until 6) {
                val period = 1300L + i * 210
                val p = ((timeMs + i * 517) % period).toDouble() / period
                val bx = 4.0 + (i * 37 % 17) + sin(p * 6 + i) * 0.8
                val by = n - 1 - p * (n - 1 - surface)
                if (by > surface + 1) canvas.set(bx.roundToInt(), by.roundToInt(), brightness)
            }
        }
    }

    /** Digits of [text] cut out of whatever is lit (lit LEDs go dark, dark ones light up). */
    fun cutOut(canvas: MatrixCanvas, text: String, y: Int, brightness: Int) {
        for ((x, yy) in BigDigits.pixels(text, y, canvas.center)) {
            canvas.set(x, yy, if (canvas.get(x, yy) > brightness / 3) 0 else brightness)
        }
    }

    /**
     * A crescent moon: the disc of [r] round ([cx], [cy]) less a [shadow] disc moved by ([dx], [dy]),
     * squeezed sideways to [w]; only the rows above [below].
     */
    fun crescent(canvas: MatrixCanvas, cx: Double, cy: Double, r: Double, shadow: Double, dx: Double, dy: Double, brightness: Int, w: Double = 1.0, below: Int = canvas.size) {
        for (y in 0 until below) for (x in 0 until canvas.size) {
            if (hypot((x - cx) / w, y - cy) <= r && hypot((x - cx) / w - dx, y - cy - dy) > shadow) canvas.light(x, y, brightness)
        }
    }

    /** A horizontal battery outline with [fill] (0..1) of its cells lit. [sweep] lights the rest dimly up to that fraction. */
    fun cell(canvas: MatrixCanvas, fill: Double, outline: Int, lit: Int, sweep: Double? = null, drawOutline: Boolean = true) {
        val x0 = CELL_X
        val y0 = CELL_Y
        if (drawOutline) {
            canvas.rect(x0, y0, 16, 9, outline, filled = false)
            canvas.rect(x0 + 16, y0 + 3, 2, 3, outline)
        }
        val cols = (12 * fill.coerceIn(0.0, 1.0)).roundToInt()
        for (i in 0 until 12) {
            val on = i < cols
            val swept = sweep != null && i >= cols && i < cols + ((12 - cols) * sweep).roundToInt()
            if (!on && !swept) continue
            canvas.rect(x0 + 2 + i, y0 + 2, 1, 5, if (on) lit else lit / 3)
        }
    }

    /** The battery outline's LEDs in drawing order (clockwise from the top left), for outlines that draw themselves. */
    val cellPath: List<Pair<Int, Int>> by lazy {
        val out = ArrayList<Pair<Int, Int>>()
        val x0 = CELL_X
        val y0 = CELL_Y
        for (x in x0..x0 + 15) out += x to y0
        for (y in y0 + 1..y0 + 2) out += (x0 + 15) to y
        out += (x0 + 16) to (y0 + 3)
        out += (x0 + 17) to (y0 + 3)
        out += (x0 + 17) to (y0 + 4)
        out += (x0 + 17) to (y0 + 5)
        out += (x0 + 16) to (y0 + 5)
        for (y in y0 + 6..y0 + 8) out += (x0 + 15) to y
        for (x in x0 + 14 downTo x0) out += x to (y0 + 8)
        for (y in y0 + 7 downTo y0 + 1) out += x0 to y
        out
    }

    /** Lights the first [fraction] of the battery outline, with a bright head where it is drawing. */
    fun cellOutline(canvas: MatrixCanvas, fraction: Double, brightness: Int) {
        val n = (cellPath.size * fraction.coerceIn(0.0, 1.0)).roundToInt()
        for (i in 0 until n) {
            val (x, y) = cellPath[i]
            canvas.light(x, y, if (i >= n - 2 && n < cellPath.size) 255 else brightness)
        }
    }

    const val CELL_X = 4
    const val CELL_Y = 8
}

/** Two digits, zero-padded (locale-independent, unlike `"%02d".format`). */
internal fun two(n: Number) = n.toString().padStart(2, '0')
