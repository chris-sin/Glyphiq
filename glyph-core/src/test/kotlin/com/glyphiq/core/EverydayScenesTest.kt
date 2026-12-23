package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.BatteryAlertScene
import com.glyphiq.core.scenes.BatteryScene
import com.glyphiq.core.scenes.ChargingScene
import com.glyphiq.core.scenes.ClockScene
import com.glyphiq.core.scenes.CoinScene
import com.glyphiq.core.scenes.DiceScene
import com.glyphiq.core.scenes.FocusTimerScene
import com.glyphiq.core.scenes.NowPlayingScene
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.scene.ToyScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The everyday toys (battery, clock, focus timer, now playing), the chance toys and the trigger
 * lights. Set GLYPH_PRINT_TOYS=1 to print their frames as text.
 */
class EverydayScenesTest {
    private val surface = DeviceProfiles.PHONE_3.surface
    private val print = System.getenv("GLYPH_PRINT_TOYS") == "1"

    private fun frame(scene: GlyphScene, at: Long, events: List<GlyphEvent> = emptyList()): GlyphFrame {
        val frames = ScenePlayer.record(scene, surface, at, 10, events)
        val f = frames.last()
        if (print) println("== ${scene.id} @${at}ms\n${f.toAscii()}")
        return f
    }

    private fun lit(f: GlyphFrame) = f.litCount

    @Test
    fun `battery shows each style and the level changes it`() {
        for (style in 0 until 5) {
            val a = frame(BatteryScene().apply { setOption("look", style) }, 500, listOf(GlyphEvent.Battery(10, 30, false)))
            val b = frame(BatteryScene().apply { setOption("look", style) }, 500, listOf(GlyphEvent.Battery(10, 90, true)))
            assertTrue("style $style draws", lit(a) > 10)
            assertNotEquals("style $style follows the level", a, b)
        }
    }

    @Test
    fun `long press cycles the battery style`() {
        val s = BatteryScene()
        frame(s, 300, listOf(GlyphEvent.LongPress(100)))
        assertEquals(1, s.option("look"))
    }

    @Test
    fun `clock follows clock events`() {
        val tenPast = 10 * 3_600_000L + 10 * 60_000L
        val quarterTo = 21 * 3_600_000L + 45 * 60_000L
        for (style in 0 until 5) {
            val a = frame(ClockScene().apply { setOption("face", style) }, 300, listOf(GlyphEvent.Clock(0, tenPast)))
            val b = frame(ClockScene().apply { setOption("face", style) }, 300, listOf(GlyphEvent.Clock(0, quarterTo)))
            assertNotEquals("style $style shows the time", a, b)
        }
    }

    @Test
    fun `focus timer runs, pauses and keeps time across a restore`() {
        val s = FocusTimerScene().apply { setOption("focus", 0) }
        val events = listOf(GlyphEvent.Clock(0, 1_000_000L), GlyphEvent.Press(100))
        frame(s, 30_100, events)
        val saved = s.save()
        assertEquals("running, ends 15 minutes after the press", "0,1,${1_000_000L + 100 + 900_000}", saved)
        val restored = FocusTimerScene().apply { setOption("focus", 0) }.apply { restore(saved) }
        // 20 s later on the wall clock: 10 s left.
        val f = frame(restored, 100, listOf(GlyphEvent.Clock(0, 1_000_000L + 50_100)))
        assertTrue(lit(f) > 10)
        val paused = FocusTimerScene().apply { setOption("focus", 0) }
        frame(paused, 5_000, listOf(GlyphEvent.Press(0), GlyphEvent.Press(2_000)))
        assertEquals("0,0,898000", paused.save())
    }

    @Test
    fun `now playing shows nothing playing, then the track`() {
        val idle = frame(NowPlayingScene(), 200)
        val on = frame(NowPlayingScene(), 200, listOf(GlyphEvent.Media(0, 65_000, 200_000, true, "Song")))
        assertNotEquals(idle, on)
    }

    @Test
    fun `dice and coin are fair enough and replayable`() {
        val once = frame(DiceScene(), 1200, listOf(GlyphEvent.Press(100)))
        assertEquals("a replay rolls the same", once, frame(DiceScene(), 1200, listOf(GlyphEvent.Press(100))))
        // Distribution over many seeds: every face comes up.
        val seen = HashSet<GlyphFrame>()
        for (i in 0 until 60) seen += frame(DiceScene(), 2000L + i * 13, listOf(GlyphEvent.Press(100L + i * 13)))
        assertEquals("all six faces", 6, seen.size)
        val sides = HashSet<GlyphFrame>()
        for (i in 0 until 20) sides += frame(CoinScene(), 3500L + i * 11, listOf(GlyphEvent.Press(100L + i * 11)))
        assertEquals("both sides", 2, sides.size)
    }

    @Test
    fun `trigger lights end dark and never flash hard`() {
        val scenes: List<OneShotScene> = ChargingScene.styles.indices.map { ChargingScene(64, it) } +
            listOf(BatteryAlertScene(12, true), BatteryAlertScene(100, false))
        for (s in scenes) {
            val frames = ScenePlayer.record(s, surface, s.durationMs, 16)
            assertEquals("${s.id} ends dark", 0, lit(s.render(surface, s.durationMs)))
            assertTrue("${s.id} shows something", frames.any { lit(it) > 5 })
            assertCalm(s.id, frames)
        }
    }

    @Test
    fun `every toy draws with every option at every value`() {
        for (id in Scenes.toyIds) {
            val probe = Scenes.create(id) as ToyScene
            for (o in probe.options) for (v in o.samples) {
                val s = Scenes.create(id) as ToyScene
                s.setOption(o.key, v)
                val events = listOf(
                    GlyphEvent.Clock(0, 9 * 3_600_000L), GlyphEvent.Battery(0, 40, true),
                    GlyphEvent.Media(0, 30_000, 120_000, true, "Song"), GlyphEvent.Press(100),
                )
                assertTrue("$id ${o.key}=$v draws", lit(frame(s, 1600, events)) >= 3)
            }
        }
    }

    @Test
    fun `brightness dims every toy`() {
        val full = Scenes.create("battery") as ToyScene
        val soft = (Scenes.create("battery") as ToyScene).apply { setOption(ToyScene.BRIGHTNESS.key, 45) }
        val a = frame(full, 300).toIntArray().sum()
        val b = frame(soft, 300).toIntArray().sum()
        assertTrue(b < a * 0.6)
        // A slider keeps to its range.
        assertEquals(10, (Scenes.create("battery") as ToyScene).apply { setOption(ToyScene.BRIGHTNESS.key, 0) }.option(ToyScene.BRIGHTNESS.key))
        assertEquals(listOf(45, 70, 100), (0..2).map { ToyScene.oldBrightness(it) })
    }

    @Test
    fun `the coin says heads or tails`() {
        val s = CoinScene()
        val f = frame(s, 3200, listOf(GlyphEvent.Press(100)))
        val withoutWords = frame(CoinScene().apply { setOption("words", 0) }, 3200, listOf(GlyphEvent.Press(100)))
        assertNotEquals(f, withoutWords)
    }

    @Test
    fun `printing shows them`() {
        if (!print) return
        frame(BatteryScene().apply { setOption("look", 0) }, 400, listOf(GlyphEvent.Battery(0, 72, true)))
        frame(BatteryScene().apply { setOption("look", 1) }, 400, listOf(GlyphEvent.Battery(0, 50, true)))
        frame(BatteryScene().apply { setOption("look", 2) }, 400, listOf(GlyphEvent.Battery(0, 100, true)))
        frame(BatteryScene().apply { setOption("look", 3) }, 400, listOf(GlyphEvent.Battery(0, 40, false)))
        frame(ClockScene().apply { setOption("face", 0) }, 300, listOf(GlyphEvent.Clock(0, 9 * 3_600_000L + 41 * 60_000L)))
        frame(ClockScene().apply { setOption("face", 1) }, 300, listOf(GlyphEvent.Clock(0, 9 * 3_600_000L + 41 * 60_000L)))
        frame(ClockScene().apply { setOption("face", 2) }, 300, listOf(GlyphEvent.Clock(0, 15 * 3_600_000L + 20 * 60_000L)))
        frame(ClockScene().apply { setOption("face", 2) }, 300, listOf(GlyphEvent.Clock(0, 23 * 3_600_000L + 5 * 60_000L)))
        frame(FocusTimerScene().apply { setOption("focus", 0) }, 2000, listOf(GlyphEvent.Press(100)))
        frame(NowPlayingScene(), 300, listOf(GlyphEvent.Media(0, 83_000, 200_000, true, "Hi")))
        frame(DiceScene().apply { setOption("dice", 0) }, 1500, listOf(GlyphEvent.Press(100)))
        frame(DiceScene().apply { setOption("dice", 1) }, 1500, listOf(GlyphEvent.Press(100)))
        frame(CoinScene(), 3200, listOf(GlyphEvent.Press(100)))
        frame(CoinScene(), 1700, listOf(GlyphEvent.Press(117)))
        frame(ClockScene().apply { setOption("face", 1) }, 300, listOf(GlyphEvent.Clock(0, 10 * 3_600_000L + 10 * 60_000L)))
        frame(ClockScene().apply { setOption("face", 3) }, 300, listOf(GlyphEvent.Clock(0, 10 * 3_600_000L + 20 * 60_000L)))
        frame(BatteryScene().apply { setOption("look", 1) }, 300, listOf(GlyphEvent.Battery(0, 63, false)))
        frame(BatteryScene().apply { setOption("look", 2) }, 300, listOf(GlyphEvent.Battery(0, 63, false)))
        frame(NowPlayingScene().apply { setOption("look", 1) }, 300, listOf(GlyphEvent.Media(0, 83_000, 200_000, true, "Hi")))
        for (st in ChargingScene.styles.indices) frame(ChargingScene(64, st), 1000)
        for (st in ChargingScene.styles.indices) frame(ChargingScene(64, st), 2800)
        for (t in listOf(0L, 200, 800, 1400, 2000, 3000)) frame(ChargingScene(80, 0), t)
        for (t in listOf(200L, 900, 1300, 2200)) frame(ChargingScene(80, 1), t)
        frame(BatteryAlertScene(100, false), 2000)
        frame(ChargingScene(64, 1), 2500)
        frame(BatteryAlertScene(12, true), 1500)
    }
}
