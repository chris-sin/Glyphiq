package com.oxkrish.glyphiq

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oxkrish.glyphiq.ringtone.AudioDecoder
import com.oxkrish.glyphiq.ringtone.OpusEncoder
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.CompositionCodec
import com.glyphiq.core.ringtone.CompositionTags
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.OggOpusReader
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.RingtoneWriter
import com.glyphiq.core.ringtone.TrackGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Runs the ringtone pipeline on a real phone's codecs: synthetic audio → Opus (MediaCodec) →
 * Ogg with Glyph tags → read back by Android's own extractor and decoder. The file is left in the
 * app's external files dir for inspection (adb pull, ffprobe).
 */
@RunWith(AndroidJUnit4::class)
class RingtonePipelineTest {

    @Test
    fun encodesTagsAndDecodesBack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sr = 48_000
        val seconds = 3
        val l = FloatArray(sr * seconds) { i -> (0.4 * sin(2 * PI * 440 * i / sr) * if (i % (sr / 2) < sr / 8) 1.0 else 0.2).toFloat() }
        val r = FloatArray(l.size) { i -> (0.4 * sin(2 * PI * 660 * i / sr)).toFloat() }
        val clip = AudioClip(sr, l, r)

        val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
        val track = TrackGenerator.generate(AudioAnalysis.of(clip), surface, RingtoneEffects.pulse)
        assertEquals(GlyphTrack.rowsFor(3000.0), track.frameCount)

        val encoded = OpusEncoder.encode(clip)
        assertTrue("got packets", encoded.packets.size > 100)
        val file = File(context.getExternalFilesDir(null), "pipeline_test.ogg")
        file.outputStream().use {
            RingtoneWriter.write(it, encoded, track, DeviceProfiles.PHONE_3, "pipeline test", android.os.Build.DEVICE)
        }

        // Our own reader
        val info = OggOpusReader.read(file.readBytes())
        assertEquals(3000.0, info.audio.durationMs, 1.0)
        assertEquals(track.frameCount, CompositionCodec.decodeAuthor(CompositionTags.fromComments(info.comments)!!.author, 625).frameCount)

        // Android's extractor and decoder
        val ex = MediaExtractor().apply { setDataSource(file.absolutePath) }
        val fmt = ex.getTrackFormat(0)
        ex.release()
        assertEquals(MediaFormat.MIMETYPE_AUDIO_OPUS, fmt.getString(MediaFormat.KEY_MIME))
        val decoded = AudioDecoder.decode(context, android.net.Uri.fromFile(file), 0.0, 10_000.0)
        assertEquals(48_000, decoded.sampleRate)
        assertEquals(3000.0, decoded.durationMs, 25.0)
        // The tone survived: decoded left channel is loud where the input was loud.
        val mid = decoded.sampleCount / 2
        val peak = (mid until mid + 4800).maxOf { abs(decoded.left[it]) }
        assertTrue("decoded audio present (peak $peak)", peak > 0.05f)
        android.util.Log.i("RingtonePipelineTest", "pre-skip=${encoded.preSkip} packets=${encoded.packets.size} file=${file.absolutePath} size=${file.length()}")
    }
}
