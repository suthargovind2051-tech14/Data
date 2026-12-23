package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareCodesTest {
    private val tracks = (1..40).map { Track("abcdefghi${(it % 10)}${(it / 10)}", "Song $it ✨", "Artist $it", 200L + it) }

    @Test fun playlistRoundTripsThroughShareMessage() {
        val msg = ShareCodes.shareMessage("Road Trip 🚗", tracks)
        val parsed = ShareCodes.parsePlaylist("Forwarded:\n$msg\nthanks")!!
        assertEquals("Road Trip 🚗", parsed.name)
        assertEquals(tracks, parsed.tracks)
        assertTrue(ShareCodes.playlistLink("x", tracks).length < 2_000, "link should stay compact")
    }

    @Test fun linksFromOlderVersionsStillImport() {
        val link = ShareCodes.playlistLink("Old mix", tracks.take(3))
        listOf("vibra://", "kevalmusic://").forEach { scheme ->
            val parsed = ShareCodes.parsePlaylist(link.replace("vibemusic://", scheme))!!
            assertEquals("Old mix", parsed.name)
            assertEquals(tracks.take(3), parsed.tracks)
        }
    }

    @Test fun badCodesAreRejected() {
        assertNull(ShareCodes.parsePlaylist("vibemusic://playlist?d=not_real_data"))
        assertNull(ShareCodes.parsePlaylist("hello"))
        assertNull(ShareCodes.parseSetup("KMSETUP:%%%"))
    }

    @Test fun setupRoundTrips() {
        val setup = ShareCodes.AppSetup("yt-key", "fb-key", "1:2:android:3", "proj", "https://proj-default-rtdb.firebaseio.com")
        assertEquals(setup, ShareCodes.parseSetup("Here: " + ShareCodes.setupCode(setup)))
        assertTrue(setup.hasFirebase && setup.hasYouTube)
    }
}
