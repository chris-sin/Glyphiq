package com.glyphiq.core

import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.ringtone.matches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The effect picker's search. */
class EffectSearchTest {
    private fun find(q: String, all: List<Tunable> = RingtoneEffects.all) = all.filter { it.matches(q) }.map { it.id }

    @Test
    fun `blank finds everything, nonsense finds nothing`() {
        assertEquals(RingtoneEffects.all.size, find("  ").size)
        assertEquals(emptyList<String>(), find("zzqx"))
    }

    @Test
    fun `titles, sections and descriptions are found, in any case and without accents`() {
        assertTrue("neon-sign" in find("NEON"))
        assertTrue("oscilloscope" in find("scope")) // inside a title
        assertEquals(RingtoneEffects.all.filter { it.section == "City" }.map { it.id }.toSet(), find("city").toSet() intersect RingtoneEffects.all.filter { it.section == "City" }.map { it.id }.toSet())
        assertTrue("turntable" in find("rétro"))
        assertEquals(listOf("night-drive"), find("night drive")) // every word must match
    }

    @Test
    fun `moment looks are searched the same way`() {
        assertTrue(MomentLooks.all.isNotEmpty() && find("heart", MomentLooks.all).isNotEmpty())
    }
}
