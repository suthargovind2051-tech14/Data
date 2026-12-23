package com.keval.music.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OccasionsTest {
    private fun keys(date: String, profile: TasteProfile = TasteProfile()) = Occasions.active(LocalDate.parse(date), profile).map { it.key }

    @Test fun navratriWithTheFestiveSeason() {
        val on = Occasions.active(LocalDate.parse("2026-10-16"))
        assertEquals(listOf("navratri", "festive"), on.map { it.key })
        assertEquals("Day 6 of the nine nights", on.first().tagline)
    }

    @Test fun countdownToDiwali() {
        val diwali = Occasions.active(LocalDate.parse("2026-11-05")).first()
        assertEquals("diwali", diwali.key)
        assertEquals("Diwali in 3 days", diwali.tagline)
        assertEquals("Happy Diwali!", Occasions.active(LocalDate.parse("2026-11-08")).first().tagline)
        assertTrue("diwali" !in keys("2026-10-20"))
    }

    @Test fun seasonsAndWeddings() {
        assertEquals(listOf("monsoon"), keys("2026-07-20"))
        assertEquals(listOf("summer"), keys("2026-05-01").filter { it != "shaadi" })
        assertTrue("shaadi" in keys("2026-12-05"))
        assertTrue("winter" in keys("2027-01-20"))
    }

    @Test fun newYearCrossesTheYear() {
        assertEquals("newyear", keys("2026-12-28").first())
        assertEquals("newyear", keys("2027-01-01").first())
    }

    @Test fun followsTheListenersLanguage() {
        val bengali = TasteProfile(languages = listOf("Bengali"))
        assertEquals("Durga Puja", Occasions.active(LocalDate.parse("2026-10-14"), bengali).first().name)
        val tamil = TasteProfile(languages = listOf("Tamil"))
        assertEquals("pongal songs tamil", Occasions.active(LocalDate.parse("2027-01-14"), tamil).first { it.key == "sankranti" }.query)
        val punjabi = TasteProfile(languages = listOf("Punjabi"))
        assertEquals("diwali songs punjabi", Occasions.active(LocalDate.parse("2026-11-07"), punjabi).first().query)
    }

    @Test fun everyDayHasSomething() {
        var d = LocalDate.parse("2026-01-01")
        while (d.year == 2026) {
            val on = Occasions.active(d)
            assertTrue(on.isNotEmpty() && on.size <= 3, "nothing on $d")
            assertTrue(on.all { it.shelf.key.startsWith("occ_") })
            d = d.plusDays(1)
        }
    }
}
