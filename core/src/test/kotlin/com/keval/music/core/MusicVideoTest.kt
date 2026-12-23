package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicVideoTest {
    private val song = Track("artTrack001", "Kesariya", "Arijit Singh", 268)

    @Test fun artTracksAreRecognised() {
        assertTrue(YouTubeMusic.isArtTrack("Arijit Singh - Topic", ""))
        assertTrue(YouTubeMusic.isArtTrack("Pritam", "Provided to YouTube by Sony Music\n\nKesariya"))
        assertEquals(false, YouTubeMusic.isArtTrack("Sony Music India", "Presenting the official video"))
    }

    private fun hit(id: String, title: String, channel: String, dur: Long, verified: Boolean = false, catalogue: Boolean = false) =
        VideoHit(Track(id.padEnd(11, 'x').take(11), title, channel, dur), channel, verified, catalogue)

    @Test fun picksTheOfficialVideoNotLyricsOrCovers() {
        val found = listOf(
            hit("lyrics", "Kesariya (Lyrics) - Arijit Singh", "Lyrics Hub", 270),
            hit("cover", "Kesariya Cover by Someone", "Someone", 250),
            hit("official", "Kesariya - Brahmastra | Official Video | Arijit Singh", "Sony Music India", 275, verified = true),
            hit("other", "Deva Deva - Brahmastra | Arijit Singh", "Sony Music India", 280),
        )
        assertEquals("officialxxx", YouTubeMusic.pickMusicVideo(song, found)?.track?.videoId)
    }

    @Test fun someoneElsesUploadIsNeverPicked() {
        // Right title, the singer's name in it, "Official Video" even: but uploaded by a fan channel.
        val found = listOf(
            hit("fan1", "Arijit Singh - Kesariya (Official Video)", "Rahul Music World", 268),
            hit("fan2", "Kesariya Official Video Song | Arijit Singh", "Bollywood Hits 4K", 270),
            hit("fan3", "Kesariya | Arijit Singh | Full Video", "Arijit Singh Fan Club", 268),
        )
        assertNull(YouTubeMusic.pickMusicVideo(song, found))
    }

    @Test fun trustsTheSingerLabelsAndVerifiedCatalogue() {
        assertEquals("ownxxxxxxxx", YouTubeMusic.pickMusicVideo(song, listOf(hit("own", "Kesariya (Music Video)", "Arijit Singh", 270)))?.track?.videoId)
        assertEquals("catxxxxxxxx", YouTubeMusic.pickMusicVideo(song, listOf(hit("cat", "Kesariya - Arijit Singh", "Pritam", 268, verified = true, catalogue = true)))?.track?.videoId)
        // Verified alone isn't enough for a plain search result without "official".
        assertNull(YouTubeMusic.pickMusicVideo(song, listOf(hit("ver", "Kesariya Arijit Singh", "Big Music Fans", 268, verified = true))))
    }

    @Test fun otherVersionsAreSkipped() {
        val found = listOf(
            hit("live", "Kesariya Live in Concert | Arijit Singh", "Arijit Singh", 300),
            hit("rep", "Kesariya Reprise | Arijit Singh", "Sony Music India", 260),
            hit("good", "Kesariya | Official Video | Arijit Singh", "Sony Music India", 269),
        )
        assertEquals("goodxxxxxxx", YouTubeMusic.pickMusicVideo(song, found)?.track?.videoId)
        // "alive" isn't "live".
        val alive = Track("artTrack002", "Alive Again", "Arijit Singh", 200)
        assertEquals("alivexxxxxx", YouTubeMusic.pickMusicVideo(alive, listOf(hit("alive", "Alive Again | Official Video | Arijit Singh", "Arijit Singh", 201)))?.track?.videoId)
    }

    @Test fun noMatchMeansNull() {
        assertNull(YouTubeMusic.pickMusicVideo(song, listOf(hit("other", "Deva Deva | Arijit Singh", "Sony Music India", 280))))
        // Far too long (a jukebox) isn't the song's video.
        assertNull(YouTubeMusic.pickMusicVideo(song, listOf(hit("jukebox", "Kesariya Arijit Singh", "Sony Music India", 3600))))
    }
}
