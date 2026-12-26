package com.keval.vids

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Reached
import com.keval.music.core.yt.WebProfile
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

/** Songs go to YouTube Music, on your own account or a channel of theirs, and are never told to YouTube as videos. */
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
    private fun channels(): List<WebProfile> { var l = emptyList<WebProfile>(); assertNull(wait { l = app.account.channels() }); return l }
    private fun choose() = assertNull(wait { side.choose(channels().first { !it.main }) })
    private fun play(name: String, song: Boolean) {
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video(name), 0, song = song); p.play(true); p.at(40_000); time.end()
    }
    private fun sent() = wait { side.send(); app.account.send() }

    @Test fun yourChannelsAreListedWithTheMainOneKnown() {
        val (main, mine) = channels()
        assertTrue(main.main); assertTrue(main.selected)
        assertTrue("the way back to it", main.signIn.startsWith("https://www.youtube.com/signin?"))
        assertEquals(listOf("My Music", "@mymusic", PAGE), listOf(mine.name, mine.handle, mine.pageId))
        assertTrue("the main one can't be taken for songs", wait { side.choose(main) } != null)
        assertNull(side.state.value.channel)
    }

    private fun nowhere() { app.runOnMain { side.send(com.keval.vids.data.MusicTo.NOWHERE) } }
    private fun FakeApp.runOnMain(work: () -> Unit) { work(); until("quiet") { true } }

    /** The usual way: your own account, as YouTube Music's app does it. */
    @Test fun songsGoToYourOwnYouTubeMusic() {
        val videos = yt.history.toList()
        assertEquals(com.keval.vids.data.MusicTo.MAIN, side.state.value.to); assertNull(side.state.value.channel)
        play("song", song = true)
        until("the song went") { yt.mainSongPings.size == 2 }
        assertTrue(yt.mainSongPings.all { it.queryParameter("c") == "WEB_REMIX" })
        assertEquals(listOf(id("song")), yt.mainSongs.toList())
        assertEquals("never told as a video", 0, yt.pings.size); assertEquals(videos, yt.history.toList()); assertEquals(0, yt.songPings.size)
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
        assertEquals(0, yt.pings.size + yt.songPings.size + yt.mainSongPings.size)
        assertEquals("asked once, as YouTube Music", 1, yt.asked.count { it.contains("/player") && it.endsWith(id("song")) })
    }

    /** From 1.0.119 with a channel for songs: they go to your own account now, and the channel's likes can come along. */
    @Test fun anOlderVersionsChannelIsLeft() {
        app.getSharedPreferences("music_channel", 0).edit().clear().putString("page", PAGE).putString("name", "My Music").putBoolean("proved", true).commit()
        yt.songLikes.add(id("there"))
        val s = com.keval.vids.data.MusicSide(app, app.library, app.http, "IN", { "SID=abc; SAPISID=sap; __Secure-3PSID=x" }, MainScope(), { true }, { true }, { yt.history.toList() }, {})
        assertEquals(com.keval.vids.data.MusicTo.MAIN, s.state.value.to); assertNull(s.state.value.channel)
        assertFalse("tried again there", s.state.value.proved); assertEquals("My Music", s.state.value.before)
        assertNull(wait { s.copyLikes(s.before()!!) })
        until("they came along") { yt.mainLikedSongs[0] == id("there") }
    }

    @Test fun homeKeepsToVideos() {
        app.library.played(video("tune", channel = "Atif Aslam, Shreya Ghoshal"))
        val a = app.library.data.value.apart
        listOf("Shreya Ghoshal", "Atif Aslam Official", "ShreyaGhoshalVEVO", "ColdplayVEVO", "Someone - Topic").forEach { assertTrue(it, a.offHome(video("x", channel = it))) }
        listOf("Slow Trains", "Shreya's Kitchen", "Wild Hours").forEach { assertFalse(it, a.offHome(video("x", channel = it))) }
        app.library.watched(video("live"), song = false)
        assertFalse("opened as a video", app.library.data.value.apart.offHome(video("live", channel = "Shreya Ghoshal")))
    }

    @Test fun nowhereMeansNobodyIsTold() {
        nowhere()
        val before = yt.history.toList()
        play("song", song = true); sent()
        assertEquals(0, yt.pings.size); assertEquals(0, yt.songPings.size); assertEquals(0, yt.mainSongPings.size)
        assertEquals(before, yt.history.toList())
        play("clip", song = false)
        until("the video went") { yt.pings.size == 2 }
    }

    @Test fun songsGoToTheMusicChannelAndVideosToTheMainOne() {
        choose()
        play("song", song = true)
        until("the song went") { yt.songPings.size == 2 }
        assertEquals(listOf(id("song")), yt.songHistory.toList())
        assertFalse(id("song") in yt.history)
        play("clip", song = false)
        until("the video went") { yt.pings.size == 2 }
        assertEquals(id("clip"), yt.history[0])
        assertFalse(id("clip") in yt.songHistory)
        // Followed until it's seen in the right place; then the rest goes without waiting.
        assertFalse(side.state.value.proved)
        play("second", song = true); sent()
        assertEquals("one at a time until then", listOf(id("song")), yt.songHistory.toList())
        assertNull(wait { side.look() })
        until("proved") { side.state.value.proved && yt.songHistory.size == 2 }
        assertEquals(Reached.LISTED, side.outbox.data.seen.first().state)
        assertFalse(id("second") in yt.history)
    }

    @Test fun aSongInTheVideoHistoryStopsEverything() {
        yt.mixesUp = true
        choose()
        play("song", song = true)
        until("sent") { yt.songPings.size == 2 }
        assertNull(wait { side.look() })
        assertTrue(side.state.value.stopped)
        play("another", song = true); sent()
        assertEquals("nothing more is sent", 2, yt.songPings.size)
        assertFalse(id("another") in yt.history)
    }

    @Test fun aChannelYouTubeDoesntSwitchToIsNotUsed() {
        yt.deaf = true; nowhere()
        val e = wait { side.choose(channels().first { !it.main }) }
        assertEquals("YouTube didn't switch to that channel, so nothing was changed.", e?.message)
        assertNull(side.state.value.channel)
        play("song", song = true); sent()
        assertEquals(0, yt.songPings.size)
    }

    /** Before there's a channel for songs, a liked song stays in the app; choosing one takes it along. */
    @Test fun likesFromBeforeStayHereAndComeAlong() {
        nowhere()
        val main = yt.liked.toList()
        app.library.toggleLiked(video("early1"), song = true)
        app.library.toggleLiked(video("early2"), song = true)
        app.library.toggleLiked(video("gone"), song = true); app.library.toggleLiked(video("gone"), song = true)
        assertNull(wait { app.account.sync() })
        assertEquals("nothing on the main channel", main, yt.liked.toList())
        assertTrue(yt.changes.isEmpty())
        assertEquals("they show among Liked songs", listOf(id("early2"), id("early1")), app.songs.open(com.keval.music.core.vids.MusicCatalog.LIKED).shelves.flatMap { it.songs }.map { it.id }.take(2))
        choose()
        until("they came along") { yt.songLikes.toList() == listOf(id("early2"), id("early1")) }
        assertEquals(main, yt.liked.toList())
        until("kept here") { app.library.data.value.likedSongs.map { it.id }.toSet() == setOf(id("early1"), id("early2")) }
    }

    @Test fun likesOfSongsGoThereAndAreKept() {
        choose()
        app.library.toggleLiked(video("tune"), song = true)
        until("liked there") { yt.songLikes.contains(id("tune")) }
        assertFalse(yt.liked.contains(id("tune")))
        assertTrue(app.library.data.value.likes(id("tune")))
        assertFalse("not among Liked videos", app.library.isLiked(id("tune")))
        app.library.toggleLiked(video("film"), song = false)
        until("the video's on the main one") { yt.liked.contains(id("film")) }
        assertFalse(yt.songLikes.contains(id("film")))
        assertNull(wait { app.account.sync() })
        assertTrue("a sync keeps both", app.library.data.value.likes(id("tune")) && app.library.isLiked(id("film")))
        app.library.toggleLiked(video("tune"), song = true)
        until("taken back there") { !yt.songLikes.contains(id("tune")) }
        // Asked for in Settings: what you liked before comes along, and stays where it was.
        app.account.copyLikes()
        until("copied") { yt.songLikes.toList() == (1..3).map { id("old$it") } }
        assertEquals(3, yt.mainLikedSongs.size)
    }

    @Test fun offlineSongsWaitAndSigningOutForgetsThem() {
        choose()
        yt.offline = true
        play("song", song = true); sent()
        assertEquals(1, side.outbox.data.seen.size)
        yt.offline = false
        sent()
        until("sent later") { yt.songHistory.contains(id("song")) }
        assertFalse(id("song") in yt.history)
        app.account.signOut()
        assertNull(side.state.value.channel); assertFalse(side.on)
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
        yt.songHistory.addAll(listOf("app3", "app2", "app1").map(::id))
        choose()
        assertNull(wait { app.account.sync() })
        until("they came in") { here().size == 4 }
        assertEquals(listOf("app3", "app2", "app1").map(::id), here() - id("mine"))
        // Played there again, and something new: the order follows; a song's own names here stay.
        yt.songHistory.remove(id("app1")); yt.songHistory.addAll(0, listOf(id("new"), id("app1"), id("mine")))
        assertNull(wait { app.account.sync() })
        assertEquals(listOf("new", "app1", "mine", "app3", "app2").map(::id), here())
        assertEquals("My own title", app.library.data.value.songs[2].title)
        // Played here a moment ago: on top, though YouTube Music's list is older.
        app.library.played(video("app2")); play("app2", song = true)
        yt.songHistory.removeAll { it == id("app2") }; yt.songHistory.add(id("app2"))
        assertNull(wait { app.account.sync() })
        assertEquals(id("app2"), here()[0])
        // Cleared or removed here: it doesn't come back until it's played again.
        app.library.removeHistory(id("new")); assertNull(wait { app.account.sync() }); assertFalse(id("new") in here())
        app.library.clearSongs(); assertNull(wait { app.account.sync() })
        assertEquals(emptyList<String>(), here())
        yt.songHistory.add(0, id("later")); assertNull(wait { app.account.sync() })
        assertEquals(listOf(id("later")), here())
        assertEquals("the main channel heard nothing", main, yt.history.toList())
        assertTrue("and none of it is among your videos", app.library.data.value.videos.none { it.video.id == id("later") })
    }

    @Test fun aSongPlayedInTheAppGoesTheRightWay() {
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        choose()
        MainScope().launch { app.player.openSong(video("tune")) }
        until("the song went") { yt.songPings.isNotEmpty() }
        MainScope().launch { app.player.open(video("film")) }
        until("the video went") { yt.pings.isNotEmpty() }
        assertEquals(id("tune"), yt.songHistory[0]); assertFalse(id("tune") in yt.history)
        assertEquals(id("film"), yt.history[0]); assertFalse(id("film") in yt.songHistory)
        app.player.close()
    }
}
