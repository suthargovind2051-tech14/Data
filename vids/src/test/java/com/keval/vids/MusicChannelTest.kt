package com.keval.vids

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Reached
import com.keval.vids.player.WatchTime
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Songs go to YouTube Music, as its own app sends them, and are never told to YouTube as videos. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class MusicChannelTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val yt get() = app.youTube
    private val side get() = app.account.music
    private fun id(s: String) = s.padEnd(11, '_')

    @Before fun signIn() {
        yt.tracking = true
        app.signIn()
        until("first sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
    }

    private fun wait(work: suspend () -> Unit): Throwable? {
        var out: Result<Unit>? = null
        MainScope().launch { out = runCatching { work() } }
        until("done") { out != null }
        return out!!.exceptionOrNull()
    }
    private fun play(name: String, song: Boolean) {
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video(name), 0, song = song); p.play(true); p.at(40_000); time.end()
    }
    private fun sent() = wait { side.send(); app.account.send() }

    /** The usual way: your own account, as YouTube Music's app does it. */
    @Test fun songsGoToYourOwnYouTubeMusic() {
        val videos = yt.history.toList()
        play("song", song = true)
        until("the song went") { yt.mainSongPings.size == 2 }
        assertTrue(yt.mainSongPings.all { it.queryParameter("c") == "WEB_REMIX" })
        assertEquals(listOf(id("song")), yt.mainSongs.toList())
        assertEquals("never told as a video", 0, yt.pings.size); assertEquals(videos, yt.history.toList())
        play("second", song = true); sent()
        assertEquals("one is tried first", 2, yt.mainSongPings.size)
        assertNull(wait { side.look() })
        until("the rest follows") { side.state.value.proved && yt.mainSongs.toList() == listOf(id("second"), id("song")) }
        play("film", song = false); until("a video goes as a video") { yt.history[0] == id("film") }
        assertFalse(id("film") in yt.mainSongs)
        // And the other way: played and liked in YouTube Music's own app.
        yt.mainSongs.add(0, id("theirs"))
        assertNull(wait { app.account.sync() })
        until("it came in") { app.library.data.value.songs.firstOrNull()?.id == id("theirs") }
        assertEquals(yt.mainLikedSongs.toList(), app.library.data.value.likedSongs.map { it.id })
        app.library.toggleLiked(video("tune"), song = true)
        until("liked there") { yt.mainLikedSongs[0] == id("tune") }
        assertTrue(app.library.data.value.videos.none { it.video.id == id("theirs") })
    }

    @Test fun theTestSongStopsItOnYourOwnAccountToo() {
        yt.mixesUp = true
        play("song", song = true); until("sent") { yt.mainSongPings.size == 2 }
        assertNull(wait { side.look() })
        assertTrue(side.state.value.stopped)
        play("another", song = true); sent()
        assertEquals("nothing more is sent", 2, yt.mainSongPings.size)
        // Only when you say so.
        side.sendAnyway(); play("third", song = true)
        until("sent again") { yt.mainSongs[0] == id("third") }
        assertFalse(side.state.value.stopped)
    }

    /** YouTube Music gives no links: the song isn't sent another way, as a TV's or a phone's video. */
    @Test fun aSongNeverGoesAsSomethingElse() {
        yt.tracking = false
        play("song", song = true); sent()
        until("given up") { side.outbox.data.seen.single().state == Reached.MISSED }
        assertEquals(0, yt.pings.size + yt.mainSongPings.size + yt.mainSongPings.size)
        assertEquals("asked once, as YouTube Music", 1, yt.asked.count { it.contains("/player") && it.endsWith(id("song")) })
    }

    private fun older(vararg p: Pair<String, String>): com.keval.vids.data.MusicSide {
        app.getSharedPreferences("music_channel", 0).edit().clear().apply { p.forEach { (k, v) -> putString(k, v) } }.commit()
        return com.keval.vids.data.MusicSide(app, app.library, app.http, "IN", { "SID=abc; SAPISID=sap; __Secure-3PSID=x" }, MainScope(), { true }, { true }, { yt.history.toList() }, {})
    }
    private val kept get() = app.getSharedPreferences("music_channel", 0).getString("beforePage", "")

    /** A channel songs went to before: its likes come along by themselves, once, whichever version chose it. */
    @Test fun likesOfTheOldChannelComeAlong() {
        listOf(arrayOf("page" to PAGE, "name" to "My Music"), arrayOf("to" to "MAIN", "beforePage" to PAGE), arrayOf("to" to "CHANNEL", "page" to PAGE)).forEachIndexed { n, old ->
            yt.songLikes.clear(); yt.songLikes.addAll(listOf(id("there$n"), id("old1")))
            val s = older(*old)
            assertEquals(PAGE, kept)
            assertNull(wait { s.sync() })
            until("they came along") { yt.mainLikedSongs[0] == id("there$n") }
            assertEquals("what was liked already isn't liked again", 1, yt.mainLikedSongs.count { it == id("old1") })
            assertEquals("only once", "", kept.orEmpty())
            assertEquals("the channel keeps its own", listOf(id("there$n"), id("old1")), yt.songLikes.toList())
        }
    }

    @Test fun anOldChannelThatsGoneIsForgotten() {
        val s = older("to" to "MAIN", "beforePage" to PAGE)
        yt.broken += "VLLM"
        repeat(4) { assertNull(wait { s.sync() }); assertEquals(PAGE, kept) }
        assertNull(wait { s.sync() }); assertEquals("", kept.orEmpty())
        yt.broken.clear()
    }

    @Test fun keptFromYouTubeStaysThatWay() {
        assertTrue(older("to" to "NOWHERE").wasNowhere); assertFalse(older("to" to "MAIN").wasNowhere); assertFalse(older().wasNowhere)
    }

    @Test fun homeKeepsToVideos() {
        app.library.played(video("tune", channel = "Atif Aslam, Shreya Ghoshal"))
        val a = app.library.data.value.apart
        listOf("Shreya Ghoshal", "Atif Aslam Official", "ShreyaGhoshalVEVO", "ColdplayVEVO", "Someone - Topic").forEach { assertTrue(it, a.offHome(video("x", channel = it))) }
        listOf("Slow Trains", "Shreya's Kitchen", "Wild Hours").forEach { assertFalse(it, a.offHome(video("x", channel = it))) }
        app.library.watched(video("live"), song = false)
        assertFalse("opened as a video", app.library.data.value.apart.offHome(video("live", channel = "Shreya Ghoshal")))
    }

    @Test fun likesOfSongsGoThereAndAreKept() {
        app.library.toggleLiked(video("tune"), song = true)
        until("liked there") { yt.mainLikedSongs.contains(id("tune")) }
        assertFalse(yt.liked.contains(id("tune")))
        assertTrue(app.library.data.value.likes(id("tune")))
        assertFalse("not among Liked videos", app.library.isLiked(id("tune")))
        app.library.toggleLiked(video("film"), song = false)
        until("the video's on the main one") { yt.liked.contains(id("film")) }
        assertFalse(yt.mainLikedSongs.contains(id("film")))
        assertNull(wait { app.account.sync() })
        assertTrue("a sync keeps both", app.library.data.value.likes(id("tune")) && app.library.isLiked(id("film")))
        app.library.toggleLiked(video("tune"), song = true)
        until("taken back there") { !yt.mainLikedSongs.contains(id("tune")) }
    }

    @Test fun offlineSongsWaitAndSigningOutForgetsThem() {
        yt.offline = true
        play("song", song = true); sent()
        assertEquals(1, side.outbox.data.seen.size)
        yt.offline = false
        sent()
        until("sent later") { yt.mainSongs.contains(id("song")) }
        assertFalse(id("song") in yt.history)
        app.account.signOut()
        assertFalse(side.on)
        assertEquals(0, side.outbox.data.seen.size)
    }

    @Test fun songsStayOutOfTheVideoSide() {
        app.library.watched(video("heard"), song = true); app.library.played(video("heard"))
        app.library.watched(video("seen"))
        // Played on another device: only YouTube's own list knows it.
        app.library.fromYouTube(null, null, null, merge = false, history = listOf(video("cover", channel = "Someone - Topic")) + app.library.data.value.history.map { it.video })
        val d = app.library.data.value
        assertEquals(id("seen"), d.videos[0].video.id)
        assertTrue(d.videos.none { it.video.id in listOf(id("heard"), id("cover")) })
        assertEquals("nothing is lost", 3, d.history.count { it.video.id in listOf(id("heard"), id("cover"), id("seen")) })
        assertTrue(d.apart.offHome(video("x", channel = "Someone - Topic")))
    }

    /** What you play in YouTube Music's own app on the music channel shows here too, in its order, and what you clear stays away. */
    @Test fun historyComesInFromYouTubeMusic() {
        fun here() = app.library.data.value.songs.map { it.id }
        val main = yt.history.toList()
        app.library.played(video("mine", title = "My own title"))
        yt.mainSongs.addAll(listOf("app3", "app2", "app1").map(::id))
        assertNull(wait { app.account.sync() })
        until("they came in") { here().size == 4 }
        assertEquals(listOf("app3", "app2", "app1").map(::id), here() - id("mine"))
        // Played there again, and something new: the order follows; a song's own names here stay.
        yt.mainSongs.remove(id("app1")); yt.mainSongs.addAll(0, listOf(id("new"), id("app1"), id("mine")))
        assertNull(wait { app.account.sync() })
        assertEquals(listOf("new", "app1", "mine", "app3", "app2").map(::id), here())
        assertEquals("My own title", app.library.data.value.songs[2].title)
        // Played here a moment ago: on top, though YouTube Music's list is older.
        app.library.played(video("app2")); play("app2", song = true)
        yt.mainSongs.removeAll { it == id("app2") }; yt.mainSongs.add(id("app2"))
        assertNull(wait { app.account.sync() })
        assertEquals(id("app2"), here()[0])
        // Cleared or removed here: it doesn't come back until it's played again.
        app.library.removeHistory(id("new")); assertNull(wait { app.account.sync() }); assertFalse(id("new") in here())
        app.library.clearSongs(); assertNull(wait { app.account.sync() })
        assertEquals(emptyList<String>(), here())
        yt.mainSongs.add(0, id("later")); assertNull(wait { app.account.sync() })
        assertEquals(listOf(id("later")), here())
        assertEquals("the main channel heard nothing", main, yt.history.toList())
        assertTrue("and none of it is among your videos", app.library.data.value.videos.none { it.video.id == id("later") })
    }

    @Test fun aSongPlayedInTheAppGoesTheRightWay() {
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        MainScope().launch { app.player.openSong(video("tune")) }
        until("the song went") { yt.mainSongPings.isNotEmpty() }
        MainScope().launch { app.player.open(video("film")) }
        until("the video went") { yt.pings.isNotEmpty() }
        assertEquals(id("tune"), yt.mainSongs[0]); assertFalse(id("tune") in yt.history)
        assertEquals(id("film"), yt.history[0]); assertFalse(id("film") in yt.mainSongs)
        app.player.close()
    }
}
