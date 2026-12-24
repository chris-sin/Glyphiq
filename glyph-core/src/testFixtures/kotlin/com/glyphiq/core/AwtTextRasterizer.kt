package com.glyphiq.core

import com.glyphiq.core.render.SupersampledRasterizer
import com.glyphiq.core.render.TextBitmap
import com.glyphiq.core.render.TextFont
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage

/** Desktop fonts for tests and the light gallery (the app uses Android's). Logical AWT fonts stand in for each [TextFont]. */
object AwtTextRasterizer : SupersampledRasterizer() {
    private fun awtFont(font: TextFont): Font = when (font) {
        TextFont.SERIF -> Font(Font.SERIF, Font.BOLD, 10)
        TextFont.CONDENSED, TextFont.NDOT, TextFont.NTYPE -> Font(Font.SANS_SERIF, Font.PLAIN, 10)
        TextFont.HANDWRITTEN, TextFont.CASUAL -> Font(Font.SERIF, Font.BOLD or Font.ITALIC, 10)
        else -> Font(Font.SANS_SERIF, Font.BOLD, 10)
    }

    override fun drawLarge(text: String, font: TextFont, capPx: Int): TextBitmap {
        val probe = BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY).createGraphics()
        var f = awtFont(font)
        // Size so that a capital H is capPx tall.
        val capAt10 = f.createGlyphVector(probe.fontRenderContext, "H").visualBounds.height
        // Lower case with descenders: shrink so cap top to descender bottom fits capPx (as on Android).
        val descAt10 = f.createGlyphVector(probe.fontRenderContext, text).visualBounds.maxY.coerceIn(0.0, capAt10)
        f = f.deriveFont((10 * capPx / (capAt10 + descAt10)).toFloat())
        val baseline = (capPx - capPx * descAt10 / (capAt10 + descAt10)).toInt()
        val metrics = probe.getFontMetrics(f)
        val width = metrics.stringWidth(text).coerceAtLeast(1)
        val img = BufferedImage(width, capPx, BufferedImage.TYPE_BYTE_GRAY)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.font = f
        g.drawString(text, 0, baseline) // cap top at the top edge, descenders (if any) down to the bottom
        g.dispose()
        val raster = img.raster
        return TextBitmap(width, capPx, FloatArray(width * capPx) { raster.getSample(it % width, it / width, 0) / 255f })
    }
}
