package com.glyphiq.core.input

import java.lang.Character.UnicodeScript.*

/**
 * Whether [words] (a name, "Ann") stands in this text as whole words, in any case: in "Ann Lee" and "Ann's group", not
 * in "Joanna". Scripts written without spaces, or that add endings to a name (Chinese, Thai, Korean), match anywhere.
 */
fun String.hasWords(words: String): Boolean {
    val w = words.trim()
    if (w.isEmpty()) return false
    return generateSequence(indexOf(w, 0, ignoreCase = true)) { indexOf(w, it + 1, ignoreCase = true) }
        .takeWhile { it >= 0 }
        .any { at -> !joined(getOrNull(at - 1), w.first()) && !joined(w.last(), getOrNull(at + w.length)) }
}

/** Two characters of one word. */
private fun joined(a: Char?, b: Char?) = a != null && b != null && inWord(a) && inWord(b) && !(unspaced(a) && unspaced(b))

/** Marks count: a vowel sign after a letter makes another word in Indian scripts. */
private fun inWord(c: Char) = c.isLetterOrDigit() || c.category == CharCategory.NON_SPACING_MARK || c.category == CharCategory.COMBINING_SPACING_MARK

private fun unspaced(c: Char) = Character.UnicodeScript.of(c.code) in UNSPACED

private val UNSPACED = setOf(HAN, HIRAGANA, KATAKANA, THAI, LAO, KHMER, MYANMAR, HANGUL)
