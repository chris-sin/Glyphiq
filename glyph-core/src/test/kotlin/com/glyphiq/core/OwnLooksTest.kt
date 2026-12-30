package com.glyphiq.core

import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone events' own looks: each lights, ends dark, stays calm, and every setting does something. */
class OwnLooksTest(phone: String) : OnEveryPhone(phone) {
    private val own: List<Pair<PhoneEvent, MomentLook>> = PhoneEvent.entries.flatMap { e -> e.own.map { e to it } }

    /** A held light rings this long before it's let go. */
    private val held = 6000L

    private fun play(e: PhoneEvent, look: MomentLook, values: EffectValues, step: Long = 33): Pair<MomentScene, List<GlyphFrame>> {
        val s = MomentScene(look, values, e.moment(), surface)
        val ends = if (e.held) listOf(GlyphEvent.End(held)) else emptyList()
        val until = if (e.held) held + 2500 else s.durationMs
        return s to ScenePlayer.record(s, surface, until, step, ends)
    }

    private fun other(p: EffectParam) = if (p.default - p.min > p.max - p.default) p.min else p.max

    @Test
    fun `every event but volume has ten looks of its own, with unique ids`() {
        for (e in PhoneEvent.entries.filter { it.defaultLook != null }) assertTrue("${e.id} has ${e.own.size}", e.own.size >= 10)
        val ids = own.map { it.second.id } + MomentLooks.all.map { it.id }
        assertEquals("ids are unique", ids.size, ids.toSet().size)
        for ((_, look) in own) assertEquals(look, MomentLooks.byId(look.id))
    }

    @Test
    fun `every own look at both ends of every setting lights and ends dark`() {
        val bad = mutableListOf<String>()
        for ((e, look) in own) for (p in look.params) for (v in listOf(p.min, p.max)) {
            val (s, frames) = play(e, look, look.defaults().with(p.key, v))
            val name = "${e.id} ${look.id} ${p.key}=$v"
            if (frames.none { it.litCount > share(8) }) bad += "$name shows nothing"
            val end = if (e.held) frames.last() else s.render(surface, s.durationMs)
            if (end.litCount > 0) bad += "$name doesn't end dark"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun `every own setting changes the light`() {
        val bad = mutableListOf<String>()
        for ((e, look) in own) {
            val base = play(e, look, look.defaults()).second
            for (p in look.params) if (p.key !in Ignored && p.fits(surface) && base == play(e, look, look.defaults().with(p.key, other(p))).second) bad += "${e.id} ${look.id}: ${p.key}"
        }
        assertTrue("settings that do nothing:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun `the own looks stay calm`() {
        val bad = own.mapNotNull { (e, look) -> runCatching { assertCalm("${e.id} ${look.id}", play(e, look, look.defaults(), 16).second) }.exceptionOrNull()?.message }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    /** How often During repeats needs a During ([SettingsAuditTest] tries it with one). Plays only lengthens a notification: events play once (a held one rings until let go). */
    private val Ignored = setOf("plays", "during_s")
}
