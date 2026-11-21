package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.DashScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashSceneTest {
    private val surface = DeviceProfiles.PHONE_3.surface

    private fun play(ms: Long, events: List<GlyphEvent> = emptyList(), step: Long = 33, autoplay: Boolean = false) =
        ScenePlayer.record(DashScene(autoplay), surface, ms, step, events)

    private fun lit(f: GlyphFrame) = f.litCount

    /** The score after a crash: bright digits in rows 4..8. */
    private fun showsScore(f: GlyphFrame) = (4 * 25 until 9 * 25).count { f[it] >= 200 } >= 4

    @Test
    fun `the demo runs by itself for a minute without crashing`() {
        val frames = play(60_000, autoplay = true)
        assertTrue("demo crashed", frames.none(::showsScore))
        assertTrue(frames.distinctBy { (0 until surface.channelCount).map(it::get) }.size > 100)
    }

    @Test
    fun `the game waits for the first nod`() {
        val frames = play(10_000, step = 250)
        // Standing still: only the arrow bobs (a 1 s cycle), so frames 2 s apart match.
        for (i in 8 until frames.size) {
            for (c in 0 until surface.channelCount) assertEquals("moved at ${i * 250} ms", frames[i - 8][c], frames[i][c])
        }
        assertTrue(frames.none(::showsScore))
    }

    @Test
    fun `a game without jumps ends in a crash and waits again`() {
        val frames = play(30_000, listOf(GlyphEvent.Press(1000)))
        val crash = frames.indexOfFirst(::showsScore)
        assertTrue("never crashed", crash > 0)
        assertTrue("stuck on the score", !showsScore(frames.last()) && lit(frames.last()) > 10)
    }

    @Test
    fun `same inputs give the same frames`() {
        val ev = listOf(GlyphEvent.Press(500), GlyphEvent.Press(2600), GlyphEvent.LongPress(9000), GlyphEvent.Press(9500))
        val a = play(15_000, ev)
        val b = play(15_000, ev)
        for (i in a.indices) for (c in 0 until surface.channelCount) assertEquals(a[i][c], b[i][c])
    }
}
