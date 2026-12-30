package com.oxkrish.glyphiq.trigger

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationTextTest {
    @Test
    fun `a group message's title gives the chat and the sender`() {
        assertEquals("Book club", chatOf("Book club: Alex"))
        assertEquals("Alex", chatOf("Alex"))
        assertEquals("nothing before the colon", ": Alex", chatOf(": Alex"))
        assertEquals(listOf("Book club", "Alex"), splitChat("Book club: Alex"))
        assertEquals(listOf("Alex"), splitChat("Alex"))
        assertEquals(emptyList<String>(), splitChat(" "))
    }
}
