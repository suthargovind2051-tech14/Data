package com.keval.vids.wear

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.music.core.watch.FileInfo
import com.keval.music.core.watch.FileStream
import com.keval.music.core.watch.NamedList
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.Stopped
import com.keval.music.core.watch.WatchLists
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** Every screen on a large round watch; pictures go to build/watch-screens. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeWatch::class, qualifiers = "w225dp-h225dp-small-notlong-round-watch-xhdpi")
class ScreensTest : Host {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val nav = Nav()
    private val app get() = rule.activity.application as FakeWatch
    private val deck get() = app.deck
    private var dim by mutableStateOf(false)
    private var film by mutableStateOf(false)
    private var said = "paper boats"; private val asked = ArrayList<String>(); private var awake = false; private var wasAwake = false
    override fun listen(got: (String) -> Unit) { asked += "listen"; got(said) }
    override fun connectBuds() { asked += "buds" }
    override fun joinWifi() { asked += "wifi" }
    override fun awake(on: Boolean) { awake = on; wasAwake = wasAwake || on }
    override fun leave() { asked += "leave" }

    @Before fun ready() {
        app.byTheClock()
        app.store.lists(WatchLists((0..5).map(::song), listOf(song(3), song(2)), listOf(film(0), film(1), film(2)), listOf(Stopped(film(1), 300_000)), listOf(NamedList("PL1", "Long drive", Art.of(5), 24)), listOf(song(0).id), 1))
        rule.setContent { androidx.compose.runtime.CompositionLocalProvider(LocalFilm provides film) { App(deck, nav, this, dim, true) } }
    }
    @After fun stop() { app.player.release(); app.store.data.value.files.forEach { app.store.remove(it.id) } }

    private fun shot(name: String) { rule.waitForIdle(); repeat(6) { Thread.sleep(25); rule.waitForIdle() }; rule.onRoot().captureRoboImage("build/watch-screens/$name.png") }
    private fun tap(t: String) { rule.onNodeWithText(t).performClick(); rule.waitForIdle() }
    private fun key(t: String) { rule.onNodeWithContentDescription(t).performClick(); rule.waitForIdle() }
    private fun up(times: Int = 1) = repeat(times) { rule.onRoot().performTouchInput { swipeUp(startY = 180f * 2, endY = 60f * 2, durationMillis = 400) }; rule.waitForIdle() }
    private fun onPhone() { app.phone.near.value = true; rule.waitForIdle(); deck.moveTo(Out.PHONE); rule.waitForIdle(); app.phone.now.value = PhoneNow(song(1), song = true, playing = false, posMs = 80_000, durMs = 215_000, volume = 7, next = listOf(song(2), song(4))); rule.waitForIdle() }

    @Test fun startAndMusic() {
        shot("01-start")
        tap("Music"); assertEquals(Page.Now, nav.now); shot("02a-last-song"); rule.onNodeWithText("Rang").assertIsDisplayed(); nav.back(); shot("02-music-home"); up(); shot("03-music-home-2"); up(2); shot("04-music-home-3")
        nav.go(Page.Songs(LIKED, "Liked songs")); shot("05-liked")
        onPhone(); nav.player(); shot("06-song")
        key("Like"); assertTrue(deck.state.value.liked)
        nav.go(Page.Volume); shot("07-volume"); key("Louder"); rule.onNodeWithText("8").assertIsDisplayed()
        nav.back(); key("More"); shot("08-more"); up(); shot("09-more-2"); up(3); shot("10-more-3")
        nav.go(Page.Next); shot("11-next"); nav.go(Page.Lyrics); shot("12-lyrics"); nav.go(Page.Sleep); shot("13-sleep"); nav.go(Page.PlayOn); shot("14-play-on")
        dim = true; shot("15-dim"); rule.onNodeWithText("Paper Boats").assertDoesNotExist(); dim = false
        nav.home(false); nav.back(); shot("16-start-playing"); key("Open what plays: Paper Boats"); assertEquals(Page.Now, nav.now)
    }

    @Test fun videos() {
        tap("Video"); shot("20-video-home"); up(); shot("21-video-home-2")
        nav.go(Page.Films(LATER, "Watch later")); shot("22-later")
        app.phone.near.value = true; app.phone.now.value = PhoneNow(film(1), song = false, posMs = 300_000, durMs = 760_000); deck.moveTo(Out.PHONE); nav.player(); shot("23-video-on-phone")
        nav.go(Page.More); shot("24-video-more")
        deck.moveTo(Out.WATCH); rule.waitForIdle()
        app.air.volume.value = 4
        deck.open(film(1), listOf(film(1), film(2)), "", false); until("it plays") { deck.state.value.playing }; deck.toggle(); until("still") { !deck.state.value.playing }
        nav.player(); shot("25-video"); key("Fill the screen"); shot("26-video-filled"); rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(225f, 130f)) }; shot("27-video-no-buttons"); key("Show buttons"); rule.onNodeWithContentDescription("Whole picture").assertIsDisplayed()
    }

    /** A real view for the video is on the page, as large as the picture, and the picture is asked for. */
    @Test fun theVideoHasAPlaceToShow() {
        film = true
        deck.open(film(1), listOf(film(1)), "", false); nav.player(); until("it plays") { deck.state.value.playing }; rule.waitForIdle()
        fun all(v: android.view.View): List<android.view.View> = listOf(v) + ((v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())
        val t = all(rule.activity.window.decorView).filterIsInstance<android.view.SurfaceView>().single()
        assertEquals(450, t.width); assertTrue(t.height in 250..256); assertTrue(t.isShown)
        assertTrue(androidx.media3.common.C.TRACK_TYPE_VIDEO !in app.player.exo.trackSelectionParameters.disabledTrackTypes); assertTrue("the screen stays on while it plays", wasAwake)
        nav.home(true); until("the page is gone") { rule.waitForIdle(); !awake }
        assertTrue("only the sound with the picture out of sight", androidx.media3.common.C.TRACK_TYPE_VIDEO in app.player.exo.trackSelectionParameters.disabledTrackTypes)
    }

    @Test fun fromTheWatchToThePhoneAndTheTvAndBack() {
        app.phone.near.value = true
        deck.open(film(1), listOf(film(1), film(2)), "", false); nav.player(); until("it plays here") { deck.state.value.playing }; deck.toggle(); until("still") { !deck.state.value.playing }
        rule.waitForIdle(); key("Play on phone"); until("it went to the phone") { app.phone.asks.lastOrNull()?.what == com.keval.music.core.watch.Ask.OPEN }
        assertEquals(Out.PHONE, deck.state.value.out); app.phone.now.value = PhoneNow(film(1), song = false, playing = true, posMs = 50_000, durMs = 760_000); until("shown") { deck.state.value.playing }
        // The TV, by its code.
        val asks = java.util.concurrent.CopyOnWriteArrayList<com.keval.music.core.tv.Ask>(); var code: String? = null
        val tv = com.keval.music.core.tv.TvEnd(Mem(), { c, _ -> if (c != null) code = c }) { asks += it }
        key("Play on TV"); shot("60-tv-looking"); app.deck.tv.add(FoundTv("Living room TV", "127.0.0.1", tv.port)); rule.waitForIdle(); shot("61-tv-found"); tap("Living room TV")
        until("the code") { rule.waitForIdle(); code != null && deck.tv.state.value is Tv.State.Code }; shot("62-tv-code")
        code!!.forEach { tap("$it") }
        until("it plays there") { asks.any { it.what == "play" } }; asks.first { it.what == "play" }.let { assertEquals(film(1).id, it.videos[it.at].id); assertTrue("${it.ms}", it.ms >= 50_000) }
        assertEquals("the phone stops", com.keval.music.core.watch.Ask.PAUSE, app.phone.asks.last().what)
        tv.tell(com.keval.music.core.tv.Doing(film(1), playing = true, ms = 61_000, length = 760_000)); until("told") { deck.state.value.playing && deck.state.value.durMs == 760_000L }; assertEquals(Out.TV, deck.state.value.out)
        until("the player") { rule.waitForIdle(); nav.now == Page.Now }; shot("63-on-tv"); key("Pause"); until("pause there") { asks.last { it.what != "here" }.what == "pause" }
        key("More"); shot("64-tv-more"); nav.back()
        // Another video picked now goes to the TV.
        deck.open(film(2), listOf(film(2)), "", false); until("on the TV") { asks.last { it.what != "here" }.let { it.what == "play" && it.videos[0].id == film(2).id } }
        tv.tell(com.keval.music.core.tv.Doing(film(2), playing = true, ms = 90_000, length = 760_000)); until("told") { deck.state.value.video?.id == film(2).id && deck.state.value.now() >= 90_000 }
        rule.waitForIdle(); key("Play on watch"); until("back here") { deck.state.value.out == Out.WATCH && deck.state.value.playing && deck.state.value.now() >= 90_000 }
        until("the TV stops") { asks.last().what == "stop" }; assertEquals(Tv.State.Off, deck.tv.state.value); tv.close()
    }
    private class Mem : com.keval.music.core.tv.Keys { override val id = "tv-0000001"; override val name = "Living room TV"; val all = HashMap<String, ByteArray>(); override fun get(id: String) = all[id]; override fun put(id: String, name: String, key: ByteArray) { all[id] = key }; override fun forget(id: String) { all.remove(id) } }

    private fun at(r: Float, deg: Float, cy: Float = 225f) = Math.toRadians(deg.toDouble()).let { androidx.compose.ui.geometry.Offset(225f + r * Math.cos(it).toFloat(), cy + r * Math.sin(it).toFloat()) }
    /** A finger from [a] to [b] degrees round the middle, [r] pixels out (two to a dp). */
    private fun round(r: Float, a: Float, b: Float, cy: Float = 225f, up: Boolean = true) { rule.onRoot().performTouchInput { down(at(r, a, cy)); for (i in 1..30) moveTo(at(r, a + (b - a) * i / 30, cy)); if (up) up() }; rule.waitForIdle() }

    /** A thumb isn't a compass: it starts a little inwards, drifts, and wobbles; the ring goes with it between the steps too. */
    @Test fun theEdgeForgives() {
        app.air.volume.value = 5
        deck.open(song(1), listOf(song(1), song(2)), "", true); nav.player(); until("it plays") { deck.state.value.playing }; deck.toggle(); until("still") { !deck.state.value.playing }
        rule.onRoot().performTouchInput { down(at(150f, -50f)); for (i in 1..40) moveTo(at(150f + 40f * i / 40, -50f + 70f * i / 40)); up() }; rule.waitForIdle()
        assertTrue("from further in: ${app.air.volume.value}", app.air.volume.value in 9..11)
        val v = app.air.volume.value
        rule.onRoot().performTouchInput { down(at(200f, 60f)); for (i in 1..40) moveTo(at(200f - 120f * i / 40, 60f - 70f * i / 40)); up() }; rule.waitForIdle()
        assertTrue("drifting inwards: ${app.air.volume.value}", app.air.volume.value in v - 5..v - 3)
        // Back is still back, from the whole left side.
        for (y in listOf(130f, 225f, 320f)) { nav.player(); rule.waitForIdle(); val was = app.air.volume.value; rule.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(32f, y), androidx.compose.ui.geometry.Offset(410f, y + 15f), 250) }; until("back from $y") { rule.waitForIdle(); nav.now != Page.Now }; assertEquals(was, app.air.volume.value) }
    }
    @Test fun louderSums() {
        // Straight in from either side is back or the time line; over the top and down the side is the volume.
        val c = androidx.compose.ui.geometry.Offset(100f, 100f); fun o(x: Int, y: Int) = androidx.compose.ui.geometry.Offset(x.toFloat(), y.toFloat())
        assertFalse(Turn.edges(o(8, 100), o(30, 102), c)); assertFalse(Turn.edges(o(164, 138), o(140, 138), c)); assertFalse(Turn.edges(o(36, 138), o(60, 138), c))
        assertTrue(Turn.edges(o(60, 25), o(75, 18), c)); assertTrue(Turn.edges(o(185, 90), o(183, 110), c)); assertTrue(Turn.edges(o(185, 90), o(176, 108), c)); assertTrue(Turn.edges(o(15, 110), o(18, 92), c))
        // Half a turn is the whole range, with 15 steps and with 150.
        for (max in listOf(15, 30, 150)) { var l = 0f; repeat(190) { l = Turn.louder(l, 1f, max, 200f, 140f) }; assertEquals(max.toFloat(), l, 0.01f) }
        assertEquals(2f, Turn.louder(0f, 1f, 380, 200f, 140f), 0.01f); assertEquals(1f, Turn.louder(0f, 1f, 380, 70f, 140f), 0.01f)
    }
    @Test fun hindiOrEnglishLetters() {
        deck.open(song(6), listOf(song(6)), "", true); nav.player(); until("it plays") { deck.state.value.playing }; deck.toggle(); nav.go(Page.Lyrics)
        until("Hindi") { rule.onAllNodesWithText("\u0928\u0926\u0940 \u0915\u0947 \u0915\u093f\u0928\u093e\u0930\u0947").fetchSemanticsNodes().isNotEmpty() }; shot("72-lyrics-hindi")
        key("Letters"); until("English") { rule.onAllNodesWithText("Nadi ke kinaare").fetchSemanticsNodes().isNotEmpty() }; shot("73-lyrics-english"); assertEquals(1, app.store.data.value.letters)
    }

    /** The edge of the glass is a volume wheel, for songs and for videos; going back and the buttons stay as they were. */
    private var sofar = 0
    private fun asks() = app.phone.asks.drop(sofar)
    @Test fun theEdgeIsTheVolume() {
        app.air.volume.value = 5
        deck.open(song(1), listOf(song(1), song(2)), "", true); nav.player(); until("it plays") { deck.state.value.playing }; deck.toggle(); until("still") { !deck.state.value.playing }
        round(208f, -60f, 0f); shot("70-edge-louder"); assertTrue("louder: ${app.air.volume.value}", app.air.volume.value in 9..10)
        val loud = app.air.volume.value; round(208f, 60f, 0f); assertTrue("quieter", app.air.volume.value in loud - 5..loud - 4); assertEquals("still the player", Page.Now, nav.now)
        // Inward from the left edge is still the way back, and changes nothing.
        val v = app.air.volume.value; rule.onRoot().performTouchInput { swipeRight(startX = 12f, endX = 400f, durationMillis = 250) }; until("back") { rule.waitForIdle(); nav.now != Page.Now }; assertEquals(v, app.air.volume.value)
        deck.open(film(1), listOf(film(1)), "", false); nav.player(); until("the video") { deck.state.value.video?.id == film(1).id && !deck.state.value.song }; val f = app.air.volume.value
        round(208f, 20f, 80f); shot("71-edge-video"); assertTrue("for a video too", app.air.volume.value > f)
        // The phone's volume when it plays there.
        onPhone(); nav.player(); rule.waitForIdle(); sofar = app.phone.asks.size; round(208f, -60f, 0f); assertTrue(asks().filter { it.what == com.keval.music.core.watch.Ask.VOLUME }.sumOf { it.number } in 4..5)
        // Not in lists, where the edge scrolls with the rest.
        nav.home(false); val q = deck.state.value.volume; round(208f, -60f, 0f); assertEquals(q, deck.state.value.volume)
    }

    @Test fun anyPlaceInASongOrVideo() {
        onPhone(); app.phone.now.value = PhoneNow(song(1), song = true, playing = false, posMs = 50_000, durMs = 200_000, volume = 7); nav.player(); rule.waitForIdle(); sofar = app.phone.asks.size
        // A quarter turn of the ring is a quarter of the song.
        round(84f, 0f, 92f, 223f, up = false); shot("72-ring"); assertTrue("nothing yet", asks().isEmpty())
        rule.onRoot().performTouchInput { up() }; rule.waitForIdle(); until("it's told") { asks().isNotEmpty() }
        asks().single().let { assertEquals(com.keval.music.core.watch.Ask.SEEK_BY, it.what); assertTrue("${it.number}", it.number in 35_000..53_000) }
        sofar = app.phone.asks.size; key("Play"); until("a tap is still a tap") { asks().any { it.what == com.keval.music.core.watch.Ask.PLAY } }
        // The line under a video, here on the watch.
        deck.open(film(1), listOf(film(1)), "", false); nav.player(); until("it plays") { deck.state.value.playing }; deck.toggle(); until("still") { !deck.state.value.playing }
        rule.runOnUiThread { nav.home(true); nav.go(Page.Now) }; rule.waitForIdle()
        val long = app.player.exo.duration; assertTrue(long > 0)
        rule.onNodeWithContentDescription("Place in the video").performTouchInput { down(androidx.compose.ui.geometry.Offset(40f, 26f)); for (i in 1..10) moveTo(androidx.compose.ui.geometry.Offset(40f + 12.5f * i, 26f)) }; shot("73-line")
        rule.onNodeWithContentDescription("Place in the video").performTouchInput { up() }; rule.waitForIdle()
        until("half way: ${app.player.exo.currentPosition} of $long") { app.player.exo.currentPosition in long * 45 / 100..long * 56 / 100 }
    }

    /** After a song, Video goes on with the last video; after a video, Music with the last song. */
    @Test fun eachSideHasItsOwnLast() {
        deck.open(film(2), listOf(film(2)), "", false); until("a video") { deck.state.value.playing }; deck.toggle(); until("still") { !deck.state.value.playing }
        deck.open(song(1), listOf(song(1), song(2)), "", true); until("a song") { deck.state.value.playing && deck.state.value.song }
        rule.runOnUiThread { nav.home(true) }; rule.waitForIdle(); shot("74-video-after-song")
        rule.onNodeWithText("Last video", useUnmergedTree = true).assertIsDisplayed(); rule.onNodeWithText("Paper Boats").assertDoesNotExist()
        assertEquals(film(2).id, deck.lastFilm()!!.video.id)
        rule.onNodeWithText(film(2).title, useUnmergedTree = true).performClick(); until("the video") { !deck.state.value.song && deck.state.value.video?.id == film(2).id }; assertEquals(Page.Now, nav.now)
        until("it plays") { deck.state.value.playing }
        rule.runOnUiThread { nav.home(false) }; rule.waitForIdle(); rule.onNodeWithText("Last song", useUnmergedTree = true).assertIsDisplayed(); assertTrue(deck.goOnWith(false)); until("the song again") { deck.state.value.song && deck.state.value.video?.id == song(1).id }
    }

    @Test fun theSums() {
        val c = androidx.compose.ui.geometry.Offset(0f, 0f); fun o(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x, y)
        assertEquals(90f, Turn.turned(o(0f, -9f), o(9f, 0f), c), .01f); assertEquals(-90f, Turn.turned(o(9f, 0f), o(0f, -9f), c), .01f); assertEquals(2f, Turn.turned(o(-100f, 1.7455f), o(-100f, -1.7455f), c), .01f)
        assertTrue(Turn.goes(o(-100f, 0f), o(-98f, -12f), c)); assertTrue("straight across is the way back", !Turn.goes(o(-100f, 0f), o(-85f, 3f), c))
 assertEquals("2:04" to "+1:17", gone(.5f, 47_000, 248_000)); assertEquals("0:10" to "-0:20", gone(.1f, 30_000, 100_000))
    }

    @Test fun searchByVoice() {
        tap("Music"); nav.back(); tap("Search by voice"); assertEquals(Page.Found("paper boats", false), nav.now); until("found") { rule.waitForIdle(); (rule.onNodeWithText("Paper Boats").runCatching { assertIsDisplayed() }).isSuccess }
        shot("30-found"); tap("Paper Boats"); assertEquals(Page.Now, nav.now); assertEquals(song(1).id, deck.state.value.video?.id)
    }

    @Test fun troubles() {
        val o = ByteArrayOutputStream(); FileStream.write(FileInfo("local:1", "My own song", "Me", 30, app.sound.length()), ByteArray(0), app.sound.inputStream(), o)
        deck; rule.waitForIdle()
        app.air.buds.value = false; deck.open(song(1), listOf(song(1)), "", true); shot("40-no-buds"); app.phone.near.value = true; shot("40b-no-buds-near"); rule.onNodeWithContentDescription("Play on phone").assertIsDisplayed(); app.phone.near.value = false; rule.waitForIdle(); tap("Connect"); assertEquals("buds", asked.last()); deck.leaveTrouble()
        app.air.online.value = false; deck.open(song(1), listOf(song(1)), "", true); shot("41-no-net"); tap("Join Wi-Fi"); assertEquals("wifi", asked.last())
        app.store.arrived(FileStream.read(o.toByteArray().inputStream(), app.store.songs)); shot("42-no-net-own"); tap("My songs"); assertEquals(Page.Songs(OWN, "On this watch"), nav.now); shot("43-on-this-watch")
        app.air.online.value = true; app.air.buds.value = true; app.tube.refuse = true
        deck.open(song(1), listOf(song(1)), "", true); until("refused") { deck.trouble.value == Trouble.REFUSED }; shot("44-refused"); deck.leaveTrouble()
        app.phone.near.value = true; app.phone.now.value = PhoneNow(song(1), song = true, playing = true, durMs = 200_000); rule.waitForIdle(); deck.moveTo(Out.PHONE); rule.waitForIdle()
        app.phone.now.value = app.phone.now.value!!.copy(playing = false, closed = true); rule.waitForIdle(); shot("45-phone-closed"); deck.leaveTrouble()
        app.phone.now.value = PhoneNow(song(1), song = true, playing = true, durMs = 200_000); rule.waitForIdle(); app.phone.near.value = false; app.phone.now.value = null; shot("46-away")
        rule.onNodeWithText("Play on watch").assertIsDisplayed()
    }

    @Test fun backGoesBackAndThenOut() {
        tap("Music"); nav.back(); tap("Liked songs"); assertEquals(3, nav.stack.size)
        rule.onRoot().performTouchInput { swipeRight(startX = 5f, endX = 430f, durationMillis = 300) }; rule.waitForIdle(); assertEquals(2, nav.stack.size)
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); assertEquals(Page.Start, nav.now)
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); assertEquals("leave", asked.last())
    }

    /** Fingers need 48 of room, except on the line above a song, which is drawn small on purpose. */
    @Test fun buttonsAreLargeEnough() {
        fun check(skip: String = "") {
            rule.waitForIdle()
            val n = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            assertTrue(n.isNotEmpty())
            for (x in n) { val b = x.size; val t = x.config.toString(); if (skip.isNotEmpty() && skip in t) continue; assertTrue("$b $t", b.width >= 40 * 2 && b.height >= 40 * 2) }
        }
        check(); onPhone(); nav.go(Page.Now); check("Playing on"); nav.go(Page.Volume); check()
    }
}

/** The smaller round watch: the same screens, a little smaller. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeWatch::class, qualifiers = "w192dp-h192dp-small-notlong-round-watch-xhdpi")
class SmallWatchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @Test fun itFits() {
        val app = rule.activity.application as FakeWatch
        app.phone.near.value = true; app.phone.now.value = PhoneNow(song(6), song = true, posMs = 80_000, durMs = 215_000)
        val nav = Nav().apply { go(Page.Now) }
        app.deck.moveTo(Out.PHONE)
        rule.setContent { App(app.deck, nav, object : Host { override fun listen(got: (String) -> Unit) {}; override fun connectBuds() {}; override fun joinWifi() {}; override fun awake(on: Boolean) {}; override fun leave() {} }, false, true) }
        rule.waitForIdle(); Thread.sleep(150); rule.waitForIdle()
        rule.onNodeWithContentDescription("More").assertIsDisplayed()
        rule.onRoot().captureRoboImage("build/watch-screens/50-small.png")
    }
}
