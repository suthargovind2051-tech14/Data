package com.keval.vids

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.TvRoot
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.MainScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private object NoHost : Host {
    override fun setFullscreen(on: Boolean) {}
    override fun hideBars(hide: Boolean) {}
    override fun enterPip() {}
    override fun voiceSearch(onResult: (String) -> Unit) {}
    override fun askNotifications() {}
    override fun lightStatusBar(light: Boolean) {}
}

/**
 * Drives the TV layout with remote keys, on a 1920 x 1080 TV screen (960 x 540 dp), with a
 * stand-in for YouTube (see FakeApp), and saves screenshots to build/tv-screens.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = FakeApp::class)
class TvScreensTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/tv-screens/$name.png")
    }

    private fun press(key: Key, times: Int = 1) {
        repeat(times) {
            rule.onRoot().performKeyInput { pressKey(key) }
            rule.waitForIdle()
        }
    }

    private fun focused(): SemanticsNodeInteraction = rule.onNode(isFocused(), useUnmergedTree = false)

    private fun focusedText(): String {
        val node = focused().fetchSemanticsNode()
        val texts = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString(" ") { it.text }
        val desc = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.joinToString(" ")
        return (texts + " " + desc).trim()
    }

    /** Lets changes apply, then lets [ms] of app time pass (the app's short focus delays). */
    private fun settle(ms: Long = 600) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun waitFor(what: String, timeout: Long = 90_000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + timeout
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(200)
            rule.waitForIdle()
        }
    }

    @Test
    fun homeMenuAndPlayerWorkWithTheRemote() {
        // The test machine can't connect to the background-play service (the notification); a
        // phone or TV can. Mark it unavailable here so the player carries on without it.
        val app = rule.activity.application
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        val nav = Nav()
        val model = AppModel(MainScope())
        rule.setContent { VidsTheme(dark = true) { TvRoot(nav, model, NoHost) } }

        // Home: the first card of Recommended has the remote's focus.
        waitFor("Recommended") { model.home("All").items.isNotEmpty() }
        settle()
        val first = model.home("All").items[0]
        println("TV: focused on open: ${focusedText().take(80)}")
        assertTrue("first card focused", focusedText().contains(first.title.take(12)))
        shot("1-home")

        // Right moves along the row.
        press(Key.DirectionRight)
        settle()
        println("TV: after right: ${focusedText().take(80)}")
        assertTrue("second card focused", focusedText().contains(model.home("All").items[1].title.take(12)))

        // Left twice: into the menu, which opens with its labels.
        press(Key.DirectionLeft, 2)
        settle()
        println("TV: in menu: ${focusedText()}")
        assertTrue("menu item focused", listOf("Search", "Home", "Shorts", "Subscriptions", "You", "Settings").any { focusedText().startsWith(it) })
        shot("2-menu-open")

        // Right goes back to the rows; down moves to the next row.
        press(Key.DirectionRight)
        settle()
        val before = focused().fetchSemanticsNode().let { it.id to focusedText() }
        // Down needs a second row to go to, and rows arrive one by one.
        waitFor("the next row") { model.shorts.items.isNotEmpty() || model.home("Music").items.isNotEmpty() }
        settle()
        press(Key.DirectionDown)
        settle()
        val after = focused().fetchSemanticsNode().let { it.id to focusedText() }
        println("TV: down from '$before' to '$after'")
        assertTrue("down moved focus", before != after)
        shot("3-next-row")

        // Up again, then OK opens the video in the player.
        press(Key.DirectionUp)
        settle()
        press(Key.DirectionCenter)
        settle()
        waitFor("player") { nav.watchOpen }
        waitFor("video details", 60_000) { VidsApp.app.player.watch.value != null || VidsApp.app.player.error.value != null }
        settle(800)
        println("TV: player focus: ${focusedText()} error=${VidsApp.app.player.error.value}")
        shot("4-player")

        if (VidsApp.app.player.error.value == null) {
            assertTrue("play button focused", focusedText().let { it == "Pause" || it == "Play" })
            press(Key.DirectionRight)
            settle()
            assertEquals("Play from the start", focusedText())
            // Along the buttons to Settings.
            var steps = 0
            while (focusedText() != "Settings" && steps < 12) { press(Key.DirectionRight); settle(200); steps++ }
            assertEquals("Settings", focusedText())
            press(Key.DirectionCenter)
            settle()
            println("TV: settings panel focus: ${focusedText()}")
            assertTrue("Quality row focused", focusedText().startsWith("Quality"))
            shot("5-settings-panel")
            press(Key.DirectionCenter)
            settle()
            println("TV: quality panel focus: ${focusedText()}")
            assertTrue("Auto focused", focusedText().startsWith("Auto (recommended)"))
            shot("6-quality-panel")
            press(Key.DirectionDown, 3)
            settle()
            assertTrue("Advanced focused", focusedText().startsWith("Advanced"))
            press(Key.DirectionCenter)
            settle()
            shot("7-advanced")
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            settle()
        }
        // Back leaves the player for the rows.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        waitFor("back to browse", 10_000) { !nav.watchOpen }
    }

    @Test
    fun otherTvScreensDraw() {
        val nav = Nav()
        val model = AppModel(MainScope())
        rule.setContent { VidsTheme(dark = true) { TvRoot(nav, model, NoHost) } }
        rule.runOnIdle { nav.goTab(3) }
        settle()
        println("TV: You focus: ${focusedText()}")
        assertEquals("History", focusedText())
        shot("8-you")
        rule.runOnIdle { nav.push(Page.Search) }
        settle()
        shot("9-search")
        rule.runOnIdle { nav.goTab(0); nav.push(Page.Settings) }
        settle()
        println("TV: Settings focus: ${focusedText()}")
        shot("10-settings")
        rule.runOnIdle { nav.goTab(1) }
        waitFor("Shorts", 120_000) { model.shorts.items.isNotEmpty() || model.shorts.error != null }
        settle(1_000)
        shot("11-shorts")
    }

    /** Signed in: YouTube's own Home, then clearing history only here, all with the remote. */
    @Test
    fun signedInHomeAndClearHistory() {
        val app = rule.activity.application as FakeApp
        rule.runOnUiThread { app.signIn() }
        waitFor("sync") { app.account.state.value.lastSync > 0 }
        val nav = Nav()
        val model = AppModel(MainScope())
        rule.setContent { VidsTheme(dark = true) { TvRoot(nav, model, NoHost) } }
        waitFor("Home") { model.home("All").items.isNotEmpty() }
        settle()
        assertEquals("Suggested 1", model.home("All").items[0].title)
        shot("12-signed-in-home")
        rule.runOnIdle { nav.goTab(3); nav.push(Page.Saved("history")) }
        settle()
        var steps = 0
        while (focusedText() != "Clear all watch history" && steps < 6) { press(Key.DirectionUp); settle(200); steps++ }
        assertEquals("Clear all watch history", focusedText())
        press(Key.DirectionCenter)
        settle()
        assertEquals("the safe choice first", "Cancel", focusedText())
        shot("13-clear-history")
        press(Key.DirectionRight)
        settle()
        assertEquals("Clear only in Unskip", focusedText())
        press(Key.DirectionCenter)
        waitFor("cleared") { app.library.data.value.history.isEmpty() }
        assertTrue("YouTube's own stays", app.youTube.history.isNotEmpty())
        settle()
        assertEquals("the remote has somewhere to go", "Go to Home", focusedText())
        shot("14-history-cleared")
    }
}
