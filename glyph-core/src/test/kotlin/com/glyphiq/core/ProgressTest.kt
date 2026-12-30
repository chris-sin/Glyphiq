package com.glyphiq.core

import com.glyphiq.core.events.DigitalLook
import com.glyphiq.core.events.EndLight
import com.glyphiq.core.events.Ended
import com.glyphiq.core.events.Ending
import com.glyphiq.core.events.ProgressDemo
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.Shown
import com.glyphiq.core.progress.Sign
import com.glyphiq.core.progress.SignReader
import com.glyphiq.core.render.MatrixCanvas
import org.junit.Assert.assertFalse
import kotlin.math.hypot
import com.glyphiq.core.events.ProgressLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.progress.ProgressBoard
import com.glyphiq.core.progress.ProgressText
import com.glyphiq.core.progress.Reading
import com.glyphiq.core.scene.GlyphEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Progress indicators: what a notification's progress comes to, which one shows, and its looks. */
class ProgressTest(phone: String) : OnEveryPhone(phone) {
    private val board = ProgressBoard()
    private fun post(key: String, reading: Reading?, now: Long, navigation: Boolean = false) = board.update(key, "app.$key", navigation, reading, now)
    private fun level(now: Long) = board.top(0) { true }!!.level(now)
    private fun timer(ms: Long) = Reading.Left(ms, ticking = true)

    @Test
    fun `a countdown runs on by itself, holds while paused and grows by added time`() {
        post("t", timer(60_000), 0)
        assertEquals(0.5f, level(30_000), 0.01f)
        post("t", null, 30_000) // paused
        assertEquals(0.5f, level(500_000), 0.01f)
        post("t", timer(30_000), 500_000) // goes on
        assertEquals(0.75f, level(515_000), 0.01f)
        post("t", timer(75_000), 515_000) // a minute more
        assertEquals(45 / 120f, level(515_000), 0.01f)
        assertEquals(1f, level(900_000), 0f)
        post("t", timer(10_000), 900_000) // the next timer
        assertEquals(0f, level(900_000), 0.01f)
    }

    @Test
    fun `an estimate moves only with a new one, and never past its longest`() {
        post("m", Reading.Left(20 * 60_000, ticking = false), 0)
        assertEquals(0f, level(600_000), 0f)
        post("m", Reading.Left(5 * 60_000, ticking = false), 700_000)
        assertEquals(0.75f, level(700_000), 0.001f)
        post("m", Reading.Left(25 * 60_000, ticking = false), 800_000)
        assertEquals(0f, level(800_000), 0f)
    }

    @Test
    fun `a timer whose notification was away carries on, a new one starts empty`() {
        post("t", timer(60_000), 0)
        board.remove("t", 0)
        assertNull(board.top(0) { true })
        post("t", timer(30_000), 30_000)
        assertEquals(0.5f, level(30_000), 0.01f)
        assertEquals(timer(30_000), board.top(0) { true }!!.left(30_000))
        board.remove("t", 30_000)
        post("t", Reading.Left(20_000, ticking = false, exact = true), 60_000) // paused meanwhile
        assertEquals(40 / 60f, level(90_000), 0.01f)
        board.remove("t", 90_000)
        post("t", timer(45_000), 100_000) // another one
        assertEquals(0f, level(100_000), 0.01f)
    }

    @Test
    fun `a shorter timer under the same key starts empty after one long gone or at its end`() {
        val day = 24 * 3_600_000L
        post("t", timer(1_800_000), 0)
        board.remove("t", 10_000) // cancelled
        post("t", timer(300_000), day)
        assertEquals(0f, level(day), 0.01f)
        post("u", timer(600_000), day + 1)
        board.remove("u", day + 1 + 600_000) // rang, then dismissed
        post("u", timer(300_000), day + 660_000)
        assertEquals(0f, level(day + 660_000), 0.01f)
    }

    @Test
    fun `directions give the part done and the time left`() {
        val eta = Reading.Left(12 * 60_000, ticking = false)
        post("m", Reading.Done(0.3f, eta), 0)
        assertEquals(0.3f, level(60_000), 0f)
        assertEquals(eta, board.top(0) { true }!!.left(60_000))
        post("m", Reading.Done(0.4f), 60_000)
        assertNull(board.top(0) { true }!!.left(60_000))
    }

    @Test
    fun `directions come first, then what started last, of the apps allowed`() {
        post("nav", Reading.Done(0.1f), 0, navigation = true)
        post("a", Reading.Done(0.2f), 1)
        post("b", Reading.Done(0.3f), 2)
        assertEquals("nav", board.top(0) { true }?.key)
        assertEquals("b", board.top(0) { it != "app.nav" }?.key)
        board.remove("b", 3)
        assertEquals("a", board.top(0) { it != "app.nav" }?.key)
        assertNull(board.top(0) { false })
        post("c", null, 3)
        assertNull("nothing to show without a reading", board.top(0) { it == "app.c" })
    }

    @Test
    fun `an app that lights the matrix itself is left alone`() {
        board.update("t", "com.nothing.glyph", false, Reading.Left(60_000, ticking = true), 0)
        assertNull(board.top(0) { true })
    }

    @Test
    fun `words are read as a share or as time left`() {
        fun minutes(t: String) = (ProgressText.read(listOf(t)) as? Reading.Left)?.ms?.div(60_000)
        assertEquals(Reading.Done(0.45f), ProgressText.read(listOf("Downloading", "45% of 1.2 GB")))
        assertEquals(12L, minutes("12 min · 5.2 km · 15:42 ETA"))
        assertEquals(65L, minutes("1 hr 5 min"))
        assertEquals(120L, minutes("2 hr"))
        assertEquals(8L, minutes("Arriving in 8 mins"))
        for (t in listOf("200 m", "5.2 km", "50 km/h", "15:42", "250%", "Turn left")) assertNull(t, ProgressText.read(listOf(t)))
    }

    @Test
    fun `every look rises with the level, lasts until its end and goes dark`() {
        val icon = IntArray(surface.size * surface.size) { 220 }
        for (look in ProgressLooks.all) {
            val s = VolumeScene(0.2f, look, lasting = true, icon = icon)
            fun light(t: Long) = s.render(surface, t).toIntArray().sum()
            val low = light(3_600_000)
            s.onEvent(GlyphEvent.Level(3_700_000, 0.8f))
            assertTrue("${look.id} rises", light(3_800_000) > low)
            s.onEvent(GlyphEvent.End(4_000_000))
            assertEquals("${look.id} ends dark", 0, light(s.durationMs))
        }
    }

    @Test
    fun `directions show once they say something, and the next turn's arrow comes without a blink`() {
        board.update("m", "maps", true, Reading.Done(0f), 0)
        assertNull(board.top(0) { true })
        board.update("m", "maps", true, Reading.Done(0f), 1, Distance("180", "M"))
        board.update("m", "maps", true, Reading.Done(0.004f), 2)
        assertEquals("the last turn stays", Distance("180", "M"), board.top(2) { true }?.distance)
        for (look in ProgressLooks.all) {
            fun first(entered: Boolean) = VolumeScene(0.5f, look, lasting = true, icon = LEFT_ARROW, entered = entered).render(surface, 0).toIntArray().sum()
            assertTrue(look.id, first(true) > 2 * first(false))
        }
    }

    @Test
    fun `the introduction's samples show a timer, a download and a turn`() {
        val shots = listOf("timer", "download", "turn").map { Scenes.create("progress-$it").apply { reset() }.render(surface, 1_500).toIntArray().toList() }
        assertEquals(3, shots.toSet().size)
        val plain = VolumeScene(0.56f, ProgressLooks.digital, lasting = true).apply { onEvent(GlyphEvent.Level(0, 0.56f, distance = Distance("170", "M"))) }
        assertNotEquals("the turn has its arrow", plain.render(surface, 1_500).toIntArray().toList(), shots[2])
    }

    @Test
    fun `an unknown turn's icon stays clear of the distance`() {
        val roundabout = IntArray(625) { if (hypot(it % 25 - 12.0, it / 25 - 9.0) in 4.0..7.0 || it % 25 in 11..13 && it / 25 in 16..22) 255 else 0 }
        assertNull(SignReader.read(roundabout))
        fun shot(icon: IntArray?) = VolumeScene(0.5f, ProgressLooks.digital, lasting = true, icon = icon)
            .apply { onEvent(GlyphEvent.Level(0, 0.5f, distance = Distance("170", "M"))) }.render(surface, 5_000).toIntArray()
        if (surface.compact) assertEquals("the distance alone", shot(null).toList(), shot(roundabout).toList())
        else assertTrue(shot(roundabout).let { f -> (4..20).all { f[12 * 25 + it] == 0 } && (4..11).any { y -> f[y * 25 + 12] > 0 || f[y * 25 + 9] > 0 } })
    }

    @Test
    fun `digits count down by themselves, hold while paused, and each reads differently`() {
        fun scene(left: Reading.Left? = null, distance: Distance? = null, level: Float = 0.5f) =
            VolumeScene(level, ProgressLooks.digital, lasting = true, icon = LEFT_ARROW).apply { onEvent(GlyphEvent.Level(0, level, left, distance)) }
        fun VolumeScene.at(t: Long) = render(surface, t).toIntArray().toList()
        val running = scene(timer(754_000))
        assertEquals("the same second", running.at(5_100), running.at(5_900))
        assertNotEquals("the next one", running.at(5_100), running.at(6_100))
        val paused = scene(Reading.Left(754_000, ticking = false, exact = true))
        assertEquals(paused.at(5_000), paused.at(90_000))
        val lefts = listOf(9_000L, 59_000, 754_000, 3_599_000, 3_930_000, 50_000_000).map(::timer) + listOf(12, 99, 125, 700).map { Reading.Left(it * 60_000L, ticking = false) }
        val scenes = lefts.map { scene(it) } + listOf(0.07f, 0.45f, 1f).map { scene(level = it) } +
            listOf("40" to "M", "170" to "M", "500" to "FT", "1.2" to "KM", "12" to "KM", "13.5" to "KM").map { (n, u) -> scene(distance = Distance(n, u)) }
        val drawn = scenes.map { it.at(5_000) }
        assertEquals(drawn.size, drawn.toSet().size)
    }

    @Test
    fun `nothing touches the halo of the big matrix, and no letter falls off either`() {
        val scenes = listOf(timer(3_599_000), timer(12 * 3_600_000L), Reading.Left(888 * 60_000L, ticking = false)).map { GlyphEvent.Level(0, 0f, it) } +
            listOf("888" to "M", "8.8" to "KM", "88" to "KM", "888" to "FT").map { (n, u) -> GlyphEvent.Level(0, 0f, distance = Distance(n, u)) } +
            listOf(GlyphEvent.Level(0, 0.88f), GlyphEvent.Level(0, 1f))
        for (e in scenes) {
            val canvas = MatrixCanvas(surface)
            val all = Shown(Sign.LEFT)
            if (surface.compact) DigitalLook.small(canvas, e.level.toDouble(), e.left, e.distance, all.rows(true))
            else DigitalLook.big(canvas, e.level.toDouble(), e.left, e.distance, all.rows(false))
            assertEquals("$e", 0, canvas.lostText)
            if (!surface.compact) {
                val far = (0 until 625).filter { canvas.get(it % 25, it / 25) > 0 }.maxOf { hypot(it % 25 - 12.0, it / 25 - 12.0) }
                assertTrue("$e reaches $far", far <= 9.9)
            }
        }
    }

    @Test
    fun `one that stands still for too long goes, and is back when it moves`() {
        val limit = 15 * 60_000L
        fun shown(now: Long) = board.top(now, limit) { true }?.key
        post("d", Reading.Done(0.4f), 0)
        post("d", Reading.Done(0.4f), 10 * 60_000L) // posted again, no further
        assertEquals("d", shown(limit - 1))
        assertNull(shown(limit))
        post("d", Reading.Done(0.41f), limit + 1)
        assertEquals("d", shown(limit + 1))
        board.remove("d", limit + 2)

        post("t", timer(3 * limit), 0)
        assertEquals("a running timer moves by itself", "t", shown(2 * limit))
        post("t", null, 2 * limit) // paused
        assertEquals("t", shown(3 * limit - 1))
        assertNull(shown(3 * limit))
        post("t", timer(limit), 4 * limit)
        assertEquals("t", shown(4 * limit))
        board.remove("t", 4 * limit)

        board.update("n", "app.n", true, Reading.Left(limit, false), 0, Distance("300", "M"))
        board.update("n", "app.n", true, Reading.Left(limit, false), limit - 1, Distance("280", "M"))
        assertEquals("the next turn came closer", "n", shown(limit))
    }

    @Test
    fun `done is shown as set, only for what got to its end`() {
        post("d", Reading.Done(0.93f), 0)
        assertTrue("replaced by Download complete", board["d"]!!.finished(1, replaced = true))
        assertFalse("removed early", board["d"]!!.finished(1, replaced = false))
        post("t", timer(60_000), 0)
        assertFalse("cancelled near its end", board["t"]!!.finished(58_000, replaced = false))
        assertTrue(board["t"]!!.finished(60_000, replaced = false))
        assertNull("over while it still rings", board.top(60_000) { it == "app.t" })
        for (look in ProgressLooks.all) {
            val s = VolumeScene(0.9f, look, lasting = true)
            s.onEvent(GlyphEvent.End(1_000, done = true))
            val end = s.render(surface, 3_000).toIntArray()
            assertTrue(look.id, end.count { it > 200 } > surface.size * 3)
            assertEquals(look.id, 0, s.render(surface, s.durationMs).toIntArray().sum())
        }
    }

    /** [of] ended with [ending] in Digital: the frames of its end, 50 ms apart. */
    private fun ending(of: ProgressDemo.Sample, ending: Ending, stays: Int = 4): List<List<Int>> {
        val v = ProgressLooks.digital.defaults().with("end_time", ending.ordinal.toFloat()).with("end_done", ending.ordinal.toFloat()).with("end_s", stays.toFloat())
        val s = ProgressDemo.sample(of, ProgressLooks.digital, v, null, atEnd = true)
        return (1_700L until s.durationMs step 50).map { s.render(surface, it).toIntArray().toList() }
    }

    @Test
    fun `every ending looks different, stays as long as set, and nothing is lost`() {
        val all = Ending.entries.associateWith { ending(ProgressDemo.Sample.TIMER, it) }
        assertEquals(Ending.entries.size, all.values.toSet().size)
        assertTrue("Nothing only fades", all.getValue(Ending.NONE).size < 15)
        for (e in Ending.entries - Ending.NONE) {
            assertEquals("$e", 120, ending(ProgressDemo.Sample.TIMER, e, 10).size - ending(ProgressDemo.Sample.TIMER, e, 4).size)
            assertTrue("$e is never dark for long", all.getValue(e).take(75).windowed(12).all { w -> w.any { it.sum() > 0 } })
        }
        for (of in Ended.entries) for (t in 400L..4_000L step 50) {
            val c = MatrixCanvas(surface)
            EndLight.draw(c, Ending.WORDS, of, t, 4_000)
            if (!surface.compact) assertEquals("$of", 0, c.lostText)
        }
    }

    @Test
    fun `words say what ended, and a timer ends with them by default`() {
        val said = ProgressDemo.Sample.entries.map { ending(it, Ending.WORDS) }
        assertEquals("time's up, done and here", 3, said.toSet().size)
        fun end(of: ProgressDemo.Sample) = ProgressDemo.sample(of, ProgressLooks.digital, ProgressLooks.digital.defaults(), null, atEnd = true).render(surface, 3_200).toIntArray().toList()
        assertEquals(said[0][30], end(ProgressDemo.Sample.TIMER))
        assertEquals("a download keeps the tick", ending(ProgressDemo.Sample.DOWNLOAD, Ending.TICK)[30], end(ProgressDemo.Sample.DOWNLOAD))
    }

    @Test
    fun `the ending is kept when another look is picked`() {
        val digital = ProgressLooks.digital
        val v = digital.defaults().with("end_done", 3f).with("end_s", 7f)
        val kept = BaseSettings.decodeKept(BaseSettings.encodeKept(BaseSettings.kept(digital, v, emptyMap())))
        val ring = BaseSettings.withPerLight(ProgressLooks.ring, ProgressLooks.ring.defaults(), kept)
        assertEquals(3f, ring["end_done"], 0f)
        assertEquals(7f, ring["end_s"], 0f)
        assertEquals("the icon switch's off is still nothing", 0f, com.glyphiq.core.ringtone.EffectValues.decoded(ProgressLooks.ring, "icon=0.0")["icon"], 0f)
    }

    @Test
    fun `an arrow is told from its icon, and a line is no icon`() {
        assertEquals(Shown(Sign.LEFT), SignReader.read(LEFT_ARROW))
        assertEquals(Shown(Sign.LEFT, mirrored = true), SignReader.read(IntArray(625) { LEFT_ARROW[it / 25 * 25 + 24 - it % 25] }))
        val line = IntArray(625) { if (it % 25 == 12 && it / 25 in 6..18) 255 else 0 }
        assertNull(SignReader.rough(line, 11))
        assertNull(SignReader.read(IntArray(625)))
        assertNull("a solid block", SignReader.read(IntArray(625) { if (it % 25 in 5..19 && it / 25 in 5..19) 255 else 0 }))
        assertEquals(Distance("170", "M"), ProgressText.distance(listOf("170 m · Turn left")))
        assertEquals(Distance("1.2", "KM"), ProgressText.distance(listOf("1,2 km")))
        for (t in listOf("5 min", "15:42", "Road 7")) assertNull(t, ProgressText.distance(listOf(t)))
    }

    private companion object {
        /** A thin turn arrow, as map apps draw it. */
        val LEFT_ARROW = IntArray(625).also { a ->
            fun dot(x: Int, y: Int) { a[y * 25 + x] = 255 }
            for (x in 4..19) { dot(x, 9); dot(x, 10) }
            for (y in 9..20) { dot(18, y); dot(19, y) }
            for (i in 0..4) { dot(4 + i, 9 - i); dot(5 + i, 9 - i); dot(4 + i, 10 + i); dot(5 + i, 10 + i) }
        }
    }
}
