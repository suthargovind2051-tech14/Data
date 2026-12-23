package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TasteTest {
    @Test fun noProfileMeansTheGeneralCatalog() {
        assertEquals(IndiaCatalog.SHELVES, PersonalCatalog.shelves(TasteProfile()))
        assertEquals(IndiaCatalog.QUICK_SEARCHES, PersonalCatalog.quickSearches(TasteProfile()))
    }

    @Test fun shelvesFollowTheProfile() {
        val p = TasteProfile(languages = listOf("Gujarati", "Hindi"), vibes = listOf("Garba", "Romantic"), artists = listOf("Kinjal Dave"))
        val shelves = PersonalCatalog.shelves(p)
        assertEquals("New Gujarati releases", shelves.first().title)
        assertTrue(shelves.any { it.key == "vibe_garba" && it.query == "garba gujarati songs" })
        assertTrue(shelves.any { it.key == "vibe_romantic" && it.title == "Romantic · Gujarati" })
        assertTrue(shelves.any { it.key == "artist_kinjal_dave" && it.query == "Kinjal Dave" })
        assertTrue(shelves.any { it.key == "lang_hindi" })
        assertEquals(shelves.size, shelves.map { it.key }.toSet().size, "keys are unique")
        assertTrue(shelves.size >= 8, "home never feels empty")
    }

    @Test fun moodsUseTheMainLanguage() {
        assertEquals("romantic hindi songs", PersonalCatalog.moodQuery("Romance", TasteProfile(languages = listOf("Hindi"))))
        assertEquals("romantic punjabi songs", PersonalCatalog.moodQuery("Romance", TasteProfile(languages = listOf("Punjabi"))))
        assertEquals("sufi songs tamil", PersonalCatalog.moodQuery("Sufi", TasteProfile(languages = listOf("Tamil"))))
    }

    @Test fun singersMatchLanguages() {
        val a = PersonalCatalog.artistsFor(listOf("Punjabi"))
        assertEquals("Diljit Dosanjh", a.first())
        assertTrue("Arijit Singh" in a)
        assertTrue(a.size <= 40)
        assertTrue(PersonalCatalog.LANGUAGES.size >= 20 && PersonalCatalog.GENRES.size >= 20 && PersonalCatalog.MOODS.size >= 15)
    }
}
