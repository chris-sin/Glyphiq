package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The held lights' own looks (alarm, in a call) on a small matrix: every setting acts, all stay calm and end dark. */
class HeldLooksSmallTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface
    private val looks = listOf(PhoneEvent.ALARM, PhoneEvent.IN_CALL).flatMap { e -> e.own.map { e to it } }

    private fun play(e: PhoneEvent, look: MomentLook, values: EffectValues, step: Long = 33) =
        ScenePlayer.record(MomentScene(look, values, e.moment(), surface), surface, 8500, step, listOf(GlyphEvent.End(6000)))

    @Test
    fun `every setting changes the light at both its ends, and it ends dark`() {
        val bad = mutableListOf<String>()
        for ((e, look) in looks) {
            val base = play(e, look, look.defaults())
            for (p in look.params) if (p.key !in setOf("plays", "during_s")) for (v in listOf(p.min, p.max)) {
                val frames = play(e, look, look.defaults().with(p.key, v))
                val name = "${look.id} ${p.key}=$v"
                if (v != p.default && frames == base) bad += "$name does nothing"
                assertEquals("$name ends dark", 0, frames.last().litCount)
                assertTrue("$name shows something", frames.any { it.litCount > 5 })
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun `they stay calm at both ends of every setting of their own`() {
        val shared = MomentLook.TRANSITIONS.map { it.key } + listOf("plays", "speed")
        val bad = looks.flatMap { (e, look) ->
            look.params.filter { it.key !in shared }.flatMap { p -> listOf(p.min, p.max).map { look.defaults().with(p.key, it) to "${look.id} ${p.key}=$it" } }
                .mapNotNull { (v, name) -> runCatching { assertCalm(name, play(e, look, v, 16)) }.exceptionOrNull()?.message }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
