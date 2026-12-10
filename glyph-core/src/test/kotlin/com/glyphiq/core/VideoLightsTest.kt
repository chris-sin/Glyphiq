package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.FlashGuard
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.VideoCrop
import com.glyphiq.core.ringtone.VideoLights
import com.glyphiq.core.ringtone.VideoSampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class VideoLightsTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
    private val n = surface.size

    /** A stored 40 × 20 picture, bright only in its top-left 10 × 10 corner. */
    private fun corner(x: Int, y: Int) = if (x < 10 && y < 10) 255 else 0

    private fun lit(cells: FloatArray, x: Int, y: Int) = cells[y * n + x] > 0.5f

    @Test
    fun `rotation maps the stored picture to the one shown`() {
        // Clockwise turns: the stored top-left goes to the shown top-right (90), bottom-right (180), bottom-left (270).
        val expected = mapOf(0 to (0 to 0), 90 to (n - 1 to 0), 180 to (n - 1 to n - 1), 270 to (0 to n - 1))
        for ((rotation, at) in expected) {
            // A square crop in the shown corner where the block lands.
            val probe = VideoSampler(40, 20, rotation, VideoCrop(), n)
            val cx = if (at.first == 0) 0.0 else 1.0
            val cy = if (at.second == 0) 0.0 else 1.0
            val s = VideoSampler(40, 20, rotation, VideoCrop(cx, cy, 1.0), n)
            val cells = s.sample { x, y -> corner(x, y) }
            assertTrue("$rotation° lights the expected corner", lit(cells, at.first, at.second))
            assertTrue("$rotation° leaves the opposite corner dark", !lit(cells, n - 1 - at.first, n - 1 - at.second))
            assertEquals(if (rotation % 180 == 0) 40 else 20, probe.shownWidth)
            for (i in s.xs.indices) assertTrue(s.xs[i] in 0 until 40 && s.ys[i] in 0 until 20)
        }
    }

    @Test
    fun `the crop stays inside the picture`() {
        val c = VideoCrop(1.5, -1.0, 3.0).fitted(1920, 1080)
        assertEquals(1.0, c.size, 1e-9)
        assertEquals(1 - 1080.0 / 2 / 1920, c.cx, 1e-9)
        assertEquals(0.5, c.cy, 1e-9)
        val zoomed = VideoCrop().moved(0.0, 0.0, 100.0, 1920, 1080)
        assertEquals(VideoCrop.MIN_SIZE, zoomed.size, 1e-9)
        val moved = VideoCrop(0.5, 0.5, 0.5).moved(192.0, 0.0, 1.0, 1920, 1080)
        assertEquals(0.6, moved.cx, 1e-9)
    }

    /** A moving gradient with a bright disc: something every style can draw. */
    private fun frame(i: Int) = FloatArray(n * n) { c ->
        val x = c % n
        val y = c / n
        val dx = x - 12 - 6 * sin(i / 20.0)
        val disc = if (dx * dx + (y - 12) * (y - 12) < 20) 0.9f else 0f
        maxOf(disc, (x + y + i % 50) / 100f)
    }

    @Test
    fun `every setting at both ends draws inside the circle`() {
        for (p in VideoLights.params) for (value in listOf(p.min, p.max)) {
            val v = VideoLights.defaults().with(p.key, value)
            val r = VideoLights.Renderer(v, n)
            var lit = 0
            repeat(90) { i ->
                val out = r.next(frame(i))
                out.forEachIndexed { c, b ->
                    assertTrue("${p.key}=$value in 0..1", b in 0f..1f)
                    if (!surface.isLed(c % n, c / n)) assertEquals("${p.key}=$value dark outside", 0f, b)
                }
                lit += out.count { it > 0.05f }
            }
            assertTrue("${p.key}=$value draws", lit > 0)
        }
    }

    @Test
    fun `a strobing video is held to the flash limit`() {
        val r = VideoLights.Renderer(VideoLights.defaults().with("smooth", 0f).with("auto", 0f), n)
        val white = FloatArray(n * n) { 1f }
        val black = FloatArray(n * n)
        val means = (0 until 600).map { i -> r.next(if (i / 3 % 2 == 0) white else black).average() }
        var flashes = 0
        var last = -100
        for (i in 3 until means.size) {
            val before = minOf(means[i - 1], means[i - 2], means[i - 3])
            if (means[i] - before > FlashGuard.FLASH_RISE + 0.01) {
                assertTrue("flashes at least ${FlashGuard.FLASH_GAP} frames apart", i - last >= FlashGuard.FLASH_GAP)
                last = i
                flashes++
            }
        }
        assertTrue("some flashes stay (the guard limits, it doesn't blank)", flashes > 0)
    }

    @Test
    fun `invert flips the picture`() {
        val v = VideoLights.defaults().with("auto", 0f).with("black", 0f).with("contrast", 1f).with("gamma", 1f)
        val cells = FloatArray(n * n) { if (it % n < 12) 1f else 0f }
        val plain = VideoLights.Renderer(v, n).next(cells)
        val inverted = VideoLights.Renderer(v.with("invert", 1f), n).next(cells)
        val c = 12 * n + 3
        assertTrue(plain[c] > 0.9f && inverted[c] < 0.1f)
    }

    @Test
    fun `a clip is resampled to 60 fps rows`() {
        // 30 fps frames: each one fills two rows, and the track is as long as asked.
        val frames = List(30) { i -> FloatArray(n * n) { if (i % 2 == 0) 0.4f else 0.5f } }
        val times = DoubleArray(30) { it * 1000.0 / 30 }
        val v = VideoLights.defaults().with("smooth", 0f).with("auto", 0f)
        val t = VideoLights.track(frames, times, rows = 70, surface, v)
        assertEquals(70, t.frameCount)
        val centre = 12 * n + 12
        assertEquals(t.frames[0][centre], t.frames[1][centre])
        assertTrue(abs(t.frames[3][centre] - t.frames[2][centre]) > 50)
        assertTrue(t.frames.all { row -> row.all { it in 0..GlyphTrack.MAX_VALUE } })
        // Past the last frame, the last picture holds.
        assertEquals(t.frames[60][centre], t.frames[69][centre])
    }
}
