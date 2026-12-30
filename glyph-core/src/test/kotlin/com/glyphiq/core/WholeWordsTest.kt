package com.glyphiq.core

import com.glyphiq.core.input.hasWords
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WholeWordsTest {
    @Test
    fun `a name matches whole words only, in any case`() {
        for (t in listOf("Ann", "ann lee", "Lee, ANN", "Ann's group", "Joanna: Ann", "Family (Ann)")) assertTrue(t, t.hasWords("Ann"))
        for (t in listOf("Joanna", "Anne", "Annika Ann2", "")) assertFalse(t, t.hasWords("Ann"))
        assertTrue("Book club 2024".hasWords(" book club "))
        assertTrue("+31 6 1234".hasWords("+31 6"))
        assertFalse("Ann".hasWords(" "))
    }

    @Test
    fun `other scripts match as they are written`() {
        assertTrue("田中さん".hasWords("田中"))
        assertTrue("민수님".hasWords("민수"))
        assertTrue("राम शर्मा".hasWords("राम"))
        assertFalse("another name", "रामा".hasWords("राम"))
        assertTrue("José Díaz".hasWords("josé"))
    }
}
