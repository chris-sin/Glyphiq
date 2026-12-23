package com.oxkrish.glyphiq.ui.theme

import android.graphics.Typeface
import android.util.Log
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface as ComposeTypeface
import java.io.File

/**
 * Nothing's typefaces, read from the phone's own `/system/fonts` (Nothing OS ships them), each
 * loaded once. They are proprietary ("use solely on the Nothing brand materials... must not send
 * or share"), so the app never bundles them; on other phones each role falls back to a system font.
 *
 * Roles, per Nothing's design language: NType 82 or Ndot (dot matrix) for display and screen
 * titles, Lettera Mono for labels, numbers and metadata. The text effects draw with Ndot and NType too.
 */
object NothingFonts {
    val ndot: Typeface? by lazy { system("Ndot-57.otf") }
    val ntypeHeadline: Typeface? by lazy { system("NType82-Headline.otf") }

    val dot: FontFamily by lazy { family(ndot, FontFamily.Default) }
    val dotLight: FontFamily by lazy { family(system("Ndot-55.otf"), FontFamily.Default) }
    val text: FontFamily by lazy { family(system("NType82-Regular.otf"), FontFamily.SansSerif) }
    val mono: FontFamily by lazy { family(system("LetteraMonoLL-Regular.otf"), FontFamily.Monospace) }

    private fun family(typeface: Typeface?, fallback: FontFamily) = typeface?.let { FontFamily(ComposeTypeface(it)) } ?: fallback

    private fun system(file: String): Typeface? = try {
        File("/system/fonts", file).takeIf { it.canRead() }?.let(Typeface::createFromFile)
    } catch (e: RuntimeException) {
        Log.w("NothingFonts", "Using a fallback for $file", e)
        null
    }
}
