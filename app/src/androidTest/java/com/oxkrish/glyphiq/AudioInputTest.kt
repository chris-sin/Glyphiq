package com.oxkrish.glyphiq

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oxkrish.glyphiq.ringtone.CodecException
import com.oxkrish.glyphiq.ringtone.AudioDecoder
import com.glyphiq.core.ringtone.AudioClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Input robustness on the phone's own codecs. Each asset is 40 s of synthetic audio (made with
 * ffmpeg's aevalsrc): a 440 Hz tone for 0–13 s, then silence. Checks the
 * real length from [AudioDecoder.scan], and that [AudioDecoder.decode] returns exactly the asked
 * window, starting at the right moment, for every format the composer accepts.
 */
@RunWith(AndroidJUnit4::class)
class AudioInputTest {

    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private fun asset(name: String): Uri {
        val f = File(target.cacheDir, name)
        assets.open("audio/$name").use { input -> f.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(f)
    }

    @Test
    fun everyInputFormatScansAndTrims() {
        for (name in listOf("tone.mp3", "tone_vorbis.ogg", "tone_opus.ogg", "tone.wav", "tone.m4a")) {
            val uri = asset(name)

            val overview = AudioDecoder.scan(target, uri, 40)
            assertEquals("$name length", 40_000.0, overview.durationMs, 80.0)
            assertEquals(40, overview.peaks.size)
            assertTrue("$name outline loud at 5 s", overview.peaks[5] > 0.5f)
            assertTrue("$name outline quiet at 30 s", overview.peaks[30] < 0.05f)

            // A window across the tone's end at 13 s: 12..15 s → loud for about 1 s, then silent.
            val clip = AudioDecoder.decode(target, uri, 12_000.0, 15_000.0)
            assertEquals("$name window length", 3_000.0, clip.durationMs, 1.0)
            val edgeInWindow = 12_000.0 + toneEndMs(clip)
            assertEquals("$name tone ends near 13 s (lossy codecs smear ~30 ms)", 13_000.0, edgeInWindow, 60.0)
            // Same timeline as the whole file: trimming must not shift audio against the lights.
            val whole = AudioDecoder.decode(target, uri, 0.0, 15_000.0)
            assertEquals("$name window matches the whole-file timeline", toneEndMs(whole), edgeInWindow, 1.0)

            // A window past the end is cut at the end, not an error.
            val tail = AudioDecoder.decode(target, uri, 38_000.0, 50_000.0)
            assertEquals("$name tail", 2_000.0, tail.durationMs, 80.0)
        }
    }

    @Test
    fun notAudioFailsCleanly() {
        val f = File(target.cacheDir, "not_audio.mp3").apply { writeBytes(ByteArray(4096) { (it * 31).toByte() }) }
        val e = runCatching { AudioDecoder.scan(target, Uri.fromFile(f), 10) }.exceptionOrNull()
        // MediaExtractor rejects it with an IOException, or we find no audio track: either way no crash.
        assertTrue("got $e", e is java.io.IOException || e is CodecException)
        assertThrows(IllegalArgumentException::class.java) { AudioDecoder.decode(target, asset("tone.mp3"), 5_000.0, 5_000.0) }
    }

    /** Time (ms) just after the last sample louder than 0.1. */
    private fun toneEndMs(clip: AudioClip): Double {
        val last = (clip.sampleCount - 1 downTo 0).firstOrNull { abs(clip.left[it]) > 0.1f } ?: -1
        return (last + 1) * 1000.0 / clip.sampleRate
    }
}
