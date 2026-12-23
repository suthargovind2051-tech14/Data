package com.keval.music.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class StatsTest {
    private fun t(n: Int, artist: String) = Track("video${n.toString().padStart(6, '0')}", "Song $n", artist)

    @Test fun summarisesPlaysMinutesArtistsAndStreak() {
        val file = Files.createTempDirectory("stats").resolve("library.json").toFile()
        val store = LibraryStore(file)
        val a = t(1, "Arijit"); val b = t(2, "Arijit"); val c = t(3, "Weeknd")
        repeat(3) { store.recordPlay(a) }
        store.recordPlay(b); store.recordPlay(c)
        store.addListening(a, 600, "2026-10-13")
        store.addListening(c, 900, "2026-10-14")
        store.addListening(b, 120, "2026-10-15")
        store.addListening(a, 30, "2026-10-15")

        val days = (9..15).map { "2026-10-%02d".format(it) }
        val s = LibraryStore(file).summary(days)
        assertEquals(27, s.totalMinutes)
        assertEquals(3, s.songsPlayed)
        assertEquals(5, s.totalPlays)
        assertEquals(a, s.topTracks.first().track)
        assertEquals(listOf("Weeknd" to 15L, "Arijit" to 12L), s.topArtists)
        assertEquals(listOf(0L, 0L, 0L, 0L, 10L, 15L, 2L), s.week.map { it.second })
        assertEquals(3, s.streakDays)
    }

    @Test fun streakCountsFromYesterdayWhenTodayIsEmpty() {
        val file = Files.createTempDirectory("stats").resolve("library.json").toFile()
        val store = LibraryStore(file)
        store.addListening(t(1, "x"), 300, "2026-10-13")
        store.addListening(t(1, "x"), 300, "2026-10-14")
        val s = store.summary((9..15).map { "2026-10-%02d".format(it) })
        assertEquals(2, s.streakDays)
    }
}
