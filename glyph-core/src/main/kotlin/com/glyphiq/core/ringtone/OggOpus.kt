package com.glyphiq.core.ringtone

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Minimal Ogg Opus container code (RFC 3533 + RFC 7845), so ringtones can carry custom tags.
 * Android's MediaMuxer cannot write OpusTags comments, so the app encodes Opus packets with
 * MediaCodec and wraps them here.
 */
internal object OggCrc {
    // Ogg uses CRC-32 with polynomial 0x04C11DB7, not reflected, initial 0, no final XOR. Not java.util.zip.CRC32.
    private val table = IntArray(256) { i ->
        var r = i shl 24
        repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
        r
    }

    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size): Int {
        var crc = 0
        for (i in offset until offset + length) {
            crc = (crc shl 8) xor table[((crc ushr 24) xor (data[i].toInt() and 0xFF)) and 0xFF]
        }
        return crc
    }
}

/** Writes packets of one logical stream into Ogg pages. */
private class OggPageWriter(private val out: OutputStream, private val serial: Int) {
    private var sequence = 0
    private var firstPage = true
    private var continued = false
    private val lacing = ArrayList<Int>(255)
    private val body = ByteArrayOutputStream()
    private var granule = -1L

    /**
     * Adds one packet whose last sample is at [granuleEnd]. [flush] ends the page after it, as Opus
     * requires for the two header packets. [last] marks the end of the stream.
     */
    fun packet(data: ByteArray, granuleEnd: Long, flush: Boolean = false, last: Boolean = false) {
        var offset = 0
        while (true) {
            if (lacing.size == 255) flushPage(eos = false, packetOpen = offset > 0)
            val len = minOf(255, data.size - offset)
            lacing += len
            body.write(data, offset, len)
            offset += len
            if (len < 255) break
        }
        granule = granuleEnd
        if (flush || last || body.size() >= PAGE_TARGET_BYTES) flushPage(eos = last, packetOpen = false)
    }

    private fun flushPage(eos: Boolean, packetOpen: Boolean) {
        if (lacing.isEmpty()) return
        val bodyBytes = body.toByteArray()
        val page = ByteBuffer.allocate(27 + lacing.size + bodyBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        page.put("OggS".toByteArray())
        page.put(0)
        var type = 0
        if (continued) type = type or 1
        if (firstPage) type = type or 2
        if (eos) type = type or 4
        page.put(type.toByte())
        page.putLong(granule)
        page.putInt(serial)
        page.putInt(sequence++)
        page.putInt(0) // CRC placeholder
        page.put(lacing.size.toByte())
        lacing.forEach { page.put(it.toByte()) }
        page.put(bodyBytes)
        val bytes = page.array()
        val crc = OggCrc.compute(bytes)
        ByteBuffer.wrap(bytes, 22, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc)
        out.write(bytes)
        firstPage = false
        continued = packetOpen
        lacing.clear()
        body.reset()
        granule = -1L
    }

    companion object {
        private const val PAGE_TARGET_BYTES = 4096
    }
}

object OpusFormat {
    const val SAMPLE_RATE = 48_000

    /** Typical libopus encoder lookahead at 48 kHz, used when the encoder does not report its own. */
    const val DEFAULT_PRE_SKIP = 312

    fun head(channels: Int, preSkip: Int, inputSampleRate: Int = SAMPLE_RATE): ByteArray =
        ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusHead".toByteArray())
            put(1)
            put(channels.toByte())
            putShort(preSkip.toShort())
            putInt(inputSampleRate)
            putShort(0)
            put(0) // mapping family 0: mono or stereo
        }.array()

    fun tags(vendor: String, comments: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        fun u32(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        out.write("OpusTags".toByteArray())
        val v = vendor.toByteArray()
        u32(v.size); out.write(v)
        u32(comments.size)
        for ((k, value) in comments) {
            val c = "$k=$value".toByteArray()
            u32(c.size); out.write(c)
        }
        return out.toByteArray()
    }

    /** Pre-skip from an OpusHead found anywhere in [config] (MediaCodec's codec-config output), or null. */
    fun preSkipFrom(config: ByteArray): Int? {
        val marker = "OpusHead".toByteArray()
        outer@ for (i in 0..config.size - 19) {
            for (j in marker.indices) if (config[i + j] != marker[j]) continue@outer
            return (config[i + 10].toInt() and 0xFF) or ((config[i + 11].toInt() and 0xFF) shl 8)
        }
        return null
    }

    /** Samples at 48 kHz decoded from one Opus packet, from its TOC byte (RFC 6716 section 3.1). */
    fun packetSamples(packet: ByteArray): Int {
        if (packet.isEmpty()) return 0
        val toc = packet[0].toInt() and 0xFF
        val config = toc shr 3
        val frameSamples = when {
            config < 12 -> intArrayOf(480, 960, 1920, 2880)[config and 3]
            config < 16 -> intArrayOf(480, 960)[config and 1]
            else -> intArrayOf(120, 240, 480, 960)[config and 3]
        }
        val frames = when (toc and 3) {
            0 -> 1
            1, 2 -> 2
            else -> if (packet.size > 1) packet[1].toInt() and 0x3F else 0
        }
        return frameSamples * frames
    }

    /**
     * Writes a complete Ogg Opus file: headers with [comments], then the audio packets.
     * The last granule is `preSkip + totalSamples`, so players trim the encoder's padding.
     */
    fun write(
        out: OutputStream,
        audio: OpusStream,
        comments: List<Pair<String, String>>,
        vendor: String = "GlyphIQ",
        serial: Int = 0x47495121,
    ) {
        val w = OggPageWriter(out, serial)
        w.packet(head(audio.channels, audio.preSkip), 0, flush = true)
        w.packet(tags(vendor, comments), 0, flush = true)
        var granule = 0L // RFC 7845: counts every decoded sample, pre-skip included, from 0
        val end = audio.preSkip + audio.totalSamples
        audio.packets.forEachIndexed { i, p ->
            granule += packetSamples(p)
            val last = i == audio.packets.lastIndex
            w.packet(p, if (last) minOf(granule, end) else granule, last = last)
        }
    }
}

/** Opus audio ready for an Ogg file: encoded packets plus what the header needs. */
class OpusStream(
    val channels: Int,
    val preSkip: Int,
    val packets: List<ByteArray>,
    /** True audio length at 48 kHz, without pre-skip or encoder padding. */
    val totalSamples: Long,
) {
    init {
        require(channels in 1..2) { "Opus mapping family 0 is mono or stereo, got $channels channels" }
        require(preSkip in 0..0xFFFF) { "Pre-skip out of range: $preSkip" }
        require(totalSamples >= 0) { "Negative length: $totalSamples" }
        require(packets.isNotEmpty() && packets.none { it.isEmpty() }) { "No audio packets" }
    }

    val durationMs: Double get() = totalSamples * 1000.0 / OpusFormat.SAMPLE_RATE
}

/** What an Ogg Opus file holds, as far as ringtones care. */
class OggOpusInfo(
    val vendor: String,
    val comments: List<Pair<String, String>>,
    val audio: OpusStream,
    val lastGranule: Long,
)

/** Parses Ogg Opus files from outside (user picks, other tools), so every length is bounds-checked. */
object OggOpusReader {
    /** Ringtones are seconds long; anything near this is not a ringtone. */
    const val MAX_FILE_BYTES = 32 * 1024 * 1024

    fun read(input: InputStream, maxBytes: Int = MAX_FILE_BYTES): OggOpusInfo {
        val bytes = input.readNBytes(maxBytes + 1)
        if (bytes.size > maxBytes) throw RingtoneFormatException("File is larger than ${maxBytes / (1024 * 1024)} MB")
        return read(bytes)
    }

    fun read(bytes: ByteArray): OggOpusInfo = try {
        parse(bytes)
    } catch (e: RingtoneFormatException) {
        throw e
    } catch (e: RuntimeException) {
        throw RingtoneFormatException("Malformed Ogg Opus file", e)
    }

    private fun parse(bytes: ByteArray): OggOpusInfo {
        val packets = ArrayList<ByteArray>()
        val current = ByteArrayOutputStream()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        var lastGranule = 0L
        while (pos < bytes.size) {
            if (pos + 27 > bytes.size) throw RingtoneFormatException("Truncated Ogg page header at byte $pos")
            if (String(bytes, pos, 4, Charsets.US_ASCII) != "OggS") throw RingtoneFormatException("Not an Ogg file (no page at byte $pos)")
            val granule = buf.getLong(pos + 6)
            if (granule != -1L) lastGranule = granule
            val segments = bytes[pos + 26].toInt() and 0xFF
            var dataPos = pos + 27 + segments
            if (dataPos > bytes.size) throw RingtoneFormatException("Truncated Ogg segment table at byte $pos")
            for (s in 0 until segments) {
                val len = bytes[pos + 27 + s].toInt() and 0xFF
                if (dataPos + len > bytes.size) throw RingtoneFormatException("Truncated Ogg page at byte $pos")
                current.write(bytes, dataPos, len)
                dataPos += len
                if (len < 255) {
                    packets += current.toByteArray()
                    current.reset()
                }
            }
            pos = dataPos
        }
        if (packets.size < 3) throw RingtoneFormatException("Not an Opus ringtone (missing headers or audio)")

        val head = packets[0]
        if (head.size < 19 || String(head, 0, 8, Charsets.US_ASCII) != "OpusHead") throw RingtoneFormatException("Not an Opus file")
        val channels = head[9].toInt() and 0xFF
        if (channels !in 1..2) throw RingtoneFormatException("Unsupported Opus channel count $channels")
        val preSkip = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getShort(10).toInt() and 0xFFFF

        val tagsPacket = packets[1]
        if (tagsPacket.size < 16 || String(tagsPacket, 0, 8, Charsets.US_ASCII) != "OpusTags") throw RingtoneFormatException("Missing OpusTags")
        val tags = ByteBuffer.wrap(tagsPacket).order(ByteOrder.LITTLE_ENDIAN).apply { position(8) }
        fun str(): String {
            if (tags.remaining() < 4) throw RingtoneFormatException("Truncated OpusTags")
            val n = tags.int
            if (n < 0 || n > tags.remaining()) throw RingtoneFormatException("Bad OpusTags string length $n")
            val s = String(tagsPacket, tags.position(), n, Charsets.UTF_8)
            tags.position(tags.position() + n)
            return s
        }
        val vendor = str()
        if (tags.remaining() < 4) throw RingtoneFormatException("Truncated OpusTags")
        val count = tags.int
        if (count < 0 || count > tags.remaining() / 4) throw RingtoneFormatException("Bad OpusTags comment count $count")
        val comments = List(count) {
            val c = str()
            val eq = c.indexOf('=')
            if (eq < 0) c to "" else c.substring(0, eq) to c.substring(eq + 1)
        }
        val audio = packets.drop(2).filter { it.isNotEmpty() }
        if (audio.isEmpty()) throw RingtoneFormatException("No audio in file")
        return OggOpusInfo(vendor, comments, OpusStream(channels, preSkip, audio, (lastGranule - preSkip).coerceAtLeast(0)), lastGranule)
    }
}
