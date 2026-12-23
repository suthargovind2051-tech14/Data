package com.keval.music.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryStoreTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n", "Artist ${n % 2}")

    @Test fun persistsPlaylistsLikesAndHistory() {
        val file = Files.createTempDirectory("lib").resolve("library.json").toFile()
        val store = LibraryStore(file)
        val p = store.createPlaylist("Chill", listOf(t(1), t(2), t(1)))
        assertEquals(2, p.tracks.size)
        assertEquals(1, store.addToPlaylist(p.id, listOf(t(2), t(3))))
        store.removeFromPlaylist(p.id, t(1).videoId)
        store.moveInPlaylist(p.id, 1, 0)
        assertTrue(store.toggleLike(t(5)))
        (1..3).forEach { store.recordPlay(t(it)) }
        store.recordPlay(t(1))
        store.recordSearch("lofi"); store.recordSearch("LOFI")

        val reopened = LibraryStore(file)
        assertEquals(listOf(t(3), t(2)), reopened.playlist(p.id)!!.tracks)
        assertTrue(reopened.isLiked(t(5).videoId))
        assertEquals(listOf(t(1), t(3), t(2)), reopened.data.history)
        assertEquals(listOf("LOFI"), reopened.data.searches)
        assertEquals("Artist 1", reopened.topArtists().first())

        assertFalse(reopened.toggleLike(t(5)))
        reopened.deletePlaylist(p.id)
        assertEquals(0, LibraryStore(file).data.playlists.size)
    }

    @Test fun survivesCorruptFile() {
        val file = Files.createTempDirectory("lib").resolve("library.json").toFile()
        file.writeText("{not json")
        assertEquals(LibraryData(), LibraryStore(file).data)
    }

    @Test fun recentlyPlayedKeepsWholeListsAndLoneSongs() {
        val store = LibraryStore(java.io.File.createTempFile("lib", ".json").apply { delete() })
        val a = Track("aaaaaaaaaaa", "A", "X"); val b = Track("bbbbbbbbbbb", "B", "X"); val c = Track("ccccccccccc", "C", "Y")
        val road = PlaySource(PlaySource.PLAYLIST, "p1", "Road trip")
        store.recordPlay(a, road, listOf(a, b))
        store.recordPlay(b, road, listOf(a, b))
        store.recordPlay(c)
        val recent = store.recentItems()
        kotlin.test.assertEquals(2, recent.size)
        kotlin.test.assertEquals(c, recent[0].track)
        kotlin.test.assertEquals("Road trip", recent[1].source?.title)
        kotlin.test.assertEquals(listOf(a, b), recent[1].tracks)
        // Playing the list again moves it back to the front, once.
        store.recordPlay(a, road)
        kotlin.test.assertEquals(listOf("playlist:p1", "song:ccccccccccc"), store.recentItems().map { it.key })
        kotlin.test.assertEquals(listOf(a, b), store.recentItems()[0].tracks)
        // A song radio isn't a list: it shows as the song.
        store.recordPlay(b, PlaySource(PlaySource.RADIO, title = "Song radio"))
        kotlin.test.assertEquals("song:bbbbbbbbbbb", store.recentItems()[0].key)
    }

    @Test fun loadsAndSavesInTheBackground() {
        val file = Files.createTempDirectory("lib").resolve("library.json").toFile()
        LibraryStore(file).apply { toggleLike(t(1)); createPlaylist("Road", listOf(t(2))) }

        val store = LibraryStore(file, loadInBackground = true, saveInBackground = true, saveDelayMs = 60_000)
        val seen = java.util.concurrent.CopyOnWriteArrayList<LibraryData>()
        store.addListener { seen += it }
        // Reading waits for the file the first time.
        assertTrue(store.isLiked(t(1).videoId))
        assertTrue(store.isLoaded)
        assertEquals(1, seen.first().liked.size)

        // A like is saved straight away (in the background).
        store.toggleLike(t(3))
        store.flushNow()
        assertTrue(LibraryStore(file).isLiked(t(3).videoId))

        // Listening time waits (60 seconds here), and a flush saves it.
        store.addListening(t(3), 40, "2026-11-30")
        assertEquals(0L, LibraryStore(file).data.daily["2026-11-30"] ?: 0L)
        store.flushNow()
        assertEquals(40L, LibraryStore(file).data.daily["2026-11-30"])
        assertEquals(seen.last(), store.data)
    }

    @Test fun summaryAndRecentWorkOnASnapshot() {
        val store = LibraryStore(Files.createTempDirectory("lib").resolve("library.json").toFile())
        store.recordPlay(t(1)); store.addListening(t(1), 120, "2026-11-30")
        val snap = store.data
        store.recordPlay(t(2))
        assertEquals(1, store.summary(listOf("2026-11-30"), snap).totalPlays)
        assertEquals(listOf(t(1).videoId), store.recentItems(snap).map { it.track?.videoId })
    }
}
