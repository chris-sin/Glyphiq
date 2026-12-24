package com.glyphiq.core

import com.glyphiq.core.show.ShowSpec
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.render.MatrixCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceTest {

    /** Lights of one matrix size shown on another (a simulated phone): never a crash, never blank, always the target's size. */
    @Test
    fun framesAndDesignsMoveBetweenMatrixSizes() {
        val phones = listOf(DeviceProfiles.PHONE_3, DeviceProfiles.PHONE_4A_PRO).map { it.surface as MatrixSurface }
        for (from in phones) for (to in phones) {
            val row = IntArray(from.channelCount) { if (from.isLed(it)) GlyphBrightness.SDK_MAX else 0 }
            val shown = GlyphTrack.preview(to, row)
            assertSame(to, shown.surface)
            assertEquals(minOf(from.leds.size, to.leds.size), shown.litCount)
            val design = GlyphDesign.blank(from)
            assertEquals(to.channelCount, ShowPlayer(to, ShowSpec.Design(design)).next().size)
        }
    }

    /** A Phone (4a) Pro frame simulated on a Phone (3): every LED lands on an LED, in the middle, value kept. */
    @Test
    fun smallerMatrixFitsCentredLedForLed() {
        val big = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val small = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface
        val values = IntArray(small.channelCount) { if (small.isLed(it)) 1 + it else 0 }
        val out = big.fit(values)!!
        val off = (big.size - small.size) / 2
        for (y in 0 until small.size) for (x in 0 until small.size) {
            val at = (y + off) * big.size + x + off
            assertEquals(values[y * small.size + x], out[at])
            if (small.isLed(x, y)) assertTrue("($x, $y) has no LED on the Phone (3)", big.isLed(at))
        }
        assertEquals(values.sum(), out.sum()) // nothing else lit
        assertEquals(12, off + small.size / 2) // centre on centre
        assertSame(values, small.fit(values))
        assertNull(small.fit(IntArray(big.channelCount)))
    }

    private val phone3 = DeviceProfiles.PHONE_3.surface as MatrixSurface

    @Test
    fun `phone 3 matrix is 25x25 with 489 LEDs`() {
        assertEquals(625, phone3.channelCount)
        assertEquals(489, phone3.leds.size)
    }

    @Test
    fun `corners have no LED, centre and edge midpoints do`() {
        assertFalse(phone3.isLed(0, 0))
        assertFalse(phone3.isLed(24, 24))
        assertTrue(phone3.isLed(12, 12))
        assertTrue(phone3.isLed(0, 12))
        assertTrue(phone3.isLed(12, 24))
    }

    @Test
    fun `drawing outside the circle is dropped`() {
        val canvas = MatrixCanvas(phone3)
        canvas.fill(255)
        val frame = canvas.toFrame()
        assertEquals(489, frame.litCount)
        assertEquals(0, frame[0])
    }

    @Test
    fun `hardware conversion maps full brightness to the requested raw value`() {
        val frame = GlyphFrame(phone3, IntArray(625).also { it[0] = 255; it[1] = 128 })
        assertEquals(4095, frame.toHardware(DeviceProfiles.PHONE_3)[0]) // production: SDK raw full scale
        val measured = frame.toHardware(GlyphBrightness.PHONE_3_MEASURED_MAX)
        assertEquals(262_143, measured[0])
        assertEquals(131_586, measured[1]) // 128 * 262143 / 255, rounded
        assertEquals(0, measured[2])
    }

    @Test
    fun `frame clamps brightness to 0-255`() {
        val raw = IntArray(625) { 999 }.also { it[1] = -5 }
        val frame = GlyphFrame(phone3, raw)
        assertEquals(255, frame[0])
        assertEquals(0, frame[1])
    }
}

/**
 * LED positions cross-checked with the known Phone (3) index map.
 */
class LedMapReferenceTest {

    private fun ranges(vararg r: IntRange) = r.flatMap { it.toList() }.toSet()

    private fun ledChannels(s: MatrixSurface) = s.leds.map { it.channel }.toSet()

    @Test
    fun `phone 3 LED indexes match reference`() {
        val expected = ranges(
            9..15, 32..42, 55..69, 79..95, 103..121, 127..147, 152..172, 176..198, 201..223,
            225..399, 401..423, 426..448, 452..472, 477..497, 503..521, 529..545, 555..569,
            582..592, 609..615,
        )
        assertEquals(expected, ledChannels(DeviceProfiles.PHONE_3.surface as MatrixSurface))
    }

    @Test
    fun `13x13 matrix (Phone 4a Pro) LED indexes match reference`() {
        val expected = ranges(4..8, 15..23, 27..37, 40..50, 52..116, 118..128, 131..141, 145..153, 160..164)
        assertEquals(expected, ledChannels(DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface))
    }

    @Test
    fun `phone 4a pro is found by codename in any case`() {
        assertEquals(DeviceProfiles.PHONE_4A_PRO, DeviceProfiles.byCodename("froggerpro"))
        assertEquals(DeviceProfiles.PHONE_4A_PRO, DeviceProfiles.byCodename("FroggerPro"))
        assertEquals(null, DeviceProfiles.byCodename("Frogger")) // the Phone (4a) has a light bar, not a matrix
    }

    @Test
    fun `phone 3 is found by codename`() {
        assertEquals(DeviceProfiles.PHONE_3, DeviceProfiles.byCodename("metroid"))
    }
}
