package com.glyphiq.core

import com.glyphiq.core.design.DesignFormat
import com.glyphiq.core.design.DesignFormatException
import com.glyphiq.core.design.DesignFrame
import com.glyphiq.core.design.DesignMeta
import com.glyphiq.core.design.DesignPictures
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    /** Every LED lit by its own order (mod 256), outside cells 0. */
    private fun ramp(offset: Int = 0) = IntArray(surface.channelCount).also { a ->
        surface.leds.forEachIndexed { i, led -> a[led.channel] = (i + offset) % 256 }
    }

    private fun json(p: List<Int>, extra: String = "", d: String = "") =
        """{"v":1$extra,"frames":[{"p":${p.joinToString(",", "[", "]")}$d}]}"""

    @Test
    fun `writes and reads back the same design`() {
        val d = GlyphDesign(surface, listOf(DesignFrame(ramp(), 40), DesignFrame(ramp(7), 250)), DesignMeta(title = "Wave", author = "me", postId = "42"))
        val back = DesignFormat.read(DesignFormat.write(d))
        assertEquals(d.frames, back.frames)
        assertEquals(d.meta, back.meta)
    }

    @Test
    fun `p lists only real LEDs in reading order`() {
        val p = List(489) { it % 256 }
        val d = DesignFormat.read(json(p))
        assertEquals(1, d.frames.size)
        assertArrayEquals(ramp(), d.frames[0].leds)
        assertEquals(DesignFrame.DEFAULT_MS, d.frames[0].ms)
        assertTrue(DesignFormat.write(d).startsWith("""{"v":1,"frames":[{"p":[0,1,2,"""))
    }

    @Test
    fun `the length names the matrix when v is missing`() {
        val d = DesignFormat.read("""{"frames":[{"p":${List(137) { 1 }}}]}""")
        assertEquals(13, d.surface.size)
        assertEquals(137, d.surface.leds.size)
    }

    @Test
    fun `damaged files are refused with a readable message`() {
        val bad = listOf(
            "not json", "[]", """{"v":1}""", """{"v":1,"frames":[]}""",
            json(List(488) { 0 }), json(List(489) { 256 }), json(List(489) { -1 }), json(List(489) { 0 }).replace("[0,", "[\"x\","),
            """{"v":1,"frames":[${List(DesignFormat.MAX_FRAMES + 1) { """{"p":${List(489) { 0 }}}""" }.joinToString(",")}]}""",
        )
        for (text in bad) assertThrows(text.take(30), DesignFormatException::class.java) { DesignFormat.read(text) }
    }

    @Test
    fun `meta is read defensively`() {
        val meta = ""","meta":{"title":"  A very long title indeed  ","author":"@pau","url":"http://x","postId":7,"remixOf":{"x":1},"extra":true}"""
        val m = DesignFormat.read(json(List(489) { 0 }, meta)).meta
        assertEquals("A very long title ", m.title)
        assertEquals("pau", m.author)
        assertEquals("", m.url)
        assertEquals("7", m.postId)
        assertEquals("", m.remixOf)
    }

    @Test
    fun `frame times are kept in range and loop`() {
        val d = DesignFormat.read(json(List(489) { 0 }, d = ""","d":1""").replace("}]}", "},{\"p\":${List(489) { 9 }},\"d\":999999}]}"))
        assertEquals(listOf(DesignFrame.MIN_MS, DesignFrame.MAX_MS), d.frames.map { it.ms })
        assertEquals(9, d.frameAt(d.durationMs + DesignFrame.MIN_MS.toLong()).leds[surface.leds[0].channel])
        assertEquals("before the start = the loop's end", 9, d.frameAt(-1).leds[surface.leds[0].channel])
    }

    @Test
    fun `plays the same every time`() {
        val d = GlyphDesign(surface, listOf(DesignFrame(ramp(), 30), DesignFrame(ramp(99), 30)))
        fun run() = ShowPlayer(surface, ShowSpec.Design(d)).let { p -> List(20) { p.next() } }
        val a = run()
        assertEquals(a.map { it.toList() }, run().map { it.toList() })
        assertTrue("it animates", a.distinctBy { it.toList() }.size == 2)
    }

    @Test
    fun `pictures become frames inside the circle`() {
        val gradient = FloatArray(625) { (it % 25) / 24f }
        val leds = DesignPictures.frames(listOf(gradient), listOf(100), surface)[0].leds
        assertTrue(leds[12 * 25 + 24] > 200 && leds[12 * 25] == 0)
        assertTrue((0 until 625).filter { !surface.isLed(it) }.all { leds[it] == 0 })
    }

    @Test
    fun `repeated frames merge into one`() {
        val a = DesignFrame(ramp(), 20)
        val b = DesignFrame(ramp(5), 20)
        assertEquals(listOf(a.withMs(60), b.withMs(20), a.withMs(20)), DesignPictures.merged(listOf(a, a, a, b, a)))
    }

    @Test
    fun `pictures default to no smoothing`() {
        assertEquals(0f, DesignPictures.PictureLook.defaults()["smooth"])
    }

    @Test
    fun `a design too long to open again is refused when saved`() {
        val s = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val most = GlyphDesign(s, List(DesignFormat.MAX_FRAMES) { DesignFrame.blank(s) })
        assertEquals(DesignFormat.MAX_FRAMES, DesignFormat.read(DesignFormat.write(most)).frames.size)
        assertThrows(DesignFormatException::class.java) { DesignFormat.write(most.copy(frames = most.frames + DesignFrame.blank(s))) }
    }

    @Test
    fun `an edit shares the frames it leaves alone`() {
        val s = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val d = GlyphDesign(s, List(3) { DesignFrame.blank(s) })
        val edited = d.copy(frames = d.frames.toMutableList().also { it[1] = DesignFrame.blank(s, 50) })
        assertSame(d.frames[0], edited.frames[0])
        assertSame(d.frames[2], edited.frames[2])
    }
}
