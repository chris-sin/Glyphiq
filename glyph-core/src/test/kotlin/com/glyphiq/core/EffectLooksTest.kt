package com.glyphiq.core

import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.EffectLook
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.matches
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The light effects library as moment lights: every music effect plays as a notification and a call. */
class EffectLooksTest(phone: String) : OnEveryPhone(phone) {
    private val notify = Moment(MomentKind.NOTIFICATION, "Alex", "Messages")
    private val call = Moment(MomentKind.CALL, "Alex", "Lopez")

    /** Frames of a call's 300 ms fade-in: the effect's own flash guard runs before the fade, so it's checked from here. */
    private val FADE_IN = 20

    @Test
    fun `every library effect lights at once, keeps the flash limit and ends dark`() {
        for (look in EffectLooks.all) {
            val s = MomentScene(look, look.defaults(), notify, surface)
            val frames = ScenePlayer.record(s, surface, s.durationMs, 16)
            assertTrue("${look.id} lit within 0.25 s", frames.take(16).any { it.litCount > 0 })
            assertEquals("${look.id} ends dark", 0, s.render(surface, s.durationMs).litCount)
            assertFlashLimit(look.id, frames.drop(FADE_IN))

            val c = MomentScene(look, look.defaults(), call, surface)
            val rung = ScenePlayer.record(c, surface, 4000, 16, listOf(GlyphEvent.End(3000)))
            assertEquals("${look.id} call ends dark", 0, c.render(surface, c.durationMs).litCount)
            assertFlashLimit("${look.id} call", rung.drop(FADE_IN))
        }
    }

    @Test
    fun `a frame depends only on its time`() {
        for (look in EffectLooks.all.filterIndexed { i, _ -> i % 7 == 0 }) {
            val fresh = MomentScene(look, look.defaults(), notify, surface).render(surface, 1200).toIntArray()
            val s = MomentScene(look, look.defaults(), notify, surface)
            s.render(surface, 2500)
            assertTrue("${look.id} after going back", fresh.contentEquals(s.render(surface, 1200).toIntArray()))
        }
    }

    @Test
    fun `library ids resolve, never clash, and keep music sync out`() {
        val ids = (MomentLooks.all + EffectLooks.all).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val halo = MomentLooks.byId("fx:halo")
        assertTrue(halo is EffectLook)
        assertNull(MomentLooks.byId("halo"))
        assertTrue(EffectLooks.all.none { look -> look.params.any { it.group == ParamGroup.MUSIC } })
        assertTrue(EffectLooks.all.size == RingtoneEffects.all.count { it.section != "Album art and pictures" })
        assertTrue(EffectLooks.all.any { it.matches("night drive") })
    }

    @Test
    fun `every battery light plays its own looks and the library at its level, ending dark`() {
        for (light in BatteryLight.entries) for (look in light.own + EffectLooks.all.take(3)) {
            val scene = BatteryLooks.scene(look, look.defaults(), 42, surface)
            val frames = ScenePlayer.record(scene, surface, scene.durationMs, 33)
            assertTrue("${light.id} ${look.id} shows something", frames.any { it.litCount > share(5) })
            assertEquals("${light.id} ${look.id} ends dark", 0, scene.render(surface, scene.durationMs).litCount)
            assertEquals(look, BatteryLooks.byId(light, look.id))
        }
    }

    @Test
    fun `text effects show the name`() {
        val look = EffectLooks.all.first { it.effect.defaultText != null }
        val a = MomentScene(look, look.defaults(), Moment(MomentKind.NOTIFICATION, "Ann"), surface).render(surface, 1500)
        val b = MomentScene(look, look.defaults(), Moment(MomentKind.NOTIFICATION, "Zoe"), surface).render(surface, 1500)
        assertTrue(a != b)
    }
}
