package com.glyphiq.core

import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * A way to look at effects moving, not a check: GLYPH_STRIP=balance,warp (ids or the starts of them,
 * `all` for every one) draws each as a row of frames over two beats of [DemoGroove], for each phone, in
 * build/effect-strips/<phone>-<page>.png. `warp:spin=-1` sets a setting. The first frame is on a beat.
 */
class EffectStripTest(private val phone: String) : OnEveryPhone(phone) {
    @Test
    fun `draw effect strips`() {
        val asked = System.getenv("GLYPH_STRIP")?.split(',').orEmpty().filter { it.isNotBlank() }
        assumeTrue("GLYPH_STRIP not set", asked.isNotEmpty())
        val rows = asked.flatMap { ask ->
            val (name, sets) = ask.split(':').let { it[0] to it.drop(1).map { s -> s.split('=') } }
            RingtoneEffects.on(surface).filter { name == "all" || it.id.startsWith(name) }.map { e ->
                e to sets.fold(e.defaults()) { v, (k, x) -> v.with(k, x.toFloat()) }
            }
        }
        // Large: five frames of one beat, big enough to judge a drawing by. Small strips flatter it.
        val large = System.getenv("GLYPH_STRIP_LARGE") == "1"
        val tile0 = if (large) 375 else TILE
        val perPage = if (large) 4 else ROWS
        val frames = if (large) 5 else FRAMES
        val step = if (large) 6 else STEP
        val dir = File("build/effect-strips").apply { mkdirs() }
        val cell = maxOf(3, tile0 / surface.size)
        val tile = cell * surface.size + 6
        rows.chunked(perPage).forEachIndexed { page, part ->
            val img = BufferedImage(frames * tile, part.size * (tile + LABEL), BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            part.forEachIndexed { r, (e, v) ->
                val top = r * (tile + LABEL)
                g.color = Color.WHITE
                g.drawString(e.id, 4, top + 11)
                val lights = LiveLights(surface, e, v)
                val all = (0L until WARM_UP + frames * step).map { lights.next(DemoGroove.at(it)) }
                for (k in 0 until frames) for (led in surface.leds) {
                    val b = all[WARM_UP + 2 + k * step][led.channel] / 4095f
                    val grey = (26 + 229 * Math.pow(b.toDouble(), 0.6)).toInt().coerceIn(0, 255)
                    g.color = Color(grey, grey, grey)
                    g.fillOval(k * tile + led.x.toInt() * cell, top + LABEL + led.y.toInt() * cell, cell - 1, cell - 1)
                }
            }
            g.dispose()
            ImageIO.write(img, "png", File(dir, "$phone-${page + 1}.png"))
        }
    }

    private companion object {
        const val TILE = 125
        const val LABEL = 14
        const val ROWS = 9
        const val FRAMES = 12
        const val STEP = 5
        const val WARM_UP = 240
    }
}
