package com.oxkrish.glyphiq.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The slider picks from a list: the default must be one of its stops. */
class ProgressStillTest {
    @Test
    fun `from 2 minutes to 2 hours, 15 minutes by default`() {
        val steps = TriggerSettings.PROGRESS_STILL
        assertEquals(2, steps.first())
        assertEquals(120, steps.last())
        assertEquals(15, TriggerSettings.PROGRESS_STILL_DEFAULT)
        assertTrue(TriggerSettings.PROGRESS_STILL_DEFAULT in steps)
        assertEquals(steps.sorted().distinct(), steps)
    }
}
