package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scenes.BatteryScene
import com.glyphiq.core.scenes.ClockScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The battery and the clock as still frames on the Phone (4a) Pro, where they are always-on toys. */
class SmallToysTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface

    private fun still(s: GlyphScene, event: GlyphEvent) = s.run { reset(); onEvent(event); render(surface, 0) }

    @Test
    fun `battery numbers fit and a fuller battery never lights less of its scale`() {
        for (look in 0 until 5) for (number in 0..1) {
            val s = BatteryScene().apply { setOption(BatteryScene.LOOK, look); setOption("number", number) }
            var before = 0
            for (level in 0..100) {
                val lit = still(s, GlyphEvent.Battery(0, level, false)).litCount
                assertEquals("look $look at $level", 0, s.lostText)
                // Without the number only the scale is left (Digits always shows it).
                if (number == 0 && look != 3) assertTrue("look $look at $level", lit >= before)
                before = lit
            }
        }
    }

    @Test
    fun `the time fits at every minute on every clock face`() {
        for (face in 0 until 5) for (format in 1..2) {
            val s = ClockScene().apply { setOption(ClockScene.FACE, face); setOption("format", format) }
            for (minute in 0 until 24 * 60) {
                still(s, GlyphEvent.Clock(0, minute * 60_000L))
                assertEquals("face $face at ${minute / 60}:${minute % 60}", 0, s.lostText)
            }
        }
    }
}
