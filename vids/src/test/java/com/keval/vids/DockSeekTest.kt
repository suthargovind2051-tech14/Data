package com.keval.vids

import android.content.ComponentName
import androidx.compose.ui.test.click
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.DockLook
import com.keval.vids.ui.MUSIC_TABS
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.swipeDown
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.Root
import com.keval.vids.ui.TvRoot
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.MainScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Press and hold the song on each of Music's bars to go to another place in it; pictures go to build/dock-seek. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeApp::class, qualifiers = "w412dp-h892dp-port-xxhdpi")
class DockSeekTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val nav = Nav()
    private lateinit var road: RoadTest.Road
    private val app get() = rule.activity.application as FakeApp
    private val player get() = app.player
    private object Host1 : Host {
        override fun setFullscreen(on: Boolean) {}
        override fun hideBars(hide: Boolean) {}
        override fun enterPip() {}
        override fun voiceSearch(onResult: (String) -> Unit) {}
        override fun askNotifications() {}
        override fun lightStatusBar(light: Boolean) {}
    }

    @Before fun ready() {
        road = RoadTest.Road(); app.videos.sound = { road.link(it) }
        shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        Pictures.install(app); Samples.on = true
    }
    @After fun stop() { Samples.on = false; rule.runOnUiThread { player.close() }; road.close(); app.videos.sound = null }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!check()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what"); Thread.sleep(30); shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); rule.waitForIdle() }
    }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private fun pass(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun at() = rule.runOnUiThread<Long> { player.exo.currentPosition }
    private fun touch(f: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) { rule.onAllNodes(isRoot()).onFirst().performTouchInput(f) }
    private fun o(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x, y)
    private fun shot(n: String) = org.robolectric.shadows.ShadowLooper.idleMainLooper().also { com.github.takahirom.roborazzi.captureScreenRoboImage("build/dock-seek/$n.png") }
    private fun begin(dark: Boolean = true) {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; nav.tab = Nav.MUSIC }
        val model = rule.runOnUiThread<AppModel> { AppModel(MainScope()) { false } }
        rule.setContent { VidsTheme(dark) { Root(nav, model, Host1, false) } }
        waitFor("Music") { seen("Quick picks") }
        rule.runOnUiThread { nav.openSong(app.music.song(2)) }
        waitFor("the song's length") { rule.runOnUiThread<Boolean> { player.exo.duration > 0 } }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; waitFor("the bar") { !nav.watchOpen }; pass(900)
    }
    private fun pick(look: DockLook) { rule.runOnUiThread { app.settings.musicDock.value = look.ordinal; player.exo.pause(); player.exo.seekTo(132_000) }; pass(1_200) }

    @Test fun everyBarSlides() {
        begin()
        val title = player.video.value!!.title
        (DockLook.entries - DockLook.MIDDLE).forEach { look ->
            pick(look); assertEquals(132_000L, at())
            val t = rule.onAllNodesWithText(title).onLast().fetchSemanticsNode().boundsInRoot.center
            touch { down(t) }; pass(700)
            assertTrue("$look: held, and still where it was", seen("2:12")); assertTrue(rule.onAllNodesWithText("+0:00 of 10:00").fetchSemanticsNodes().isNotEmpty())
            touch { repeat(10) { moveBy(o(18f, 0f)) } }; pass(500); shot("slide-${look.ordinal}")
            assertEquals("$look: nothing moves until you let go", 132_000L, at())
            touch { up() }; pass(400)
            assertTrue("$look went ahead: ${at()}", at() in 160_000..420_000); assertFalse("$look: a hold isn't a tap", nav.watchOpen); assertFalse(seen("2:12"))
            val was = at(); touch { down(t) }; pass(700); touch { repeat(20) { moveBy(o(-60f, 0f)) }; up() }; pass(400); assertTrue("$look goes back: ${at()}", at() < was && at() == 0L)
            // A tap still opens the player.
            touch { down(t); up() }; pass(300); assertTrue("$look: a tap", nav.watchOpen); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; waitFor("the bar") { !nav.watchOpen }; pass(900)
        }
    }

    @Test fun turningTheCover() { begin(); listOf(DockLook.MIDDLE, DockLook.LINE).forEach { turn(it, "dark") } }
    @Test fun turningTheCoverInTheLight() { begin(dark = false); turn(DockLook.MIDDLE, "light") }
    private fun turn(look: DockLook, name: String) {
        pick(look); val c = com.keval.vids.ui.MiniAt.now!!.center; val d = rule.density.density; val song = player.video.value!!.id; val playing = rule.runOnUiThread<Boolean> { player.exo.playWhenReady }
        val mid = o(c.x, c.y - (if (look == DockLook.LINE) 54 else 34) * d); fun near(vararg t: String) = t.any { seen(it) }
        fun round(deg: Float) = Math.toRadians(deg.toDouble()).let { a -> o(mid.x + (60 * d * Math.cos(a)).toFloat(), mid.y + (60 * d * Math.sin(a)).toFloat()) }
        touch { down(c) }; pass(900); assertTrue("$look: the dial says where", seen("2:12"))
        // Out to its edge, then half a turn clockwise: half the song.
        touch { moveTo(round(0f)) }; pass(100); assertTrue("reaching for the ring isn't a turn", seen("2:12")); touch { for (i in 1..18) moveTo(round(i * 10f)) }; pass(500); shot("turn-$name-${look.ordinal}")
        assertTrue("$look: half a turn is half the song", near("7:11", "7:12")); assertTrue(near("+4:59", "+5:00"))
        touch { for (i in 17 downTo 9) moveTo(round(i * 10f)) }; pass(200); assertTrue("and back", near("4:41", "4:42"))
        touch { up() }; pass(900)
        assertTrue("$look: ${at()}", at() in 281_000..283_000); assertEquals(song, player.video.value!!.id); assertEquals("not paused by it", playing, rule.runOnUiThread<Boolean> { player.exo.playWhenReady }); assertFalse(nav.watchOpen); assertFalse("the dial folds away", near("4:41", "4:42"))
    }

    /** The song page: the poster, and the ring round pause. */
    @Test fun theRingOnTheSongPage() = page("dark", true)
    @Test fun theRingInTheLight() = page("light", false)
    @Test @Config(qualifiers = "w360dp-h640dp-port-xxhdpi") fun theRingOnASmallPhone() = page("small", true)
    private fun page(name: String, dark: Boolean) {
        val song = app.music.song(2)
        app.songs.known.put(song.id, listOf(com.keval.music.core.Lyrics(synced = listOf(com.keval.music.core.LyricLine(0, "The river keeps the light we left"), com.keval.music.core.LyricLine(900_000, "and carries it a little way")))))
        begin(dark); rule.runOnUiThread { player.exo.pause(); player.exo.seekTo(60_000); nav.watchOpen = true }; pass(1_500); shot("page-$name")
        val ring = rule.onNodeWithContentDescription("Seek"); ring.assertIsDisplayed(); val b = ring.fetchSemanticsNode().boundsInRoot; val d = rule.density.density; val c = b.center
        for (t in listOf("Previous", "Next", "Repeat this song", "Shuffle what's next")) rule.onNodeWithContentDescription(t).assertIsDisplayed()
        rule.onNodeWithText("Up next").assertIsDisplayed(); rule.onNodeWithText("Liked".takeIf { seen(it) } ?: "Like").assertIsDisplayed()
        fun on(deg: Float) = Math.toRadians(deg.toDouble()).let { a -> o(c.x + (52 * d * Math.cos(a)).toFloat(), c.y + (52 * d * Math.sin(a)).toFloat()) }
        // Straight round the ring, no waiting: from the top to the bottom is half the song.
        touch { down(on(-90f)); for (i in 1..18) moveTo(on(-90f + i * 10f)) }; pass(500); shot("page-$name-turn"); assertEquals("nothing moves until you let go", 60_000L, at())
        touch { up() }; pass(600); assertTrue("half the song on: ${at()}", at() in 355_000..361_000); assertTrue("still open", nav.watchOpen)
        // The button is still a button, and held it turns too.
        val was = rule.runOnUiThread<Boolean> { player.exo.playWhenReady }; touch { down(c); up() }; pass(200); assertEquals(!was, rule.runOnUiThread<Boolean> { player.exo.playWhenReady }); rule.runOnUiThread { player.exo.pause(); player.exo.seekTo(300_000) }; pass(300)
        touch { down(c) }; pass(700); touch { moveTo(on(0f)); for (i in 1..9) moveTo(on(-i * 10f)); up() }; pass(500); assertTrue("a quarter back: ${at()}", at() in 148_000..152_000)
        // A pull down beside it still closes the page.
        touch { down(o(c.x, c.y - 200 * d)); repeat(12) { moveBy(o(0f, 25 * d)) }; up() }; pass(900); assertFalse(nav.watchOpen)
    }
    @Test fun theOldPageIsAChoice() { begin(); rule.runOnUiThread { app.settings.songLook.value = 1; nav.watchOpen = true }; pass(1_200); shot("page-wave"); rule.onNodeWithContentDescription("Seek").assertIsDisplayed() }

    @Test fun theSums() {
        val p = com.keval.vids.ui.DockPull; fun s(x: Float) = p.slid(0.2f, 300f, x, 1000f, 50f)
        assertEquals(0.2f, s(300f), 0.001f); assertEquals(1f, s(950f), 0.001f); assertEquals(1f, s(2000f), 0.001f); assertEquals(0f, s(50f), 0.001f); assertEquals(0.6f, s(625f), 0.001f)
        val c = o(0f, 0f); assertEquals(0.25f, p.turned(o(0f, -100f), o(100f, 0f), c, 20f), 0.001f); assertEquals(-0.25f, p.turned(o(100f, 0f), o(0f, -100f), c, 20f), 0.001f)
        assertEquals("over the seam", 0.05f, p.turned(o(-100f, 15.84f), o(-100f, -15.84f), c, 20f), 0.001f); assertEquals(0f, p.turned(o(5f, 0f), o(0f, 5f), c, 20f), 0f)
        var went = -1f; val d = com.keval.vids.ui.DockPull({ 0 }, { 0.5f }) { went = it }; assertFalse("a live stream", d.begin(false)); d.move(0.7f); d.end(); assertEquals(-1f, went, 0f)
    }
}
