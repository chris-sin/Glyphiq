package com.glyphiq.core

import com.glyphiq.core.device.MatrixClaims
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The matrix always goes back to the phone, or its own lights (timer, Flip to Glyph) stay hidden. */
class MatrixClaimsTest {
    private val claims = MatrixClaims()

    @Test
    fun `a light over an idle visualizer hands the matrix back`() {
        claims.hold("visualizer")
        assertTrue(claims.letGo("visualizer")) // the music stopped; the mode stays on
        claims.hold("trigger")
        assertTrue(claims.letGo("trigger"))
    }

    @Test
    fun `a light over a playing mode leaves it the matrix`() {
        claims.hold("visualizer")
        claims.hold("trigger")
        assertFalse(claims.letGo("trigger"))
        assertTrue(claims.letGo("visualizer"))
    }

    @Test
    fun `a mode that ends under a light leaves the handing back to the light`() {
        claims.hold("visualizer")
        claims.hold("trigger")
        assertFalse(claims.letGo("visualizer"))
        assertTrue(claims.letGo("trigger"))
    }

    @Test
    fun `every frame may claim, and only a holder hands back`() {
        assertFalse(claims.letGo("trigger"))
        repeat(3) { claims.hold("trigger") }
        assertTrue(claims.letGo("trigger"))
        assertFalse(claims.letGo("trigger"))
    }
}
