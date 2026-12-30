package com.oxkrish.glyphiq.glyph

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {
    @Test
    fun `waits twice as long each time, up to its limit, and starts afresh after a success`() {
        val b = Backoff()
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), List(7) { b.next() })
        b.reset()
        assertEquals(1_000L, b.next())
    }
}
