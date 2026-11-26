package com.glyphiq.core.ringtone

/**
 * Works out what an opened ringtone's light data is, from the data itself rather than CUSTOM2:
 * older files have no CUSTOM2 (Phone (1)'s "Spacewar Glyph Composer"), and some third-party files
 * carry a COMPOSER that does not match their data (36 columns tagged "v1-Metroid").
 */
sealed interface ImportedLights {
    /** Light data for this surface: can be previewed, mirrored and saved again. */
    class Matrix(val track: GlyphTrack, val title: String) : ImportedLights

    /** Light data for another layout (strips, other matrix): refused on this phone. */
    class OtherPhone(val phone: String, val columns: Int) : ImportedLights

    /** No AUTHOR tag: a plain audio file. */
    data object None : ImportedLights
}

object RingtoneImport {

    fun classify(comments: List<Pair<String, String>>, channelCount: Int): ImportedLights {
        val author = comments.tag("AUTHOR") ?: return ImportedLights.None
        val track = CompositionCodec.decodeAuthor(author)
        if (track.channelCount == channelCount) return ImportedLights.Matrix(track, comments.tag("TITLE").orEmpty())
        return ImportedLights.OtherPhone(phoneName(comments.tag("COMPOSER"), track.channelCount), track.channelCount)
    }

    /**
     * Readable phone name. The column count decides (it is what the data is); COMPOSER's codename
     * only fills in widths we don't know.
     */
    fun phoneName(composer: String?, columns: Int): String = when (columns) {
        5, 15 -> "Phone (1)"
        33 -> "Phone (2)"
        26 -> "Phone (2a)"
        36 -> "Phone (3a)"
        625 -> "Phone (3)"
        169 -> "Phone (4a) Pro"
        else -> composer?.let { CODENAME.find(it)?.groupValues?.get(1) } ?: "another phone"
    }

    private val CODENAME = Regex("""(?:v1-)?'?(\w+) Glyph Composer""")
}
