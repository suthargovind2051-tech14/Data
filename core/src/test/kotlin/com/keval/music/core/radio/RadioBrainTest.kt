package com.keval.music.core.radio

import com.keval.music.core.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RadioBrainTest {
    private var n = 0
    private fun t(title: String, artist: String, sec: Long = 220) = Track("id" + (n++).toString().padStart(9, '0'), title, artist, sec)

    private val seed = t("Kesariya", "Arijit Singh")

    @Test fun followsYouTubeMusicsOrderAndKeepsTheQueueClean() {
        val b = RadioBrain(seed)
        val radio = listOf(
            seed, t("Kesariya (Dance Mix)", "Arijit Singh"), t("Apna Bana Le", "Arijit Singh"), t("Shershaah x Kabir Singh Mashup", "Sickved"),
            t("Kudmayi", "Shahid Mallya"), t("Arijit Singh Nonstop Jukebox", "T-Series", 7200), t("Tum Ho Toh", "Vishal Mishra"),
            t("Apna Bana Le (Official Video)", "Sony Music India"), t("Heeriye", "Jasleen Royal"), t("Intro", "Someone", 30),
            t("Kesariya (Afterlife)", "Arijit Singh"),
        )
        b.add(seed, radio)
        val q = b.take(10).map { it.title }
        assertEquals(listOf("Apna Bana Le", "Kudmayi", "Tum Ho Toh", "Heeriye"), q, "no remix of the seed, mashup, jukebox, second upload or 30 second clip")
    }

    @Test fun neverThreeInARowBySameSingerAndNudgesAwayFromTwo() {
        val b = RadioBrain(seed)
        b.add(seed, listOf(t("A1", "Arijit Singh"), t("A2", "Arijit Singh"), t("A3", "Arijit Singh"), t("A4", "Arijit Singh"), t("B1", "Jubin Nautiyal"), t("C1", "Shreya Ghoshal")))
        val artists = b.take(6).map { it.artist }
        val runs = artists.windowed(3).count { w -> w.distinct().size == 1 }
        assertEquals(0, runs, "never three by one singer in a row: $artists")
        assertEquals("Arijit Singh", artists.first())
        assertTrue(artists[1] != "Arijit Singh", "a different singer next when there's a good one: $artists")
    }

    @Test fun anEarlySkipMovesThatSingerDown() {
        val b = RadioBrain(seed)
        val songs = listOf(t("S1", "Badshah"), t("S2", "Jubin Nautiyal"), t("S3", "Badshah"), t("S4", "Jubin Nautiyal"), t("S5", "Darshan Raval"))
        b.add(seed, songs)
        val first = b.take(1).single()
        assertEquals("Badshah", first.artist)
        b.played(first, heardSec = 8)
        val next = b.take(4).map { it.artist }
        assertEquals("Badshah", next.last(), "Badshah waits until all the others: $next")
    }

    @Test fun songsInMoreThanOneRadioMoveUpAndTheStationStaysUntilYouLikeOne() {
        val b = RadioBrain(seed)
        val shared = t("Raataan Lambiyan", "Jubin Nautiyal")
        b.add(seed, listOf(t("X1", "One"), t("X2", "Two"), t("X3", "Three"), shared))
        val liked = t("Pasoori", "Ali Sethi")
        b.played(liked, heardSec = 220)
        assertNull(b.nextSeed(), "finishing a song doesn't move the station")
        b.liked(liked)
        assertEquals(liked, b.nextSeed(), "liking a song starts the next radio from it")
        assertNull(b.nextSeed(), "only once")
        b.add(liked, listOf(t("Y1", "Four"), shared, t("Y2", "Five")))
        assertEquals("Raataan Lambiyan", b.take(1).single().title, "in both radios: first")
    }

    @Test fun leavesOutWhatYouHeardOrTurnedDownAndAllowsYourKindOfVersion() {
        val heard = t("Tum Hi Ho", "Arijit Singh")
        val lofiSeed = t("Pehle Bhi Main (Slowed + Reverb)", "Vishal Mishra")
        val b = RadioBrain(lofiSeed, heard = listOf(heard), hidden = { it.artist == "Badshah" })
        b.add(lofiSeed, listOf(t("Tum Hi Ho (From Aashiqui 2)", "Arijit Singh"), t("Genda Phool", "Badshah"), t("Khairiyat (Slowed + Reverb)", "Arijit Singh")))
        assertEquals(listOf("Khairiyat (Slowed + Reverb)"), b.take(5).map { it.title }, "slowed songs fit a slowed radio")
    }

    @Test fun mixesInAFavouriteThatFitsNowAndThen() {
        val fav = t("Agar Tum Saath Ho", "Arijit Singh")
        val other = t("Old Favourite", "Kishore Kumar")
        val b = RadioBrain(seed, favourites = listOf(other, fav), familiar = 0.25)
        b.add(seed, (1..12).map { i -> t("Song $i", if (i % 2 == 0) "Arijit Singh" else "Singer $i") })
        val q = b.take(8)
        assertTrue(fav in q, "a favourite by a singer in this radio")
        assertFalse(other in q, "not one that doesn't fit")
    }

    @Test fun asksForMoreBeforeRunningOut() {
        val b = RadioBrain(seed)
        b.add(seed, (1..20).map { t("Song $it", "Singer $it") })
        assertFalse(b.wantsMore(12))
        b.take(12)
        assertTrue(b.wantsMore(12))
    }
}
