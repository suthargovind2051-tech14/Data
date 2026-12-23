package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelatedArtistsTest {
    @Test fun singersPlayedAlongsideComeFirstThenSameLanguage() {
        val related = listOf(
            Track("a".repeat(11), "Song 1", "Kinjal Dave"),
            Track("b".repeat(11), "Song 2", "Kinjal Dave, Aditya Gadhvi"),
            Track("c".repeat(11), "Song 3", "Geeta Rabari & Osman Mir"),
            Track("d".repeat(11), "Song 4", "Geeta Rabari"),
            Track("e".repeat(11), "Song 5", "Zee Music Gujarati"),
            Track("f".repeat(11), "Song 6", "T-Series"),
            Track("g".repeat(11), "Song 7", "Sachin-Jigar"),
        )
        val list = RelatedArtists.rank("Aditya Gadhvi", related, listOf("Aditya Gadhvi", "Kirtidan Gadhvi", "Kinjal Dave"))
        assertEquals(listOf("Kinjal Dave", "Geeta Rabari"), list.take(2))
        assertTrue("Kirtidan Gadhvi" in list)
        assertTrue(list.none { it.contains("Music") || it == "T-Series" || it == "Aditya Gadhvi" })
    }
}
