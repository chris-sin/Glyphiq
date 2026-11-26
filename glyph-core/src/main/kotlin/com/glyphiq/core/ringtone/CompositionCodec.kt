package com.glyphiq.core.ringtone

import com.glyphiq.core.device.DeviceProfile
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Encodes and decodes the tags that carry Glyph light data in a ringtone.
 *
 * Format (checked against ringtones that play on a Phone (3)):
 * AUTHOR and CUSTOM1 are Base64 of zlib (best compression) of text. AUTHOR's text is one row per
 * 16.666 ms, each value followed by `,`, rows ended by `\r\n`.
 */
object CompositionCodec {

    /** CUSTOM1 for a composition with no Glyph Composer timeline dots (`eNoDAAAAAAE=`). */
    val EMPTY_CUSTOM1: String = encodeText("")

    fun toCsv(track: GlyphTrack): String {
        val sb = StringBuilder(track.frameCount * track.channelCount * 3)
        for (row in track.frames) {
            for (v in row) sb.append(v).append(',')
            sb.append("\r\n")
        }
        return sb.toString()
    }

    /**
     * Parses AUTHOR text. Accepts `\r\n` or `\n`, with or without a final line break (writers differ
     * on it). Every row must have the same width ([channelCount] when given) and
     * every value must be an integer, else [RingtoneFormatException]. Values are clamped to 0..4095:
     * real Phone (1) compositions contain 4096.
     */
    fun fromCsv(csv: String, channelCount: Int? = null): GlyphTrack {
        val rows = ArrayList<IntArray>()
        var width = channelCount
        csv.split('\n').forEachIndexed { lineNo, raw ->
            val line = raw.trimEnd('\r')
            if (line.isBlank()) return@forEachIndexed
            val cells = line.split(',').let { if (it.last().isBlank()) it.dropLast(1) else it }
            val w = width ?: cells.size.also { width = it }
            if (cells.size != w) throw RingtoneFormatException("Light data row ${lineNo + 1} has ${cells.size} values, expected $w")
            rows += IntArray(w) { i ->
                val v = cells[i].trim().toLongOrNull()
                    ?: throw RingtoneFormatException("Light data row ${lineNo + 1} has a non-numeric value")
                v.coerceIn(0, GlyphTrack.MAX_VALUE.toLong()).toInt()
            }
        }
        return GlyphTrack(width ?: 0, rows)
    }

    /** zlib (78 DA) then standard padded Base64 on one line, the form the Phone (3) plays. */
    fun encodeText(text: String): String = Base64.getEncoder().encodeToString(deflate(text.toByteArray()))

    /**
     * Undoes [encodeText]. Tolerates line wrapping and missing padding (other writers' form).
     * The inflated size is capped at [maxBytes], so a hostile tag cannot exhaust memory.
     */
    fun decodeText(value: String, maxBytes: Int = MAX_TEXT_BYTES): String {
        val clean = value.filterNot { it.isWhitespace() }
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        val compressed = try {
            Base64.getDecoder().decode(padded)
        } catch (e: IllegalArgumentException) {
            throw RingtoneFormatException("Light data is not valid Base64", e)
        }
        return String(inflate(compressed, maxBytes), Charsets.US_ASCII)
    }

    /**
     * AUTHOR for [track], at most [budget] characters. Nothing OS reads a custom sound's tags through
     * a binder call that carries AUTHOR as UTF-16: on a Phone (3) (2026-12-13) a 30 s file with a
     * 1.8 MB AUTHOR (3.7 MB reply) failed ("buildComposerToneCsv can not get Metadata") and the
     * phone played its generic light instead; 250, 384 and 545 KB all played. So a track that
     * doesn't fit is coarsened a step at a time ([FIT_STEPS]) until it does: first fewer
     * brightness levels, then rows held for longer. Short or calm tracks stay exact. A track that
     * still doesn't fit at the coarsest step throws [LightsTooLargeException] rather than writing a
     * file the phone would ignore.
     */
    fun encodeAuthor(track: GlyphTrack, budget: Int = AUTHOR_BUDGET): String {
        // Steps whose first 10 s, scaled to the whole track, are clearly too big are skipped unencoded.
        val sample = GlyphTrack(track.channelCount, track.frames.take(SAMPLE_ROWS))
        val scale = track.frameCount.toDouble() / sample.frameCount.coerceAtLeast(1)
        var encoded = ""
        for ((i, step) in FIT_STEPS.withIndex()) {
            val last = i == FIT_STEPS.lastIndex
            if (!last && scale > 1.5 && encodeText(toCsv(step.apply(sample))).length * scale > budget * 1.2) continue
            encoded = encodeText(toCsv(step.apply(track)))
            if (encoded.length <= budget) return encoded
        }
        throw LightsTooLargeException(encoded.length, budget)
    }

    private const val SAMPLE_ROWS = 600

    /** The most AUTHOR text written: 384 K characters played on the phone with room to spare. */
    const val AUTHOR_BUDGET = 384 * 1024

    /** [levels] brightness steps (even in perceived brightness, so fades stay smooth), each row held [hold] rows. */
    internal class Fit(val levels: Int, val hold: Int) {
        private val table: IntArray? = if (levels > GlyphTrack.MAX_VALUE) null else IntArray(GlyphTrack.MAX_VALUE + 1) { v ->
            val step = Math.round(Math.pow(v.toDouble() / GlyphTrack.MAX_VALUE, 1 / GAMMA) * (levels - 1)).toDouble()
            Math.round(Math.pow(step / (levels - 1), GAMMA) * GlyphTrack.MAX_VALUE).toInt()
        }

        fun apply(track: GlyphTrack): GlyphTrack {
            if (table == null && hold == 1) return track
            val rows = track.frames.indices.map { i ->
                val row = track.frames[i - i % hold]
                if (table == null) row else IntArray(row.size) { table[row[it]] }
            }
            return GlyphTrack(track.channelCount, rows)
        }
    }

    private const val GAMMA = 2.2

    internal val FIT_STEPS = listOf(
        Fit(4096, 1), Fit(256, 1), Fit(64, 1), Fit(64, 2), Fit(32, 2), Fit(32, 3),
        Fit(16, 3), Fit(16, 4), Fit(8, 6), Fit(8, 10), Fit(4, 15),
    )

    fun decodeAuthor(value: String, channelCount: Int? = null): GlyphTrack = fromCsv(decodeText(value), channelCount)

    /** Upper bound for inflated AUTHOR text: 5 minutes of Phone (3) rows at 5 bytes a value is ~56 MB. */
    const val MAX_TEXT_BYTES = 64 * 1024 * 1024

    internal fun deflate(data: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION)
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream(data.size / 8 + 64)
        val buf = ByteArray(64 * 1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    internal fun inflate(data: ByteArray, maxBytes: Int = MAX_TEXT_BYTES): ByteArray {
        val inf = Inflater()
        try {
            inf.setInput(data)
            val out = ByteArrayOutputStream(minOf(data.size * 8, maxBytes))
            val buf = ByteArray(64 * 1024)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
                    throw RingtoneFormatException("Light data is truncated")
                }
                if (out.size() + n > maxBytes) throw RingtoneFormatException("Light data is larger than ${maxBytes / (1024 * 1024)} MB")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        } catch (e: DataFormatException) {
            throw RingtoneFormatException("Light data is not valid zlib", e)
        } finally {
            inf.end()
        }
    }
}

/**
 * The six tags Nothing OS needs before it treats an `.ogg` as a Glyph composition. COMPOSER must
 * name the phone it plays on (`Build.DEVICE`) and agree with CUSTOM2, or import fails with
 * "File is not supported on this device".
 */
data class CompositionTags(
    val title: String,
    val album: String,
    val author: String,
    val composer: String,
    val custom1: String,
    val custom2: String,
) {
    fun toComments(): List<Pair<String, String>> = listOf(
        "TITLE" to title,
        "ALBUM" to album,
        "AUTHOR" to author,
        "COMPOSER" to composer,
        "CUSTOM1" to custom1,
        "CUSTOM2" to custom2,
    )

    companion object {
        const val ALBUM = "GlyphIQ v1"

        private fun composerFor(device: String) = "v1-$device Glyph Composer"

        private fun custom2For(channelCount: Int) = "${channelCount}cols"

        /** The `Build.DEVICE` a composition is written for: the running phone, else the profile's codename. */
        private fun deviceFor(profile: DeviceProfile, runningDevice: String? = null): String =
            runningDevice?.takeIf { d -> profile.codenames.any { it.equals(d, ignoreCase = true) } }
                ?: profile.codenames.first()

        private const val MAX_TITLE_LENGTH = 100

        /** Trims, drops control characters and caps the length; blank becomes [fallback]. */
        fun cleanTitle(title: String, fallback: String = "Glyph ringtone"): String =
            title.filterNot { it.isISOControl() }.trim().take(MAX_TITLE_LENGTH).ifBlank { fallback }

        fun forTrack(track: GlyphTrack, profile: DeviceProfile, title: String, runningDevice: String? = null): CompositionTags {
            require(track.channelCount == profile.surface.channelCount) {
                "Track has ${track.channelCount} channels, ${profile.displayName} needs ${profile.surface.channelCount}"
            }
            require(profile.codenames.isNotEmpty()) { "${profile.displayName} has no codename for COMPOSER" }
            return CompositionTags(
                title = cleanTitle(title),
                album = ALBUM,
                author = CompositionCodec.encodeAuthor(track),
                composer = composerFor(deviceFor(profile, runningDevice)),
                custom1 = CompositionCodec.EMPTY_CUSTOM1,
                custom2 = custom2For(track.channelCount),
            )
        }

        fun fromComments(comments: List<Pair<String, String>>): CompositionTags? {
            return CompositionTags(
                title = comments.tag("TITLE") ?: "",
                album = comments.tag("ALBUM") ?: "",
                author = comments.tag("AUTHOR") ?: return null,
                composer = comments.tag("COMPOSER") ?: return null,
                custom1 = comments.tag("CUSTOM1") ?: "",
                custom2 = comments.tag("CUSTOM2") ?: return null,
            )
        }
    }
}

/** Assembles a complete Glyph ringtone file from Opus audio and a light track. */
object RingtoneWriter {
    /**
     * Writes [audio] with tags for [track] on [profile]. The track is fitted to the audio: rows past
     * the end would never play, and missing rows are written dark.
     */
    fun write(
        out: OutputStream,
        audio: OpusStream,
        track: GlyphTrack,
        profile: DeviceProfile,
        title: String,
        runningDevice: String? = null,
    ) {
        val fitted = track.withRowCount(GlyphTrack.rowsFor(audio.durationMs))
        val tags = CompositionTags.forTrack(fitted, profile, title, runningDevice)
        OpusFormat.write(out, audio, tags.toComments())
    }
}

/** The first Vorbis comment named [key] (names are case-insensitive). */
internal fun List<Pair<String, String>>.tag(key: String): String? = firstOrNull { it.first.equals(key, ignoreCase = true) }?.second
