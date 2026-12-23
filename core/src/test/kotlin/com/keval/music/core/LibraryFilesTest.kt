package com.keval.music.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryFilesTest {
    private val yt = Track("dQw4w9WgXcQ", "Never Gonna", "Rick")
    private val free = Track("au_D7KyD", "Night Drive", "Synth Kid", 201, Track.SOURCE_AUDIUS, "https://x/a.jpg", "https://audius.co/a")

    @Test fun playlistRoundTripsThroughAFile() {
        val text = LibraryFiles.exportPlaylist("Road Trip 🚗", listOf(yt, free))
        assertTrue(text.contains("\"app\": \"vibra\""))
        val back = LibraryFiles.parse(text)!!
        assertEquals(LibraryFiles.KIND_PLAYLIST, back.kind)
        assertEquals(listOf(yt, free), back.playlists.single().tracks)
        assertEquals("Road Trip 🚗", back.playlists.single().name)
    }

    @Test fun libraryBackupRestoresIntoAnotherPhone() {
        val dir = Files.createTempDirectory("lib")
        val a = LibraryStore(dir.resolve("a.json").toFile())
        a.createPlaylist("Chill", listOf(yt)); a.createPlaylist("Gym", listOf(free)); a.toggleLike(free)
        val backup = LibraryFiles.exportLibrary(a.data)

        val b = LibraryStore(dir.resolve("b.json").toFile())
        b.toggleLike(yt)
        val created = b.import(LibraryFiles.parse(backup)!!)
        assertEquals(setOf("Chill", "Gym"), created.map { it.name }.toSet())
        assertEquals(setOf(yt, free), b.data.liked.toSet())
        // Importing the same file again doesn't duplicate anything.
        assertEquals(0, b.import(LibraryFiles.parse(backup)!!).size)
        assertEquals(2, b.data.playlists.size)
    }

    @Test fun rejectsJunkAndCleansBadEntries() {
        assertNull(LibraryFiles.parse("hello"))
        assertNull(LibraryFiles.parse("{\"app\":\"vibra\"}"))
        assertNull(LibraryFiles.parse("{not json"))
        val messy = """{"playlists":[{"name":"  ","tracks":[
            {"videoId":"bad id!","title":"x"},
            {"videoId":"dQw4w9WgXcQ","title":"ok","art":"javascript:alert(1)"},
            {"videoId":"dQw4w9WgXcQ","title":"dupe"}]}]}"""
        val p = LibraryFiles.parse(messy)!!.playlists.single()
        assertEquals("Imported playlist", p.name)
        assertEquals(listOf(Track("dQw4w9WgXcQ", "ok")), p.tracks)
    }

    @Test fun readsOldSharedPlaylistText() {
        val old = ShareCodes.shareMessage("Old", listOf(yt))
        assertEquals(listOf(yt), LibraryFiles.parse(old)!!.playlists.single().tracks)
    }

    @Test fun safeFileNames() {
        assertEquals("Road Trip  2.vibe.json", LibraryFiles.fileName("Road/Trip: 2"))
        assertEquals("playlist.vibe.json", LibraryFiles.fileName("   "))
    }
}
