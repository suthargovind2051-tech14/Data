package com.keval.music.core

import com.keval.music.core.LibrarySync.Action
import com.keval.music.core.LibrarySync.Part
import kotlin.test.Test
import kotlin.test.assertEquals

class LibrarySyncTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n", "Artist $n")

    @Test fun decidesWhoseCopyWins() {
        // Nothing saved for the account yet: send this phone's copy.
        assertEquals(Action.PUSH, LibrarySync.decide(cloudRev = null, baseRev = null, localChanged = false))
        // In step, nothing new here: nothing to do; changed here: send it.
        assertEquals(Action.NOTHING, LibrarySync.decide("r1", "r1", localChanged = false))
        assertEquals(Action.PUSH, LibrarySync.decide("r1", "r1", localChanged = true))
        // Another phone changed it and this one didn't: take theirs (unlikes and deletions included).
        assertEquals(Action.TAKE, LibrarySync.decide("r2", "r1", localChanged = false))
        // Both changed, or first sign-in on a phone that already has music: merge.
        assertEquals(Action.MERGE, LibrarySync.decide("r2", "r1", localChanged = true))
        assertEquals(Action.MERGE, LibrarySync.decide("r2", null, localChanged = false))
    }

    @Test fun takingTheAccountsCopyReplacesOnlyThatPart() {
        val here = LibraryData(liked = listOf(t(1), t(2)), history = listOf(t(9)))
        val there = LibrarySync.encode(Part.LIKED, LibraryData(liked = listOf(t(2))))
        val after = LibrarySync.take(Part.LIKED, here, there)
        assertEquals(listOf(t(2)), after.liked) // Song 1 was unliked on the other phone.
        assertEquals(listOf(t(9)), after.history)
    }

    @Test fun mergingKeepsEverythingFromBothPhones() {
        val here = LibraryData(liked = listOf(t(1), t(2)))
        val there = LibrarySync.encode(Part.LIKED, LibraryData(liked = listOf(t(3), t(2))))
        assertEquals(listOf(t(1), t(2), t(3)), LibrarySync.merge(Part.LIKED, here, there).liked)
    }

    @Test fun playlistsChangedOnBothPhonesKeepTheNewerEdit() {
        val here = LibraryData(
            playlists = listOf(
                Playlist("a", "Road trip", listOf(t(1)), createdAt = 1, updatedAt = 10),
                Playlist("b", "Gym", listOf(t(2)), createdAt = 2, updatedAt = 50),
            ),
        )
        val there = LibrarySync.encode(
            Part.PLAYLISTS,
            LibraryData(
                playlists = listOf(
                    Playlist("a", "Road trip 2026", listOf(t(1), t(4)), createdAt = 1, updatedAt = 20),
                    Playlist("b", "Gym old", listOf(), createdAt = 2, updatedAt = 5),
                    Playlist("c", "Garba", listOf(t(7)), createdAt = 3, updatedAt = 3),
                ),
            ),
        )
        val merged = LibrarySync.merge(Part.PLAYLISTS, here, there).playlists
        assertEquals(listOf("Road trip 2026", "Gym", "Garba"), merged.map { it.name })
        assertEquals(listOf(t(1), t(4)), merged.first().tracks)
    }

    @Test fun listeningMergeDoesNotCountSharedPlaysTwice() {
        val shared = TrackStat(t(1), plays = 5, seconds = 600, lastPlayed = 100)
        val here = LibraryData(
            history = listOf(t(1), t(2)),
            stats = mapOf(t(1).videoId to shared.copy(plays = 6, lastPlayed = 200)),
            daily = mapOf("2026-10-18" to 300L),
        )
        val there = LibrarySync.encode(
            Part.LISTENING,
            LibraryData(
                history = listOf(t(3), t(1)),
                stats = mapOf(t(1).videoId to shared.copy(seconds = 900), t(3).videoId to TrackStat(t(3), 1, 60, 150)),
                daily = mapOf("2026-10-18" to 500L, "2026-10-17" to 40L),
            ),
        )
        val m = LibrarySync.merge(Part.LISTENING, here, there)
        assertEquals(listOf(t(1), t(2), t(3)), m.history)
        assertEquals(6, m.stats.getValue(t(1).videoId).plays)
        assertEquals(900, m.stats.getValue(t(1).videoId).seconds)
        assertEquals(200, m.stats.getValue(t(1).videoId).lastPlayed)
        assertEquals(1, m.stats.getValue(t(3).videoId).plays)
        assertEquals(mapOf("2026-10-18" to 500L, "2026-10-17" to 40L), m.daily)
    }
}
