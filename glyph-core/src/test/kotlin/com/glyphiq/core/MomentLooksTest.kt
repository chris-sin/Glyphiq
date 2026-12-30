package com.glyphiq.core

import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.Centrepieces
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.glyphiq.core.render.Transitions
import org.junit.Test

/** The moment lights (calls and notifications): every look, at every setting's ends, for both kinds. */
class MomentLooksTest(phone: String) : OnEveryPhone(phone) {
    private val icon = IntArray(625) { i -> val x = i % 25; val y = i / 25; if (x in 5..19 && y in 5..19 && (x + y) % 3 != 0) 220 else 0 }

    private fun moment(kind: MomentKind, withIcon: Boolean = true) =
        Moment(kind, "Alexandra Maria", if (kind == MomentKind.CALL) "Lopez" else "Messages", if (withIcon) icon else null)

    /** The defaults, then each setting at its lowest and highest. */
    private fun variants(look: MomentLook): List<EffectValues> =
        listOf(look.defaults()) + look.params.flatMap { p -> listOf(look.defaults().with(p.key, p.min), look.defaults().with(p.key, p.max)) }

    @Test
    fun `every notification look plays, stays calm and ends dark`() {
        for (look in MomentLooks.all) for (v in variants(look)) for (withIcon in listOf(true, false)) {
            val s = MomentScene(look, v, moment(MomentKind.NOTIFICATION, withIcon), surface)
            val name = "${look.id} ${v.toMap()} icon=$withIcon"
            val frames = ScenePlayer.record(s, surface, s.durationMs, 16)
            assertTrue("$name shows something", frames.any { it.litCount > share(5) })
            assertEquals("$name ends dark", 0, s.render(surface, s.durationMs).litCount)
            assertCalm(name, frames)
        }
    }

    @Test
    fun `every call look rings until it ends, then fades out`() {
        for (look in MomentLooks.all) for (v in variants(look)) {
            val s = MomentScene(look, v, moment(MomentKind.CALL), surface)
            val name = "${look.id} ${v.toMap()}"
            val frames = ScenePlayer.record(s, surface, 6000, 16, listOf(GlyphEvent.End(5000)))
            assertTrue("$name shows something", frames.drop(20).any { it.litCount > share(5) })
            assertEquals(5000L + Transitions.Spec(v, MomentLook.TRANSITIONS).outMs, s.durationMs)
            assertEquals("$name is dark after it ends", 0, s.render(surface, s.durationMs).litCount)
            assertCalm(name, frames)
        }
        val look = MomentLooks.default(MomentKind.CALL)
        assertEquals("rings on without an end", MomentScene.MAX_MS, MomentScene(look, look.defaults(), moment(MomentKind.CALL), surface).durationMs)
        val torch = MomentScene(look, look.defaults(), moment(MomentKind.CALL), surface, lasting = true)
        val hour = 3_600_000L
        assertTrue("still on after an hour", (0L..3_000 step 100).any { torch.render(surface, hour + it).litCount > 0 })
        torch.onEvent(GlyphEvent.End(hour + 5_000))
        assertEquals(0, torch.render(surface, torch.durationMs).litCount)
    }

    @Test
    fun `named looks show the name and others don't need one`() {
        for (look in MomentLooks.all) {
            val named = MomentScene(look, look.defaults(), moment(MomentKind.NOTIFICATION), surface)
            val blank = MomentScene(look, look.defaults(), Moment(MomentKind.NOTIFICATION, "", "", icon), surface)
            // On a small matrix the emblem and the lines take turns.
            if (look.named) assertTrue("${look.id} draws the name", listOf(1500L, 2500L).any { named.render(surface, it) != blank.render(surface, it) })
        }
        // Right to left mirrors the text.
        val ltr = MomentScene(MomentLooks.card, MomentLooks.card.defaults(), Moment(MomentKind.CALL, "Ann", "Lee"), surface).render(surface, 2000)
        val rtl = MomentScene(MomentLooks.card, MomentLooks.card.defaults(), Moment(MomentKind.CALL, "Ann", "Lee", rtl = true), surface).render(surface, 2000)
        assertTrue(ltr != rtl)
    }

    @Test
    fun `every centrepiece has a shape, and plays are counted`() {
        for (c in Centre.entries - Centre.AUTO - Centre.NONE - Centre.ICON) {
            var inside = 0
            for (v in -65..65) for (u in -65..65) if (Centrepieces.inside(c, u / 10.0, v / 10.0)) inside++
            assertTrue("$c has a shape", inside > 1500)
        }
        val look = MomentLooks.ripple
        val once = MomentScene(look, look.defaults(), moment(MomentKind.NOTIFICATION), surface).durationMs
        val thrice = MomentScene(look, look.defaults().with("plays", 3f), moment(MomentKind.NOTIFICATION), surface).durationMs
        assertEquals(once * 3, thrice)
        val fast = MomentScene(look, look.defaults().with("speed", 2f).with("plays", 2f), moment(MomentKind.NOTIFICATION), surface).durationMs
        assertEquals(once, fast)
    }

    @Test
    fun `Orbit without Glide keeps the letters still, whatever the name's length`() {
        onlyOnTheLargeMatrix() // a small one shows the lines in turn
        val look = MomentLooks.orbit
        val still = look.defaults().with("motion", 1f) // centrepiece Still, so only the text could move
        for (name in listOf("Jo" to "Li", "Alexandra" to "Fernandes-Lopez", "Ann" to "Van der Berg")) {
            val m = Moment(MomentKind.CALL, name.first, name.second)
            val s = MomentScene(look, still, m, surface)
            // Inside the edge, where only the comets move.
            fun inside(t: Long) = s.render(surface, t).toIntArray().filterIndexed { i, _ -> surface.depth[i] > 0 }
            val a = inside(2000)
            for (t in listOf(3000L, 5500L, 9000L)) assertEquals("$name stays still", a, inside(t))
            val g = MomentScene(look, still.with("glide", 1f), m, surface)
            assertTrue("$name glides when asked", !g.render(surface, 2000).toIntArray().contentEquals(g.render(surface, 3000).toIntArray()))
        }
    }

    @Test
    fun `old saved looks map to the same looks`() {
        assertEquals(listOf("ripple", "glow", "comet", "iris", "scroll", "orbit", "card", "initials", "waterfall"), MomentLooks.legacyNotify.map { it.id })
        assertEquals(listOf("orbit", "card", "scroll", "initials", "waterfall", "ripple"), MomentLooks.legacyCall.map { it.id })
        assertEquals(MomentLooks.all.size, MomentLooks.all.map { it.id }.toSet().size)
    }
}
