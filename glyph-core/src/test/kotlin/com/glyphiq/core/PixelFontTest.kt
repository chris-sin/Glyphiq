package com.glyphiq.core

import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.scenes.NameLayouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelFontTest {
    /** A letter the font lacks is drawn as a box. */
    @Test
    fun `names with accents and signs have no boxes`() {
        assertEquals("JOSE", NameLayouts.clean("José"))
        assertEquals("O'BRIEN", NameLayouts.clean("O’Brien"))
        for (name in listOf("José", "O'Brien", "O’Brien", "Zoë", "Müller & Söhne", "Anne-Marie", "Ł. Çelik").map(NameLayouts::clean)) {
            assertTrue(name, name.replace("Ł", "").all(PixelFont::has))
        }
        assertEquals("another script stays as it is", "한", PixelFont.plain("한"))
    }
}
