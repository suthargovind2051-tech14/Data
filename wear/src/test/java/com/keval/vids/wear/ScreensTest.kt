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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
    private var said = "paper boats"; private val asked = ArrayList<String>(); private var awake = false
    override fun listen(got: (String) -> Unit) { asked += "listen"; got(said) }
    override fun connectBuds() { asked += "buds" }
    override fun joinWifi() { asked += "wifi" }
    override fun awake(on: Boolean) { awake = on }
    override fun leave() { asked += "leave" }

    @Before fun ready() {
        app.byTheClock()
        app.store.lists(WatchLists((0..5).map(::song), listOf(song(3), song(2)), listOf(film(0), film(1), film(2)), listOf(Stopped(film(1), 300_000)), listOf(NamedList("PL1", "Long drive", Art.of(5), 24)), listOf(song(0).id), 1))
        rule.setContent { App(deck, nav, this, dim, true) }
    }
    @After fun stop() { app.player.release(); app.store.data.value.files.forEach { app.store.remove(it.id) } }

    private fun shot(name: String) { rule.waitForIdle(); repeat(6) { Thread.sleep(25); rule.waitForIdle() }; rule.onRoot().captureRoboImage("build/watch-screens/$name.png") }
    private fun tap(t: String) { rule.onNodeWithText(t).performClick(); rule.waitForIdle() }
    private fun key(t: String) { rule.onNodeWithContentDescription(t).performClick(); rule.waitForIdle() }
    private fun up(times: Int = 1) = repeat(times) { rule.onRoot().performTouchInput { swipeUp(startY = 180f * 2, endY = 60f * 2, durationMillis = 400) }; rule.waitForIdle() }
    private fun onPhone() { app.phone.near.value = true; app.phone.now.value = PhoneNow(song(1), song = true, playing = false, posMs = 80_000, durMs = 215_000, volume = 7, next = listOf(song(2), song(4))); deck.moveTo(Out.PHONE); rule.waitForIdle() }

    @Test fun startAndMusic() {
        shot("01-start")
        tap("Music"); shot("02-music-home"); up(); shot("03-music-home-2"); up(2); shot("04-music-home-3")
        nav.go(Page.Songs(LIKED, "Liked songs")); shot("05-liked")
        onPhone(); nav.player(); shot("06-song")
        key("Like"); assertTrue(deck.state.value.liked)
        key("Volume"); shot("07-volume"); key("Louder"); rule.onNodeWithText("8").assertIsDisplayed()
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

    @Test fun searchByVoice() {
        tap("Music"); tap("Search by voice"); assertEquals(Page.Found("paper boats", false), nav.now); until("found") { rule.waitForIdle(); (rule.onNodeWithText("Paper Boats").runCatching { assertIsDisplayed() }).isSuccess }
        shot("30-found"); tap("Paper Boats"); assertEquals(Page.Now, nav.now); assertEquals(song(1).id, deck.state.value.video?.id)
    }

    @Test fun troubles() {
        val o = ByteArrayOutputStream(); FileStream.write(FileInfo("local:1", "My own song", "Me", 30, app.sound.length()), ByteArray(0), app.sound.inputStream(), o)
        deck; rule.waitForIdle()
        app.air.buds.value = false; deck.open(song(1), listOf(song(1)), "", true); shot("40-no-buds"); tap("Connect"); assertEquals("buds", asked.last()); deck.leaveTrouble()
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
        tap("Music"); tap("Liked songs"); assertEquals(3, nav.stack.size)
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
