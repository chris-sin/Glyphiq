package com.glyphiq.preview

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.LedShape
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.render.LedLook
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import kotlin.math.roundToInt

/**
 * Draws a frame the way the back of the phone looks: black body, unlit LEDs faintly visible,
 * lit LEDs white with a perceptual (gamma) curve. Only surface geometry is used, so any future
 * surface type renders without changes here.
 */
object FrameImage {

    private fun ledColor(brightness: Int): Color = LedLook.grey(brightness).let { Color(it, it, it) }

    fun render(frame: GlyphFrame, cell: Int = 16): BufferedImage {
        val s = frame.surface
        val img = BufferedImage(side(s.width, cell, cell), side(s.height, cell, cell), BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        draw(g, frame, cell, cell)
        g.dispose()
        return img
    }

    fun draw(g: Graphics2D, frame: GlyphFrame, cell: Int, pad: Int) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val s: GlyphSurface = frame.surface
        g.color = Color.BLACK
        g.fillRect(0, 0, side(s.width, cell, pad), side(s.height, cell, pad))
        val gap = cell * 0.18
        for (led in s.leds) {
            g.color = ledColor(frame[led.channel])
            val x = pad + led.x * cell + gap / 2
            val y = pad + led.y * cell + gap / 2
            val w = led.w * cell - gap
            val h = led.h * cell - gap
            g.fill(
                when (led.shape) {
                    LedShape.ROUND -> Ellipse2D.Double(x, y, w, h)
                    LedShape.BAR -> RoundRectangle2D.Double(x, y, w, h, h, h)
                    LedShape.SQUARE -> RoundRectangle2D.Double(x, y, w, h, cell * 0.2, cell * 0.2)
                }
            )
        }
    }

    /** [frames] side by side in one image, to see a light's moments at a glance. */
    fun sheet(frames: List<GlyphFrame>, cell: Int = 8): BufferedImage {
        val one = frames.map { render(it, cell) }
        val img = BufferedImage(one.sumOf { it.width }, one.maxOf { it.height }, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        var x = 0
        for (f in one) { g.drawImage(f, x, 0, null); x += f.width }
        g.dispose()
        return img
    }

    /** Labelled [rows] (a name and an image each) one under another, on black. */
    fun page(rows: List<Pair<String, BufferedImage>>): BufferedImage {
        val label = 18
        val img = BufferedImage(rows.maxOf { it.second.width }, rows.sumOf { it.second.height + label }, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 13)
        var y = 0
        for ((name, image) in rows) {
            g.color = Color(0x9A, 0x9A, 0x9A)
            g.drawString(name, 4, y + 14)
            g.drawImage(image, 0, y + label, null)
            y += image.height + label
        }
        g.dispose()
        return img
    }

    /** Pixels along one side: [units] cells plus [pad] on both ends. */
    private fun side(units: Float, cell: Int, pad: Int) = (units * cell).roundToInt() + pad * 2
}
