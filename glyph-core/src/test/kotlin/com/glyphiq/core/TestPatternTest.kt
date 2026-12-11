package com.glyphiq.core

import com.glyphiq.core.debug.PatternKind
import com.glyphiq.core.debug.PatternSpec
import com.glyphiq.core.debug.TestPattern
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestPatternTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    @Test
    fun `every pattern lights only real LEDs, within the level, deterministically`() {
        for (kind in PatternKind.entries) for (rotate in listOf(0, 90, 270)) {
            val spec = PatternSpec(kind, level = 0.8f, rotate = rotate, mirror = rotate == 90)
            for (t in listOf(0L, 700L, 5000L)) {
                val v = TestPattern.render(surface, spec, t)
                assertArrayEquals(v, TestPattern.render(surface, spec, t), 0f)
                assertTrue("$kind is dark", v.any { it > 0f })
                for (i in v.indices) {
                    assertTrue("$kind $i = ${v[i]}", v[i] in 0f..0.8f)
                    if (!surface.isLed(i % surface.size, i / surface.size)) assertEquals(0f, v[i])
                }
            }
        }
    }

    @Test
    fun `cursor lights exactly its LED and raw scales to full scale`() {
        val raw = TestPattern.raw(surface, PatternSpec(PatternKind.CURSOR, x = 3, y = 12), 0, 4095)
        assertEquals(1, raw.count { it > 0 })
        assertEquals(4095, raw[12 * 25 + 3])
    }

    @Test
    fun `halves are half and full, blink goes dark, invert and floor apply`() {
        val v = TestPattern.render(surface, PatternSpec(PatternKind.HALVES), 0)
        assertEquals(0.5f, v[12 * 25 + 2], 1e-6f)
        assertEquals(1f, v[12 * 25 + 22], 1e-6f)
        assertTrue(TestPattern.render(surface, PatternSpec(PatternKind.SOLID, blinkHz = 1f), 600).all { it == 0f })
        val inv = TestPattern.render(surface, PatternSpec(PatternKind.CURSOR, invert = true, floor = 0.1f), 0)
        assertEquals(0.1f, inv[12 * 25 + 12], 1e-6f)
        assertEquals(1f, inv[0 * 25 + 12], 1e-6f)
    }

    @Test
    fun `index scan visits every LED once per cycle`() {
        val leds = surface.leds.size
        val seen = (0 until leds).map { t -> TestPattern.render(surface, PatternSpec(PatternKind.SCAN, speed = 1f), t * 1000L).indexOfFirst { it > 0f } }
        assertEquals(leds, seen.toSet().size)
    }
}
