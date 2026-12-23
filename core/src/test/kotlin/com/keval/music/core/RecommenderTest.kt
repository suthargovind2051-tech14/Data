package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecommenderTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun t(id: String, title: String, artist: String, dur: Long = 240) = Track(id.padEnd(11, 'x').take(11), title, artist, dur)
    private fun listen(track: Track, daysAgo: Double, secs: Int = 230) = PlayEvent(track, now - (daysAgo * day).toLong(), secs)
    private fun skip(track: Track, daysAgo: Double) = PlayEvent(track, now - (daysAgo * day).toLong(), 0, skipped = true)

    private val kesariya = t("kesariya", "Kesariya", "Arijit Singh")
    private val tumHiHo = t("tumhiho", "Tum Hi Ho", "Arijit Singh")
    private val partySong = t("party", "Party All Night DJ Remix", "Yo Yo Honey Singh")

    @Test fun featuresDescribeTheKindOfSong() {
        val f = SongFeatures.of(t("a", "Pehle Bhi Main (Slowed + Reverb) lofi", "Vishal Mishra", 200))
        assertTrue("artist:vishal mishra" in f)
        assertTrue("lang:Hindi" in f)
        assertTrue("ver:slowed" in f)
        assertTrue("mood:chill" in f)
        assertTrue("len:mid" in f)
        assertTrue("mood:devotional" in SongFeatures.of(t("b", "Hanuman Chalisa", "Hariharan")))
    }

    @Test fun profileFollowsWhatYouFinishAndSkip() {
        val events = (1..6).map { listen(kesariya, it.toDouble()) } + (1..4).map { skip(partySong, it.toDouble()) }
        val p = Recommender.profile(events, now)
        assertTrue((p["artist:arijit singh"] ?: 0.0) > 0)
        assertTrue((p["artist:yo yo honey singh"] ?: 0.0) < 0)
        assertTrue((p["mood:romantic"] ?: 0.0) > 0)
        assertTrue((p["mood:party"] ?: 0.0) < 0)
    }

    @Test fun recommendsSongsLikeYourFavouritesNotTheOnesYouSkip() {
        val events = (1..8).map { listen(kesariya, it * 0.5) } + (1..5).map { listen(tumHiHo, it.toDouble()) } +
            (1..3).map { skip(partySong, it.toDouble()) }
        val romantic = t("r1", "Tera Ban Jaunga", "Akhil Sachdeva")
        val romantic2 = t("r2", "Raataan Lambiyan", "Jubin Nautiyal")
        val loud = t("l1", "DJ Party Remix Nonstop", "Yo Yo Honey Singh")
        val other = t("o1", "Random Song", "Unknown Band")
        val related = mapOf(
            kesariya.videoId to listOf(romantic, romantic2, loud, kesariya),
            tumHiHo.videoId to listOf(romantic, other),
        )
        val r = Recommender.recommend(events, related, mapOf("Arijit Singh" to listOf(t("a1", "Channa Mereya", "Arijit Singh"))), now)
        val ids = r.forYou.map { it.track.videoId }
        // Reached from both favourites: in the first two (with Taste Spectrum a new song by the
        // singer you play most, fitting your taste, can lead), and above the other related songs.
        assertTrue(romantic.videoId in ids.take(2), ids.toString())
        assertTrue(ids.indexOf(romantic.videoId) < ids.indexOf(romantic2.videoId))
        // Songs you already play a lot aren't "new" suggestions.
        assertFalse(kesariya.videoId in ids)
        // The skipped singer's party remix ranks below the romantic songs.
        assertTrue(ids.indexOf(loud.videoId) > ids.indexOf(romantic2.videoId))
        assertTrue(r.forYou.first { it.track.videoId == romantic.videoId }.reason.startsWith("Because you listened to"))
        assertTrue(ids.contains(t("a1", "Channa Mereya", "Arijit Singh").videoId))
    }

    @Test fun becauseRowsAndVariety() {
        val events = (1..6).map { listen(kesariya, it.toDouble()) }
        val many = (1..10).map { t("s$it", "Song number $it", "Same Singer") } + (1..4).map { t("d$it", "Different $it", "Other Singer $it") }
        val r = Recommender.recommend(events, mapOf(kesariya.videoId to many), emptyMap(), now)
        // At most two songs per singer before others get a turn.
        assertTrue(r.forYou.take(6).count { it.track.artist == "Same Singer" } <= 2)
        assertEquals(kesariya, r.becauseOf.single().first)
        assertTrue(r.becauseOf.single().second.size >= 4)
        assertTrue("Same Singer" in r.similarArtists)
    }

    @Test fun yourYouTubeMusicSongsStartSomeoneNewHere() {
        val elsewhere = listOf(kesariya, tumHiHo)
        val seeds = Recommender.seeds(emptyList(), now, elsewhere = elsewhere)
        assertEquals(kesariya, seeds.first().first, "the newest song from YouTube Music leads")
        assertTrue((Recommender.profile(emptyList(), now, elsewhere = elsewhere)["artist:arijit singh"] ?: 0.0) > 0)
        assertEquals("Arijit Singh", Recommender.topArtists(emptyList(), now, elsewhere = elsewhere).first())
        val next = t("n1", "Tera Ban Jaunga", "Akhil Sachdeva")
        val r = Recommender.recommend(emptyList(), mapOf(kesariya.videoId to listOf(next)), emptyMap(), now, elsewhere = elsewhere)
        assertEquals(next.videoId, r.forYou.first().track.videoId)
        // Listening here soon outweighs them.
        val mine = t("mine", "Kahani Suno", "Kaifi Khalil")
        val after = Recommender.seeds((1..4).map { listen(mine, it * 0.5) }, now, elsewhere = elsewhere)
        assertEquals(mine, after.first().first)
    }

    @Test fun youTubeMusicPicksJoinWithAHeadStart() {
        val events = (1..4).map { listen(kesariya, it.toDouble()) }
        val pick = t("p1", "Apna Bana Le", "Arijit Singh")
        val r = Recommender.recommend(events, emptyMap(), emptyMap(), now, picks = listOf(pick))
        assertEquals(pick.videoId, r.forYou.first().track.videoId)
        assertEquals("Picked for you on YouTube Music", r.forYou.first().reason)
    }

    @Test fun songsPassedOverSinkAndASingerYouKeepSkippingRests() {
        val events = (1..6).map { listen(kesariya, it.toDouble()) }
        val first = t("x1", "First Choice", "Singer One")
        val second = t("x2", "Second Choice", "Singer Two")
        val related = mapOf(kesariya.videoId to listOf(first, second))
        val before = Recommender.recommend(events, related, emptyMap(), now).forYou.map { it.track.videoId }
        assertEquals(listOf(first.videoId, second.videoId), before)
        val after = Recommender.recommend(events, related, emptyMap(), now, shown = mapOf(first.videoId to 5)).forYou.map { it.track.videoId }
        assertEquals(listOf(second.videoId, first.videoId), after, "offered five times and never played: it steps back")
        val skips = (1..3).map { skip(t("o$it", "Other $it", "Singer One"), it * 0.5) }
        val rested = Recommender.recommend(events + skips, related, emptyMap(), now).forYou.map { it.track.videoId }
        assertEquals(second.videoId, rested.first(), "Singer One was skipped three times this week")
    }

    @Test fun theTimeOfDayLeansTowardWhatYouPlayThen() {
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        val bhajan = t("bh", "Shiv Bhajan", "Hariharan")
        val romantic = t("ro", "Tum Hi Ho Love", "Arijit Singh")
        // Bhajans at this hour on earlier days; love songs twelve hours away from it.
        val events = (1..5).map { listen(bhajan, it.toDouble()) } + (1..5).map { listen(romantic, it - 0.5) }
        val ctx = Recommender.contextProfile(events, now, zone)
        assertTrue((ctx["mood:devotional"] ?: 0.0) > (ctx["mood:romantic"] ?: 0.0))
        assertTrue(ctx["mood:romantic"] == null, "songs from twelve hours away don't count for now")
    }

    @Test fun newListenersGetNothingOdd() {
        val r = Recommender.recommend(emptyList(), emptyMap(), emptyMap(), now)
        assertTrue(r.forYou.isEmpty() && r.becauseOf.isEmpty() && r.similarArtists.isEmpty())
    }
}
