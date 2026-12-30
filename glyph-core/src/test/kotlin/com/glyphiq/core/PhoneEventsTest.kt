package com.glyphiq.core

import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.input.ShakeDetector
import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone event lights: each event's looks, the volume looks and shake detection. */
class PhoneEventsTest(phone: String) : OnEveryPhone(phone) {

    @Test
    fun `every event lights with its own symbol and ends dark`() {
        for (e in PhoneEvent.entries) {
            val look = e.defaultLook ?: continue
            val s = MomentScene(look, look.defaults(), e.moment(), surface)
            val ends = if (e.held) listOf(GlyphEvent.End(3000)) else emptyList()
            val frames = ScenePlayer.record(s, surface, if (e.held) 3400 else s.durationMs, 16, ends)
            assertTrue("${e.id} shows something", frames.any { it.litCount > 10 })
            assertEquals("${e.id} ends dark", 0, s.render(surface, s.durationMs).litCount)
        }
    }

    @Test
    fun `at full contrast every part is one brightness, at the peak unless it is fading`() {
        val m = PhoneEvent.UNLOCK.moment()
        for (t in listOf(400L, 1200L, 2000L)) {
            val frames = MomentLooks.all.associate { it.id to MomentScene(it, it.defaults(), m, surface).render(surface, t) } +
                VolumeLooks.all.filter { if (surface.compact) it.id != "vinyl" else !it.smooth }.associate { // a smooth edge has soft sides, the small record its grooves
                    "volume ${it.id}" to VolumeScene(0.4f, it).render(surface, t) }
            for ((id, f) in frames) {
                val shapes = shapes(f.toIntArray())
                assertTrue("$id at $t ms: a part with shading", shapes.all { s -> s.toSet().size == 1 })
                // Volume looks hold still at a level: no dim track beside the lit part.
                if (id.startsWith("volume")) assertEquals("$id: one brightness", 1, shapes.flatten().toSet().size)
            }
        }
    }

    /** The lit parts of [px] (LEDs touching, diagonals too), as their brightnesses. */
    private fun shapes(px: IntArray): List<List<Int>> {
        val seen = BooleanArray(px.size)
        return px.indices.filter { px[it] > 0 }.mapNotNull { start ->
            if (seen[start]) return@mapNotNull null
            val queue = ArrayDeque(listOf(start)).also { seen[start] = true }
            val out = mutableListOf<Int>()
            while (queue.isNotEmpty()) {
                val p = queue.removeFirst()
                out += px[p]
                for (dy in -1..1) for (dx in -1..1) {
                    val x = p % surface.size + dx
                    val y = p / surface.size + dy
                    val q = y * surface.size + x
                    if (x in 0 until surface.size && y in 0 until surface.size && px[q] > 0 && !seen[q]) { seen[q] = true; queue += q }
                }
            }
            out
        }
    }

    @Test
    fun `a halo at full contrast is whole, every LED of the outline lit`() {
        onlyOnTheLargeMatrix() // the small one's halo is four brackets
        val f = MomentScene(MomentLooks.iris, MomentLooks.iris.defaults(), PhoneEvent.UNLOCK.moment(), surface).render(surface, 1500).toIntArray()
        val depth = surface.depth
        val outline = depth.indices.filter { depth[it] == 0 }
        assertTrue(outline.size > 60)
        assertTrue(outline.all { f[it] > 0 })
    }

    @Test
    fun `event symbols are never offered in the picker, so saved choices keep their meaning`() {
        assertEquals(Centre.NONE, Centre.picks.last())
        assertTrue(Centre.entries.filterNot { it.pickable }.all { it.ordinal > Centre.NONE.ordinal })
    }

    @Test
    fun `every volume look shows more at a higher level, follows changes and holds after the last`() {
        assertTrue(VolumeLooks.all.size >= 5)
        for (look in VolumeLooks.all) {
            val s = VolumeScene(0.25f, look, look.defaults())
            fun light(t: Long) = s.render(surface, t).toIntArray().sum()
            val quarter = light(500)
            s.onEvent(GlyphEvent.Level(1000, 0.75f))
            val most = light(1500)
            assertTrue("${look.id}: more volume, more light ($quarter < $most)", most > quarter)
            assertEquals(1000 + VolumeScene.HOLD_MS + 400, s.durationMs)
            assertTrue("${look.id}: still lit while holding", s.render(surface, 2900).litCount > 0)
            assertEquals("${look.id}: dark at the end", 0, s.render(surface, s.durationMs).litCount)
        }
    }

    @Test
    fun `three jolts make a shake, one doesn't, and it rests after`() {
        val d = ShakeDetector()
        fun jolt(t: Long) = d.update(t, 0f, 25f, 0f)
        fun still(t: Long) = d.update(t, 0f, 9.81f, 0f)
        assertFalse(jolt(0))
        assertFalse(still(50))
        assertFalse("too soon after the last", jolt(60))
        assertFalse(jolt(200))
        assertTrue(jolt(400))
        assertFalse("resting", jolt(600) || jolt(800) || jolt(1000))
        assertFalse("a lone jolt", ShakeDetector().update(0, 0f, 25f, 0f))
    }
}
