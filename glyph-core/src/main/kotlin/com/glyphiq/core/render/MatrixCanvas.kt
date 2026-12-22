package com.glyphiq.core.render

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.device.MatrixSurface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Drawing surface for a dot matrix of any size. Anything drawn where there is no LED is dropped,
 * so what you see in a preview is exactly what the phone can show.
 *
 * Overlapping draws keep the brighter value (LEDs add light, they don't paint over each other).
 */
class MatrixCanvas(val surface: MatrixSurface) {

    val size: Int get() = surface.size
    val center: Double get() = (size - 1) / 2.0

    private val pixels = IntArray(surface.channelCount)

    fun clear() = pixels.fill(0)

    fun set(x: Int, y: Int, brightness: Int) {
        if (!surface.isLed(x, y)) return
        pixels[y * size + x] = brightness.coerceIn(0, MAX_BRIGHTNESS)
    }

    fun light(x: Int, y: Int, brightness: Int = MAX_BRIGHTNESS) {
        if (!surface.isLed(x, y)) return
        val i = y * size + x
        val v = brightness.coerceIn(0, MAX_BRIGHTNESS)
        if (v > pixels[i]) pixels[i] = v
    }

    fun get(x: Int, y: Int): Int = if (surface.isLed(x, y)) pixels[y * size + x] else 0

    fun fill(brightness: Int) {
        for (y in 0 until size) for (x in 0 until size) light(x, y, brightness)
    }

    fun rect(x: Int, y: Int, w: Int, h: Int, brightness: Int = MAX_BRIGHTNESS, filled: Boolean = true) {
        for (yy in y until y + h) for (xx in x until x + w) {
            if (filled || yy == y || yy == y + h - 1 || xx == x || xx == x + w - 1) light(xx, yy, brightness)
        }
    }

    /** Bresenham line. */
    fun line(x0: Int, y0: Int, x1: Int, y1: Int, brightness: Int = MAX_BRIGHTNESS) {
        var x = x0
        var y = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            light(x, y, brightness)
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
    }

    /** Anti-aliased ring of [radius] around ([cx], [cy]); defaults to the matrix centre. */
    fun ring(
        radius: Double,
        brightness: Int = MAX_BRIGHTNESS,
        thickness: Double = 1.0,
        cx: Double = center,
        cy: Double = center,
    ) {
        for (y in 0 until size) for (x in 0 until size) {
            val coverage = ringCoverage(x, y, radius, thickness, cx, cy)
            if (coverage > 0) light(x, y, (brightness * coverage).roundToInt())
        }
    }

    /** How much of LED ([x], [y]) a ring of [radius], [thickness] wide, covers (0..1). */
    internal fun ringCoverage(x: Int, y: Int, radius: Double, thickness: Double, cx: Double = center, cy: Double = center): Double =
        (thickness / 2 + 0.5 - abs(hypot(x - cx, y - cy) - radius)).coerceIn(0.0, 1.0)

    /** The matrix's outline, or the ring [inset] LEDs inside it: whole and one LED wide, where a [ring] near the edge would break. */
    fun rim(brightness: Int = MAX_BRIGHTNESS, inset: Int = 0) {
        val depth = surface.depth
        for (i in pixels.indices) if (depth[i] == inset) pixels[i] = maxOf(pixels[i], brightness.coerceIn(0, MAX_BRIGHTNESS))
    }

    fun disc(radius: Double, brightness: Int = MAX_BRIGHTNESS, cx: Double = center, cy: Double = center) {
        for (y in 0 until size) for (x in 0 until size) {
            val coverage = (radius + 0.5 - hypot(x - cx, y - cy)).coerceIn(0.0, 1.0)
            if (coverage > 0) light(x, y, (brightness * coverage).roundToInt())
        }
    }

    /** Draws [rows] ('#' = lit, '.' or ' ' = off) at [x], [y]; each sprite pixel becomes [scale] x [scale] LEDs. */
    fun sprite(rows: List<String>, x: Int, y: Int, brightness: Int = MAX_BRIGHTNESS, scale: Int = 1) {
        rows.forEachIndexed { dy, row ->
            row.forEachIndexed { dx, c ->
                if (c == '.' || c == ' ') return@forEachIndexed
                for (sy in 0 until scale) for (sx in 0 until scale) light(x + dx * scale + sx, y + dy * scale + sy, brightness)
            }
        }
    }

    /** Draws [text] in [PixelFont] at [scale]; returns its width in LEDs. */
    fun text(text: String, x: Int, y: Int, brightness: Int = MAX_BRIGHTNESS, scale: Int = 1): Int {
        var cx = x
        for (ch in text.uppercase()) {
            val glyph = PixelFont.glyph(ch)
            sprite(glyph, cx, y, brightness, scale)
            cx += (glyph[0].length + PixelFont.TRACKING) * scale
        }
        return cx - x - PixelFont.TRACKING * scale
    }

    /** Draws [text] in [PixelFont], centred across the matrix. */
    fun textCentered(text: String, y: Int, brightness: Int = MAX_BRIGHTNESS) {
        text(text, ((size - PixelFont.width(text)) / 2.0).roundToInt(), y, brightness)
    }

    /** Multiplies every LED by [k] (0..1): for fades. */
    fun scale(k: Double) {
        if (k >= 1.0) return
        val f = k.coerceAtLeast(0.0)
        for (i in pixels.indices) pixels[i] = (pixels[i] * f).roundToInt()
    }

    fun toFrame(): GlyphFrame = GlyphFrame(surface, pixels)

}
