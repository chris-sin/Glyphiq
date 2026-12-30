package com.glyphiq.core.render

import kotlin.math.max

/** Typefaces for text on the matrix. [PIXEL] and [SPACE] are built in; the others need a platform [TextRasterizer]. Saved by position: only add at the end. */
enum class TextFont(val label: String) {
    PIXEL("Pixel"),
    SANS("Sans"),
    CONDENSED("Condensed"),
    SERIF("Serif"),
    HANDWRITTEN("Handwritten"),
    CASUAL("Casual"),
    NTYPE("NType"),
    NDOT("Ndot"),
    SPACE("Space saga"),
}

/** Text as LED coverage: [width] x [height], each 0..1 (soft edges for anti-aliased fonts). */
class TextBitmap(val width: Int, val height: Int, val coverage: FloatArray) {
    operator fun get(x: Int, y: Int): Float = coverage[y * width + x]

    companion object {
        val EMPTY = TextBitmap(0, 0, FloatArray(0))
    }
}

/**
 * Draws text into LED-sized bitmaps: capitals [height] LEDs tall; if [maxWidth] is set, a wider
 * result is squeezed to it. Must be deterministic (same input, same bitmap).
 */
fun interface TextRasterizer {
    fun render(text: String, font: TextFont, height: Int, maxWidth: Int?): TextBitmap
}

/**
 * Where text effects get their letters. Core can't draw system fonts (no Android or AWT here):
 * the app sets [platform] at start-up (Android fonts), the desktop previewer and tests may set an
 * AWT one. Without it, every font falls back to [PixelRasterizer].
 */
object TextRasterizers {
    @Volatile
    var platform: TextRasterizer? = null

    fun forFont(font: TextFont): TextRasterizer =
        when (font) {
            TextFont.PIXEL -> PixelRasterizer
            TextFont.SPACE -> SpaceLetters
            else -> platform ?: PixelRasterizer
        }
}

/** The built-in 3x5 [PixelFont], scaled by whole numbers to the height asked for. */
object PixelRasterizer : TextRasterizer {
    override fun render(text: String, font: TextFont, height: Int, maxWidth: Int?): TextBitmap {
        if (text.isEmpty()) return TextBitmap.EMPTY
        val scale = max(1, height / PixelFont.HEIGHT)
        val glyphs = PixelFont.plain(text).map(PixelFont::glyph)
        val width = (glyphs.sumOf { it[0].length + PixelFont.TRACKING } - PixelFont.TRACKING) * scale
        val h = PixelFont.HEIGHT * scale
        val out = FloatArray(width * h)
        var cx = 0
        for (g in glyphs) {
            for ((gy, row) in g.withIndex()) for ((gx, c) in row.withIndex()) {
                if (c == '.' || c == ' ') continue
                for (sy in 0 until scale) for (sx in 0 until scale) out[(gy * scale + sy) * width + cx + gx * scale + sx] = 1f
            }
            cx += (g[0].length + PixelFont.TRACKING) * scale
        }
        return TextBitmap(width, h, out)
    }
}

/**
 * A [TextRasterizer] for real typefaces: the platform draws the text [SS] times larger than the
 * LEDs ([drawLarge]); this shrinks it onto the LED grid by averaging, so curves get soft edges,
 * then firms up the strokes so small letters stay readable. Shared by the Android and desktop
 * implementations, so letters look the same everywhere.
 */
abstract class SupersampledRasterizer : TextRasterizer {
    /**
     * Draws [text] in [font] with capital letters [capPx] tall, white on black, and returns its
     * coverage cropped to the cap top and baseline (height = [capPx]), width = the text's advance.
     */
    protected abstract fun drawLarge(text: String, font: TextFont, capPx: Int): TextBitmap

    override fun render(text: String, font: TextFont, height: Int, maxWidth: Int?): TextBitmap {
        if (text.isBlank()) return TextBitmap(maxOf(1, height / 2), height, FloatArray(maxOf(1, height / 2) * height))
        val big = drawLarge(text, font, height * SS)
        if (big.width == 0) return TextBitmap.EMPTY
        val natural = (big.width + SS - 1) / SS
        val width = if (maxWidth != null) minOf(natural, maxWidth) else natural
        val sx = big.width.toFloat() / width
        val sy = big.height.toFloat() / height
        val out = FloatArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            for (j in 0 until SS) for (i in 0 until SS) {
                val bx = ((x + (i + 0.5f) / SS) * sx).toInt().coerceIn(0, big.width - 1)
                val by = ((y + (j + 0.5f) / SS) * sy).toInt().coerceIn(0, big.height - 1)
                sum += big[bx, by]
            }
            out[y * width + x] = firm(sum / (SS * SS))
        }
        return TextBitmap(width, height, out)
    }

    /** Half-covered LEDs read as part of the stroke; faint fringes fade out. */
    private fun firm(c: Float): Float {
        val t = ((c - 0.12f) / 0.5f).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    companion object {
        const val SS = 8
    }
}
