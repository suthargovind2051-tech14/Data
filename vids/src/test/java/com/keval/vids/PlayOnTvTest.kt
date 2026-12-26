package com.keval.vids

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.music.core.tv.Ask
import com.keval.music.core.tv.Doing
import com.keval.music.core.tv.Keys
import com.keval.music.core.tv.PhoneEnd
import com.keval.music.core.tv.TvEnd
import com.keval.vids.tv.FoundTv
import com.keval.vids.tv.TvRemote
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Root
import com.keval.vids.ui.TvCode
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.MainScope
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Play on TV: the phone's side against a stand-in TV, and the TV's side against a stand-in phone, over real lines. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeApp::class, qualifiers = "w412dp-h892dp-port-night-xxhdpi")
class PlayOnTvTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = rule.activity.application as FakeApp
    private val player get() = app.player
    private val nav = Nav(Nav.MUSIC)
    private class Mem(override val id: String, override val name: String) : Keys {
        val all = ConcurrentHashMap<String, ByteArray>()
        override fun get(id: String) = all[id]; override fun put(id: String, name: String, key: ByteArray) { all[id] = key }; override fun forget(id: String) { all.remove(id) }
    }
    @Volatile private var code: String? = null
    private val asks = CopyOnWriteArrayList<Ask>()
    private var tv: TvEnd? = null
    private val host = object : Host { override fun setFullscreen(on: Boolean) {}; override fun hideBars(hide: Boolean) {}; override fun enterPip() {}; override fun voiceSearch(onResult: (String) -> Unit) {}; override fun askNotifications() {}; override fun lightStatusBar(light: Boolean) {} }

    @Before fun ready() { shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java)); Pictures.install(app) }
    @After fun stop() { rule.runOnUiThread { app.remote.disconnect(); app.receiver.stop(); app.playerNow?.close() }; tv?.close() }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!check()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what: ${app.remote.state.value}, $asks"); rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); Thread.sleep(15) }
    }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private fun shot(n: String) { rule.mainClock.advanceTimeBy(700); rule.waitForIdle(); rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/tv-link/$n.png") }

    @Test fun aSongGoesToTheTvAndBack() {
        val end = TvEnd(Mem("tv-0000001", "Living room TV"), { c, _ -> code = c }) { asks += it }.also { tv = it }
        val model = rule.runOnUiThread { AppModel(MainScope()) }
        rule.setContent { VidsTheme(dark = true) { Root(nav, model, host, false) } }
        val song = app.music.song(2)
        rule.runOnUiThread { nav.openSong(song, (0 until 6).map { app.music.song(it) }, "My list") }
        waitFor("the song") { player.watch.value != null }
        rule.mainClock.advanceTimeBy(900); rule.waitForIdle(); shot("0-player")
        rule.runOnUiThread { player.exo.seekTo(61_000) }
        rule.onNodeWithContentDescription("Play on TV").performClick(); waitFor("the page") { seen("Play on TV") }
        rule.runOnUiThread { app.remote.add(FoundTv("Living room TV", "127.0.0.1", end.port)) }
        waitFor("the TV") { seen("Living room TV") }; shot("1-tvs")
        rule.onNodeWithText("Living room TV").performClick()
        waitFor("the code") { seen("Type the code on Living room TV") && code != null }; shot("2-code")
        rule.onNodeWithContentDescription("Code on the TV").performTextInput(code!!)
        waitFor("it's there") { asks.any { it.what == Ask.PLAY } }
        asks.first { it.what == Ask.PLAY }.let { a -> assertEquals(song.id, a.videos[a.at].id); assertTrue("the list, and the radio after it", a.videos.size >= 6); assertTrue(a.song); assertTrue("${a.ms}", a.ms >= 61_000); assertEquals("My list", a.title) }
        waitFor("silent here") { player.video.value == null && !nav.watchOpen }
        end.tell(Doing(song, playing = true, ms = 62_000, length = 320_000, song = true))
        waitFor("the remote") { app.remote.doing.value.length == 320_000L && seen("On Living room TV") }; shot("3-remote")
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Pause on TV")).onLast().performClick(); waitFor("pause") { asks.last().what == Ask.PAUSE }
        rule.onNodeWithContentDescription("Next").performClick(); waitFor("next") { asks.last().what == Ask.NEXT }
        // What's picked now goes there too, and nothing plays here.
        rule.runOnUiThread { nav.tvOpen = false; nav.openVideo(video("film")) }
        waitFor("the video") { asks.last().let { it.what == Ask.PLAY && it.videos[0].id == "film_______" && !it.song } }
        assertNull(player.video.value); waitFor("the remote again") { nav.tvOpen && !nav.watchOpen }
        rule.runOnUiThread { nav.tvOpen = false }; end.tell(Doing(song, playing = true, ms = 100_000, length = 320_000, song = true)); waitFor("back to a song") { app.remote.doing.value.ms == 100_000L }
        rule.mainClock.advanceTimeBy(600); shot("4-strip")
        // Back here, from the same second.
        rule.runOnUiThread { app.remote.bringBack() }
        waitFor("it stops there") { asks.last().what == Ask.STOP }
        waitFor("it plays here") { player.video.value?.id == song.id && player.watch.value != null }
        assertEquals(TvRemote.State.Off, app.remote.state.value)
    }

    @Test fun aTvThatGoesAwayIsSaid() {
        val end = TvEnd(Mem("tv-0000001", "TV"), { c, _ -> code = c }) { asks += it }.also { tv = it }
        rule.runOnUiThread { app.remote.connect(FoundTv("TV", "127.0.0.1", end.port)) }
        waitFor("the code") { code != null && app.remote.state.value is TvRemote.State.Code }; app.remote.typed(code!!)
        waitFor("on") { app.remote.on }
        end.close(); waitFor("gone") { app.remote.state.value == TvRemote.State.Failed("The connection to the TV ended.") }
        rule.runOnUiThread { player.open(video("here")) }; waitFor("it plays here again") { player.video.value?.id == "here_______" }
    }

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun theTvDoesWhatThePhoneAsks() {
        rule.setContent { VidsTheme(dark = true) { TvCode() } }
        val here = app.receiver; rule.runOnUiThread { here.start() }; val port = here.port
        val doing = CopyOnWriteArrayList<Doing>(); var phone: PhoneEnd? = null; var failed: Throwable? = null
        kotlin.concurrent.thread { runCatching { PhoneEnd.open("127.0.0.1", port, Mem("phone-0001", "Somebody's phone"), { while (here.code.value == null) Thread.sleep(10); val c = here.code.value!!.first; while (code == null) Thread.sleep(10); c }, { doing += it }, {}) }.onSuccess { phone = it }.onFailure { failed = it } }
        waitFor("the code") { if (failed != null) throw failed!!; app.receiver.code.value != null }; shot("5-code-on-tv"); assertTrue(seen("Somebody's phone wants to play here"))
        code = "go"; waitFor("connected $failed") { phone != null || failed != null }; assertNull(failed); assertNull(app.receiver.code.value)
        val p = phone!!
        fun say(a: Ask) = kotlin.concurrent.thread { p.say(a) }.join()
        val picks = player.picks.value
        say(Ask(Ask.PLAY, listOf(video("one"), video("two"), video("three")), at = 1, ms = 30_000, song = true, title = "Mine"))
        waitFor("it plays") { player.video.value?.id == "two________" && player.watch.value != null }
        assertTrue(player.upNext.value.song); assertTrue("its screen opens", player.picks.value > picks)
        waitFor("the phone hears") { doing.any { it.video?.id == "two________" && it.song } }
        say(Ask(Ask.PAUSE)); waitFor("paused") { !player.exo.playWhenReady }
        say(Ask(Ask.RESUME)); waitFor("on") { player.exo.playWhenReady }
        say(Ask(Ask.NEXT)); waitFor("next") { player.video.value?.id == "three______" }
        say(Ask(Ask.STOP)); waitFor("stopped") { player.video.value == null }
        p.close()
        rule.runOnUiThread { app.receiver.stop() }; assertEquals(0, app.receiver.port); assertFalse(app.remote.on)
    }
}
