package com.keval.vids

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.music.core.vids.Caption
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicPage
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.Video
import com.keval.vids.data.Clock
import com.keval.vids.data.LocalSongs
import com.keval.vids.data.local
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.Root
import com.keval.vids.ui.SilentStage
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.MainScope
import coil3.request.allowHardware
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** What came with 1.0.123, each used as a finger would; pictures go to build/new-things. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeApp::class, qualifiers = "w412dp-h892dp-port-night-xxhdpi")
class NewThingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = rule.activity.application as FakeApp
    private val player get() = app.player
    private var full: Pair<Boolean, Boolean>? = null
    private var said: ((String) -> Unit)? = null
    private val host = object : Host { override fun setFullscreen(on: Boolean) { full = on to false }; override fun setFullscreen(on: Boolean, upright: Boolean) { full = on to upright }; override fun hideBars(hide: Boolean) {}; override fun enterPip() {}; override fun voiceSearch(onResult: (String) -> Unit) { said = onResult }; override fun askNotifications() {}; override fun lightStatusBar(light: Boolean) {} }
    private lateinit var nav: Nav
    private lateinit var model: AppModel

    @Before fun ready() { shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java)); Pictures.install(app) }
    @After fun stop() { rule.runOnUiThread { app.playerNow?.close() } }

    private fun open(tab: Int = 0, dark: Boolean = true) {
        nav = Nav(tab); model = rule.runOnUiThread { AppModel(MainScope()) }
        rule.setContent { VidsTheme(dark = dark) { Root(nav, model, host, false) } }
    }
    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!check()) { if (System.currentTimeMillis() > end) { runCatching { shot("failed") }; throw AssertionError("Timed out waiting for $what") }; rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); Thread.sleep(10) }
    }
    private fun seen(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun has(d: String) = rule.onAllNodesWithContentDescription(d).fetchSemanticsNodes().isNotEmpty()
    private fun shot(n: String) { rule.mainClock.advanceTimeBy(700); rule.waitForIdle(); rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/new-things/$n.png") }
    private fun settle(ms: Long = 900) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun video(v: Video) { rule.runOnUiThread { nav.openVideo(v) }; waitFor("the video") { player.watch.value?.video?.id == v.id }; settle() }
    private fun tapPicture() { rule.onAllNodes(isRoot()).onFirst().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.5f, 90 * density)); up() }; settle(350) }

    // ---- Private mode ----

    @Test fun theGhostBesideTheBell() {
        open(); waitFor("Home") { model.home("All").items.isNotEmpty() }
        assertFalse("off at first", has("Turn private mode on"))
        rule.runOnUiThread { app.settings.privateButton.value = true }; waitFor("the ghost") { has("Turn private mode on") }; shot("ghost-off")
        rule.onNodeWithContentDescription("Turn private mode on").performClick(); settle()
        assertTrue(app.settings.private.value); assertFalse("the ghost says it already", seen("Turn off")); shot("ghost-on")
        rule.runOnUiThread { nav.goTab(3) }; waitFor("the sign where there's no ghost") { seen("Private mode") && seen("Turn off") }
        rule.runOnUiThread { nav.goTab(10) }; settle(1_500); assertFalse("nothing of it in Music", seen("Turn off"))
        rule.runOnUiThread { nav.push(Page.MusicSettings) }; settle(); assertFalse(seen("Private mode"))
        rule.runOnUiThread { nav.pop(); nav.goTab(0) }; settle(1_500); rule.onNodeWithContentDescription("Turn private mode off").performClick(); settle(); assertFalse(app.settings.private.value)
        rule.runOnUiThread { nav.push(Page.Settings) }; waitFor("settings") { seen("Settings") }
        rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Show private mode button")); shot("settings-video"); rule.onNodeWithText("Private mode").assertExists()
        rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Time watched"))
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port-night-xhdpi") fun theGhostOnAnOrdinaryPhone() = narrow("360")
    @Test @Config(qualifiers = "w320dp-h569dp-port-night-xhdpi") fun theGhostOnASmallPhone() = narrow("320")
    private fun narrow(name: String) {
        app.settings.privateButton.value = true; app.settings.private.value = true
        open(); waitFor("Home") { model.home("All").items.isNotEmpty() }; shot("ghost-$name")
        val w = rule.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().size.width
        listOf("Turn private mode off", "Notifications", "Search").map { rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot }.let { b -> assertTrue("$b", b.all { it.right <= w && it.width >= 70 } && b[0].right <= b[1].left + 1 && b[1].right <= b[2].left + 1) }
    }

    // ---- Live ----

    @Test fun anUprightStreamFillsTheScreenWithItsChat() {
        app.videos.live = true; app.beside.says = "start"; app.beside.note = "Subscribers-only mode"
        open(); video(video("stream").copy(live = true))
        waitFor("the chat under it") { seen("ROOM ID") }; shot("live-wide")
        rule.runOnUiThread { player.shaped(9f / 16f) }; waitFor("all of the screen") { has("Leave full screen") }; settle()
        waitFor("the chat over it") { seen("ROOM ID") && seen("Subscribers-only mode") && seen("236 watching") }; shot("live-tall"); assertNull("the phone isn't turned", full)
        rule.onNodeWithText("Hide chat").performClick(); settle(); assertFalse(seen("ROOM ID")); rule.onNodeWithText("Show chat").performClick()
        rule.onNodeWithContentDescription("Leave full screen").performClick(); waitFor("the page") { seen("Live chat") }; shot("live-page")
        if (!has("Full screen")) tapPicture(); rule.onNodeWithContentDescription("Full screen").performClick(); waitFor("full again") { has("Leave full screen") }
    }

    @Test fun anUprightVideoStaysUprightInFullScreen() {
        app.videos.glances = com.keval.music.core.vids.Glances(listOf("https://i.ytimg.com/sb/a"), 48, 27, 5, 5, 25, 12_000)
        open(); video(video("tall")); rule.runOnUiThread { player.shaped(0.5625f) }; settle(); shot("upright-page")
        if (!has("Full screen")) tapPicture()
        rule.onNodeWithContentDescription("Full screen").performClick(); settle(); assertEquals(true to true, full)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertFalse(nav.fullscreen)
        video(video("wide")); rule.runOnUiThread { player.shaped(1.78f) }; settle(); if (!has("Full screen")) tapPicture()
        rule.onNodeWithContentDescription("Full screen").performClick(); settle(); assertEquals(true to false, full)
    }

    // ---- The player ----

    @Test fun lockSleepAndTranscript() {
        app.beside.says = "x"; app.videos.captions = listOf(Caption("English", "en", "https://www.youtube.com/api/timedtext?v=1", "text/vtt", false))
        open(); video(video("boat"))
        if (!has("Settings")) tapPicture(); rule.onAllNodesWithContentDescription("Settings").onLast().performClick(); waitFor("the menu") { seen("Sleep timer") }; shot("player-menu")
        rule.onNodeWithText("Sleep timer").performClick(); waitFor("times") { seen("45 minutes") }; shot("sleep")
        rule.onNodeWithText("30 minutes").performClick(); settle(); assertTrue(player.sleep.value!!.leftMs in 1_700_000..1_800_000)
        rule.onNodeWithText("...more", substring = true).performClick(); waitFor("the description") { seen("Transcript") }
        rule.onNodeWithText("Transcript").performClick(); waitFor("the words") { seen("welcome back to the workshop") }; shot("transcript")
        rule.onNodeWithContentDescription("Look for a word").performTextInput("steam"); settle(); assertFalse(seen("welcome back")); rule.onAllNodesWithText("over steam", substring = true).onFirst().performClick(); settle()
        assertEquals(33_000, player.exo.currentPosition)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        if (!nav.watchOpen) rule.runOnUiThread { nav.watchOpen = true }; settle()
        if (!has("Settings")) tapPicture(); rule.onAllNodesWithContentDescription("Settings").onLast().performClick(); waitFor("the menu again") { seen("Lock screen") }
        rule.onNodeWithText("Lock screen").performClick(); waitFor("locked") { seen("Tap here to unlock") }; shot("locked")
        val was = player.exo.currentPosition
        repeat(2) { rule.onAllNodes(isRoot()).onFirst().performTouchInput { doubleClickAt(width * 0.9f, height * 0.3f) } }; settle(); assertEquals("touches do nothing", was, player.exo.currentPosition)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle(200); assertTrue("Back neither", nav.watchOpen)
        rule.onNodeWithText("Tap here to unlock").performClick(); settle(); assertFalse(seen("Tap here to unlock"))
    }
    private fun androidx.compose.ui.test.TouchInjectionScope.doubleClickAt(x: Float, y: Float) { val o = androidx.compose.ui.geometry.Offset(x, y); down(o); up(); advanceEventTime(80); down(o); up() }

    @Test fun whatPeopleWatchAgain() {
        app.beside.says = "x"; open(); video(video("boat")); waitFor("the graph") { player.replayed.value != null }
        assertEquals("where it starts to rise", 156_000L, player.nextPeak())
        rule.runOnUiThread { player.exo.seekTo(290_000) }; settle(); assertNull(player.nextPeak())
    }

    @Test fun theSleepTimerStopsIt() {
        open(); video(video("boat")); rule.runOnUiThread { player.exo.playWhenReady = true; player.sleepIn(1) }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(50)); assertTrue(player.exo.playWhenReady)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(14)); assertFalse(player.exo.playWhenReady); assertNull(player.sleep.value); assertEquals(1f, player.exo.volume)
        rule.runOnUiThread { player.exo.playWhenReady = true; player.sleepIn(0); player.ended() }; assertFalse(player.exo.playWhenReady); assertNull(player.coming.value)
        rule.runOnUiThread { player.exo.playWhenReady = true; player.sleepIn(10); player.close() }; assertNull(player.sleep.value)
    }

    // ---- Channel posts, time watched ----

    @Test fun aChannelsPosts() {
        open(); rule.runOnUiThread { nav.openChannel("https://www.youtube.com/channel/UCfull", "Channel") }; waitFor("the channel") { seen("Posts") }
        rule.onNodeWithText("Posts").performClick(); waitFor("the posts") { seen("Behind the scenes") }; shot("posts")
        assertTrue(seen("48K votes") && seen("A tree house"))
    }

    @Test fun timeWatchedAndABreak() {
        rule.runOnUiThread { var t = 0L; repeat(240) { t += 5_000; app.clock.played(5_000, false, t) }; app.clock.played(9 * 60_000, true, t) }
        open(3); rule.runOnUiThread { nav.push(Page.Time) }; waitFor("the page") { seen("20 min") }; shot("time")
        rule.onNodeWithText("Remind me to take a break").performClick(); waitFor("choices") { seen("After 15 minutes") }; rule.onNodeWithText("After 15 minutes").performClick(); settle(); assertEquals(15, app.settings.breakMin.value); assertFalse("it starts counting now", seen("Time for a break?"))
        rule.runOnUiThread { var t = 2_000_000L; repeat(181) { t += 5_000; app.clock.played(5_000, false, t) } }; waitFor("it asks") { seen("Time for a break?") }; shot("break")
        rule.onNodeWithText("Keep watching").performClick(); settle(); assertFalse(seen("Time for a break?"))
    }

    @Test fun theClockKeepsItsDays() {
        val f = File.createTempFile("clock", ".txt"); var d = LocalDate.of(2026, 12, 26)
        val c = Clock(f) { d }; c.played(60_000, false, 0); d = d.plusDays(1); c.played(30_000, true, 0); c.save()
        val again = Clock(f) { d }; assertEquals(listOf(60_000L, 0L), again.week().takeLast(2).map { it.videoMs }); assertEquals(30_000, again.week().last().songMs)
        assertFalse(c.tired(0)); c.played(5_000, false, 0); repeat(4) { c.played(5_000, false, 20L * 60_000 + it) }; assertFalse("ten minutes away were a break", c.tired(1))
    }

    // ---- Music ----

    @Test fun lyricsOnTheWholeScreenAndAsAPicture() {
        val song = app.music.song(2)
        app.songs.known.put(song.id, listOf(com.keval.music.core.Lyrics(synced = listOf("Slow train, take me home", "Past the river and the rain", "Every light along the line", "Is a window with a name", "And I count them one by one", "Till the morning finds the sun").mapIndexed { i, t -> com.keval.music.core.LyricLine(i * 8_000L, t) })))
        open(10); rule.runOnUiThread { nav.openSong(song) }; waitFor("the song") { player.watch.value != null }; settle()
        rule.onNodeWithText("Lyrics").performClick(); waitFor("the words") { seen("Full screen") }; shot("lyrics-sheet")
        rule.onNodeWithText("Full screen").performClick(); waitFor("large") { has("Close lyrics") }; rule.runOnUiThread { player.exo.seekTo(17_000) }; settle(1_500); shot("lyrics-full")
        rule.onNodeWithContentDescription("Share lyrics").performClick(); waitFor("the picture") { seen("Share picture") && has("The picture") }; settle(); shot("lyrics-share")
        rule.onAllNodesWithText("Past the river and the rain").onLast().performClick(); rule.onAllNodesWithText("Is a window with a name").onLast().performClick(); settle()
        rule.onNodeWithText("Share picture").performClick(); waitFor("sent") { shadowOf(app).peekNextStartedActivity() != null || shadowOf(rule.activity).peekNextStartedActivity() != null }
        File(app.cacheDir, "shared/lyrics.png").let { f -> assertTrue(f.length() > 10_000); f.copyTo(File("build/new-things/lyrics-picture.png"), overwrite = true) }
    }

    /** A phone keeps covers on the graphics chip unless it's told not to, and those can't be drawn into the picture. */
    @Test fun wordsAsAPictureAskForACoverThatCanBeDrawn() {
        val song = app.music.song(2)
        assertEquals(false, with(com.keval.vids.ui.WordsPicture.ask(app, song)) { this.allowHardware })
        // Without any cover there's still a picture.
        kotlinx.coroutines.runBlocking { assertEquals(1080, com.keval.vids.ui.WordsPicture.make(app, song.copy(thumb = "https://nowhere.invalid/x.jpg"), listOf("One line", "\u0928\u0926\u0940 \u0915\u0947 \u0915\u093f\u0928\u093e\u0930\u0947")).width) }
    }

    @Test fun lyricsInHindiOrEnglishLettersAndAsText() {
        val song = app.music.song(2)
        fun l(vararg t: String) = com.keval.music.core.Lyrics(synced = t.mapIndexed { i, x -> com.keval.music.core.LyricLine(i * 8_000L, x) })
        app.songs.known.put(song.id, listOf(l("\u0646\u062f\u06cc \u06a9\u06d2", "\u06a9\u0646\u0627\u0631\u06d2"), l("\u0928\u0926\u0940 \u0915\u0947 \u0915\u093f\u0928\u093e\u0930\u0947", "\u0928\u093e\u0935 \u0938\u094b\u0924\u0940 \u0939\u0948", "\u0930\u093e\u0924 \u092d\u0930")))
        open(10); rule.runOnUiThread { nav.openSong(song) }; waitFor("the song") { player.watch.value != null }; settle()
        rule.onNodeWithText("Lyrics").performClick(); waitFor("the switch") { seen("English") }; settle(); shot("lyrics-hindi")
        assertTrue(rule.onAllNodesWithText("\u0928\u093e\u0935 \u0938\u094b\u0924\u0940 \u0939\u0948").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("English").performClick(); waitFor("English letters") { seen("Raat bhar") }; settle(); shot("lyrics-english"); assertEquals(1, app.settings.letters.value)
        rule.onNodeWithText("Share").performClick(); waitFor("the sheet") { seen("Share as text") && has("The picture") }; settle(); shot("lyrics-share-english")
        rule.onNodeWithText("Share as text").performClick(); var sent: android.content.Intent? = null
        waitFor("sent") { sent = sent ?: shadowOf(app).nextStartedActivity ?: shadowOf(rule.activity).nextStartedActivity; sent != null }
        @Suppress("DEPRECATION") val text = sent!!.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!.getStringExtra(android.content.Intent.EXTRA_TEXT)!!
        assertTrue(text, text.startsWith("Nadi ke kinaare") && song.title in text); app.settings.letters.value = 0
    }

    /** With a list going, its songs give way to ones like this, and the song isn't started again. */
    @Test fun similarSongsReplaceWhatsNext() {
        val list = (0 until 20).map { app.music.song(it) }
        open(10); rule.runOnUiThread { nav.openSong(list[2], list, "Mine") }; waitFor("the song") { player.watch.value != null }
        rule.runOnUiThread { player.exo.seekTo(40_000) }; settle(); val had = app.music.radios.size; val asked = app.videos.opened.size
        rule.onAllNodesWithText("Similar songs").onLast().performClick(); waitFor("others") { player.upNext.value.next()?.id?.startsWith("r") == true }
        assertEquals(list[2].id, app.music.radios.last()); assertEquals(had + 1, app.music.radios.size); assertEquals(list[2].id, player.video.value!!.id)
        assertTrue("from where it was", player.exo.currentPosition >= 39_000); assertEquals("not opened again", asked, app.videos.opened.size); assertTrue(list.none { s -> player.upNext.value.left.any { it.id == s.id } })
        waitFor("it's said") { org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == "Similar songs are next" }
        // Of another song: that one starts.
        rule.runOnUiThread { player.similar(list[7]) }; waitFor("the other") { player.video.value?.id == list[7].id && player.upNext.value.next()?.id?.startsWith("r") == true }
    }

    @Test fun driveMode() {
        open(10); rule.runOnUiThread { app.library.played(app.music.song(3)); nav.drive = true }; waitFor("it") { seen("Drive mode") }
        assertTrue(seen("Ready when you are")); rule.onNodeWithContentDescription("Leave drive mode").assertIsDisplayed()
        rule.runOnUiThread { nav.openSong(app.music.song(2), (0 until 6).map { app.music.song(it) }, "Mine") }; waitFor("the song") { player.watch.value != null }; shot("drive")
        rule.onNodeWithContentDescription("Next song").performClick(); waitFor("next") { player.video.value?.id == app.music.song(3).id }
        rule.onAllNodes(isRoot()).onLast().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.2f, height * 0.4f)); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(width * 0.08f, 0f)) }; up() }; waitFor("a swipe goes back") { player.video.value?.id == app.music.song(2).id }
        rule.onNodeWithText("Say a song").performClick(); assertTrue(said != null)
        rule.onNodeWithContentDescription("Leave drive mode").performClick(); settle(); assertFalse(nav.drive)
    }

    @Test @Config(qualifiers = "w892dp-h412dp-land-night-xxhdpi") fun driveModeOnItsSide() { open(10); rule.runOnUiThread { nav.openSong(app.music.song(2)); nav.drive = true }; waitFor("it") { seen("Say a song") && player.watch.value != null }; shot("drive-side"); rule.onNodeWithText("Say a song").assertIsDisplayed() }

    @Test fun songsOnThisDevice() {
        app.signIn(); waitFor("sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        open(10); rule.runOnUiThread { nav.push(Page.OnPhone) }; waitFor("it asks") { seen("Allow") }; shot("device-ask")
        val s = (1..3L).map { LocalSongs.song(it, "My file $it", "Me", 1, 200_000) }; assertTrue(s[0].local); assertFalse(app.music.song(1).local)
        val asked = app.videos.opened.size
        rule.runOnUiThread { nav.openSong(s[0], s, "On this device") }; waitFor("it plays") { player.watch.value?.audioUrl == "content://media/external/audio/media/1" }; settle(); shot("device-song")
        assertEquals("My file 1", player.video.value!!.title); assertEquals("YouTube isn't asked", asked, app.videos.opened.size); assertTrue(app.music.radios.none { "local" in it }); assertFalse(seen("Radio"))
        assertTrue(app.library.data.value.history.none { it.video.local }); rule.runOnUiThread { player.next() }; waitFor("the next file") { player.watch.value?.video?.id == s[1].id }
        assertTrue(app.youTube.pings.isEmpty())
    }

    @Test fun podcastsAndYourYear() {
        open(13); rule.runOnUiThread { nav.push(Page.Podcasts) }; waitFor("shows") { seen("Morning stories") && seen("Episode 1") }; shot("podcasts")
        rule.onNodeWithText("Episode 1", substring = true).performClick(); waitFor("it plays") { player.video.value?.id == "episode1___" }; assertTrue(player.upNext.value.song)
        rule.runOnUiThread { nav.watchOpen = false; (0 until 9).forEach { i -> repeat(9 - i) { app.months.heard(app.music.song(i), 200_000L, again = true) } }; nav.push(Page.YearOf("${LocalDate.now().year}")) }; waitFor("the year") { seen("You listened for") }; shot("year")
    }

    @Test fun didYouMeanAndTheRightSong() {
        fun s(id: String, t: String, by: String, plays: String, made: MusicItem.Made = MusicItem.Made.SONG, place: MusicItem.Place = MusicItem.Place.LIST) = MusicItem.Song(Video(id.padEnd(11, '_'), t, by, thumb = "https://lh3.googleusercontent.com/$id=w544-h544", durationSec = 216), made = made, place = place, plays = plays)
        app.signIn(); waitFor("sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        app.music.plain = MusicPage(listOf(MusicShelf("Top result", listOf(s("vid", "Cigarette", "Mr. Doss, Farhan Khan", "", MusicItem.Made.VIDEO, MusicItem.Place.CARD), s("farhan", "Cigarette", "Farhan Khan, Mr Doss", "9.9M plays")))), meant = "cigarettes")
        open(10); rule.runOnUiThread { nav.look("cigarette") }; waitFor("the song on top") { seen("9.9M plays") }; settle(); shot("search")
        rule.onNodeWithText("Song • Farhan Khan, Mr Doss • 3:36 • 9.9M plays").assertExists(); assertTrue(seen("Did you mean")); rule.onNodeWithText("cigarettes").performClick(); waitFor("asked again") { app.music.asked.last() == "cigarettes" }
    }

    // ---- Video Play Preview ----

    @Test fun theUppermostOnePlaysItself() {
        val st = SilentStage(); fun r(t: Float) = androidx.compose.ui.geometry.Rect(0f, t, 400f, t + 225f)
        st.at["a"] = video("a") to r(-60f); st.at["b"] = video("b") to r(560f); st.at["c"] = video("c").copy(live = true) to r(110f); st.at["d"] = video("d") to r(260f)
        assertEquals("the upper of two", video("d").id, st.first(100f, 800f)!!.id); st.on = "b__________"; assertEquals("one that plays, plays on", "b__________", st.first(100f, 800f)!!.id)
        assertNull("none is wholly in sight", st.first(270f, 700f)); assertNull(SilentStage.placeOf("b__________"))
        app.settings.preview.value = true
        open(); waitFor("Home") { model.home("All").items.isNotEmpty() }; waitFor("the first is asked for") { (model.home("All").items.first() as com.keval.music.core.vids.Hit.V).video.id in app.videos.linked }
        assertNull("it isn't the player's", player.video.value); assertTrue("nor watched", app.library.data.value.history.isEmpty())
        val n = app.videos.opened.size; video(video("film")); settle(3_000); assertTrue("nothing beside an open video", app.videos.opened.size <= n + 2)
    }

    @Test fun itsSwitches() {
        open(); rule.runOnUiThread { nav.push(Page.Settings) }; waitFor("settings") { seen("Settings") }
        fun row(t: String) = rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText(t))
        row("Video Play Preview"); assertFalse(seen("Only on Wi-Fi")); rule.onNodeWithText("Video Play Preview").performClick(); settle(); assertTrue(app.settings.preview.value)
        row("Only on Wi-Fi"); shot("preview-settings"); assertFalse(app.settings.previewWifi.value); rule.onNodeWithText("Only on Wi-Fi").performClick(); settle(); assertTrue(app.settings.previewWifi.value)
        // Off until switched on, since every preview asks YouTube for a video.
        val fresh = { old: Int? -> app.getSharedPreferences("vids", 0).edit().remove("preview").apply { if (old == null) remove("silentPlay") else putInt("silentPlay", old) }.commit(); com.keval.vids.data.Settings(app).preview.value }
        assertFalse(fresh(null)); assertFalse(fresh(1)); assertFalse(fresh(0))
    }

    @Test fun whatLiesOverIt() {
        val st = SilentStage(); st.hasWords = true; st.said = "मुझे इतना बड़ा बनना है कि हमारे फेलियर\nका मतलब होगा देश की इकोनॉमी का फेलियर"; var to = -1L
        rule.setContent { VidsTheme(dark = true) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(androidx.compose.ui.graphics.Color(0xFF3B5A4C))) { com.keval.vids.ui.PreviewOver(st, 20_000, 68_000, 40_000) { to = it } } } }
        assertTrue("captions while it's silent", seen("मुझे इतना")); assertTrue("what's left", seen("0:48")); shot("preview")
        rule.onNodeWithContentDescription("Turn the sound on").performClick(); settle(); assertTrue(st.sound); assertFalse("not with sound", seen("मुझे इतना")); shot("preview-sound")
        rule.onNodeWithContentDescription("Show captions").performClick(); settle(); assertTrue(seen("मुझे इतना"))
        rule.onNodeWithContentDescription("Turn the sound off").performClick(); rule.onNodeWithContentDescription("Hide captions").performClick(); settle(); assertFalse(seen("मुझे इतना"))
        rule.onAllNodes(isRoot()).onFirst().performTouchInput { val y = width * 9f / 16f - 6f; down(androidx.compose.ui.geometry.Offset(width * 0.3f, y)); repeat(4) { moveBy(androidx.compose.ui.geometry.Offset(width * 0.05f, 0f)) }; up() }; settle(); assertTrue("$to", to in 30_000..37_000)
        val hi = Caption("Hindi", "hi", "h", "text/vtt", true); val en = Caption("English", "en", "e", "text/vtt", false); val own = Caption("Hindi", "hi", "o", "text/vtt", false)
        assertEquals("o", com.keval.vids.ui.spoken(listOf(en, hi, own))!!.url); assertEquals("the spoken language", "h", com.keval.vids.ui.spoken(listOf(en, hi))!!.url); assertEquals("e", com.keval.vids.ui.spoken(listOf(en))!!.url); assertNull(com.keval.vids.ui.spoken(emptyList()))
    }

    /** Too many requests and YouTube refuses the whole connection, as it did on 26 December 2026. */
    @Test fun previewsAskForLittle() {
        app.settings.preview.value = true; open(); waitFor("Home") { model.home("All").items.isNotEmpty() }
        waitFor("the first") { app.videos.linked.isNotEmpty() }; settle(9_000); repeat(20) { settle(500); Thread.sleep(10) }
        assertTrue("it and at most the next one: ${app.videos.linked}", app.videos.linked.size <= 2); assertEquals("nothing the long way", 0, app.videos.opened.size)
    }

    /** Refused: YouTube's own player takes the picture's place, and YouTube's app is one tap away. */
    @Test fun youTubesOwnPlayerStandsIn() {
        app.videos.refuse = true; open(); waitFor("Home") { model.home("All").items.isNotEmpty() }
        rule.runOnUiThread { nav.openVideo(video("film")) }; waitFor("the refusal") { player.error.value != null }; settle(1_000)
        assertTrue(seen("Playing in YouTube's own player")); assertFalse("no words over it", seen("Tap to retry")); shot("official")
        rule.onNodeWithText("Open in YouTube").performClick(); settle()
        org.robolectric.Shadows.shadowOf(app).nextStartedActivity.let { assertEquals("com.google.android.youtube", it.`package`); assertEquals("https://www.youtube.com/watch?v=" + video("film").id, it.dataString) }
        app.videos.refuse = false; rule.onNodeWithText("Try again in Duet").performClick(); waitFor("it plays here") { player.error.value == null && player.watch.value != null }; settle(); assertFalse(seen("Playing in YouTube's own player"))
        // An ordinary problem stays Duet's own words.
        assertFalse(com.keval.vids.ui.Official.fits("You're offline. Check your internet connection.")); assertFalse(com.keval.vids.ui.Official.fits(null))
        val o = com.keval.vids.ui.Official
        fun u(s: String): android.net.Uri { return android.net.Uri.parse(s) }
        assertTrue(o.stays(u(o.page("abcdefghijk")))); assertFalse(o.stays(u("https://www.youtube.com/watch?v=x"))); assertFalse(o.stays(u("http://www.youtube-nocookie.com/embed/x"))); assertFalse(o.known(u("https://ads.example.com/")))
        val ways = o.ways(u("https://www.youtube.com/watch?v=x"), song = false); assertTrue("never back into Duet", ways.all { it.`package` != null || it.selector != null })
    }

    @Test fun whenYouTubeRefusesItIsLeftAlone() {
        var now = 0L; val asked = ArrayList<String>(); var refuse = false; val videos = app.videos; fun w(id: String) = videos.watch(id)
        val c = object : com.keval.music.core.vids.VideoCatalog(okhttp3.OkHttpClient()) {
            private fun go(id: String): com.keval.music.core.vids.Watch { asked += id; if (refuse) throw com.keval.music.core.vids.RefusedException(); return w(id) }
            override fun links(id: String) = go(id); override fun watch(id: String) = go(id)
        }
        val d = com.keval.vids.player.Details(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), c) { now }
        fun links(id: String) = kotlinx.coroutines.runBlocking { d.links(id) }
        val names = (1..40).map { "v$it" }; names.forEach { links(it); links(it) }; assertEquals("30 in half an hour, each once", 30, asked.size)
        now += 31 * 60_000L; asked.clear(); refuse = true; assertNull(links("a")); assertEquals(1, asked.size); assertTrue(d.resting)
        links("b"); d.ahead("c"); assertEquals("nothing more by itself", 1, asked.size)
        assertTrue("what you tap is still tried", kotlinx.coroutines.runBlocking { runCatching { d.get("mine") } }.exceptionOrNull() is com.keval.music.core.vids.RefusedException); assertEquals(2, asked.size)
        now += 61 * 60_000L; refuse = false; assertFalse(d.resting); assertTrue(links("a") != null)
    }

    @Test fun whatIsSaidWhen() {
        val l = listOf(1_000L to "a", 3_000L to "b", 20_000L to "c").map { (t, w) -> com.keval.music.core.vids.Said(t, w) }
        assertEquals(listOf("", "a", "b", "b", "", "c"), listOf(0L, 1_000L, 3_100L, 8_900L, 9_100L, 20_500L).map { com.keval.vids.ui.saidAt(l, it) }); assertEquals("", com.keval.vids.ui.saidAt(emptyList(), 5))
    }

    @Test fun sharpPictures() {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>(); val old = "https://i.ytimg.com/vi/abcdefghijk/hq720.jpg?sqp=x"; val ancient = "https://i.ytimg.com/vi/ancient____/hqdefault.jpg"
        val loader = coil3.ImageLoader.Builder(app).components { add(com.keval.vids.data.SharpPictures()); add(object : coil3.intercept.Interceptor {
            override suspend fun intercept(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult { val u = chain.request.data as String; asked += u
                return if ("ancient" in u && "webp" in u) coil3.request.ErrorResult(null, chain.request, coil3.network.HttpException(coil3.network.NetworkResponse(404))) else coil3.request.SuccessResult(coil3.ColorImage(1, 9, 9), chain.request) } }) }.build()
        val ctx = app
        fun load(u: String, px: Int) = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { loader.execute(coil3.request.ImageRequest.Builder(ctx).data(u).size(px, px).build()) }
        load(old, 1080); load(old, 300); load(ancient, 1080); load(ancient, 1080); load("https://yt3.ggpht.com/a", 1080)
        assertEquals(listOf("https://i.ytimg.com/vi_webp/abcdefghijk/hq720.webp", old, "https://i.ytimg.com/vi_webp/ancient____/hq720.webp", ancient, ancient, "https://yt3.ggpht.com/a"), asked.toList())
    }
}
