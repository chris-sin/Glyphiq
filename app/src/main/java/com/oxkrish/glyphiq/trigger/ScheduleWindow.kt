package com.oxkrish.glyphiq.trigger

import java.util.Calendar
import java.util.TimeZone

/** A part of the day, from [from] until [to] (minutes of the day; overnight when [from] > [to]) on [days] (Monday = bit 0). */
internal class ScheduleWindow(private val from: Int, private val to: Int, private val days: Int) {
    /** Whether [nowMs] is inside it on one of its days. An overnight window belongs to the day it starts. */
    fun contains(nowMs: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        val c = Calendar.getInstance(zone).apply { timeInMillis = nowMs }
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val today = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
        val yesterday = (today + 6) % 7
        fun on(day: Int) = days and (1 shl day) != 0
        return when {
            from == to -> on(today) // all day
            from < to -> on(today) && m in from until to
            m >= from -> on(today)
            m < to -> on(yesterday)
            else -> false
        }
    }
}
