package com.keval.vids

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import com.keval.vids.ui.PictureAt
import org.junit.Assert.assertNull
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import coil3.ColorImage
import coil3.ImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor as CoilInterceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.music.core.vids.Hit
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.Root
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class TestHost : Host {
    var fullscreen: Boolean? = null
    override fun setFullscreen(on: Boolean) { fullscreen = on }
    override fun hideBars(hide: Boolean) {}
    override fun enterPip() {}
    override fun voiceSearch(onResult: (String) -> Unit) {}
    override fun askNotifications() {}
    override fun lightStatusBar(light: Boolean) {}
}

/** The touch layout on rear seat screens, a tablet and a phone, signed in; pictures go to build/touch-screens. */
@OptIn(DelicateCoilApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], application = FakeApp::class)
class TouchScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val nav = Nav()
    private val host = TestHost()
    private lateinit var model: AppModel
    private val app get() = rule.activity.application as FakeApp

    @Before fun pictures() {
        // Coloured blocks stand in for thumbnails.
        val colors = listOf(0xFF7A4E2D, 0xFF2D5F7A, 0xFF5B2D7A, 0xFF2D7A4A, 0xFF7A2D45).map { it.toInt() }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(rule.activity).components {
            add(object : CoilInterceptor {
                override suspend fun intercept(chain: CoilInterceptor.Chain): ImageResult =
                    SuccessResult(ColorImage(colors[Math.floorMod(chain.request.data.hashCode(), colors.size)], 320, 180), chain.request)
            })
        }.build())
        shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
    }

    @After fun stop() { rule.runOnUiThread { app.player.close() } }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(50)
            rule.waitForIdle()
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) { rule.mainClock.advanceTimeBy(500); rule.waitForIdle(); rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/touch-screens/$name.png") }
    private fun seen(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private fun start(signedIn: Boolean = true, dark: Boolean = true) {
        if (signedIn) {
            rule.runOnUiThread { app.signIn() }
            waitFor("sync") { app.account.state.value.lastSync > 0 }
        }
        model = rule.runOnUiThread { AppModel(MainScope()) }
        rule.setContent { VidsTheme(dark = dark) { Root(nav, model, host, false) } }
        waitFor("Home") { model.home("All").items.isNotEmpty() }
    }

    /** Home, a video full screen and beside its list, then the other tabs. */
    private fun tour(name: String, dark: Boolean = true) {
        start(dark = dark)
        rule.onNodeWithText("Suggested 1").assertIsDisplayed()
        rule.onNodeWithText("Suggested 2").assertIsDisplayed()
        rule.onNodeWithText("Bollywood").assertIsDisplayed()
        shot("$name-1-home")

        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("the video") { app.player.watch.value != null }
        assertTrue(nav.watchOpen)
        rule.mainClock.advanceTimeBy(1_000)
        // Opens filling the screen; the full screen button leaves it for the page with the list beside it.
        assertFalse("full screen first", seen("Comments"))
        shot("$name-2-full")
        rule.onNodeWithContentDescription("Full screen").performClick()
        waitFor("your suggestions") { (app.player.side.value.items[0] as Hit.V).video.title.startsWith("Picked") }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Picked for you 1").assertIsDisplayed()
        assertTrue(seen("Subscribe") || seen("Subscribed"))
        shot("$name-3-watch")
        rule.onNodeWithContentDescription("Full screen").performClick()
        rule.waitForIdle()
        assertFalse(seen("Picked for you 1"))
        back()
        assertTrue("back leaves full screen, not the video", nav.watchOpen && seen("Picked for you 1"))
        rule.onNodeWithText("Picked for you 2").performClick()
        waitFor("the next one") { app.player.video.value!!.id.startsWith("mine12") }
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("Loop video").performScrollTo().assertIsDisplayed()
        back(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        back()
        rule.mainClock.advanceTimeBy(800)
        assertFalse(nav.watchOpen)
        shot("$name-4-mini")

        rule.onNodeWithText("Subscriptions").performClick()
        waitFor("subscriptions") { model.subs.items.isNotEmpty() }
        rule.onNodeWithText("New upload 1").assertIsDisplayed()
        shot("$name-5-subs")
        rule.onNodeWithText("You").performClick()
        rule.waitForIdle()
        shot("$name-6-you")
        rule.runOnIdle { nav.push(Page.Saved("history")) }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        rule.onNodeWithContentDescription("Clear all watch history").performClick()
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("Clear here and on YouTube").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Clear only in Duet").assertIsDisplayed()
        // Dialogs can't be drawn in a test below Android 9.
        if (android.os.Build.VERSION.SDK_INT >= 28) shot("$name-7-clear")
        rule.onNodeWithText("Clear only in Duet").performClick()
        waitFor("cleared") { app.library.data.value.history.isEmpty() }
        assertTrue("YouTube's own stays", app.youTube.history.isNotEmpty())
        rule.runOnIdle { nav.goTab(0); nav.push(Page.Settings) }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        shot("$name-8-settings")
    }

    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun headrest1024x600() = tour("headrest-1024x600")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-notnight-hdpi") fun headrest1920x1080() = tour("headrest-1920x1080")
    @Test @Config(qualifiers = "w682dp-h400dp-land-notnight-hdpi") fun smallHeadrest1024x600() = tour("small-headrest")
    @Test @Config(qualifiers = "w800dp-h480dp-land-notnight-mdpi", sdk = [26]) fun oldHeadrest800x480OnAndroid8() = tour("old-headrest-800x480")

    @Test @Config(qualifiers = "w1280dp-h752dp-land-notnight-mdpi") fun tabletInTheLightTheme() = tour("light-tablet", dark = false)
    @Test @Config(qualifiers = "w1280dp-h480dp-land-notnight-mdpi") fun lowAndWide() = tour("low-1280x480")

    /** The jump is written on the red line: it counts on, stays inside the screen, and goes away. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun theJumpOnTheRedLine() {
        var side by androidx.compose.runtime.mutableStateOf(0); var total by androidx.compose.runtime.mutableStateOf(0); var at by androidx.compose.runtime.mutableStateOf(0f)
        rule.setContent {
            VidsTheme(dark = true, clean = true) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().height(231.dp).background(androidx.compose.ui.graphics.Color(0xFF35506B))) {
                    com.keval.vids.ui.SeekBar((at * 600_000).toLong(), 600_000, 0, emptyList(), false, {}, androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomStart).fillMaxWidth().offset(y = 6.dp))
                    com.keval.vids.ui.JumpPill(side, total, at, false, androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(bottom = 1.dp))
                }
            }
        }
        assertEquals(0, rule.onAllNodesWithText("+10").fetchSemanticsNodes().size)
        side = 1; total = 10; at = 0f; rule.waitForIdle(); rule.onNodeWithText("+10").assertIsDisplayed(); shot("jump-1-start")
        total = 80; at = 0.4f; rule.waitForIdle(); rule.onNodeWithText("+80").assertIsDisplayed(); rule.onNodeWithContentDescription("80 seconds ahead").assertIsDisplayed(); shot("jump-2-middle")
        total = 130; at = 1f; rule.waitForIdle(); rule.onNodeWithText("+2:10").assertIsDisplayed(); shot("jump-3-end")
        side = -1; total = 20; at = 0.7f; rule.waitForIdle(); rule.onNodeWithText("\u221220").assertIsDisplayed(); shot("jump-4-back")
        side = 0; rule.waitForIdle(); rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("\u221220").fetchSemanticsNodes().size)
    }

    /** Share: from the start, or from the moment the video was at. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun sharingFromAMoment() {
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        listOf("com.example.other" to "Notes", "com.whatsapp" to "WhatsApp").forEach { (p, n) ->
            pm.addResolveInfoForIntent(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain"), android.content.pm.ResolveInfo().apply {
                activityInfo = android.content.pm.ActivityInfo().apply { packageName = p; name = "$p.Send"; exported = true; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = p; nonLocalizedLabel = n } }
            })
        }
        var open by androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { VidsTheme(dark = true, clean = true) { if (open) com.keval.vids.ui.ShareSheet(video("dQw4w9WgXcQ"), 211) { open = false } } }
        fun clip() = rule.activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        waitFor("the apps") { rule.onAllNodesWithText("WhatsApp").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Start at 3:31").assertIsDisplayed()
        rule.onNodeWithText("Copy link").performClick(); rule.waitForIdle()
        assertEquals("https://youtu.be/dQw4w9WgXcQ", clip()); assertEquals(false, open)
        open = true; rule.waitForIdle(); rule.onNodeWithContentDescription("Start at 3:31").performClick(); rule.waitForIdle(); shot("share")
        rule.onNodeWithText("Copy link").performClick(); rule.waitForIdle()
        assertEquals("https://youtu.be/dQw4w9WgXcQ?t=211", clip())
        open = true; waitFor("the apps") { rule.onAllNodesWithText("WhatsApp").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("WhatsApp").performClick(); rule.waitForIdle()
        val sent = org.robolectric.Shadows.shadowOf(app as android.app.Application).nextStartedActivity ?: org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity
        assertEquals("com.whatsapp", sent.component!!.packageName); assertEquals("https://youtu.be/dQw4w9WgXcQ?t=211", sent.getStringExtra(android.content.Intent.EXTRA_TEXT))
    }

    /** A video that ended counts down to the next one: it can be stopped, started at once, or left to start. */
    private fun ending(name: String) {
        start()
        rule.runOnUiThread { app.player.onForeground(); nav.openVideo(video("start")) }
        waitFor("the video and what's next") { app.player.watch.value != null && app.player.upNext.value.next() != null && !app.player.side.value.loading }
        rule.runOnUiThread { app.player.ended() }; rule.waitForIdle()
        val next = app.player.coming.value!!
        assertEquals("not started yet", "start______", app.player.video.value!!.id)
        rule.onNodeWithText("Up next").assertIsDisplayed(); rule.mainClock.advanceTimeBy(1_600); shot("$name-ending")
        rule.onNodeWithText("Cancel").performClick(); rule.waitForIdle()
        assertEquals(null, app.player.coming.value); assertEquals("start______", app.player.video.value!!.id)
        rule.runOnUiThread { app.player.ended() }; rule.waitForIdle()
        rule.onNodeWithText("Play now").performClick()
        waitFor("the next one") { app.player.video.value?.id == next.id }
        // Left alone it starts by itself.
        waitFor("what follows that") { app.player.watch.value?.video?.id == next.id && app.player.upNext.value.next() != null && !app.player.side.value.loading }
        rule.runOnUiThread { app.player.ended() }
        val third = app.player.coming.value!!
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(5_200))
        waitFor("it starts") { app.player.video.value?.id == third.id }
        // Switched off, nothing follows; out of sight there's no waiting.
        waitFor("what follows that") { app.player.watch.value?.video?.id == third.id && app.player.upNext.value.next() != null && !app.player.side.value.loading }
        rule.runOnUiThread { app.settings.autoplay.value = false; app.player.ended() }; rule.waitForIdle()
        assertEquals(null, app.player.coming.value); assertEquals(third.id, app.player.video.value!!.id)
        rule.runOnUiThread { app.settings.autoplay.value = true; app.player.onBackground(); app.player.ended() }; rule.waitForIdle()
        assertTrue(app.player.video.value!!.id != third.id)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun aVideoEndsOnAPhone() = ending("phone")
    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun aVideoEndsOnAHeadrest() = ending("headrest")

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun phoneInTheLightTheme() {
        start(dark = false)
        shot("light-phone-1-home")
        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("the video") { app.player.watch.value != null }
        rule.mainClock.advanceTimeBy(1_000)
        shot("light-phone-2-watch")
        back(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.runOnIdle { nav.goTab(3) }
        rule.mainClock.advanceTimeBy(500)
        shot("light-phone-3-you")
        rule.runOnIdle { nav.push(Page.Settings) }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        shot("light-phone-4-settings")
    }

    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun wideShortsAndSearch() {
        start()
        // The side tab comes before the shelf of the same name.
        rule.onAllNodesWithText("Shorts").onFirst().performClick()
        waitFor("Shorts") { model.shorts.items.isNotEmpty() }
        waitFor("its details") { seen("Full title of short1_____") }
        shot("headrest-shorts")
        rule.runOnIdle { nav.goTab(0); nav.push(Page.Search) }
        rule.waitForIdle()
        shot("headrest-search")
    }

    /** Upright there's room for two or three columns with the tabs below; a video opens with its page. */
    private fun upright(name: String) {
        start()
        rule.onNodeWithText("Suggested 1").assertIsDisplayed(); rule.onNodeWithText("Suggested 2").assertIsDisplayed()
        val a = rule.onNodeWithText("Suggested 1").fetchSemanticsNode().boundsInRoot; val b = rule.onNodeWithText("Suggested 2").fetchSemanticsNode().boundsInRoot
        assertEquals("side by side", a.top, b.top, 1f)
        shot("$name-1-home")
        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("your suggestions") { (app.player.side.value.items.firstOrNull() as? Hit.V)?.video?.title?.startsWith("Picked") == true }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        assertTrue("its page, not full screen", seen("Subscribe") || seen("Subscribed"))
        rule.onNodeWithText("Picked for you 1").assertIsDisplayed()
        shot("$name-2-watch")
        rule.onNodeWithContentDescription("Full screen").performClick(); rule.waitForIdle()
        assertEquals("asks to turn", true, host.fullscreen)
        assertFalse(seen("Picked for you 1"))
        back(); assertTrue(nav.watchOpen && seen("Picked for you 1"))
        back(); assertFalse(nav.watchOpen)
        rule.runOnIdle { nav.push(Page.Saved("history")) }; rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        shot("$name-3-history")
        rule.runOnIdle { nav.pop(); nav.push(Page.Search); nav.look("chai") }
        waitFor("results") { seen("Yours 1") }
        shot("$name-4-search")
        assertEquals("a search that was asked for once", null, nav.asked)
    }
    @Test @Config(qualifiers = "w800dp-h1232dp-port-notnight-mdpi") fun tabletUpright() = upright("tablet-up")
    @Test @Config(qualifiers = "w673dp-h841dp-port-notnight-hdpi") fun unfoldedPhone() = upright("fold-up")
    @Test @Config(qualifiers = "w640dp-h776dp-port-notnight-mdpi") fun halfOfATablet() = upright("half")
    @Test @Config(qualifiers = "w1280dp-h752dp-land-notnight-mdpi") fun tabletOnItsSide() = tour("tablet-side")

    /** Nearly square: a film filling it would be mostly black, so the page comes first. */
    @Test @Config(qualifiers = "w841dp-h673dp-land-notnight-hdpi") fun unfoldedPhoneOnItsSide() {
        start()
        shot("fold-side-1-home")
        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("your suggestions") { (app.player.side.value.items.firstOrNull() as? Hit.V)?.video?.title?.startsWith("Picked") == true }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        rule.onNodeWithText("Picked for you 1").assertIsDisplayed()
        shot("fold-side-2-watch")
    }

    /** A phone's half of a split screen can be wider than high and still too narrow for two columns. */
    @Test @Config(qualifiers = "w411dp-h400dp-land-notnight-xhdpi") fun halfOfAPhone() {
        start()
        shot("half-phone-1-home")
        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("the video") { app.player.watch.value != null }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        shot("half-phone-2-watch")
        assertTrue(seen("Full title of mine11_____") || nav.watchOpen)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun phoneStaysAsItWas() {
        start()
        rule.onNodeWithText("Suggested 1").assertIsDisplayed()
        shot("phone-1-home")
        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("your suggestions") { (app.player.side.value.items.firstOrNull() as? Hit.V)?.video?.title?.startsWith("Picked") == true }
        rule.mainClock.advanceTimeBy(500)
        assertTrue(seen("Comments"))
        shot("phone-2-watch")
        rule.onNodeWithContentDescription("Full screen").performClick()
        rule.waitForIdle()
        assertEquals("the phone turns", true, host.fullscreen)
        back()
        assertEquals(false, host.fullscreen)
        assertTrue("still on the video: ${nav.fullscreen}", nav.watchOpen && seen("Comments"))
        back()
        assertFalse(nav.watchOpen)
        rule.runOnIdle { nav.push(Page.Saved("history")) }
        rule.waitForIdle()
        shot("phone-3-history")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun phoneMixesAndSearch() = mixes("phone")
    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun headrestMixesAndSearch() = mixes("headrest")

    /** Mixes keep YouTube's place on Home and beside a video, a Mix plays on, and search is the account's own. */
    private fun mixes(name: String) {
        app.youTube.mixes = true
        start()
        waitFor("Shorts") { model.shorts.items.isNotEmpty() }
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Mix - Evening drive"))
        shot("$name-mix-1-home")
        rule.onNodeWithText("Mix - Evening drive").performClick()
        waitFor("the Mix's songs") { app.player.upNext.value.left.size == 8 }
        waitFor("your suggestions") { !app.player.side.value.loading }
        assertTrue(nav.watchOpen)
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        if (name == "headrest") { rule.onNodeWithContentDescription("Full screen").performClick(); rule.waitForIdle() }
        assertTrue("where you are in the Mix", seen("Next: Mix song mixsong1___"))
        shot("$name-mix-2-playing")
        rule.onNodeWithContentDescription("Show the list").performClick()
        shot("$name-mix-3-list")
        rule.onNodeWithContentDescription("Close the list").performClick()
        rule.runOnUiThread { nav.watchOpen = false; nav.push(Page.Search) }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("chai")
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performImeAction()
        waitFor("your results") { seen("Yours 1") || seen("Coke Studio") }
        assertEquals(listOf("chai"), app.youTube.searched.filter { it.isNotBlank() }.distinct())
        shot("$name-mix-4-search")
        app.youTube.broken += "/search"
        rule.onNodeWithText("Videos").performClick()
        waitFor("general results") { seen("chai result 1") }
        assertTrue("says so", rule.onAllNodesWithText("these results are general ones", substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("$name-mix-5-note")
    }

    /** Going into a channel and back keeps the results, where you were in them, and asks YouTube nothing again. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun comingBackFindsThePageAsYouLeftIt() {
        start()
        rule.runOnUiThread { nav.push(Page.Search) }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("chai")
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performImeAction()
        waitFor("results") { seen("Yours 1") || seen("Coke Studio") }
        val results = rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Yours 1")))
        results.performScrollToIndex(4); rule.waitForIdle()
        val asked = app.youTube.searched.size
        val there = rule.onAllNodesWithText("Yours", substring = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
        assertTrue(there.isNotEmpty())
        rule.runOnUiThread { nav.openChannel("https://www.youtube.com/channel/UCnewnewnewnewnewnewnew1", "A channel") }
        rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        assertFalse(seen("Yours 1"))
        back(); rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        assertEquals(there, rule.onAllNodesWithText("Yours", substring = true).fetchSemanticsNodes().map { it.boundsInRoot.top })
        assertEquals("nothing asked again", asked, app.youTube.searched.size)
        // The tab you're on takes its list back to the top.
        rule.runOnUiThread { nav.goTab(0) }
        rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        val home = model.homeLists["All"]!!
        rule.runOnUiThread { kotlinx.coroutines.runBlocking { home.scrollToItem(6) } }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Home").performClick()
        rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
        assertEquals(0, home.firstVisibleItemIndex)
    }

    /** The new head and bar: out of the way as you scroll down, back as soon as you scroll up. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun theBarsMakeRoom() {
        start()
        shot("new-1-home")
        val home = model.homeLists["All"]!!
        fun swipe(by: Float) { rule.onAllNodes(isRoot()).onFirst().performTouchInput { swipe(center, center.copy(y = center.y + by), 400) }; rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle() }
        swipe(-900f)
        assertEquals("gone", 1f, nav.bars.away, 0f)
        assertTrue(home.firstVisibleItemIndex + home.firstVisibleItemScrollOffset > 0)
        shot("new-2-scrolled")
        swipe(300f)
        assertEquals("back again", 0f, nav.bars.away, 0f)
        swipe(-900f)
        rule.runOnUiThread { nav.goTab(3) }; rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        assertEquals("another page starts with them", 0f, nav.bars.away, 0f)
        shot("new-3-you")
        rule.runOnUiThread { nav.goTab(0) }; rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("Subs").performClick()
        waitFor("subscriptions") { model.subs.items.isNotEmpty() }
        assertEquals(2, nav.tab)
        shot("new-4-subs")
        rule.onNodeWithText("Bollywood").performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        assertEquals(0, nav.tab); assertEquals("Bollywood", model.homeChip)
        rule.onNodeWithText("Home").performClick(); rule.waitForIdle()
        assertEquals(com.keval.vids.data.Feeds.ALL, model.homeChip)
    }

    /** Like, comments and save are on the card itself. */
    @Test @Config(qualifiers = "w360dp-h740dp-port-notnight-xxhdpi") fun theCardsButtons() {
        start()
        val v = (model.home("All").items.first { it is Hit.V } as Hit.V).video
        rule.onAllNodesWithContentDescription("Like").onFirst().performClick(); rule.waitForIdle()
        assertTrue(app.library.data.value.likes(v.id))
        rule.onAllNodesWithContentDescription("Save to Watch later").onFirst().performClick(); rule.waitForIdle()
        assertTrue(app.library.isLater(v.id))
        assertFalse("the card itself stays closed", nav.watchOpen)
        shot("new-5-small-phone")
        rule.onAllNodesWithContentDescription("Comments").onFirst().performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        assertTrue(seen("Comments"))
        rule.runOnUiThread { model.shortsStart = null; nav.goTab(1) }
    }

    /** The player rises over the page in one smooth move, faster at first, and goes back down the same way. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun thePlayerRisesSmoothly() {
        start()
        rule.mainClock.autoAdvance = false
        // Not one of the cards on the screen: those grow into the player instead.
        rule.runOnUiThread { nav.openVideo(video("elsewhere")) }
        fun top() = rule.onAllNodesWithContentDescription("Minimise").fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        fun frames(n: Int) = (0 until n).map { rule.mainClock.advanceTimeByFrame(); top() }
        val up = frames(30).filterNotNull()
        assertTrue("moved: $up", up.size > 15)
        assertTrue("always up: $up", up.zipWithNext().all { (a, b) -> b <= a + 0.5f })
        assertTrue("from below the screen: $up", up[0] > 1_500f)
        assertTrue("most of the way within 200 ms", up[12] < up[0] * 0.2f)
        val jump = up.zipWithNext().maxOf { (a, b) -> a - b }
        assertTrue("no jump, $jump of ${up[0]}", jump < up[0] * 0.2f)
        val rest = up.last()
        rule.runOnUiThread { nav.watchOpen = false }
        val down = frames(14).filterNotNull()
        assertTrue("down again: $down", down.zipWithNext().all { (a, b) -> b >= a - 0.5f } && down.last() > rest + 200)
        rule.mainClock.autoAdvance = true
    }

    /** Your last videos, and whether YouTube has them. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun theCardsPictureGrowsIntoThePlayer() {
        start()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Suggested 1").performClick()
        val seen = (0 until 26).map { i ->
            rule.mainClock.advanceTimeByFrame()
            if (i == 6) rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/touch-screens/phone-grow.png")
            nav.flight != null
        }
        assertTrue("on its way: $seen", seen.count { it } > 15)
        assertTrue(nav.watchOpen && nav.flew)
        rule.mainClock.autoAdvance = true
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        assertNull("and gone once it's there", nav.flight)
        rule.onNodeWithContentDescription("Minimise").assertIsDisplayed()
        // Pulled a little it springs back, flicked it closes.
        rule.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width / 2f, 200f), androidx.compose.ui.geometry.Offset(width / 2f, 330f), 900) }
        rule.waitForIdle()
        assertTrue(nav.watchOpen); assertEquals(0f, nav.pull, 0.01f)
        rule.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width / 2f, 200f), androidx.compose.ui.geometry.Offset(width / 2f, 480f), 60) }
        rule.waitForIdle()
        assertFalse(nav.watchOpen)
        // The small player: up opens it, sideways closes it.
        rule.onNodeWithContentDescription("Close").performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(0f, 300f), 200) }
        rule.waitForIdle()
        assertTrue(nav.watchOpen)
        back(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithContentDescription("Close").performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(500f, 0f), 200) }
        waitFor("closed") { app.player.video.value == null }
    }

    /** Two fingers on the video, on an upright phone and in full screen, and what a tap still does. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun pinchingZoomsTheVideo() = pinch(false)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun pinchingZoomsInFullScreen() = pinch(true)

    private fun picture(): android.view.View {
        fun find(v: android.view.View): androidx.media3.ui.PlayerView? =
            v as? androidx.media3.ui.PlayerView ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView)!!.videoSurfaceView!!
    }
    private fun fingers(from: Float, to: Float) = rule.onRoot().performTouchInput {
        val c = androidx.compose.ui.geometry.Offset(width / 2f, PictureAt.now!!.center.y)
        fun o(x: Float) = androidx.compose.ui.geometry.Offset(x, x * 0.1f)
        pinch(c - o(from), c - o(to), c + o(from), c + o(to), 300)
    }
    private fun pinch(full: Boolean) {
        start()
        rule.runOnUiThread { nav.openVideo(video("elsewhere")) }
        waitFor("the video") { app.player.watch.value != null }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        assertEquals(full, !seen("Comments"))
        assertEquals(1f, picture().scaleX, 0f)
        fingers(60f, 180f)
        rule.waitForIdle()
        val big = picture().scaleX
        assertTrue("zoomed to $big", big > 2f)
        assertTrue("still open, nothing pulled", nav.watchOpen && nav.pull == 0f)
        val y = PictureAt.now!!.center.y
        val x = picture().translationX
        rule.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width / 2f, y), androidx.compose.ui.geometry.Offset(width / 2f + 120f, y + 10f), 300) }
        rule.waitForIdle()
        assertTrue("one finger moves it: $x to ${picture().translationX}", picture().translationX > x + 40)
        assertTrue(nav.watchOpen)
        fingers(200f, 40f)
        rule.waitForIdle()
        assertEquals("back to the whole picture", 1f, picture().scaleX, 0.001f)
        assertEquals(0f, picture().translationX, 0.5f)
        rule.runOnUiThread { nav.openVideo(video("another")) }
        waitFor("the other") { app.player.video.value!!.id.startsWith("another") }
        assertEquals(1f, picture().scaleX, 0f)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun settingsSayWhatReachedYouTube() {
        start()
        rule.runOnUiThread { nav.openVideo((model.home("All").items.first { it is Hit.V } as Hit.V).video) }
        waitFor("the video") { app.player.watch.value != null }
        rule.runOnUiThread { nav.watchOpen = false; nav.push(Page.Settings) }
        rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Your videos on YouTube"))
        shot("phone-sent-1-row")
        rule.onNodeWithText("Your videos on YouTube").performClick()
        rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
        assertTrue(seen("Check again"))
        shot("phone-sent-2-list")
    }

    private fun update(name: String) {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        app.drive.publish(990, ByteArray(900_000) { it.toByte() }, notes = listOf("Update the app from inside the app", "A new TV view for the remote"))
        app.updater.read = { com.keval.vids.data.ApkFacts("com.keval.vids", 990, setOf("k")) }
        app.updater.own = { com.keval.vids.data.ApkFacts("com.keval.vids", 102, setOf("k")) }
        start()
        rule.onNodeWithText("Suggested 1").performClick()
        waitFor("the video") { app.player.watch.value != null }
        rule.runOnUiThread { app.updater.check() }
        waitFor("the offer") { app.updater.offer.value }
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        assertFalse("never over a video", seen("Later"))
        rule.runOnIdle { nav.watchOpen = false }
        rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
        assertTrue(seen("Later"))
        shot("$name-9-update")
        rule.onNodeWithText("Update").performClick()
        assertTrue("the card does it all itself", nav.stack.isEmpty())
        waitFor("downloaded") { app.updater.state.value.phase == com.keval.vids.data.UpdatePhase.READY }
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        shot("$name-10-permission")
        rule.onNodeWithText("Open settings").assertIsDisplayed()
        rule.runOnIdle { nav.pop() }
        rule.waitForIdle()
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        rule.runOnIdle { nav.push(Page.Update) }
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("Install").assertIsDisplayed()
        shot("$name-11-install")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun updateOnAPhone() = update("phone")
    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun updateOnAHeadrest() = update("headrest-1024x600")

    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun askingAboutTheRemote() {
        var answer: Boolean? = null
        rule.setContent { VidsTheme(dark = true) { com.keval.vids.ui.LayoutQuestion(tv = false) { answer = it } } }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        shot("headrest-layout-question")
        rule.onNodeWithText("Switch to TV view").performClick()
        rule.waitForIdle()
        assertEquals(true, answer)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun signedOutPhone() {
        start(signedIn = false)
        assertTrue(seen("Popular 1"))
        // The list, then the words in the head over it.
        rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Cricket"))
        rule.onNodeWithText("Cricket").assertIsDisplayed()
        shot("phone-4-signed-out")
    }

    private val made = com.keval.music.core.yt.WebProfile("My Music", "@mymusic", "", PAGE)

    private fun musicChannel(name: String, dark: Boolean) {
        start(dark = dark)
        rule.runOnIdle { nav.goSide(true); nav.push(Page.MusicSettings) }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        rule.onNodeWithText("Where your songs go").performScrollTo().assertIsDisplayed()
        assertTrue("nothing to set up", seen("To your YouTube Music. One song goes first as a test, the others once it has arrived"))
        shot("$name-12-music-off")
        rule.onNodeWithText("Where your songs go").performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("A separate channel").assertIsDisplayed(); shot("$name-12b-music-main-choices")
        rule.onNodeWithText("Nowhere").performClick(); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        assertEquals(com.keval.vids.data.MusicTo.NOWHERE, app.account.music.state.value.to); assertTrue(seen("Nowhere. Songs you play and like stay in Duet"))
        rule.runOnUiThread { MainScope().launch { app.account.music.choose(made) } }
        waitFor("the channel") { app.account.music.state.value.channel != null }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        assertTrue(seen("To My Music, a channel of their own"))
        shot("$name-13-music-on")
        rule.onNodeWithText("Where your songs go").performClick()
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onNodeWithText("Copy my liked songs to it").assertIsDisplayed()
        shot("$name-14-music-choices")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun musicChannelOnAPhone() = musicChannel("phone", dark = true)
    @Test @Config(qualifiers = "w1024dp-h600dp-land-notnight-mdpi") fun musicChannelOnAHeadrest() = musicChannel("headrest-1024x600", dark = false)

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun pickingAChannelForSongs() {
        var list by androidx.compose.runtime.mutableStateOf(emptyList<com.keval.music.core.yt.WebProfile>())
        var picked = ""
        var missing by androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { VidsTheme(dark = true) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(com.keval.vids.ui.V.bg)) { com.keval.vids.ui.PickChannel(list, if (list.isEmpty()) "" else PAGE, "", { picked = it.pageId }, {}, missing) } } }
        rule.onNodeWithText("Make it on YouTube").assertIsDisplayed()
        shot("phone-15-channel-none")
        rule.runOnUiThread { list = listOf(made) }
        rule.waitForIdle()
        shot("phone-16-channel-new")
        rule.onNodeWithText("My Music").performClick()
        assertEquals(PAGE, picked)
        rule.runOnUiThread { missing = true; list = emptyList() }
        rule.waitForIdle()
        rule.onNodeWithText("Check again").assertIsDisplayed()
        shot("phone-17-channel-missing")
    }
}
