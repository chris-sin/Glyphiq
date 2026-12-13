package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.CompositionCodec
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.OggOpusReader
import com.glyphiq.core.ringtone.OpusStream
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.RingtoneLength
import com.glyphiq.core.ringtone.RingtoneWriter
import com.glyphiq.core.ringtone.TrackGenerator
import com.glyphiq.core.ringtone.VideoLights
import com.glyphiq.core.ringtone.tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * Limits of Nothing OS found on a Phone (3) (2026-12-13) that a saved sound must stay within, or
 * the phone shows its generic light instead of ours, or starts ours late:
 * - AUTHOR travels through a binder call as UTF-16: 1.8 MB failed, up to 545 KB played (notification
 *   and call alike, through the same reader).
 * - Nothing's Settings preview reads all the light data before its first frame (2.5 s for 30 s).
 */
class PhoneLimitsTest {

    private val profile = DeviceProfiles.PHONE_3
    private val surface = profile.surface as MatrixSurface

    /** Writes a full file the way the app does and reads its AUTHOR back. */
    private fun savedAuthor(track: GlyphTrack, lengthMs: Double): String {
        val packets = List((lengthMs / 20).toInt() + 1) { ByteArray(30) { 1 }.also { it[0] = 0xF8.toByte() } }
        val audio = OpusStream(2, 312, packets, (lengthMs * 48).toLong())
        val out = ByteArrayOutputStream()
        RingtoneWriter.write(out, audio, track, profile, "limits", "Metroid")
        return OggOpusReader.read(out.toByteArray()).comments.tag("AUTHOR")!!
    }

    @Test
    fun everyEffectFitsAsAFullLengthRingtone() {
        val song = TestSong.make(seconds = RingtoneLength.MAX_MS / 1000)
        val analysis = AudioAnalysis.of(song.clip)
        // Effects are independent and deterministic: render them in parallel (sequential took ~1 min).
        val worst = RingtoneEffects.all.parallelStream().map { effect ->
            val track = TrackGenerator.generate(analysis, surface, effect)
            val author = savedAuthor(track, RingtoneLength.MAX_MS)
            assertTrue("${effect.id}: AUTHOR ${author.length} > ${CompositionCodec.AUTHOR_BUDGET}", author.length <= CompositionCodec.AUTHOR_BUDGET)
            assertEquals(effect.id, GlyphTrack.rowsFor(RingtoneLength.MAX_MS), CompositionCodec.decodeAuthor(author, 625).frameCount)
            effect.id to author.length
        }.toList().maxBy { it.second }
        println("Largest AUTHOR at 30 s: ${worst.first}, ${worst.second / 1024} KB of ${CompositionCodec.AUTHOR_BUDGET / 1024} KB")
    }

    @Test
    fun videoLightsFitAsAFullLengthRingtone() {
        // A video's picture goes through the same writer: the worst case is a 30 s, 30 fps flicker of
        // random grey, with smoothing off so nothing calms it down.
        val n = surface.size
        val rnd = java.util.Random(5)
        val fps = 30
        val frames = List((RingtoneLength.MAX_MS / 1000 * fps).toInt()) { FloatArray(n * n) { rnd.nextFloat() } }
        val times = DoubleArray(frames.size) { it * 1000.0 / fps }
        val values = VideoLights.defaults().with("smooth", 0f)
        val track = VideoLights.track(frames, times, GlyphTrack.rowsFor(RingtoneLength.MAX_MS), surface, values)
        val author = savedAuthor(track, RingtoneLength.MAX_MS)
        assertTrue("video AUTHOR ${author.length}", author.length <= CompositionCodec.AUTHOR_BUDGET)
    }

    @Test
    fun lightsStartWithTheSound() {
        // Our side of "lit from the first frame": every effect lights something within 0.25 s...
        val analysis = AudioAnalysis.of(TestSong.make(seconds = 5.0).clip)
        for (effect in RingtoneEffects.all) {
            val track = TrackGenerator.generate(analysis, surface, effect)
            assertTrue("${effect.id} is dark for its first 0.25 s", track.frames.take(15).any { row -> row.any { it > 0 } })
        }
        // ...and shrinking a busy track to the budget never drops or delays the first rows.
        val rnd = java.util.Random(3)
        val busy = GlyphTrack(625, List(GlyphTrack.rowsFor(RingtoneLength.MAX_MS)) { IntArray(625) { if (surface.isLed(it % 25, it / 25)) 300 + rnd.nextInt(3796) else 0 } })
        val back = CompositionCodec.decodeAuthor(savedAuthor(busy, RingtoneLength.MAX_MS), 625)
        assertTrue("first row lit", back.frames[0].count { it > 0 } == busy.frames[0].count { it > 0 })
    }

    @Test
    fun notificationSoundsStayShortForNothingsPreview() {
        // 30 s (1801 rows) waited 2.5 s in the preview; keep notifications to a third of that.
        assertTrue(RingtoneLength.NOTIFICATION_MAX_MS <= 10_000.0)
        assertTrue(GlyphTrack.rowsFor(RingtoneLength.NOTIFICATION_MAX_MS) * 3 <= GlyphTrack.rowsFor(RingtoneLength.MAX_MS) + 3)
    }
}
