package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EyeEffects
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.scenes.TextScene
import com.glyphiq.core.scenes.TextStyle
import org.junit.Test

/** Prints eye frames as text when GLYPH_PRINT_EYES is set (a quick look without a phone). */
class EyePrintTest {
    @Test
    fun print() {
        if (System.getenv("GLYPH_PRINT_EYES") == null) return
        val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val shades = " .:-=+*#%@"
        for (e in EyeEffects.all) {
            val lights = LiveLights(surface, e)
            var row = IntArray(0)
            for (f in 0L until 45) row = lights.next(DemoGroove.at(f))
            println(e.id)
            for (y in 0 until 25) println((0 until 25).joinToString("") { x ->
                if (!surface.isLed(x, y)) "  " else shades[(row[y * 25 + x] * 9 / 4095)].toString().repeat(2)
            })
        }
    }
}

/** Prints text styles in several fonts when GLYPH_PRINT_TEXT is set. */
class TextPrintTest {
    @Test
    fun print() {
        if (System.getenv("GLYPH_PRINT_TEXT") == null) return
        TextRasterizers.platform = AwtTextRasterizer
        val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val shades = " .:-=+*#%@"
        for (font in listOf(TextFont.SANS, TextFont.SERIF))
            for (style in TextStyle.entries) {
                val scene = TextScene("GLYPHS", style, 5, font)
                val t = if (style.name.endsWith("SCROLL")) 1500L else 200L
                val f = scene.render(surface, t)
                println("$font $style")
                for (y in 0 until 25) println((0 until 25).joinToString("") { x ->
                    if (!surface.isLed(x, y)) "  " else shades[f[y * 25 + x] * 9 / 255].toString().repeat(2)
                })
            }
        TextRasterizers.platform = null
    }
}

/** Prints every moment light look (notification, then call) when GLYPH_PRINT_MOMENTS is set. */
class MomentPrintTest {
    @Test
    fun print() {
        if (System.getenv("GLYPH_PRINT_MOMENTS") == null) return
        val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val shades = " .:-=+*#%@"
        // A made-up icon: a filled square with a hole, as an app's small icon would arrive.
        val icon = IntArray(625) { i -> val x = i % 25; val y = i / 25; if (x in 5..19 && y in 5..19 && !(x in 10..14 && y in 10..14)) 255 else 0 }
        val at = System.getenv("GLYPH_PRINT_AT")?.toLongOrNull() ?: 1200L
        // GLYPH_PRINT_NAME="First Second" (a caller) and GLYPH_PRINT_LOOK=<id> narrow it down.
        val name = System.getenv("GLYPH_PRINT_NAME")?.split(" ", limit = 2)
        val only = System.getenv("GLYPH_PRINT_LOOK")?.split(",")
        for (look in (PhoneEvent.entries.flatMap { it.own } + BatteryLight.entries.flatMap { it.own }.filterIsInstance<MomentLook>() + MomentLooks.all).filter { only == null || it.id in only }) {
            for (kind in if (System.getenv("GLYPH_PRINT_KIND") == "notify") listOf(MomentKind.NOTIFICATION) else MomentKind.entries) {
                val moment = when {
                    name != null -> Moment(kind, name[0], name.getOrElse(1) { "" }, icon)
                    kind == MomentKind.CALL -> Moment(kind, "John", "Doe", icon)
                    else -> Moment(kind, "Mum", "Messages", icon, level = 42)
                }
                val s = MomentScene(look, look.defaults(), moment)
                val f = s.render(surface, at).toIntArray()
                println("${look.title} $kind ${s.durationMs} ms")
                for (y in 0 until 25) println((0 until 25).joinToString("") { x ->
                    if (!surface.isLed(x, y)) "  " else shades[(f[y * 25 + x] * 9 / 255)].toString().repeat(2)
                })
            }
        }
    }
}
