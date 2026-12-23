package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SuggestionsTest {
    @Test fun parsesSuggestResponse() {
        assertEquals(
            listOf("arijit singh", "arijit singh songs"),
            SuggestApi.parse("""["arij",["arijit singh","arijit singh songs","arijit singh"],[],{"k":1}]"""),
        )
    }

    @Test fun badBodiesGiveNothing() {
        assertEquals(emptyList(), SuggestApi.parse("not json"))
        assertEquals(emptyList(), SuggestApi.parse("""{"a":1}"""))
        assertEquals(emptyList(), SuggestApi().suggest("a"))
    }
}
