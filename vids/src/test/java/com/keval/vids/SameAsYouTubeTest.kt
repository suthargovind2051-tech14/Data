package com.keval.vids

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.SearchFilter
import com.keval.vids.data.Feeds
import com.keval.vids.data.country
import com.keval.vids.player.WatchTime
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Suggestions, search, Mixes, what plays next and what YouTube learns: the same as YouTube's own. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class SameAsYouTubeTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val yt get() = app.youTube
    private val player get() = app.player

    @Before fun ready() = shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
    @After fun stop() = player.close()

    private fun signIn() {
        app.signIn()
        until("first sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking { withContext(Dispatchers.IO) { block() } }

    @Test fun homeKeepsMixesInTheirPlace() {
        yt.mixes = true; signIn()
        val home = io { app.feeds.home(Feeds.ALL) }
        assertEquals("", home.note)
        assertEquals(listOf("V", "V", "P", "V"), home.items.take(4).map { it::class.simpleName })
        val mix = (home.items[2] as Hit.P).playlist
        assertTrue(mix.mix); assertEquals("mixhome____", mix.first); assertEquals("Coke Studio and more", mix.by)
        val car = app.videoMenus.children("home").filter { it.group == "Suggested for you" }
        assertEquals("the car too", "Mix - Evening drive", car[2].title)
        val songs = app.videoMenus.children(car[2].id)
        assertEquals("mixhome____", songs[0].video?.id)
        until("a Mix has no end") { app.videoMenus.children(car[2].id).size >= 50 }
    }

    @Test fun aListThatIsntYouTubesSaysSoAndOneThatIsDoesNot() {
        assertEquals("signed out nothing claims to be yours", "", io { app.feeds.home(Feeds.ALL) }.note)
        signIn()
        yt.broken += "FEwhat"
        assertEquals("YouTube didn't answer for your account, so these are general picks.", io { app.feeds.home(Feeds.ALL) }.note)
        yt.broken += "FEsub"
        assertEquals("YouTube didn't answer for your account, so this list is put together from your channels.", io { app.feeds.subscriptions() }.note)
        assertEquals("General picks, not from your account", app.videoMenus.children("home").last { it.playable }.group)
        yt.broken.clear()
        assertEquals("", io { app.feeds.home(Feeds.ALL) }.note)
        yt.ended = true
        assertEquals("Your YouTube sign-in ended, so these are general picks.", io { app.feeds.home(Feeds.ALL) }.note)
    }

    @Test fun searchIsYoursWhenSignedIn() {
        assertEquals("chai result 1", io { app.feeds.search("chai") }.items[0].v.title)
        assertTrue("signed out, YouTube isn't asked as anyone", yt.searched.isEmpty())
        signIn()
        val f = io { app.feeds.search("chai") }
        assertEquals(listOf("C", "V", "V", "P", "V"), f.items.take(5).map { it::class.simpleName })
        assertEquals("Yours 21", io { f.more() }.items[0].v.title)
        io { app.feeds.search("chai", SearchFilter.PLAYLISTS) }
        assertEquals("chai EgIQAw%3D%3D", yt.searched.last())
        assertTrue(app.videoMenus.search("dal").any { it.title == "Yours 1" })
        yt.broken += "/search"
        val general = io { app.feeds.search("chai") }
        assertEquals("chai result 1", general.items[0].v.title)
        assertEquals("YouTube didn't answer for your account, so these results are general ones.", general.note)
        yt.broken.clear(); val asked = yt.searched.size
        app.settings.ytHistory.value = false
        assertTrue(io { app.feeds.search("private") }.note.contains("Add to YouTube history is off"))
        assertEquals("nothing goes into your search history", asked, yt.searched.size)
        app.settings.ytHistory.value = true
    }

    @Test fun autoplayIsYouTubesPickEvenOutsideTheList() {
        signIn(); yt.pick = "theirpick__"
        player.open(video("start"))
        until("your suggestions") { player.upNext.value.autoplay != null }
        assertEquals("theirpick__", player.upNext.value.next()?.id)
        player.next()
        until("it plays") { player.video.value?.id == "theirpick__" }
    }

    @Test fun everyonesSuggestionsNeverStandInWhileYoursAreComing() {
        signIn(); yt.slow = 700
        player.open(video("start"))
        until("the video") { player.watch.value != null }
        assertTrue("still asking", player.side.value.loading)
        assertTrue(player.side.value.items.isEmpty())
        // Pressed before YouTube said what follows: it waits for YouTube's pick.
        player.next()
        assertEquals("start______", player.video.value?.id)
        until("YouTube's pick") { player.video.value?.id == "mine13_____" }
        yt.slow = 0
    }

    @Test fun whenYouTubeDoesNotAnswerGeneralOnesSaySo() {
        signIn(); yt.broken += "/next"
        player.open(video("start"))
        until("general ones") { player.side.value.items.isNotEmpty() }
        assertEquals("Everyone's next 1", player.side.value.items[0].v.title)
        assertEquals("YouTube didn't answer for your account, so these are general picks.", player.side.value.note)
        yt.broken.clear()
        player.reloadSide()
        until("yours") { !player.side.value.loading && player.side.value.note.isEmpty() }
        assertEquals("Picked for you 1", player.side.value.items[0].v.title)
    }

    @Test fun aMixPlaysOnWithoutEnd() {
        yt.mixes = true; signIn()
        player.open(video("start"))
        until("your suggestions") { !player.side.value.loading }
        val mix = (player.side.value.items[1] as Hit.P).playlist
        player.openMix(mix)
        assertEquals("plays at once", "mixbeside__", player.video.value?.id)
        until("its songs") { player.upNext.value.left.size == 8 }
        assertEquals("Mix - Evening drive", player.upNext.value.title)
        repeat(12) { i ->
            player.next()
            until("song ${i + 1}") { player.video.value?.id == "mixsong${i + 1}".padEnd(11, '_') && player.upNext.value.left.size > 5 }
        }
        // Something picked beside it leaves the Mix.
        player.open(video("else"))
        assertEquals("", player.upNext.value.title)
    }

    @Test fun onlyWhatYouSawIsTold() {
        signIn(); yt.tracking = true
        val p = FakePlayer()
        val time = WatchTime(p.player, app.account)
        time.begin(video("w", sec = 600), 30_000)
        p.at(30_000); p.play(true)
        p.at(42_000); time.tick()                      // 30 to 42
        p.at(50_000); p.jump(50_000, 300_000)          // 42 to 50, then a jump
        p.at(305_000); p.play(false)                   // 300 to 305
        p.at(305_000); time.end()
        until("told") { yt.pings.any { it.queryParameter("et") == "305.000" } }
        assertEquals("/api/stats/playback", yt.pings[0].encodedPath)
        // The first two stretches follow each other, so they may go as one.
        val told = yt.pings.drop(1).map { it.queryParameter("st")!!.toDouble() to it.queryParameter("et")!!.toDouble() }
        assertEquals(25.0, told.sumOf { it.second - it.first }, 0.01)
        assertEquals(30.0, told.first().first, 0.01); assertEquals(300.0 to 305.0, told.last())
        val sent = yt.pings.size
        assertEquals("600", yt.pings[1].queryParameter("len"))
        app.settings.ytHistory.value = false
        time.begin(video("w2"), 0); p.play(true); p.at(20_000); time.end()
        Thread.sleep(300)
        assertEquals("switched off, nothing is told", sent, yt.pings.size)
        app.settings.ytHistory.value = true
    }

    @Test fun theCountryIsWhereYouAre() {
        val zone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        assertEquals("a car screen left in American English is still in India", "IN", country(app))
        java.util.TimeZone.setDefault(zone)
    }
}

/** A player that is wherever the test says. */
class FakePlayer {
    private var position = 0L
    private var playing = false
    private val listeners = ArrayList<Player.Listener>()
    val player: Player = java.lang.reflect.Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, m, args ->
        when (m.name) {
            "addListener" -> { listeners += args[0] as Player.Listener; null }
            "getCurrentPosition" -> position
            "isPlaying" -> playing
            else -> throw UnsupportedOperationException(m.name)
        }
    } as Player
    fun at(ms: Long) { position = ms }
    fun play(on: Boolean) { playing = on; listeners.forEach { it.onIsPlayingChanged(on) } }
    fun jump(from: Long, to: Long) {
        fun info(ms: Long) = Player.PositionInfo(null, 0, null, null, 0, ms, ms, -1, -1)
        position = to
        listeners.forEach { it.onPositionDiscontinuity(info(from), info(to), Player.DISCONTINUITY_REASON_SEEK) }
    }
}
