package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.CompositionCodec
import com.glyphiq.core.ringtone.CompositionTags
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.ImportedLights
import com.glyphiq.core.ringtone.OggCrc
import com.glyphiq.core.ringtone.OggOpusReader
import com.glyphiq.core.ringtone.OpusFormat
import com.glyphiq.core.ringtone.OpusStream
import com.glyphiq.core.ringtone.PeakAccumulator
import com.glyphiq.core.ringtone.RingtoneFormatException
import com.glyphiq.core.ringtone.RingtoneImport
import com.glyphiq.core.ringtone.RingtoneLength
import com.glyphiq.core.ringtone.RingtoneWriter
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.TrackGenerator
import com.glyphiq.core.ringtone.TrimRange
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class RingtoneTest {

    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    private fun track(rows: Int) = GlyphTrack(625, List(rows) { r -> IntArray(625) { (it * 7 + r * 13) % 4096 } })

    @Test
    fun emptyCustom1MatchesTheComposerValue() {
        assertEquals("eNoDAAAAAAE=", CompositionCodec.EMPTY_CUSTOM1)
    }

    @Test
    fun csvFollowsTheDocumentedLayout() {
        val csv = CompositionCodec.toCsv(GlyphTrack(3, listOf(intArrayOf(0, 4095, 1), intArrayOf(2, 3, 4))))
        assertEquals("0,4095,1,\r\n2,3,4,\r\n", csv)
    }

    @Test
    fun authorRoundTripsAndAcceptsOtherWriters() {
        val t = track(30)
        val encoded = CompositionCodec.encodeAuthor(t)
        assertTrue("single line", '\n' !in encoded)
        assertTrue("zlib best compression header", CompositionCodec.deflate(byteArrayOf(1)).let { it[0] == 0x78.toByte() && it[1] == 0xDA.toByte() })
        assertEquals(t.frames.map { it.toList() }, CompositionCodec.decodeAuthor(encoded).frames.map { it.toList() })

        // Other writers: unpadded Base64 wrapped at 76 characters, or no final line break.
        val wrapped = encoded.trimEnd('=').chunked(76).joinToString("\n", postfix = "\n")
        assertEquals(30, CompositionCodec.decodeAuthor(wrapped).frameCount)
        val noFinalBreak = CompositionCodec.toCsv(t).removeSuffix("\r\n")
        assertEquals(30, CompositionCodec.fromCsv(noFinalBreak).frameCount)
    }

    @Test
    fun busyLongTracksAreCoarsenedToFitTheAuthorBudget() {
        // 30 s of noise, the worst case: exact, its AUTHOR is far beyond what Nothing OS can read.
        val rnd = java.util.Random(7)
        val rows = GlyphTrack.rowsFor(RingtoneLength.MAX_MS.toDouble())
        val noisy = GlyphTrack(625, List(rows) { IntArray(625) { rnd.nextInt(4096) } })
        val encoded = CompositionCodec.encodeAuthor(noisy)
        assertTrue("${encoded.length} chars", encoded.length <= CompositionCodec.AUTHOR_BUDGET)
        val back = CompositionCodec.decodeAuthor(encoded, 625)
        assertEquals(rows, back.frameCount)

        // Lights that can't be made to fit are refused, never written for the phone to ignore.
        assertThrows(com.glyphiq.core.ringtone.LightsTooLargeException::class.java) { CompositionCodec.encodeAuthor(noisy, budget = 1_000) }

        // Every step keeps dark dark and full full.
        for (step in CompositionCodec.FIT_STEPS) {
            val row = step.apply(GlyphTrack(3, listOf(intArrayOf(0, 4095, 2000)))).frames[0]
            assertEquals(0, row[0])
            assertEquals(4095, row[1])
        }
    }

    @Test
    fun rowCountCoversTheWholeAudio() {
        assertEquals(1, GlyphTrack.rowsFor(16.666))
        assertEquals(301, GlyphTrack.rowsFor(5002.5))
        assertEquals(0, GlyphTrack.rowsFor(0.0))
    }

    @Test
    fun tagsNamePhoneAndColumns() {
        val tags = CompositionTags.forTrack(track(2), DeviceProfiles.PHONE_3, "Test", runningDevice = "Metroid")
        assertEquals("v1-Metroid Glyph Composer", tags.composer)
        assertEquals("625cols", tags.custom2)
        assertEquals(setOf("TITLE", "ALBUM", "AUTHOR", "COMPOSER", "CUSTOM1", "CUSTOM2"), tags.toComments().map { it.first }.toSet())
        // A foreign Build.DEVICE never ends up in COMPOSER: Nothing OS would refuse the file.
        assertEquals("v1-Metroid Glyph Composer", CompositionTags.forTrack(track(1), DeviceProfiles.PHONE_3, "x", "Pixel").composer)
    }

    @Test
    fun opusPacketDurationsFromToc() {
        assertEquals(960, OpusFormat.packetSamples(byteArrayOf(0xF8.toByte())))      // CELT FB 20 ms, 1 frame
        assertEquals(1920, OpusFormat.packetSamples(byteArrayOf(0xF9.toByte())))     // 2 frames
        assertEquals(2880, OpusFormat.packetSamples(byteArrayOf(0x18, 0)))            // SILK 60 ms
        assertEquals(480 * 3, OpusFormat.packetSamples(byteArrayOf(0xF3.toByte(), 3))) // CELT 10 ms, code 3, 3 frames
    }

    @Test
    fun oggFileRoundTripsWithValidPages() {
        val t = track(600) // ~10 s of light data, AUTHOR far larger than one Ogg page
        val tags = CompositionTags.forTrack(t, DeviceProfiles.PHONE_3, "Round trip")
        val packets = List(500) { i -> ByteArray(40 + i % 300) { (it + i).toByte() }.also { it[0] = 0xF8.toByte() } }
        val total = 500L * 960 - 500
        val out = ByteArrayOutputStream()
        OpusFormat.write(out, OpusStream(2, 312, packets, total), tags.toComments())
        val bytes = out.toByteArray()

        assertPagesValid(bytes)
        val info = OggOpusReader.read(bytes)
        assertEquals(2, info.audio.channels)
        assertEquals(312, info.audio.preSkip)
        assertEquals(312 + total, info.lastGranule)
        // RFC 7845: granules count from 0 including pre-skip, so the first audio page ends on a packet
        // boundary (multiples of 960 here), not at pre-skip + samples.
        val firstAudioPage = run {
            var pos = 0
            repeat(2) { val segs = bytes[pos + 26].toInt() and 0xFF; pos += 27 + segs + (0 until segs).sumOf { bytes[pos + 27 + it].toInt() and 0xFF } }
            ByteBuffer.wrap(bytes, pos + 6, 8).order(ByteOrder.LITTLE_ENDIAN).long
        }
        assertEquals(0L, firstAudioPage % 960)
        assertEquals(packets.size, info.audio.packets.size)
        packets.indices.forEach { assertArrayEquals(packets[it], info.audio.packets[it]) }
        val back = CompositionTags.fromComments(info.comments)!!
        assertEquals(tags, back)
        assertEquals(600, CompositionCodec.decodeAuthor(back.author, 625).frameCount)
    }

    /** 255 small packets fill a page's lacing table exactly at a packet boundary: the next page starts fresh. */
    @Test
    fun fullLacingTableEndsOnPacketBoundary() {
        val packets = List(300) { byteArrayOf(0xF8.toByte(), 1, 2, 3) }
        val out = ByteArrayOutputStream()
        OpusFormat.write(out, OpusStream(2, 312, packets, 300L * 960 - 312), emptyList())
        val bytes = out.toByteArray()
        assertPagesValid(bytes)
        var pos = 0
        while (pos < bytes.size) {
            assertEquals("page at $pos continues a packet", 0, bytes[pos + 5].toInt() and 1)
            val segs = bytes[pos + 26].toInt() and 0xFF
            pos += 27 + segs + (0 until segs).sumOf { bytes[pos + 27 + it].toInt() and 0xFF }
        }
        assertEquals(300, OggOpusReader.read(bytes).audio.packets.size)
    }

    /** Checks real Glyph ringtones pulled from the phone, when they are around (they are not in git). */
    @Test
    fun readsRealPhone3Ringtones() {
        val dir = System.getenv("GLYPH_SAMPLE_DIR")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        val files = dir!!.listFiles { f -> f.extension == "ogg" }.orEmpty()
        assumeTrue(files.isNotEmpty())
        for (f in files) {
            val bytes = f.readBytes()
            assertPagesValid(bytes)
            val info = OggOpusReader.read(bytes)
            val tags = CompositionTags.fromComments(info.comments)!!
            assertEquals("625cols", tags.custom2)
            val t = CompositionCodec.decodeAuthor(tags.author, 625)
            println("${f.name}: ${info.audio.durationMs} ms audio, ${t.frameCount} rows, composer=${tags.composer}")
            assertTrue(t.frameCount > 0)
            assertTrue(t.frames.all { row -> row.all { it in 0..4095 } })
        }
    }

    /** Rewrites real ringtones through our writer (same packets, our tags) into build/retagged for ffprobe and phone tests. */
    @Test
    fun retagsRealRingtonesLosslessly() {
        val dir = System.getenv("GLYPH_SAMPLE_DIR")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        val outDir = File("build/retagged").apply { mkdirs() }
        for (f in dir!!.listFiles { x -> x.extension == "ogg" }.orEmpty()) {
            val info = OggOpusReader.read(f.readBytes())
            val t = CompositionCodec.decodeAuthor(CompositionTags.fromComments(info.comments)!!.author, 625)
            val tags = CompositionTags.forTrack(t, DeviceProfiles.PHONE_3, "${f.nameWithoutExtension} (GlyphIQ)")
            val out = File(outDir, "${f.nameWithoutExtension}_glyphiq.ogg")
            out.outputStream().use {
                OpusFormat.write(it, info.audio, tags.toComments())
            }
            val back = OggOpusReader.read(out.readBytes())
            assertPagesValid(out.readBytes())
            assertEquals(info.lastGranule, back.lastGranule)
            info.audio.packets.indices.forEach { assertArrayEquals(info.audio.packets[it], back.audio.packets[it]) }
        }
    }

    @Test
    fun analysisFindsTheRightBand() {
        val sr = 48_000
        val tone = FloatArray(sr) { (0.5 * sin(2 * PI * 1000 * it / sr)).toFloat() }
        val a = AudioAnalysis.of(AudioClip(sr, tone))
        assertEquals(GlyphTrack.rowsFor(1000.0), a.frameCount)
        val bands = a[30].bands
        val loudest = bands.indices.maxBy { bands[it] }
        // 1 kHz is in band floor(16 * log(1000/40) / log(16000/40)) = 8
        assertEquals(8, loudest)
        assertTrue(a[30].normLevel > 0.9f)
    }

    @Test
    fun everyEffectIsDeterministicInRangeAndInsideTheCircle() {
        val sr = 48_000
        // Beats: 120 bpm kick (60 Hz burst) plus hi-hat noise, panned left then right.
        val rnd = java.util.Random(1)
        val l = FloatArray(sr * 2); val r = FloatArray(sr * 2)
        for (i in l.indices) {
            val inBeat = i % (sr / 2) < sr / 10
            val kick = if (inBeat) 0.8 * sin(2 * PI * 60 * i / sr) else 0.0
            val hat = (rnd.nextFloat() - 0.5) * 0.2
            val pan = if (i < sr) 1.0 else 0.3
            l[i] = ((kick + hat) * pan).toFloat(); r[i] = ((kick + hat) * (1.3 - pan)).toFloat()
        }
        val analysis = AudioAnalysis.of(AudioClip(sr, l, r))
        for (effect in RingtoneEffects.all) {
            val a = TrackGenerator.generate(analysis, surface, effect)
            val b = TrackGenerator.generate(analysis, surface, effect)
            assertEquals(effect.id, a.frames.map { it.toList() }, b.frames.map { it.toList() })
            assertTrue("${effect.id} lights something", a.frames.any { row -> row.any { it > 0 } })
            for (row in a.frames) for (i in row.indices) {
                if (!surface.isLed(i % 25, i / 25)) assertEquals("${effect.id} outside circle", 0, row[i])
                assertTrue(row[i] in 0..4095)
            }
        }
    }

    // ---- Failure paths: outside data must fail with RingtoneFormatException, never a raw crash ----

    private fun validFile(rows: Int = 10): ByteArray {
        val out = ByteArrayOutputStream()
        val packets = List(rows * 2) { ByteArray(30) { 1 }.also { it[0] = 0xF8.toByte() } }
        RingtoneWriter.write(out, OpusStream(2, 312, packets, packets.size * 960L - 312), track(rows), DeviceProfiles.PHONE_3, "t")
        return out.toByteArray()
    }

    @Test
    fun malformedOggFailsCleanly() {
        val good = validFile()
        val cases = mapOf(
            "empty" to ByteArray(0),
            "garbage" to ByteArray(500) { (it * 31).toByte() },
            "truncated header" to good.copyOf(20),
            "truncated body" to good.copyOf(good.size / 2),
            "flipped magic" to good.copyOf().also { it[0] = 'X'.code.toByte() },
            "headers only" to good.copyOf(good.indexOfSecondAudioPage()),
        )
        for ((name, bytes) in cases) {
            assertThrows(name, RingtoneFormatException::class.java) { OggOpusReader.read(bytes) }
        }
        assertThrows(RingtoneFormatException::class.java) { OggOpusReader.read(good.inputStream(), maxBytes = good.size - 1) }
    }

    @Test
    fun hostileCommentLengthIsRejected() {
        val good = validFile()
        // Find the OpusTags vendor length (right after "OpusTags") and make it absurd (the reader does not trust lengths).
        val at = String(good, Charsets.ISO_8859_1).indexOf("OpusTags") + 8
        val bad = good.copyOf()
        ByteBuffer.wrap(bad, at, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(Int.MAX_VALUE)
        assertThrows(RingtoneFormatException::class.java) { OggOpusReader.read(bad) }
    }

    @Test
    fun badLightDataFailsCleanly() {
        val bad = mapOf(
            "not base64" to "@@@@",
            "not zlib" to java.util.Base64.getEncoder().encodeToString(ByteArray(40) { 7 }),
            "truncated zlib" to CompositionCodec.encodeAuthor(track(50)).let { java.util.Base64.getEncoder().encodeToString(java.util.Base64.getDecoder().decode(it).copyOf(40)) },
            "letters" to CompositionCodec.encodeText("1,2,x,\r\n"),
            "too long for a number" to CompositionCodec.encodeText("1,99999999999999999999,3,\r\n"),
            "ragged rows" to CompositionCodec.encodeText("1,2,3,\r\n1,2,\r\n"),
        )
        for ((name, value) in bad) {
            assertThrows(name, RingtoneFormatException::class.java) { CompositionCodec.decodeAuthor(value) }
        }
        // Right format, wrong phone.
        assertThrows(RingtoneFormatException::class.java) { CompositionCodec.decodeAuthor(CompositionCodec.encodeAuthor(track(2)), 169) }
    }

    @Test
    fun outOfRangeValuesAreClamped() {
        // Real Phone (1) compositions contain 4096; Nothing's Composer accepts them.
        val t = CompositionCodec.decodeAuthor(CompositionCodec.encodeText("4096,-3,5000000000,17,\r\n"))
        assertArrayEquals(intArrayOf(4095, 0, 4095, 17), t.frames[0])
    }

    @Test
    fun importClassifiesByTheLightDataItself() {
        fun comments(author: String?, composer: String?, custom2: String?) =
            listOfNotNull(author?.let { "AUTHOR" to it }, composer?.let { "COMPOSER" to it }, custom2?.let { "CUSTOM2" to it }, "TITLE" to "t")

        // A Phone (3) file, also when CUSTOM2 is missing.
        val ours = CompositionCodec.encodeAuthor(track(3))
        for (c2 in listOf("625cols", null)) {
            val r = RingtoneImport.classify(comments(ours, "v1-Metroid Glyph Composer", c2), 625)
            assertTrue(r is ImportedLights.Matrix && r.track.frameCount == 3 && r.title == "t")
        }
        // Phone (1) legacy: no CUSTOM2, quoted COMPOSER, 5 zones.
        val p1 = RingtoneImport.classify(comments(CompositionCodec.encodeText("0,4096,0,0,0,\r\n"), "'Spacewar Glyph Composer'", null), 625)
        assertTrue(p1 is ImportedLights.OtherPhone && p1.phone == "Phone (1)" && p1.columns == 5)
        // Data that contradicts its tags: 36 columns tagged for the Phone (3). The data wins.
        val p3a = RingtoneImport.classify(comments(CompositionCodec.encodeText("0,".repeat(36) + "\r\n"), "v1-Metroid Glyph Composer", "36cols"), 625)
        assertTrue(p3a is ImportedLights.OtherPhone && p3a.phone == "Phone (3a)")
        // Unknown width falls back to the codename.
        assertEquals("Galaxian", RingtoneImport.phoneName("v1-Galaxian Glyph Composer", 7))
        // Plain audio.
        assertEquals(ImportedLights.None, RingtoneImport.classify(listOf("TITLE" to "song"), 625))
        // Broken light data is still an error, not "plain audio".
        assertThrows(RingtoneFormatException::class.java) { RingtoneImport.classify(comments("@@@", null, null), 625) }
    }

    @Test
    fun trimRangeKeepsTheLengthRules() {
        val max = RingtoneLength.MAX_MS
        // Long input: the first 30 s; short input: all of it.
        assertEquals(TrimRange(0.0, max), TrimRange.initial(180_000.0))
        assertEquals(TrimRange(0.0, 3_000.0), TrimRange.initial(3_000.0))

        val dur = 180_000.0
        val r = TrimRange(10_000.0, 20_000.0)
        // Dragging the end past the max pulls the start along.
        assertEquals(TrimRange(25_000.0, 55_000.0), TrimRange.adjust(r, r.startMs, 55_000.0, dur))
        // Dragging the start past the end pushes the end (min 1 s).
        assertEquals(TrimRange(19_500.0, 20_500.0), TrimRange.adjust(r, 19_500.0, r.endMs, dur))
        // Dragging the start far back keeps at most 30 s.
        assertEquals(TrimRange(0.0, max), TrimRange.adjust(TrimRange(5_000.0, 35_000.0), 0.0, 35_000.0, dur))
        // Clamped to the input.
        assertEquals(TrimRange(dur - 1_000.0, dur), TrimRange.adjust(r, 500_000.0, r.endMs, dur))
        assertEquals(TrimRange(dur - max, dur), TrimRange.adjust(TrimRange(dur - max, dur), dur - max, 1e12, dur))
        // A shorter cap (notification sounds): dragging the end out pulls the start along at 10 s.
        assertEquals(TrimRange(5_000.0, 15_000.0), TrimRange.adjust(TrimRange(0.0, 5_000.0), 0.0, 15_000.0, dur, 10_000.0))
        // NaN is ignored, never stored.
        assertEquals(r, TrimRange.adjust(r, Double.NaN, r.endMs, dur))
        // Inputs shorter than the minimum: the whole input.
        assertEquals(TrimRange(0.0, 400.0), TrimRange.adjust(TrimRange(0.0, 400.0), 300.0, 400.0, 400.0))
        // Every result is valid.
        val rnd = java.util.Random(7)
        var cur = TrimRange.initial(dur)
        repeat(2000) {
            cur = TrimRange.adjust(cur, rnd.nextDouble() * 220_000 - 20_000, rnd.nextDouble() * 220_000 - 20_000, dur)
            assertTrue("$cur", cur.startMs >= 0 && cur.endMs <= dur && cur.lengthMs in RingtoneLength.MIN_MS..max)
        }
    }

    @Test
    fun peakOutlineFollowsTheLoudParts() {
        val acc = PeakAccumulator(blockMs = 20)
        val rate = 8_000
        repeat(rate * 10) { i -> acc.add(if (i in rate * 2 until rate * 3) 0.8f else 0.01f, rate) } // loud 2..3 s
        val bins = acc.bins(10)
        assertEquals(1f, bins[2], 1e-6f)
        assertTrue(bins.withIndex().filter { it.index != 2 }.all { it.value < 0.05f })
        assertEquals(0, PeakAccumulator().bins(5).count { it != 0f }) // empty input: flat, no crash
        PeakAccumulator().apply { add(Float.NaN, 48_000); add(5f, 48_000) }.bins(3) // NaN skipped, >1 capped
    }

    @Test
    fun zipBombIsCapped() {
        val bomb = CompositionCodec.encodeText("0,".repeat(2_000_000))
        assertThrows(RingtoneFormatException::class.java) { CompositionCodec.decodeText(bomb, maxBytes = 1_000_000) }
        assertEquals(4_000_000, CompositionCodec.decodeText(bomb, maxBytes = 4_000_000).length)
    }

    @Test
    fun writerFitsTrackToAudio() {
        val packets = List(100) { ByteArray(20).also { it[0] = 0xF8.toByte() } } // 2 s
        for (rows in listOf(10, 120, 500)) {
            val out = ByteArrayOutputStream()
            RingtoneWriter.write(out, OpusStream(2, 312, packets, 96_000), track(rows), DeviceProfiles.PHONE_3, "  fit\u0007 ")
            val tags = CompositionTags.fromComments(OggOpusReader.read(out.toByteArray()).comments)!!
            assertEquals("rows for $rows", GlyphTrack.rowsFor(2000.0), CompositionCodec.decodeAuthor(tags.author, 625).frameCount)
            assertEquals("fit", tags.title)
        }
    }

    @Test
    fun effectValuesAreClampedAtTheBoundary() {
        val v = RingtoneEffects.spinny.defaults()
        assertEquals(8f, v.with("bladeCount", 99f)["bladeCount"])
        assertEquals(3f, v.with("bladeCount", -3f)["bladeCount"])
        assertEquals(3f, v.with("bladeCount", 2.6f)["bladeCount"])
        assertEquals(210f, v.with("response", 213f)["response"]) // 10 ms steps
        assertEquals(false, v.with("react", 0.2f).flag("react"))
        assertEquals(v["brightness"], v.with("brightness", Float.NaN)["brightness"])
        assertThrows(IllegalArgumentException::class.java) { v.with("nope", 1f) }
    }

    @Test
    fun emptyAudioProducesNoFrames() {
        val a = AudioAnalysis.of(AudioClip(44_100, FloatArray(0)).resampled(48_000))
        assertEquals(0, a.frameCount)
        assertEquals(0, TrackGenerator.generate(a, surface, RingtoneEffects.pulse).frameCount)
    }

    private fun ByteArray.indexOfSecondAudioPage(): Int {
        var pos = 0
        repeat(3) { val segs = this[pos + 26].toInt() and 0xFF; pos += 27 + segs + (0 until segs).sumOf { this[pos + 27 + it].toInt() and 0xFF } }
        return pos - 1 // cut inside the first audio page so no audio packet survives intact
    }

    private fun assertPagesValid(bytes: ByteArray) {
        var pos = 0
        var seq = 0
        while (pos < bytes.size) {
            assertEquals("OggS", String(bytes, pos, 4))
            val segs = bytes[pos + 26].toInt() and 0xFF
            var len = 27 + segs
            for (s in 0 until segs) len += bytes[pos + 27 + s].toInt() and 0xFF
            val page = bytes.copyOfRange(pos, pos + len)
            val stored = ByteBuffer.wrap(page, 22, 4).order(ByteOrder.LITTLE_ENDIAN).int
            page[22] = 0; page[23] = 0; page[24] = 0; page[25] = 0
            assertEquals("CRC of page $seq", stored, OggCrc.compute(page))
            assertEquals(seq++, ByteBuffer.wrap(bytes, pos + 18, 4).order(ByteOrder.LITTLE_ENDIAN).int)
            pos += len
        }
    }
}
