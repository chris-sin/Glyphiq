package com.glyphiq.core

import com.glyphiq.core.design.DesignEdits.cleared
import com.glyphiq.core.design.DesignEdits.duplicated
import com.glyphiq.core.design.DesignEdits.fill
import com.glyphiq.core.design.DesignEdits.flipped
import com.glyphiq.core.design.DesignEdits.inverted
import com.glyphiq.core.design.DesignEdits.line
import com.glyphiq.core.design.DesignEdits.moved
import com.glyphiq.core.design.DesignEdits.paint
import com.glyphiq.core.design.DesignEdits.timed
import com.glyphiq.core.design.DesignEdits.withFrame
import com.glyphiq.core.design.DesignEdits.without
import com.glyphiq.core.design.DesignFrame
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.design.History
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignEditsTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
    private val blank = DesignFrame.blank(surface)
    private fun DesignFrame.at(x: Int, y: Int) = leds[y * 25 + x]
    private fun DesignFrame.lit() = leds.count { it > 0 }

    @Test
    fun `brushes grow and never paint outside the circle`() {
        assertEquals(1, blank.paint(surface, 12, 12, 200).lit())
        assertEquals(5, blank.paint(surface, 12, 12, 200, brush = 2).lit())
        assertTrue(blank.paint(surface, 12, 12, 200, brush = 3).lit() in 9..21)
        val corner = blank.paint(surface, 0, 0, 255, brush = 3)
        assertTrue((0 until 625).filter { !surface.isLed(it) }.all { corner.leds[it] == 0 })
    }

    @Test
    fun `a fast stroke leaves no gaps`() {
        val f = blank.line(surface, 2, 12, 22, 12, 255)
        assertTrue((2..22).all { f.at(it, 12) == 255 })
        assertEquals(21, f.lit())
    }

    @Test
    fun `fill stops at other brightness`() {
        val ring = blank.line(surface, 0, 10, 24, 10, 255).line(surface, 0, 14, 24, 14, 255)
        val filled = ring.fill(surface, 12, 12, 100)
        assertEquals(100, filled.at(5, 12))
        assertEquals(0, filled.at(12, 5))
        assertEquals(255, filled.at(12, 10))
        assertSame("same value: nothing to do", filled, filled.fill(surface, 12, 12, 100))
    }

    @Test
    fun `invert, flip and clear keep the circle`() {
        val dot = blank.paint(surface, 3, 12, 255)
        assertEquals(255, dot.flipped(surface).at(21, 12))
        assertEquals(surface.leds.size - 1, dot.inverted(surface).lit())
        assertEquals(0, dot.cleared().lit())
        assertEquals(dot, dot.flipped(surface).flipped(surface))
    }

    @Test
    fun `frames are added, moved, removed and timed`() {
        val a = blank.paint(surface, 12, 12, 255)
        var d = GlyphDesign(surface, listOf(a)).duplicated(0).withFrame(1, blank)
        assertEquals(listOf(a, blank), d.frames)
        d = d.moved(1, 0)
        assertEquals(listOf(blank, a), d.frames)
        assertEquals(listOf(a), d.without(0).frames)
        assertEquals(1, d.without(0).without(0).frames.size)
        assertTrue(d.timed(40).frames.all { it.ms == 40 })
    }

    @Test
    fun `history undoes whole commits`() {
        val h = History(0)
        h.commit(1)
        h.commit(1) // no change: no step
        h.commit(2)
        assertEquals(1, h.undo())
        assertEquals(0, h.undo())
        assertNull(h.undo())
        assertEquals(1, h.redo())
        h.commit(5)
        assertFalse("a new change drops the redo steps", h.canRedo)
        assertEquals(1, h.undo())
    }
}
