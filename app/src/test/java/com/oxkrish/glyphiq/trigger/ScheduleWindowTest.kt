package com.oxkrish.glyphiq.trigger

import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleWindowTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val everyDay = 0x7F
    private val monday = 1

    /** 5 January 2026 is a Monday. */
    private fun ScheduleWindow.at(day: Int, hour: Int, minute: Int = 0) =
        contains(LocalDateTime.of(2026, 1, 4 + day, hour, minute).atZone(zone).toInstant().toEpochMilli(), TimeZone.getTimeZone(zone))

    @Test
    fun `a window by day runs from its start until its end`() {
        val w = ScheduleWindow(9 * 60, 17 * 60, everyDay)
        assertFalse(w.at(1, 8, 59))
        assertTrue(w.at(1, 9))
        assertTrue(w.at(1, 16, 59))
        assertFalse(w.at(1, 17))
    }

    @Test
    fun `a night belongs to the day it starts`() {
        val w = ScheduleWindow(22 * 60, 7 * 60, monday)
        assertTrue(w.at(1, 23))
        assertTrue("Tuesday morning is Monday's night", w.at(2, 6, 59))
        assertFalse(w.at(2, 7))
        assertFalse("Tuesday's own night", w.at(2, 23))
        assertFalse("Monday morning is Sunday's night", w.at(1, 6))
    }

    @Test
    fun `the same start and end is the whole day`() {
        val w = ScheduleWindow(60, 60, monday)
        assertTrue(w.at(1, 0))
        assertTrue(w.at(1, 23, 59))
        assertFalse(w.at(2, 12))
    }
}
