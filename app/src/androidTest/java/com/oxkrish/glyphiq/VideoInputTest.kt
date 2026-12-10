package com.oxkrish.glyphiq

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oxkrish.glyphiq.ringtone.VideoDecoder
import com.glyphiq.core.ringtone.VideoCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Video lights input on the phone's own decoders. The assets are 8 s, 640 × 360, 30 fps synthetic
 * videos (ffmpeg `geq`): a bright disc circling on black, a bright bar down the left edge, a 440 Hz
 * tone. `disc_rotated` is the same with rotation metadata (as phones record portrait), `disc_hevc10`
 * is 10-bit HEVC (P010 output). The framing step's still (MediaMetadataRetriever) and the decoded
 * frames (MediaCodec, luma plane) must agree, so what is framed is what plays.
 */
@RunWith(AndroidJUnit4::class)
class VideoInputTest {

    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val n = 25

    private fun asset(name: String): Uri {
        val f = File(target.cacheDir, name)
        assets.open("video/$name").use { input -> f.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(f)
    }

    @Test
    fun stillAndDecodedFramesAgree() {
        for (name in listOf("disc.mp4", "disc_rotated.mp4", "disc_hevc10.mp4")) {
            val uri = asset(name)
            val info = VideoDecoder.probe(target, uri)
            assertNotNull("$name has a picture", info)
            info!!
            assertEquals(640 * 360, info.width * info.height)
            if (name == "disc_rotated.mp4") {
                assertTrue("$name is turned (${info.rotation})", info.rotation % 180 == 90)
                assertTrue("$name is shown upright: portrait", info.shownWidth < info.shownHeight)
            }
            assertEquals("$name length", 8000.0, info.durationMs, 100.0)

            for (crop in listOf(VideoCrop(), VideoCrop(0.0, 0.0, 0.7), VideoCrop(1.0, 1.0, 0.5))) {
                val still = VideoDecoder.still(target, uri, info, 2000.0)
                assertNotNull("$name still", still)
                assertEquals("$name still upright", info.shownWidth > info.shownHeight, still!!.width > still.height)
                val fromStill = VideoDecoder.Luma.of(still).cells(crop, n)

                val frames = VideoDecoder.extract(target, uri, info, 1950.0, 2100.0, crop, n)
                val i = frames.timesMs.indices.minBy { abs(frames.timesMs[it] - 50.0) }
                assertEquals("$name has a frame at 2 s", 50.0, frames.timesMs[i], 1.0)
                val decoded = frames.cells[i]
                val diff = fromStill.indices.sumOf { abs(fromStill[it] - decoded[it]).toDouble() } / fromStill.size
                assertTrue("$name $crop: still and decoded frame agree (mean difference $diff)", diff < 0.06)
                if (crop == VideoCrop()) assertTrue("$name: the disc is lit", decoded.any { it > 0.5f })
            }
        }
    }

    @Test
    fun leftEdgeBarIsOnTheLeft() {
        val uri = asset("disc.mp4")
        val info = VideoDecoder.probe(target, uri)!!
        // A circle against the left edge: the bar (x < 40 of 640) fills the first 2-3 columns.
        val frames = VideoDecoder.extract(target, uri, info, 0.0, 500.0, VideoCrop(0.0, 0.5, 1.0), n)
        val f = frames.cells.last()
        for (row in 10..14) {
            assertTrue("bar lit at row $row", f[row * n] > 0.6f)
            assertTrue("right edge dark at row $row", f[row * n + n - 1] < 0.3f)
        }
    }

    @Test
    fun wholeVideoDecodesInOrder() {
        val uri = asset("disc.mp4")
        val info = VideoDecoder.probe(target, uri)!!
        val frames = VideoDecoder.extract(target, uri, info, 0.0, 8000.0, VideoCrop(), n)
        assertEquals("about 30 frames a second", 240.0, frames.cells.size.toDouble(), 3.0)
        for (k in 1 until frames.timesMs.size) assertTrue("times rise", frames.timesMs[k] > frames.timesMs[k - 1])
        assertTrue("starts at 0", frames.timesMs.first() <= 1.0)
    }
}
