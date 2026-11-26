package com.glyphiq.core.ringtone

import java.io.IOException

/**
 * A file or tag that is not a valid Glyph ringtone. Thrown at the boundary where outside data is
 * parsed, so callers handle one type. The message is safe to show to the user (no file contents).
 */
class RingtoneFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * The lights hold more detail than Nothing OS can read back from a sound file, even after
 * [CompositionCodec.encodeAuthor] simplified them as far as it goes: the phone would play its
 * generic light instead. Only long or very busy lights get here; the cure is a shorter sound or
 * calmer lights. The app words the advice for the user.
 */
class LightsTooLargeException(val authorChars: Int, val budget: Int) :
    IOException("The lights hold too much detail for the phone to play ($authorChars of $budget characters)")
