package com.keval.music.core.jam

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MentionsTest {
    @Test fun handleIsUsernameOrNameWithoutSpaces() {
        assertEquals("keval", Mentions.handle("Keval Shah", "keval"))
        assertEquals("KevalShah", Mentions.handle("Keval Shah"))
        assertEquals("listener", Mentions.handle("  "))
    }

    @Test fun findsTheTagBeingTyped() {
        assertEquals(0 to "", Mentions.typing("@"))
        assertEquals(4 to "ke", Mentions.typing("hey @ke"))
        assertNull(Mentions.typing("mail me@ke"))
        assertNull(Mentions.typing("hey @ke there"))
        assertEquals(4 to "k", Mentions.typing("hey @ke there", cursor = 6))
    }

    @Test fun insertsTheHandle() {
        val (text, cursor) = Mentions.insert("hey @ke", 4, 7, "keval")
        assertEquals("hey @keval ", text)
        assertEquals(text.length, cursor)
        assertEquals("@riya play this" to 6, Mentions.insert("@ri play this", 0, 3, "riya"))
    }

    @Test fun suggestsByNameOrUsername() {
        data class P(val name: String, val user: String)
        val people = listOf(P("Keval Shah", "keval"), P("Riya", "riya_k"), P("Arjun K", ""))
        assertEquals(listOf("Keval Shah"), Mentions.suggest("kev", people, { it.name }, { it.user }).map { it.name })
        assertEquals(listOf("Riya"), Mentions.suggest("riya_", people, { it.name }, { it.user }).map { it.name })
        assertEquals(3, Mentions.suggest("", people, { it.name }, { it.user }).size)
    }

    @Test fun tellsWhoIsTagged() {
        assertTrue(Mentions.tags("play this @Keval!", "keval"))
        assertTrue(Mentions.tags("(@keval) hi", "keval"))
        assertFalse(Mentions.tags("@kevalx hi", "keval"))
        assertFalse(Mentions.tags("mail me@keval", "keval"))
        assertEquals(listOf(4..8), Mentions.spans("hey @riya and @nobody", listOf("riya")))
    }
}
