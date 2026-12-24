package com.keval.music.core.vids

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeSource : CarSource {
    override val appName = "Play Pro"
    override var signedIn = true
    override var signInEnded = false
    override var history = listOf(Watched(v("h1", 600), 60_000, 9), Watched(v("h2", 600), 599_000, 8), Watched(v("h3", 600), 0, 7))
    override var liked = listOf(v("l1"), v("l2"))
    override var later = listOf(v("w1"))
    override var channels = listOf(Channel("https://yt/ch1", "Coke Studio", "a.jpg"))
    override var playlists = listOf(PlaylistItem("https://yt/pl1", "Road Trip", "p.jpg", 3))
    override val topics = listOf("Music", "News")
    var offline = false
    var homeLoads = 0
    var last: List<Hit> = emptyList()
    override fun lastSuggestions() = last
    fun pages(name: String, n: Int, of: Int): Feed<Video> = Feed((0 until 30).map { v("$name${n * 30 + it}") }, if (n + 1 < of) { { net(); pages(name, n + 1, of) } } else null)
    private fun net() { if (offline) throw VidsException("Check your internet connection.") }
    var home: () -> Feed<Hit> = { pages("s", 0, 6).mapItems { Hit.V(it) } }
    override fun suggestions(): Feed<Hit> { net(); homeLoads++; return home() }
    override fun subscriptions(): Feed<Video> { net(); return pages("n", 0, 1) }
    override fun topic(name: String): Feed<Hit> { net(); return pages(name, 0, 1).mapItems { Hit.V(it) } }
    override fun playlist(item: PlaylistItem): Feed<Video> { net(); return Feed(listOf(v("p1"), v("p2"), v("p3"))) }
    override fun channel(channel: Channel): Feed<Video> { net(); return Feed(listOf(v("c1"), v("c2"))) }
    override fun search(query: String): Feed<Hit> {
        net()
        return if (query == "nothing") Feed(emptyList()) else Feed(listOf(Hit.C(channels[0]), Hit.V(v("r1")), Hit.V(v("rs").copy(short = true)), Hit.V(v("r2")), Hit.P(PlaylistItem("https://yt/pl9", "Best of", by = "X"))))
    }
    override fun rest(kind: String): Feed<Video>? = if (kind == "history") Feed(listOf(v("h1"), v("h9"))) else null
    companion object { fun v(id: String, sec: Long = 100) = Video(id, "Title $id", "Channel", durationSec = sec) }
}

class CarTreeTest {
    private val src = FakeSource()
    private var now = 1_000_000L
    private val tree = CarTree(src) { now }

    @Test fun fourTabsThatOnlyOpen() {
        val root = tree.children(CarTree.ROOT)
        assertEquals(listOf("Home", "Subscriptions", "Library", "Explore"), root.map { it.title })
        assertTrue(root.none { it.playable })
        assertEquals(2, tree.root(2).size)
        assertTrue(root.all { tree.item(it.id)?.title == it.title })
    }

    @Test fun homeIsYouTubesSuggestionsWithMore() {
        val home = tree.children(CarTree.HOME)
        assertEquals("Continue watching", home[0].group)
        assertEquals("Title h1", home[0].title)
        assertEquals(0.1, home[0].progress!!, 0.001)
        assertEquals("Suggested for you", home[1].group, "one finished and one barely started aren't in Continue watching")
        assertEquals("v|home|s0", home[1].id)
        val more = home.last()
        assertEquals("More", more.title)
        assertFalse(more.playable)
        val second = tree.children(more.id)
        assertEquals("Title s50", second[0].title)
        // 180 suggestions in parts of 50; the last part has no "More".
        val third = tree.children(second.last().id)
        val fourth = tree.children(third.last().id)
        assertEquals(30, fourth.size)
        assertTrue(fourth.all { it.playable })
        assertEquals(1, src.homeLoads, "kept while you go through it")
        now += 11 * 60_000
        tree.children(CarTree.HOME)
        assertEquals(2, src.homeLoads, "read again after a while")
        // A suggestion plays by itself, then YouTube picks what follows.
        assertEquals(listOf("s52"), tree.queue(second[2].id)!!.videos.map { it.id })
    }

    @Test fun mixesKeepTheirPlaceAmongTheSuggestions() {
        val mix = PlaylistItem(PlaylistItem.url("RDmix", "abcdefghijk"), "Mix - Kesariya", by = "Arijit Singh and more")
        src.home = { Feed(listOf(Hit.V(FakeSource.v("a")), Hit.P(mix), Hit.V(FakeSource.v("b")), Hit.S(listOf(FakeSource.v("s"))))) }
        val home = tree.children(CarTree.HOME).drop(1)
        assertEquals(listOf("Title a", "Mix - Kesariya", "Title b"), home.map { it.title })
        assertEquals("Mix", home[1].subtitle)
        assertFalse(home[1].playable)
        assertEquals("Mix - Kesariya", tree.item(home[1].id)?.title)
        val inside = tree.children(home[1].id)
        assertEquals(listOf("p1", "p2", "p3"), tree.queue(inside[0].id)!!.videos.map { it.id }, "a Mix plays through")
    }

    @Test fun aListThatIsntYouTubesSaysSo() {
        src.home = { src.pages("s", 0, 1).mapItems<Video, Hit> { Hit.V(it) }.noted("YouTube didn't answer") }
        assertEquals("General picks, not from your account", tree.children(CarTree.HOME)[1].group)
    }

    @Test fun libraryListsPlayAsLists() {
        val lib = tree.children(CarTree.LIBRARY)
        assertEquals(listOf("History", "Watch later", "Liked videos", "Road Trip"), lib.map { it.title })
        val history = tree.children(CarTree.HISTORY)
        assertEquals(listOf("h1", "h2", "h3", "h9"), history.map { it.video!!.id }, "with the older ones from YouTube")
        val q = tree.queue(history[1].id)!!
        assertEquals(listOf("h2"), q.videos.map { it.id }, "history isn't a playlist: YouTube picks what follows")
        val liked = tree.queue(tree.children(CarTree.LIKED)[1].id)!!
        assertEquals(listOf("l1", "l2"), liked.videos.map { it.id })
        assertEquals(1, liked.index)
        val pl = tree.children(lib.last().id)
        assertEquals("v|playlist:https://yt/pl1|p1", pl[0].id)
        assertEquals("Road Trip", tree.item(lib.last().id)?.title)
        // After a restart nothing is kept: the list is read again.
        val fresh = CarTree(src) { now }
        assertEquals(listOf("p1", "p2", "p3"), fresh.queue(pl[2].id)!!.videos.map { it.id })
        assertEquals("p7", fresh.queue("v|playlist:https://yt/pl1|p7")!!.videos.single().id, "gone from the list: plays by itself")
        assertNull(fresh.queue("home"))
    }

    @Test fun subscriptionsHaveChannelsAndNewVideos() {
        val subs = tree.children(CarTree.SUBS)
        assertEquals("All channels", subs[0].title)
        assertEquals("1 channel", subs[0].subtitle)
        assertEquals("New videos", subs[1].group)
        val ch = tree.children(subs[0].id).single()
        assertEquals(listOf("c1", "c2"), tree.children(ch.id).map { it.video!!.id })
    }

    @Test fun signInStateShows() {
        src.signedIn = false
        assertEquals("Sign in on your phone", tree.children(CarTree.LIBRARY)[0].title)
        assertEquals("Recommended", tree.children(CarTree.HOME)[1].group)
        src.channels = emptyList()
        assertEquals("No subscriptions yet", tree.children(CarTree.SUBS).single().title)
        src.signedIn = true; src.signInEnded = true
        val note = tree.children(CarTree.LIBRARY)[0]
        assertEquals("Your YouTube sign-in ended", note.title)
        assertEquals(emptyList(), tree.children(note.id))
        assertFalse(note.playable)
    }

    @Test fun offlineSaysSoAndTriesAgain() {
        src.offline = true
        val home = tree.children(CarTree.HOME)
        assertEquals("Title h1", home[0].title, "what's on the phone still shows")
        val retry = home.last()
        assertEquals("Try again", retry.title)
        assertEquals("Check your internet connection.", retry.subtitle)
        assertTrue(tree.children(retry.id).last().title == "Try again")
        src.offline = false
        assertEquals("Suggested for you", tree.children(retry.id)[1].group)
        // The connection drops half way: what's loaded stays.
        src.offline = true
        val second = tree.children("home~#2")
        assertTrue(second.size in 1..51)
    }

    @Test fun emptyListsSaySo() {
        src.liked = emptyList(); src.signedIn = false
        assertEquals("Nothing here yet", tree.children(CarTree.LIKED).single().title)
    }

    @Test fun searchHasHeadings() {
        val r = tree.search(" lofi ")
        assertEquals(listOf("Videos", "Videos", "Channels", "Playlists"), r.map { it.group })
        assertEquals(listOf("r1"), tree.queue(r[0].id)!!.videos.map { it.id }, "after a result YouTube picks what follows")
        assertEquals("p1", tree.children(r.last().id)[0].video!!.id)
        assertEquals(emptyList(), tree.search("nothing"))
        assertEquals(emptyList(), tree.search(" "))
    }

    @Test fun rowIdsSurviveAnyWords() {
        assertEquals("search:a|b" to "x", CarTree.parseVideo(CarTree.videoId("search:a|b", "x")))
        assertNull(CarTree.parseVideo("home"))
        assertNull(CarTree.parseVideo("v|x"))
    }

    @Test fun voice() {
        fun ask(s: String) = CarVoice.ask(s, "Play Pro")
        assertEquals(CarAsk.Anything, ask("play play pro"))
        assertEquals(CarAsk.Anything, ask(""))
        assertEquals(CarAsk.Anything, ask("Play some music on PlayPro"))
        assertEquals(CarAsk.Liked, ask("play my liked videos on Play Pro"))
        assertEquals(CarAsk.History, ask("Play my watch history"))
        assertEquals(CarAsk.Later, ask("play watch later"))
        assertEquals(CarAsk.Subscriptions, ask("play videos from my subscriptions"))
        assertEquals(CarAsk.Suggestions, ask("play my recommendations"))
        assertEquals(CarAsk.Playlist("road trip"), ask("play my road trip playlist"))
        assertEquals(CarAsk.Latest("coke studio"), ask("play the latest video from Coke Studio"))
        assertEquals(CarAsk.Search("kal ho na ho"), ask("Ok Google, play kal ho na ho on play pro."))
        assertEquals(CarAsk.Search("Kesariya Arijit Singh"), CarVoice.ask("", "Play Pro", "Kesariya", "Arijit Singh"))

        assertEquals(listOf("l1", "l2"), tree.voice(CarAsk.Liked)!!.videos.map { it.id })
        assertEquals("h1", tree.voice(CarAsk.Anything)!!.videos.single().id, "carries on with the last one")
        assertEquals("s0", tree.voice(CarAsk.Suggestions)!!.videos.single().id)
        assertEquals("p1", tree.voice(CarAsk.Playlist("ROAD-TRIP"))!!.videos[0].id)
        assertEquals("c1", tree.voice(CarAsk.Latest("coke studio"))!!.videos[0].id)
        assertEquals("r1", tree.voice(CarAsk.Search("lofi"))!!.videos[0].id)
        assertNull(tree.voice(CarAsk.Search("nothing")))
        src.history = emptyList()
        assertEquals("s0", assertNotNull(tree.voice(CarAsk.Anything)).videos.single().id)
    }

    // ---- With work beside the car's own requests ----

    private val waiting = ArrayDeque<() -> Unit>()
    private val told = ArrayList<String>()
    private fun quick() = CarTree(src, beside = { waiting.addLast(it) }) { now }.also { it.changed = { id -> told += id } }
    private fun work() { while (waiting.isNotEmpty()) waiting.removeFirst()() }

    @Test fun aScreenfulComesAtOnceAndTheRestFollows() {
        val t = quick()
        val first = t.children(CarTree.HOME).filter { it.id.startsWith("v|home|") }
        assertEquals(30, first.size, "one page from YouTube, not a wait for more")
        work()
        assertEquals(listOf(CarTree.HOME), told)
        assertEquals(50, t.children(CarTree.HOME).count { it.id.startsWith("v|home|") })
        work()
        assertEquals(1, told.size, "told once")
    }

    @Test fun anOldListShowsAtOnceWhileANewOneLoads() {
        val t = quick()
        val old = t.children(CarTree.HOME); work(); told.clear()
        now += 11 * 60_000
        src.home = { Feed(listOf(Hit.V(FakeSource.v("new1")), Hit.V(FakeSource.v("new2")))) }
        assertEquals(old[1].id, t.children(CarTree.HOME)[1].id, "no wait")
        assertEquals(1, src.homeLoads)
        work()
        assertEquals(2, src.homeLoads)
        assertEquals(listOf(CarTree.HOME), told)
        assertEquals("v|home|new1", t.children(CarTree.HOME)[1].id)
        // A row from the list before, tapped at that very moment, still has its name.
        assertEquals("Title s0", t.item("v|home|s0")?.title)
        assertEquals("Title s0", t.queue("v|home|s0")!!.videos.single().title)
    }

    @Test fun offlineTheListFromBeforeStays() {
        for (t in listOf(quick(), CarTree(src) { now })) {
            src.offline = false
            t.children(CarTree.SUBS); work()
            now += 7 * 3_600_000L
            src.offline = true
            assertEquals("New videos", t.children(CarTree.SUBS)[1].group)
        }
    }

    @Test fun theLastSuggestionsAreThereBeforeYouTubeAnswers() {
        src.last = listOf(Hit.V(FakeSource.v("last1")))
        val t = quick()
        t.getReady()
        assertEquals("v|home|last1", t.children(CarTree.HOME)[1].id)
        work()
        assertEquals("v|home|s0", t.children(CarTree.HOME)[1].id)
        assertTrue(CarTree.HOME in told)
        assertEquals(1, src.homeLoads, "asked once, by whoever came first")
    }

    @Test fun offlineInPlainWords() {
        assertEquals("You're offline. Check your internet connection.", VidsText.problem(java.net.UnknownHostException("www.youtube.com"), ""))
        assertEquals("No such list.", VidsText.problem(VidsException("No such list."), ""))
    }
}
