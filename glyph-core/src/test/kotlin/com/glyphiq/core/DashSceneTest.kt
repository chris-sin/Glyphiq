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

    private fun same(a: GlyphFrame, b: GlyphFrame) = (0 until surface.channelCount).all { a[it] == b[it] }

    @Test
    fun `the game waits for the first nod, with instructions every other 2 s`() {
        val frames = play(12_000, step = 200)
        // Standing still, the game and the moving instructions take turns: the picture repeats every 4 s.
        for (i in 20 until frames.size) {
            for (c in 0 until surface.channelCount) assertEquals("moved at ${i * 200} ms", frames[i - 20][c], frames[i][c])
        }
        // Both turns are still pictures (the game standing, then TILT / OR / SHAKE), and they differ.
        assertTrue("game turn moved", same(frames[1], frames[9]))
        assertTrue("instructions moved", same(frames[11], frames[19]))
        assertTrue("no instructions", !same(frames[1], frames[11]))
    }

    @Test
    fun `no instructions once the game has been played`() {
        val frames = play(30_000, listOf(GlyphEvent.Press(1000)))
        val crash = frames.indexOfFirst(::showsScore)
        assertTrue("never crashed", crash > 0)
        // Waiting again after the crash: a still picture, never the instructions.
        val tail = frames.takeLast(150) // the last 5 s
        assertTrue("instructions came back", tail.all { same(it, tail.first()) })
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

    @Test
    fun `a first nod during the instructions starts the game at once`() {
        for (p in DeviceProfiles.all) {
            val scene = DashScene()
            val player = ScenePlayer(scene, p.surface) { }
            player.restart()
            for (t in 0L..2099L step 33) player.tick(t)
            player.send(GlyphEvent.Press(2100))
            player.tick(2150)
            assertTrue("${p.id}: not playing", scene.playing)
            val shown = ScenePlayer.record(DashScene(), p.surface, 2300, 33, listOf(GlyphEvent.Press(2100)))
            val waiting = ScenePlayer.record(DashScene(), p.surface, 2300, 33, emptyList())
            assertTrue("${p.id}: still the instructions", (0 until p.surface.channelCount).any { shown.last()[it] != waiting.last()[it] })
        }
    }
}
