package com.keval.vids

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.music.core.vids.Hit
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.TvRoot
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.MainScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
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

    private val app get() = rule.activity.application as FakeApp
    private val nav = Nav()
    private lateinit var model: AppModel

    @Before fun ready() {
        // The test machine can't connect to the background-play service (the notification); a
        // phone or TV can. Mark it unavailable here so the player carries on without it.
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        Pictures.install(app)
        Samples.on = true
    }

    @After fun stop() { Samples.on = false; rule.runOnUiThread { app.player.close() } }

    private fun start(signedIn: Boolean = true) {
        if (signedIn) {
            rule.runOnUiThread { app.signIn() }
            waitFor("sync") { app.account.state.value.lastSync > 0 }
        }
        model = rule.runOnUiThread { AppModel(MainScope()) }
        rule.setContent { VidsTheme(dark = true) { TvRoot(nav, model, NoHost) } }
        waitFor("Recommended") { model.home("All").items.isNotEmpty() }
        settle(900)
    }

    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun key() = focused().fetchSemanticsNode().let { it.id to focusedText() }
    private fun find(text: String, with: Key, most: Int = 14) {
        var n = 0
        while (!focusedText().startsWith(text) && n++ < most) { press(with); settle(200) }
        assertTrue("looked for '$text', at '${focusedText()}'", focusedText().startsWith(text))
    }

    /** At the end of a video the remote is on Play now, and Back says no. */
    @Test
    fun aVideoEndsOnATv() {
        start()
        rule.runOnUiThread { app.player.onForeground(); nav.openVideo(video("start")) }
        waitFor("what's next") { app.player.watch.value != null && app.player.upNext.value.next() != null && !app.player.side.value.loading }
        settle(900)
        rule.runOnUiThread { app.player.ended() }; settle(400)
        assertEquals("Play now", focusedText()); shot("ending")
        back()
        assertEquals(null, app.player.coming.value); assertTrue(nav.watchOpen)
        rule.runOnUiThread { app.player.ended() }; settle(400)
        val next = app.player.coming.value!!.id
        press(Key.DirectionCenter); settle(200)
        waitFor("the next one") { app.player.video.value?.id == next }
    }

    @Test
    fun homeMenuAndPlayerWorkWithTheRemote() {
        start(signedIn = false)
        val list = model.home("All").items
        assertTrue("first card focused: ${focusedText()}", focusedText().contains(list[0].v.title))
        shot("1-home")

        press(Key.DirectionRight)
        settle()
        assertTrue("second card focused", focusedText().contains(list[1].v.title))

        // Down and up again comes back to the same card.
        waitFor("the next row") { model.shorts.items.isNotEmpty() }
        settle()
        val before = key()
        press(Key.DirectionDown)
        settle(900)
        assertTrue("down moved focus", key() != before)
        shot("3-next-row")
        press(Key.DirectionUp)
        settle(900)
        assertEquals("back on the same card", before.second, focusedText())

        // Left twice: into the menu, on the page you're on.
        press(Key.DirectionLeft, 2)
        settle()
        assertTrue("on Home in the menu: ${focusedText()}", focusedText().startsWith("Home"))
        shot("2-menu-open")
        press(Key.DirectionRight)
        settle()
        press(Key.DirectionRight)
        settle()
        val card = focusedText()

        press(Key.DirectionCenter)
        settle()
        waitFor("player") { nav.watchOpen }
        waitFor("video details", 60_000) { app.player.watch.value != null }
        settle(800)
        shot("4-player")
        assertTrue("play button focused: ${focusedText()}", focusedText().let { it.startsWith("Pause") || it.startsWith("Play") })
        press(Key.DirectionRight)
        settle()
        assertTrue(focusedText(), focusedText().startsWith("Previous"))
        find("Settings", Key.DirectionRight)
        press(Key.DirectionCenter)
        settle()
        assertTrue("Quality row focused", focusedText().startsWith("Quality"))
        shot("5-settings-panel")
        press(Key.DirectionLeft)
        settle()
        assertTrue("the remote stays in the panel", focusedText().startsWith("Quality"))
        press(Key.DirectionCenter)
        settle()
        assertTrue("Auto focused", focusedText().startsWith("Auto (recommended)"))
        shot("6-quality-panel")
        press(Key.DirectionDown, 3)
        settle()
        assertTrue("Advanced focused", focusedText().startsWith("Advanced"))
        press(Key.DirectionCenter)
        settle()
        shot("7-advanced")
        back()
        assertTrue("back one step: ${focusedText()}", focusedText().startsWith("Auto"))
        back()
        // Down opens Up next.
        find("Pause".takeIf { app.player.playing.value } ?: "Play", Key.DirectionLeft)
        press(Key.DirectionDown)
        settle(900)
        shot("7b-up-next")
        assertTrue("on a video of Up next: ${focusedText()}", focusedText().contains((app.player.side.value.items[0] as Hit.V).video.title))
        back()
        back()
        waitFor("back to browse", 10_000) { !nav.watchOpen }
        settle(900)
        assertEquals("the remote is where it left off", card, focusedText())

        // On Home, Back goes to the menu.
        back()
        assertTrue(focusedText(), focusedText().startsWith("Home"))
    }

    @Test
    fun everyScreenOfSomeoneSignedIn() {
        start()
        shot("12-signed-in-home")
        rule.runOnIdle { nav.goTab(2) }
        waitFor("Subscriptions") { model.subs.items.isNotEmpty() }
        settle(900)
        shot("15-subscriptions")
        rule.runOnIdle { nav.goTab(3) }
        settle(900)
        assertTrue(focusedText(), focusedText().startsWith("History"))
        shot("8-you")
        rule.runOnIdle { nav.push(Page.PlaylistOf(app.library.data.value.ytPlaylists[0])) }
        waitFor("playlist") { settle(200); rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() && focusedText().startsWith("Play all") }
        settle()
        shot("16-playlist")
        rule.runOnIdle { nav.openChannel("https://www.youtube.com/channel/UCfull", "Channel") }
        waitFor("channel") { settle(200); rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() && focusedText().startsWith("Subscribe") }
        settle()
        shot("17-channel")
        rule.runOnIdle { nav.goTab(1) }
        waitFor("Shorts") { model.shorts.items.isNotEmpty() }
        settle(1_500)
        shot("11-shorts")
        press(Key.DirectionRight)
        settle()
        assertTrue("Like can be reached: ${focusedText()}", focusedText().startsWith("Like"))
    }

    @Test
    fun searchWithTheRemote() {
        start(signedIn = false)
        rule.runOnIdle { nav.push(Page.Search) }
        settle(900)
        assertTrue("on the keyboard: ${focusedText()}", focusedText().contains("a"))
        press(Key.DirectionRight, 2)
        press(Key.DirectionCenter) // c
        press(Key.DirectionLeft, 2)
        press(Key.DirectionCenter) // a
        press(Key.DirectionRight)
        press(Key.DirectionCenter) // b
        settle(400)
        waitFor("suggestions") { rule.onAllNodes(hasText("cab one")).fetchSemanticsNodes().isNotEmpty() }
        settle(1_200)
        waitFor("results by themselves") { settle(100); rule.onAllNodes(hasText("Videos")).fetchSemanticsNodes().isNotEmpty() }
        settle()
        shot("9-search")
        val results = rule.onAllNodes(isFocused())
        press(Key.DirectionDown, 6)
        settle(900)
        shot("9b-results")
        val at = focusedText()
        press(Key.DirectionCenter)
        waitFor("player") { nav.watchOpen }
        settle(600)
        back(); back()
        waitFor("search again") { !nav.watchOpen }
        settle(900)
        assertEquals("the search is still there", at, focusedText())
        assertTrue("remembered", "cab" in app.library.data.value.searches)
        assertTrue(results.fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun settingsAndLayout() {
        start()
        rule.runOnIdle { nav.push(Page.Settings) }
        settle(900)
        assertTrue(focusedText(), focusedText().startsWith("Signed in as"))
        shot("10-settings")
        find("Screen layout", Key.DirectionDown)
        press(Key.DirectionCenter)
        settle()
        assertTrue("on the current choice: ${focusedText()}", focusedText().startsWith("Automatic"))
        shot("10b-layout")
        press(Key.DirectionDown)
        settle()
        press(Key.DirectionCenter)
        settle()
        assertEquals("the touch layout is one press away", 1, app.settings.layout.value)
        assertTrue("back on the row: ${focusedText()}", focusedText().startsWith("Screen layout"))
        rule.runOnIdle { app.settings.layout.value = 0 }
    }

    @Test
    fun holdingOkOpensTheMenu() {
        start()
        val card = focusedText()
        rule.onRoot().performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(900); keyUp(Key.DirectionCenter) }
        settle(700)
        assertTrue("the menu, not the video: ${focusedText()}", !nav.watchOpen && focusedText().startsWith("Play"))
        shot("18-video-menu")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        settle(700)
        assertEquals("saved", model.home("All").items[0].v.id, app.library.data.value.later[0].id)
        assertEquals("back on the card", card, focusedText())
    }

    @Test
    fun updateWithTheRemote() {
        org.robolectric.Shadows.shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        app.drive.publish(990, ByteArray(900_000) { it.toByte() }, notes = listOf("Update the app from inside the app", "A new TV view for the remote", "Search with a keyboard made for TVs"))
        app.updater.read = { com.keval.vids.data.ApkFacts("com.keval.vids", 990, setOf("k")) }
        app.updater.own = { com.keval.vids.data.ApkFacts("com.keval.vids", 102, setOf("k")) }
        start()
        rule.runOnUiThread { app.updater.check() }
        waitFor("the offer") { app.updater.offer.value }
        settle(700)
        assertEquals("Update", focusedText())
        shot("19-update-offer")
        press(Key.DirectionLeft)
        settle()
        assertEquals("the remote stays on the question", "Update", focusedText())
        press(Key.DirectionCenter)
        waitFor("downloaded") { app.updater.state.value.phase == com.keval.vids.data.UpdatePhase.READY }
        settle(700)
        assertEquals("Open settings", focusedText())
        shot("20-update-permission")
        rule.runOnUiThread { org.robolectric.Shadows.shadowOf(app.packageManager).setCanRequestPackageInstalls(true); nav.pop() }
        settle()
        rule.runOnIdle { nav.push(Page.Update) }
        settle(900)
        assertEquals("Install", focusedText())
        shot("21-update-install")
    }

    /** Boxes run the same picture at a phone's or a tablet's density; the layout stays the same. */
    @Test @Config(qualifiers = "w1920dp-h1080dp-land-television-mdpi")
    fun sameOnABoxWithTheWrongDensity() { start(); shot("22-home-mdpi-box") }

    @Test @Config(qualifiers = "w640dp-h360dp-land-television-xhdpi", sdk = [26])
    fun sameOnAnOldStick() { start(); shot("23-home-720p-android8") }

    /** Signed in: clearing history only here, all with the remote. */
    @Test
    fun signedInHomeAndClearHistory() {
        start()
        rule.runOnIdle { nav.goTab(3); nav.push(Page.Saved("history")) }
        settle(900)
        shot("13a-history")
        find("Clear all watch history", Key.DirectionUp)
        press(Key.DirectionCenter)
        settle()
        assertEquals("the safe choice first", "Cancel", focusedText())
        shot("13-clear-history")
        press(Key.DirectionRight)
        settle()
        assertEquals("Clear only in Duet", focusedText())
        press(Key.DirectionCenter)
        waitFor("cleared") { app.library.data.value.history.isEmpty() }
        assertTrue("YouTube's own stays", app.youTube.history.isNotEmpty())
        settle(900)
        waitFor("a way on") { settle(200); rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("the remote has somewhere to go", "Go to Home", focusedText())
        shot("14-history-cleared")
    }

    @Test
    fun mixesSearchAndNotesWithTheRemote() {
        app.youTube.mixes = true
        start()
        press(Key.DirectionRight); press(Key.DirectionRight); settle()
        assertTrue("the Mix is third, as on YouTube: ${focusedText()}", focusedText().contains("Mix - Evening drive"))
        shot("20-home-mix")
        press(Key.DirectionCenter)
        waitFor("the Mix's songs") { app.player.upNext.value.left.size == 8 }
        assertTrue(nav.watchOpen)
        assertEquals("mixhome____", app.player.video.value?.id)
        settle(1_000)
        press(Key.DirectionDown); settle()
        find("", Key.DirectionDown, 1)
        shot("21-mix-playing")
        rule.runOnUiThread { app.player.next() }
        waitFor("the next song of the Mix") { app.player.video.value?.id == "mixsong1___" }
        rule.runOnUiThread { nav.watchOpen = false; nav.push(com.keval.vids.ui.Page.Search) }
        settle()
        "chai".forEach { c -> rule.onNodeWithContentDescription(c.toString()).performClick() }
        waitFor("your results") { rule.mainClock.advanceTimeBy(200); app.youTube.searched.contains("chai") }
        assertEquals("only the whole word is searched for", listOf("chai"), app.youTube.searched.toList())
        settle(1_500)
        shot("22-search")
        // YouTube stops answering for the account: Home says so, and Try again brings it back.
        app.youTube.broken += "FEwhat"
        rule.runOnUiThread { nav.pop(); nav.goTab(0); model.home("All").load(refresh = true) }
        waitFor("general picks") { model.home("All").note.isNotBlank() }
        settle(1_000)
        shot("23-note")
        app.youTube.broken.clear()
        rule.onNodeWithText("Try again").performClick()
        waitFor("yours again") { model.home("All").note.isBlank() && !model.home("All").refreshing }
    }
}
