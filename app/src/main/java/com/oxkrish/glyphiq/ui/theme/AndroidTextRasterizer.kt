package com.oxkrish.glyphiq.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.glyphiq.core.render.SupersampledRasterizer
import com.glyphiq.core.render.TextBitmap
import com.glyphiq.core.render.TextFont
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/**
 * Text effects' letters in Android's fonts (installed in GlyphiqApplication): the phone's own
 * sans, condensed, serif, handwritten and casual families, and Nothing's NType and Ndot
 * ([NothingFonts]; plain sans elsewhere). Core turns the large drawing into LEDs.
 */
object AndroidTextRasterizer : SupersampledRasterizer() {
    private val typefaces = ConcurrentHashMap<TextFont, Typeface>()

    fun typeface(font: TextFont): Typeface = typefaces.getOrPut(font) {
        when (font) {
            TextFont.PIXEL -> Typeface.MONOSPACE
            TextFont.SANS -> Typeface.create("sans-serif", Typeface.BOLD)
            TextFont.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            TextFont.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            TextFont.HANDWRITTEN -> Typeface.create("cursive", Typeface.BOLD)
            TextFont.CASUAL -> Typeface.create("casual", Typeface.NORMAL)
            TextFont.NTYPE -> NothingFonts.ntypeHeadline ?: Typeface.create("sans-serif", Typeface.BOLD)
            TextFont.NDOT -> NothingFonts.ndot ?: Typeface.MONOSPACE
            TextFont.SPACE -> Typeface.create("sans-serif-black", Typeface.BOLD) // for the name in the picker: core draws its letters
        }
    }

    override fun drawLarge(text: String, font: TextFont, capPx: Int): TextBitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typeface(font)
            textSize = 100f
            color = android.graphics.Color.WHITE
        }
        // Size so that a capital H is capPx tall (less when descenders need room below the baseline).
        val bounds = Rect()
        paint.getTextBounds("H", 0, 1, bounds)
        val capAt100 = bounds.height().coerceAtLeast(1)
        // Lower case with descenders (g, y, p...): shrink so cap top to descender bottom fits capPx.
        paint.getTextBounds(text, 0, text.length, bounds)
        val descAt100 = bounds.bottom.coerceIn(0, capAt100)
        paint.textSize = 100f * capPx / (capAt100 + descAt100)
        val baseline = capPx - capPx * descAt100 / (capAt100 + descAt100)
        // A little room on the right for slanted letters that reach past their advance.
        val width = (ceil(paint.measureText(text)).toInt() + if (font == TextFont.HANDWRITTEN) capPx / 6 else 0).coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, capPx, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, 0f, baseline.toFloat(), paint)
        val pixels = IntArray(width * capPx)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, capPx)
        bitmap.recycle()
        return TextBitmap(width, capPx, FloatArray(pixels.size) { (pixels[it] ushr 24) / 255f })
    }
}
