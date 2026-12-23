package com.keval.music.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayQueueTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n")
    private val songs = (1..10).map(::t)

    @Test fun playsInOrderAndStopsAtEnd() {
        val q = PlayQueue()
        q.set(songs.take(3), startIndex = 1)
        assertEquals(t(2), q.current)
        assertEquals(t(3), q.next())
        assertNull(q.next())
    }

    @Test fun appendTopsUpTheEndWithoutDuplicates() {
        val q = PlayQueue()
        q.set(songs.take(2), startIndex = 1)
        assertEquals(listOf(t(3)), q.append(listOf(t(1), t(3))))
        assertEquals(t(3), q.next())
        assertNull(q.next())
    }

    @Test fun repeatAllWrapsAndRepeatOneReplaysOnlyWhenSongEnds() {
        val q = PlayQueue()
        q.set(songs.take(2))
        q.repeat = RepeatMode.ALL
        q.next(); assertEquals(t(1), q.next())
        q.repeat = RepeatMode.ONE
        assertEquals(t(1), q.next(userInitiated = false))
        assertEquals(t(2), q.next(userInitiated = true))
    }

    @Test fun shuffleKeepsCurrentSongAndAllSongsOnce() {
        val q = PlayQueue(Random(7))
        q.set(songs, startIndex = 4)
        q.setShuffle(true)
        assertEquals(t(5), q.current)
        assertEquals(songs.toSet(), q.items.toSet())
        assertEquals(songs.size, q.items.size)
        assertTrue(q.items != songs, "order should change")
        q.next(); val now = q.current
        q.setShuffle(false)
        assertEquals(now, q.current)
        assertEquals(songs, q.items)
    }

    @Test fun shuffledStartPlaysChosenSongFirst() {
        val q = PlayQueue(Random(1))
        q.set(songs, startIndex = 3, shuffle = true)
        assertEquals(t(4), q.current)
        assertEquals(0, q.index)
    }

    @Test fun noDuplicatesAndPlayNextMovesSong() {
        val q = PlayQueue()
        q.set(songs.take(4) + t(2))
        assertEquals(4, q.items.size)
        assertFalse(q.addLast(t(3)))
        q.addNext(t(4))
        assertEquals(listOf(t(1), t(4), t(2), t(3)), q.items)
        assertTrue(q.addLast(t(9)))
        assertEquals(t(9), q.items.last())
    }

    @Test fun removeAndMoveKeepCurrent() {
        val q = PlayQueue()
        q.set(songs.take(5), startIndex = 2)
        q.remove(0)
        assertEquals(t(3), q.current)
        q.move(3, 0)
        assertEquals(t(3), q.current)
        assertEquals(listOf(t(5), t(2), t(3), t(4)), q.items)
    }

    @Test fun previousAtStartStays() {
        val q = PlayQueue()
        q.set(songs.take(3))
        assertEquals(t(1), q.previous())
        q.repeat = RepeatMode.ALL
        assertEquals(t(3), q.previous())
    }

    @Test fun addToQueuePlaysAfterCurrentThenPlaylistContinues() {
        val q = PlayQueue()
        q.set(songs.take(5)) // 1 2 3 4 5, playing 1
        assertTrue(q.enqueue(t(8)))
        assertTrue(q.enqueue(t(9)))
        // Queued songs come right after the current one, in the order added.
        assertEquals(listOf(t(1), t(8), t(9), t(2), t(3), t(4), t(5)), q.items)
        assertEquals(1, q.songsBefore(t(9).videoId))
        assertFalse(q.enqueue(t(8)))
        assertEquals(t(8), q.next())
        // Added while 8 plays: after 9 (still waiting), before the playlist.
        assertTrue(q.enqueue(t(7)))
        assertEquals(listOf(t(9), t(7), t(2)), q.upNext.take(3))
        assertEquals(t(9), q.next())
        assertEquals(t(7), q.next())
        assertEquals(t(2), q.next())
        assertTrue(q.queuedIds.isEmpty())
    }

    @Test fun queuingASongFromLaterInThePlaylistMovesItUp() {
        val q = PlayQueue()
        q.set(songs.take(5))
        assertTrue(q.enqueue(t(4)))
        assertEquals(listOf(t(1), t(4), t(2), t(3), t(5)), q.items)
    }

    @Test fun queuedSongsStayNextThroughShuffle() {
        val q = PlayQueue(kotlin.random.Random(3))
        q.set(songs)
        q.enqueue(t(9))
        q.enqueue(t(8))
        q.setShuffle(true)
        assertEquals(listOf(t(9), t(8)), q.upNext.take(2))
        q.setShuffle(false)
        assertEquals(listOf(t(9), t(8)), q.upNext.take(2))
        assertEquals(songs.size + 0, q.items.size)
    }
}
