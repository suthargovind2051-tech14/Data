package com.keval.music.core.vids

import com.keval.music.core.yt.WebPage
import com.keval.music.core.yt.WebVideo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchHistoryTest {
    private fun v(id: String) = Video(id, id)
    private fun ids(vararg s: String) = s.toList()
    private val old = (1..200).map { "old$it" }

    @Test fun clearedHistoryStaysClearedAfterASync() {
        // The bug: a sync put YouTube's list straight back.
        val hidden = WatchHistory.clear(old, HiddenHistory())
        assertEquals(emptyList(), WatchHistory.merge(emptyList(), old.map(::v), since = 1000, hidden = hidden))
        // Every later sync too, also after a restart (the same data).
        assertEquals(emptyList(), WatchHistory.merge(emptyList(), old.map(::v), since = 2000, hidden = hidden))
    }

    @Test fun whatYouWatchAfterClearingShows() {
        val hidden = WatchHistory.clear(old, HiddenHistory())
        assertEquals(ids("new2", "new1"), WatchHistory.visible(ids("new2", "new1") + old, hidden) { it })
        // An old one watched again on YouTube shows; the rest stays cleared.
        assertEquals(ids("new1", "old50"), WatchHistory.visible(ids("new1", "old50") + (old - "old50"), hidden) { it })
        assertEquals(ids("old50"), WatchHistory.visible(ids("old50") + (old - "old50"), hidden) { it })
        // Watched again in this app, even the very last one.
        val again = WatchHistory.watchedAgain("old1", hidden)
        assertEquals(ids("old1"), WatchHistory.visible(old, again) { it })
    }

    @Test fun clearingWorksWithVideosTheAppHadNotSeenYet() {
        // Two were watched on YouTube since the last sync; YouTube's list at that moment covers them.
        val yt = ids("unseen1") + old.take(3) + ids("unseen2") + old.drop(3)
        assertEquals(emptyList(), WatchHistory.visible(yt, WatchHistory.clear(old, HiddenHistory(), yt)) { it })
        // Without it (offline), only the unseen one at the very top shows.
        assertEquals(ids("unseen1"), WatchHistory.visible(yt, WatchHistory.clear(old, HiddenHistory())) { it })
    }

    @Test fun clearingTwiceAndClearingOnYouTube() {
        val one = WatchHistory.clear(old, HiddenHistory())
        val two = WatchHistory.clear(ids("new2", "new1"), one)
        assertEquals(ids("new3"), WatchHistory.visible(ids("new3", "new2", "new1") + old, two) { it })
        // Cleared on YouTube as well: only new videos are left there, all of them show.
        assertEquals(ids("b", "a"), WatchHistory.visible(ids("b", "a"), two) { it })
        // YouTube lost its newest old ones: older ones move up and still don't show.
        assertEquals(emptyList(), WatchHistory.visible(old.drop(40), one) { it })
    }

    @Test fun aRemovedVideoStaysOutUntilWatchedAgain() {
        val yt = ids("a", "b", "c", "d")
        val hidden = WatchHistory.remove("c", yt, HiddenHistory())
        assertEquals(ids("a", "b", "d"), WatchHistory.visible(yt, hidden) { it })
        assertEquals(ids("new", "a", "b", "d"), WatchHistory.visible(ids("new") + yt, hidden) { it })
        assertEquals(ids("c", "a", "b", "d"), WatchHistory.visible(ids("c", "a", "b", "d"), hidden) { it }, "watched again on YouTube")
        assertEquals(yt, WatchHistory.visible(yt, WatchHistory.watchedAgain("c", hidden)) { it })
        // Removing one and then clearing the rest.
        val cleared = WatchHistory.clear(ids("a", "b", "d"), hidden)
        assertEquals(emptyList(), WatchHistory.visible(yt, cleared) { it })
    }

    @Test fun aSyncKeepsWhereYouStoppedAndWhatOnlyThisAppKnows() {
        val here = listOf(Watched(v("now"), 5_000, 10_000), Watched(v("x"), 7_000, 900), Watched(v("local"), 1_000, 800), Watched(v("y"), 0, 700))
        val m = WatchHistory.merge(here, listOf(v("x"), v("elsewhere"), v("y")), since = 9_000)
        assertEquals(ids("now", "x", "local", "elsewhere", "y"), m.map { it.video.id })
        assertEquals(7_000, m[1].positionMs)
        assertEquals(400, WatchHistory.merge(emptyList(), (1..900).map { v("z$it") }, 1).size)
    }

    @Test fun theWholeYouTubeHistoryLoadsPageByPage() {
        fun page(n: Int) = WebPage((1..50).map { WebVideo("p${n}_$it", "t") }, if (n < 4) "${n + 1}" else null)
        var feed = historyFeed(page(1), { page(it.toInt()) }, HiddenHistory())
        val all = feed.items.toMutableList()
        while (feed.hasMore) { feed = feed.more(); all += feed.items }
        assertEquals(200, all.size)
        // Cleared here: it stops where the cleared part starts, without loading the rest.
        val hidden = WatchHistory.clear(page(2).videos.map { it.id }, HiddenHistory())
        feed = historyFeed(page(1), { page(it.toInt()) }, hidden)
        assertTrue(feed.hasMore)
        feed = feed.more()
        assertEquals(0, feed.items.size)
        assertTrue(!feed.hasMore)
    }

    @Test fun songsAreToldApartFromVideos() {
        val topic = Video("t", "t", "Someone - Topic")
        val a = SongsApart(listOf(Watched(v("song"), 0, 1, true), Watched(v("clip"), 0, 1, false), Watched(v("old"), 0, 1)), listOf(v("clip"), v("played")))
        assertTrue(a.inMusic(v("song"))); assertTrue(a.inMusic(v("played"))); assertTrue(a.inMusic(topic))
        assertTrue(!a.inMusic(v("clip")), "opened as a video last")
        assertTrue(!a.inMusic(v("old")))
        assertTrue(a.offHome(topic))
    }
}
