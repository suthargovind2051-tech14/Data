package com.keval.vids

import android.content.ComponentName
import androidx.compose.ui.test.click
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.swipe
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

private object Still : Host {
    override fun setFullscreen(on: Boolean) {}
    override fun hideBars(hide: Boolean) {}
    override fun enterPip() {}
    override fun voiceSearch(onResult: (String) -> Unit) {}
    override fun askNotifications() {}
    override fun lightStatusBar(light: Boolean) {}
}

/** The Music side on a phone, a tablet, a low rear seat screen and a TV; pictures go to build/music-screens. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], application = FakeApp::class)
class MusicScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val nav = Nav()
    private lateinit var model: AppModel
    private val app get() = rule.activity.application as FakeApp
    private val player get() = app.player

    @Before fun ready() {
        shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        Pictures.install(app); Samples.on = true
    }
    @After fun stop() { Samples.on = false; rule.runOnUiThread { player.close() } }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!check()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what"); Thread.sleep(50); rule.waitForIdle() }
        rule.waitForIdle()
    }
    private fun shot(name: String) { rule.mainClock.advanceTimeBy(700); rule.waitForIdle(); rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/music-screens/$name.png") }
    private fun seen(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private fun start(dark: Boolean, tv: Boolean = false) {
        model = rule.runOnUiThread { AppModel(MainScope()) { tv } }
        rule.setContent { VidsTheme(dark) { if (tv) TvRoot(nav, model, Still) else Root(nav, model, Still, false) } }
        rule.waitForIdle()
    }

    /** The switch, Music's Home, a song and what's under it. */
    private fun tour(name: String, dark: Boolean) {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) } }
        start(dark)
        rule.onNodeWithText("Video").performClick()
        assertFalse(nav.music)
        rule.onAllNodesWithText("Music").onFirst().performClick()
        assertTrue(nav.music && app.settings.music.value)
        waitFor("Music") { seen("Listen again") && seen("Quick picks") }
        rule.onNodeWithText("Romance").assertIsDisplayed()
        rule.onNodeWithContentDescription("Explore").assertIsDisplayed()
        shot("$name-1-home")
        // On a small phone the lower songs start out under the dock.
        if (name == "small") { rule.onAllNodesWithText("Quick picks").onFirst().performTouchInput { swipeUp(startY = 0f, endY = -500f) }; rule.waitForIdle() }
        // On its side a phone shows only the first row.
        if (name == "side") rule.runOnUiThread { nav.openSong(app.music.song(7)) } else rule.onAllNodes(hasText("First Rain")).onLast().performClick()
        waitFor("the song") { player.watch.value != null && player.upNext.value.queue.size > 5 }
        assertTrue(nav.watchOpen && player.upNext.value.song && player.coverOnly)
        // YouTube Music's name and singer, not the video's.
        assertEquals("First Rain|Mira and the Hills", player.video.value!!.let { it.title + "|" + it.channel })
        shot("$name-2-song")
    }

    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun phoneDark() {
        tour("phone-dark", true)
        rule.onNodeWithText("Up next").performClick(); rule.waitForIdle(); shot("phone-dark-3-next")
        rule.onAllNodesWithText("Lyrics").onLast().performClick()
        waitFor("words") { seen("Roop zindagi") }; shot("phone-dark-4-words")
        rule.onAllNodesWithText("Related").onLast().performClick()
        waitFor("related") { seen("Similar artists") }; shot("phone-dark-5-related")
        back()
        rule.waitForIdle()
        back()
        waitFor("small") { !nav.watchOpen }; shot("phone-dark-6-mini")
        rule.onNodeWithContentDescription("Next").performClick()
        waitFor("the next song") { player.upNext.value.place == 2 }
    }

    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun phoneLight() {
        tour("phone-light", false)
        back(); waitFor("small") { !nav.watchOpen }
        rule.onNodeWithContentDescription("Explore").performClick(); waitFor("explore") { seen("Bollywood") }; rule.onNodeWithText("Moods and genres").assertIsDisplayed(); shot("phone-light-3-explore")
        rule.onNodeWithText("Bollywood").performClick(); waitFor("a mood") { seen("Bollywood playlists") }
        rule.onNodeWithText("Long drive").performClick(); waitFor("a playlist") { seen("Shuffle") }; shot("phone-light-4-playlist")
        rule.onNodeWithText("Play").performClick()
        waitFor("the list") { player.upNext.value.title == "Long drive" }
        assertTrue(player.upNext.value.queue.size >= 12)
        back(); back(); back()
        rule.onNodeWithContentDescription("Library").performClick(); waitFor("library") { seen("Played here") }; shot("phone-light-5-library")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun smallPhone() { tour("small", true) }
    @Test @Config(qualifiers = "w892dp-h412dp-land-xxhdpi") fun phoneOnItsSide() { tour("side", true) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun tabletDark() { tour("tablet-dark", true) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun tabletLight() { tour("tablet-light", false) }
    @Test @Config(qualifiers = "w1280dp-h480dp-land-hdpi") fun rearScreen() { tour("rear", true) }

    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun theVideoOfASong() {
        app.music.filmed = true
        tour("video", true)
        waitFor("its video is known") { player.hasVideo.value }
        val song = player.video.value!!.id
        shot("video-2-song")
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithText("Video").onLast().performClick(); rule.waitForIdle(); rule.mainClock.advanceTimeBy(260)
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/music-screens/video-swap-1.png")
        rule.mainClock.advanceTimeBy(160)
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/music-screens/video-swap-2.png")
        rule.mainClock.autoAdvance = true
        rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
        assertEquals("the light is gone", null, nav.swap)
        assertFalse(player.coverOnly)
        assertEquals("the music video itself", "c" + song.dropLast(1), player.video.value!!.id)
        assertTrue("still music", player.upNext.value.song)
        waitFor("the video") { player.watch.value != null }
        shot("video-3-video")
        rule.onNodeWithText("Song").performClick(); rule.waitForIdle()
        assertTrue(player.coverOnly)
        assertEquals("and back", song, player.video.value!!.id)
        // A video from the other side is a video.
        rule.runOnUiThread { nav.openVideo(video("elsewhere")) }
        waitFor("the video") { player.watch.value?.video?.id == "elsewhere__" }
        assertFalse(player.coverOnly)
        assertTrue(app.library.data.value.songs.none { it.id == "elsewhere__" })
    }

    /** A song without a music video says so, and stays a song. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun aSongWithoutAVideo() {
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true)
        rule.runOnUiThread { nav.openSong(app.music.song(3)) }
        waitFor("the song") { player.watch.value != null && player.upNext.value.queue.size > 5 }
        rule.onAllNodesWithText("Video").onLast().performClick(); rule.waitForIdle()
        assertTrue(player.coverOnly)
        assertEquals("YouTube Music has no video for this song", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    /** Music opens in a circle out of the switch: halfway both sides are there, each in its own part. */
    private fun circle(name: String, dark: Boolean) {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) } }
        start(dark)
        waitFor("videos") { model.home(com.keval.vids.data.Feeds.ALL).items.isNotEmpty() }
        shot("$name-0-video")
        rule.runOnUiThread { nav.goSide(true) }; waitFor("Music") { seen("Listen again") }
        fun picture(n: String) = rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/music-screens/$name-$n.png")
        fun tab() = rule.onAllNodesWithContentDescription("Subscriptions").fetchSemanticsNodes().isNotEmpty()
        rule.runOnUiThread { nav.goSide(false) }; rule.mainClock.advanceTimeBy(1_100); rule.waitForIdle()
        assertTrue(tab()); assertEquals("all the way back", 0f, nav.side.value, 0f)
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { nav.goSide(true) }; rule.waitForIdle()
        rule.mainClock.advanceTimeBy(300); picture("1-opens")
        assertTrue("Music opens over Video: ${nav.side.value}", nav.opens)
        rule.mainClock.advanceTimeBy(110)
        assertTrue("on its way: ${nav.side.value}", nav.side.value > 0.05f && nav.side.value < 0.98f)
        picture("2-halfway")
        rule.mainClock.advanceTimeBy(130); picture("3-later")
        rule.mainClock.advanceTimeBy(900)
        assertEquals(1f, nav.side.value, 0f)
        assertFalse("the Video side is gone", tab())
        picture("4-music")
        // Back it's Video that opens, out of its own half.
        rule.runOnUiThread { nav.goSide(false) }; rule.waitForIdle()
        rule.mainClock.advanceTimeBy(400); picture("5-back")
        assertFalse(nav.opens)
        // Turned round halfway it closes again instead of jumping.
        val at = nav.side.value
        assertTrue(at > 0.05f && at < 0.98f)
        rule.runOnUiThread { nav.goSide(true) }; rule.waitForIdle(); rule.mainClock.advanceTimeBy(48)
        assertEquals(at, nav.side.value, 0.2f); assertFalse(nav.opens)
        rule.mainClock.advanceTimeBy(1_000); assertEquals(1f, nav.side.value, 0f)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun circleOnAPhone() = circle("circle-phone", true)
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun circleInTheLight() = circle("circle-light", false)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun circleOnATablet() = circle("circle-tablet", true)

    /** A mood has no big cards while it loads: going there and back, from any card, must not end the app (it did up to 1.0.118). */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun fromMoodToMood() {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; nav.tab = Nav.MUSIC }
        start(true); waitFor("Music") { seen("Quick picks") }
        listOf("Romance", "All", "Party time", "Romance", "All").forEachIndexed { n, mood ->
            if (n == 2) { rule.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.8f, height * 0.25f)); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.07f, 0f)) }; up() }; rule.waitForIdle() }
            rule.onAllNodesWithText(mood).onFirst().performClick(); rule.waitForIdle()
            waitFor(mood) { model.mood == mood && model.music(mood).loaded && !model.music(mood).loading }
            rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        }
        assertTrue(seen("Quick picks"))
    }

    /** Pulling Home down for new picks, however the answer turns out. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun pullingHomeDown() {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; nav.tab = Nav.MUSIC }
        start(true); waitFor("Music") { seen("Quick picks") }
        repeat(6) { n ->
            app.music.empty = n == 2; app.music.offline = n == 3
            rule.onRoot().performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, 60f)) }; up() }
            repeat(20) { rule.mainClock.advanceTimeBy(50); Thread.sleep(15); rule.waitForIdle() }
            waitFor("the answer") { !model.music("All").refreshing }
        }
        assertTrue(seen("Quick picks"))
    }

    /** The cover in the middle: right for the next song, left for the one before, also far into a song. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun swipingTheCover() {
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true); pick(DockLook.MIDDLE)
        rule.runOnUiThread { nav.openSong(app.music.song(2)) }
        waitFor("the song") { player.watch.value != null && player.upNext.value.queue.size > 5 }
        back(); waitFor("the bar") { !nav.watchOpen }; rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
        rule.runOnUiThread { app.settings.theme.value = 2; player.openSong(app.music.song(2).copy(id = "longname___", title = "Tere Liye, Lyrical, from the film about a prince", channel = "Atif Aslam and Shreya Ghoshal, Sachin Gupta")) }
        waitFor("a long name") { seen("Tere Liye, Lyrical, from the film about a prince") }; shot("wings-long")
        rule.runOnUiThread { nav.openSong(app.music.song(2)) }; waitFor("the song") { player.watch.value != null && player.upNext.value.queue.size > 5 }
        back(); waitFor("the bar") { !nav.watchOpen }; rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
        fun knob() = rule.onNode(androidx.compose.ui.test.hasContentDescription("Pause") or androidx.compose.ui.test.hasContentDescription("Play"))
        val first = player.video.value!!.id
        knob().performTouchInput { swipeRight(startX = centerX, endX = centerX + 260f) }
        waitFor("the next song") { player.upNext.value.place == 2 }
        rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        knob().performTouchInput { swipeLeft(startX = centerX, endX = centerX - 260f) }
        waitFor("the one before") { player.video.value?.id == first }
    }

    private fun pick(look: DockLook) { rule.runOnUiThread { app.settings.musicDock.value = look.ordinal }; rule.waitForIdle() }

    /** Every bar shows the song, pauses it, goes on to the next one, opens the player and changes the tab. */
    private fun bars(name: String, dark: Boolean) {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; nav.tab = Nav.MUSIC }
        start(dark)
        waitFor("Music") { seen("Quick picks") }
        val wide = name != "bars-phone" && name != "bars-light" && name != "bars-small"
        DockLook.entries.forEach { look ->
            pick(look)
            if (!wide) { shot("$name-${look.ordinal}-quiet"); MUSIC_TABS.forEach { rule.onNodeWithContentDescription(it.label).assertIsDisplayed() } }
            rule.runOnUiThread { nav.openSong(app.music.song(2)) }
            waitFor("the song") { player.watch.value != null && player.upNext.value.queue.size > 5 }
            back(); waitFor("the bar") { !nav.watchOpen }; rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
            shot("$name-${look.ordinal}")
            assertTrue("$look has the cover", com.keval.vids.ui.MiniAt.now != null)
            val title = player.video.value!!.title
            // The last match is the bar's: it lies over the page.
            rule.onAllNodesWithText(title).onLast().assertIsDisplayed()
            rule.runOnUiThread { player.exo.pause() }; rule.waitForIdle()
            rule.onAllNodesWithContentDescription("Play").onLast().performClick(); rule.waitForIdle()
            assertTrue("$look plays", player.exo.playWhenReady)
            val place = player.upNext.value.place
            if (look == DockLook.MIDDLE && !wide) rule.onAllNodesWithContentDescription("Pause").let { p -> (if (p.fetchSemanticsNodes().isEmpty()) rule.onAllNodesWithContentDescription("Play") else p).onLast().performTouchInput { swipeRight(startX = centerX, endX = centerX + 260f) } }
            else rule.onNodeWithContentDescription("Next").performClick()
            waitFor("$look: the next song") { player.upNext.value.place == place + 1 }
            if (!wide) {
                rule.onNodeWithContentDescription("Library").performClick(); rule.waitForIdle(); assertEquals("$look", 12, nav.tab)
                rule.onNodeWithContentDescription("Home").performClick(); rule.waitForIdle(); assertEquals("$look", 10, nav.tab)
            }
            // With the cover in the middle the name is beside it.
            rule.onAllNodesWithText(player.video.value!!.title).onLast().performTouchInput { click(if (look == DockLook.MIDDLE) androidx.compose.ui.geometry.Offset(width * 0.3f, height / 2f) else center) }; rule.waitForIdle()
            assertTrue("$look opens the player", nav.watchOpen)
            back(); waitFor("the bar") { !nav.watchOpen }
            rule.runOnUiThread { player.close() }; rule.waitForIdle()
        }
    }
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun barsOnAPhone() = bars("bars-phone", true)
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun barsInTheLight() = bars("bars-light", false)
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun barsOnASmallPhone() = bars("bars-small", true)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun barsOnATablet() = bars("bars-tablet", true)
    /** Android 12 and up blur the page under the glass. */
    @Test @Config(sdk = [34], qualifiers = "w412dp-h892dp-port-xxhdpi") fun theBlurredGlass() {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; nav.tab = Nav.MUSIC }
        start(true); waitFor("Music") { seen("Quick picks") }; pick(DockLook.GLASS)
        rule.runOnUiThread { nav.openSong(app.music.song(2)) }; waitFor("the song") { player.watch.value != null }
        back(); waitFor("the bar") { !nav.watchOpen }; rule.mainClock.advanceTimeBy(900); shot("bars-glass-blur")
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.55f) }; rule.waitForIdle(); shot("bars-glass-blur-2")
    }

    /** "One line" folds its tabs away down a list and brings them back up it. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun oneLineFolds() {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; nav.tab = Nav.MUSIC }
        start(true); waitFor("Music") { seen("Quick picks") }; pick(DockLook.LINE)
        rule.runOnUiThread { nav.openSong(app.music.song(2)) }; waitFor("the song") { player.watch.value != null }
        back(); waitFor("the bar") { !nav.watchOpen }
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.4f) }; rule.waitForIdle()
        assertFalse(nav.folding.open); assertTrue(rule.onAllNodesWithContentDescription("Library").fetchSemanticsNodes().isEmpty()); shot("bars-folded")
        rule.onNodeWithContentDescription("Show tabs").performClick(); rule.waitForIdle(); rule.onNodeWithContentDescription("Library").assertIsDisplayed()
        rule.onNodeWithContentDescription("Hide tabs").performClick(); rule.waitForIdle(); assertFalse(nav.folding.open)
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.6f) }; rule.waitForIdle()
        assertTrue(nav.folding.open)
    }

    /** The six bars are drawn in Music settings, and a tap changes the real one. */
    @Test @Config(qualifiers = "w412dp-h1500dp-port-xhdpi") fun choosingTheBar() {
        rule.runOnUiThread { nav.tab = 13; nav.openSettings() }
        start(true)
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasText("Voice"))
        DockLook.entries.forEach { rule.onNodeWithText(it.title).assertIsDisplayed() }
        shot("bars-choice")
        rule.onNodeWithText("Sound wave").performClick(); rule.waitForIdle()
        assertEquals(DockLook.WAVE.ordinal, app.settings.musicDock.value)
        rule.runOnUiThread { nav.goSide(false); nav.openSettings() }; rule.waitForIdle()
        assertFalse("the Video side has no such choice", seen("Sound wave"))
    }

    /** A music video picked on the Music side stays music; it shows its picture only when you ask, and the next pick is music again. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun musicStaysMusic() {
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true)
        val clips = listOf("clipone", "cliptwo", "clipthree").map { video(it) }
        rule.runOnUiThread { nav.openSong(clips[0], clips) }
        waitFor("the song") { player.watch.value != null && !player.loading.value }
        assertTrue(player.upNext.value.song && player.coverOnly); assertTrue(player.hasVideo.value)
        assertEquals("only its sound is loaded", null, player.source.value)
        rule.onAllNodesWithText("Up next").onFirst().assertIsDisplayed()
        rule.runOnUiThread { player.showPicture(true) }; rule.waitForIdle()
        assertFalse(player.coverOnly) // No picture is loaded here: this machine has nothing to decode one with.
        rule.runOnUiThread { player.showPicture(false) }; rule.waitForIdle(); assertTrue(player.coverOnly)
        rule.runOnUiThread { player.showPicture(true); nav.openSong(clips[1], clips) }
        waitFor("the next pick") { player.watch.value?.video?.id == clips[1].id }
        assertTrue("music again", player.coverOnly)
        rule.runOnUiThread { app.settings.songsOnly.value = false; nav.openSong(clips[2], clips) }
        waitFor("the third") { player.watch.value?.video?.id == clips[2].id }
        assertFalse("unless you set it so", player.coverOnly)
    }

    /** Search as in YouTube Music: the song on top with Play and Save, more from YouTube, then the list. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun searchHasTheSongOnTop() {
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true); rule.runOnUiThread { nav.look("gehra hua") }
        waitFor("the results") { seen("Play") && seen("More from YouTube") }; shot("search-gehra")
        assertTrue(seen("REMIX") && seen("LIVE") && seen("COVER") && seen("Song • Shashwat Sachdev, Arijit Singh") && seen("Video • Arijit Singh, Armaan Khan"))
        val order = listOf("Gehra Hua (From the film)", "Gehra Hua (Slowed + Reverb)", "Gehra Hua").map { t -> rule.onAllNodesWithText(t).onFirst().fetchSemanticsNode().boundsInRoot.top }
        assertEquals("the song, more from YouTube, then the video", order.sorted(), order)
        rule.onNodeWithText("Play").performClick()
        waitFor("the song") { player.video.value?.id == "gsong______" }
        assertTrue(player.upNext.value.song)
        rule.runOnUiThread { nav.watchOpen = false; app.settings.private.value = true; app.settings.theme.value = 1 }
        rule.mainClock.advanceTimeBy(900); rule.waitForIdle(); shot("search-private")
        assertFalse("private mode has no place in Music", seen("Turn off"))
        rule.runOnUiThread { nav.pop(); nav.goTab(3) }; waitFor("the sign on the Video side") { seen("Turn off") }
        rule.onNodeWithText("Turn off").performClick(); rule.waitForIdle(); assertFalse(app.settings.private.value)
    }

    /** The equaliser: a ready-made sound, then one of your own from it. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun theEqualiser() {
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true); rule.runOnUiThread { nav.openSong(app.music.song(2)); nav.push(com.keval.vids.ui.Page.Sound) }
        waitFor("the song") { player.watch.value != null }; rule.runOnUiThread { nav.watchOpen = false }; waitFor("the page") { seen("More bass") }
        shot("sound-off")
        rule.onNodeWithText("Party").performClick(); rule.waitForIdle()
        assertTrue("touching it switches it on", app.settings.soundOn.value); assertEquals(3, app.settings.soundShape.value); shot("sound-party")
        rule.onNodeWithContentDescription("910 hertz").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, 0f)) }; rule.waitForIdle()
        assertEquals("your own, from the one before", listOf(5f, 2f, 12f, 3f, 5f), com.keval.music.core.vids.SoundShape.read(app.settings.soundOwn.value)); assertEquals(6, app.settings.soundShape.value)
        rule.runOnUiThread { app.settings.theme.value = 1 }; rule.waitForIdle(); shot("sound-own")
    }

    /** Your month: counted from half a minute on, not in private mode. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun yourMonth() {
        rule.runOnUiThread { nav.tab = Nav.MUSIC; nav.push(com.keval.vids.ui.Page.MonthOf) }
        start(true); waitFor("nothing yet") { seen("Your month starts now") }
        rule.runOnUiThread {
            app.settings.private.value = true; app.player.heard(app.music.song(1), 90_000); app.settings.private.value = false
            for (i in 0 until 8) repeat(9 - i) { app.months.heard(app.music.song(i), 200_000L - i * 9_000, again = true) }
        }
        waitFor("the month") { seen("Song of the month") }
        assertEquals("private mode is for videos: songs always count", 9, app.heardMonths.value[0].top[1].times)
        shot("month"); assertTrue(seen("Top singers"))
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction() and androidx.compose.ui.test.hasAnyDescendant(hasText("Top singers"))).performScrollToNode(hasText("Play all")); rule.waitForIdle(); shot("month-songs")
        rule.onNodeWithText("Play all").performClick(); waitFor("they play") { player.upNext.value.queue.size == 8 && player.upNext.value.song }
    }

    /** One logo and nothing to choose. Whoever had chosen another keeps their entry on the home screen, with the new logo. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun theOneLogo() {
        val pm = app.packageManager; val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(app.packageName)
        fun shown() = pm.queryIntentActivities(home, 0).map { it.activityInfo }
        assertEquals(listOf("MainActivity"), shown().map { it.name.substringAfterLast('.') })
        val icon = shown().single().iconResource
        for (n in listOf("LogoLayers", "LogoTwins", "LogoDawn")) {
            fun set(name: String, on: Boolean) = pm.setComponentEnabledSetting(ComponentName(app.packageName, "com.keval.vids.$name"), if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
            set(n, true); set("MainActivity", false)
            shown().single().let { assertTrue(it.name.endsWith(n)); assertEquals("the same logo", icon, it.iconResource) }
            set("MainActivity", true); set(n, false)
        }
        rule.runOnUiThread { nav.openSettings() }; start(true)
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasText("General")); assertFalse(seen("App logo"))
        back(); waitFor("Home") { nav.stack.isEmpty() }; shot("logo-head")
    }

    /** Two apps in one: each side has its own You, settings, searches and history. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun eachSideHasItsOwn() {
        rule.runOnUiThread { app.signIn(); (0 until 6).forEach { app.library.played(app.music.song(it, "old")) }; app.library.addSearch("a film"); app.library.addSearch("a song", song = true); nav.tab = 13 }
        start(true)
        waitFor("your music") { seen("Recently played") && seen("Playlists") }
        shot("own-1-you")
        rule.onNodeWithContentDescription("Music settings").performClick(); rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        assertTrue(seen("Add to YouTube Music history") && !seen("Add to YouTube history"))
        shot("own-2-settings")
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasText("Clear played songs"))
        assertTrue(seen("6 songs") && !seen("Clear watch history"))
        shot("own-3-settings")
        rule.onNodeWithText("Clear music searches").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(listOf<String>() to listOf("a film"), app.library.data.value.let { it.songSearches to it.searches })
        rule.runOnUiThread { nav.goSide(false); nav.openSettings() }; rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
        assertTrue(seen("Add to YouTube history") && !seen("Add to YouTube Music history"))
        rule.runOnUiThread { nav.goSide(true); nav.push(Page.Search) }; rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("lata")
        waitFor("YouTube Music's suggestions") { rule.mainClock.advanceTimeBy(100); seen("lata live") }
        rule.onNodeWithText("lata live").performClick(); rule.waitForIdle()
        assertEquals("lata live", app.library.data.value.songSearches.single())
        assertEquals(listOf("a film"), app.library.data.value.searches)
        rule.runOnUiThread { nav.push(Page.Played) }; rule.mainClock.advanceTimeBy(600); rule.waitForIdle()
        shot("own-4-history")
        rule.onNodeWithContentDescription("Clear played songs").performClick(); rule.mainClock.advanceTimeBy(900); rule.waitForIdle()
        rule.onNodeWithText("Clear in Duet").performClick()
        waitFor("cleared") { app.library.data.value.songs.isEmpty() }
    }

    /** "More" beside a row opens all of it, down the page. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun moreShowsAllOfIt() {
        rule.runOnUiThread { app.signIn(); nav.tab = 12 }
        start(true)
        waitFor("the library") { seen("Playlists") && seen("More") }
        shot("more-1-library")
        rule.onAllNodesWithText("More").onFirst().performClick()
        waitFor("its page") { nav.stack.lastOrNull() is Page.MusicOf && seen("Shuffle").not() && seen("Playlists playlists") }
        shot("more-2-all")
    }

    /** The line being sung stands under the name, the wave can be moved, and closing sends the cover back to the small player. */
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun wordsWaveAndTheWayBack() {
        val song = app.music.song(7)
        app.songs.known.put(song.id, listOf(com.keval.music.core.Lyrics(synced = listOf(com.keval.music.core.LyricLine(0, "First line of it"), com.keval.music.core.LyricLine(900_000, "And the second")))))
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true)
        rule.runOnUiThread { nav.openSong(song) }
        waitFor("the words") { seen("First line of it") && seen("And the second") }
        rule.onNodeWithContentDescription("Seek").assertIsDisplayed()
        shot("phone-dark-7-live-words")
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { nav.watchOpen = false }
        rule.mainClock.advanceTimeBy(200)
        assertTrue("on its way", nav.flight?.home == true)
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/music-screens/phone-dark-8-way-back.png")
        rule.mainClock.advanceTimeBy(900)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals("landed", null, nav.flight)
    }

    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun swipesOnTheSong() {
        tour("swipe", true)
        rule.onRoot().performTouchInput { val y = height * 0.3f; swipe(androidx.compose.ui.geometry.Offset(width * 0.8f, y), androidx.compose.ui.geometry.Offset(width * 0.2f, y), 200) }
        waitFor("the next song") { player.upNext.value.place == 2 }
        rule.mainClock.advanceTimeBy(800)
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.8f, durationMillis = 300) }
        waitFor("small") { !nav.watchOpen }
        assertTrue(player.video.value != null)
    }
    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onRoot() = onAllNodes(isRoot()).onFirst()

    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun searchingForSongs() {
        start(true)
        rule.runOnUiThread { nav.goSide(true); nav.push(Page.Search) }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("lata")
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performImeAction()
        waitFor("results") { seen("lata singer") }
        rule.onNodeWithText("Artists").assertIsDisplayed(); shot("search")
        rule.onNodeWithText("lata song").performClick()
        waitFor("the song") { player.upNext.value.song && player.upNext.value.queue.size > 3 }
        // Without a list, YouTube Music's radio follows.
        assertEquals(player.video.value!!.id, app.music.radios.first())
    }

    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun noSignal() {
        app.music.offline = true
        start(true)
        rule.runOnUiThread { nav.goSide(true) }
        waitFor("the reason") { model.music("All").error != null }
        shot("offline")
        app.music.offline = false
        rule.runOnUiThread { model.music("All").load() }
        waitFor("Music") { seen("Quick picks") || seen("Trending songs") }
    }

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun onTheTv() {
        rule.runOnUiThread { (0 until 6).forEach { app.library.played(app.music.song(it, "old")) } }
        start(true, tv = true)
        shot("tv-0-video")
        rule.onNodeWithText("Music").performClick()
        waitFor("Music") { seen("Listen again") && seen("Quick picks") }
        rule.mainClock.advanceTimeBy(1500); shot("tv-1-home")
        rule.onNodeWithContentDescription("Explore").performClick(); rule.mainClock.advanceTimeBy(800); waitFor("explore") { seen("Moods and genres") }; rule.mainClock.advanceTimeBy(1500); shot("tv-2-explore")
        rule.runOnUiThread { nav.openMusic(com.keval.music.core.vids.MusicItem.Group("VLx", "Long drive", "Playlist", "https://lh3.googleusercontent.com/VLx=w544-h544")) }
        waitFor("a playlist") { seen("Shuffle") }; rule.mainClock.advanceTimeBy(1500); shot("tv-3-playlist")
        rule.onNodeWithText("Play").performClick()
        waitFor("the song") { player.watch.value != null }; rule.mainClock.advanceTimeBy(1500); shot("tv-4-song")
        rule.onNodeWithContentDescription("Lyrics").performClick(); waitFor("words") { seen("Roop zindagi") }; shot("tv-5-words")
        back(); waitFor("the pages") { !nav.watchOpen }
        // It plays on, with a way back.
        assertTrue(player.video.value != null && player.exo.playWhenReady)
        rule.onNodeWithContentDescription("Library").performClick(); waitFor("library") { seen("Played here") }; rule.mainClock.advanceTimeBy(1500); shot("tv-6-library")
        rule.runOnUiThread { nav.push(Page.Search); nav.look("lata") }
        waitFor("results") { seen("lata singer") }; rule.mainClock.advanceTimeBy(1500); shot("tv-7-search")
    }

    /** Light is only for a TV where it was picked, and never while a video plays. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun lightOnTheTv() {
        app.settings.theme.value = 0
        rule.runOnUiThread { nav.tab = Nav.MUSIC }
        start(true, tv = true)
        assertFalse("not picked, so dark", com.keval.vids.ui.TvColors.light)
        waitFor("Music") { seen("Mixed for you") }
        // The first card lights the screen without anyone moving.
        repeat(8) { rule.mainClock.advanceTimeBy(400); Thread.sleep(60); rule.waitForIdle() }
        shot("tv-8-first-light")
        rule.runOnUiThread { app.settings.theme.value = 1 }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        assertTrue(com.keval.vids.ui.TvColors.light)
        shot("tv-8-light")
        val song = app.music.song(7)
        app.songs.known.put(song.id, listOf(com.keval.music.core.Lyrics(synced = listOf(com.keval.music.core.LyricLine(0, "First line of it"), com.keval.music.core.LyricLine(900_000, "And the second")))))
        rule.runOnUiThread { nav.watchOpen = false; nav.push(Page.MusicSettings) }
        rule.mainClock.advanceTimeBy(1500); shot("tv-9-light-settings")
        rule.runOnUiThread { nav.pop(); app.settings.theme.value = 0; nav.openSong(song) }
        waitFor("the words") { seen("First line of it") }
        rule.mainClock.advanceTimeBy(1500); shot("tv-10-live-words")
        rule.runOnUiThread { nav.openVideo(video("elsewhere")); app.settings.theme.value = 1 }
        waitFor("the video") { player.watch.value?.video?.id == "elsewhere__" }
        assertFalse("a video is always on dark", com.keval.vids.ui.TvColors.light)
        rule.runOnUiThread { app.settings.theme.value = 0 }
    }
}
