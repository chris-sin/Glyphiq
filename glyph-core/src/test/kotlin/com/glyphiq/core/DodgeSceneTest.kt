package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.DodgeScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DodgeSceneTest {
    private val surface = DeviceProfiles.PHONE_3.surface
    private val row = 20

    private fun play(ms: Long, events: List<GlyphEvent> = emptyList()) = ScenePlayer.record(DodgeScene(), surface, ms, 33, events)

    /** Lit x positions of the paddle row. */
    private fun paddle(f: GlyphFrame) = (0 until 25).filter { f[row * 25 + it] >= 250 }

    private fun showsScore(f: GlyphFrame) = (10 * 25 until 15 * 25).count { f[it] >= 250 } >= 4

    @Test
    fun `tilting moves the paddle to that side`() {
        val level = play(1000).last { paddle(it).isNotEmpty() }
        assertEquals(listOf(11, 12, 13), paddle(level))
        val right = play(1000, listOf(GlyphEvent.Tilt(0, 1f))).last { paddle(it).isNotEmpty() }
        val left = play(1000, listOf(GlyphEvent.Tilt(0, -1f))).last { paddle(it).isNotEmpty() }
        assertTrue("right ${paddle(right)}", paddle(right).min() > 16)
        assertTrue("left ${paddle(left)}", paddle(left).max() < 8)
    }

    @Test
    fun `a still paddle gets hit, shows the score, and a new round starts`() {
        val frames = play(90_000)
        val hit = frames.indexOfFirst(::showsScore)
        assertTrue("never hit", hit > 0)
        assertTrue("no new round", frames.drop(hit).any { !showsScore(it) && paddle(it).isNotEmpty() })
    }

    @Test
    fun `same inputs give the same frames`() {
        val ev = (0 until 60).map { GlyphEvent.Tilt(it * 250L, if (it % 3 == 0) -0.4f else 0.3f) } + GlyphEvent.LongPress(9000)
        val a = play(15_000, ev)
        val b = play(15_000, ev)
        for (i in a.indices) for (c in 0 until surface.channelCount) assertEquals(a[i][c], b[i][c])
    }
}
