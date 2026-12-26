package com.keval.vids

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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

/** What's said to the app's own microphone, to a remote's, and through the assistant. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], application = FakeApp::class, qualifiers = "w411dp-h891dp-port-xhdpi-finger")
class VoiceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private var on: ActivityScenario<AppActivity>? = null

    @Before fun ready() {
        Pictures.install(app)
        shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        rule.runOnUiThread { app.signIn() }
        settle { app.account.state.value.lastSync > 0 }
    }
    @After fun stop() { rule.runOnUiThread { app.player.close() }; on?.close() }

    private fun settle(ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!ok()) { check(System.currentTimeMillis() < end) { "timed out" }; rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); Thread.sleep(20) }
    }
    private fun open(i: Intent = Intent(app, AppActivity::class.java)) { on = ActivityScenario.launch(i.setClass(app, AppActivity::class.java)); rule.waitForIdle() }
    private fun hear(words: String) { on!!.onActivity { a -> a.heard(words) { a.look(it) } }; rule.waitForIdle() }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private val now get() = app.player.video.value?.id.orEmpty()

    /** A link that names a moment starts there. */
    @Test fun aLinkWithATime() {
        open(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://youtu.be/dQw4w9WgXcQ?si=abc&t=95")))
        settle { app.player.watch.value?.video?.id == "dQw4w9WgXcQ" && app.player.exo.currentPosition == 95_000L }
    }

    @Test fun theMicrophonePlaysFindsAndSteers() {
        open()
        hear("Kesariya chalao")
        settle { now.startsWith("found11") }
        assertEquals("kesariya", app.youTube.searched.last().lowercase())
        settle { app.player.upNext.value.next() != null }
        hear("agla gaana")
        settle { now.startsWith("mine13") }
        hear("पिछला गाना चलाओ")
        settle { now.startsWith("found11") }
        hear("roko")
        assertFalse(app.player.exo.playWhenReady)
        hear("chalao")
        assertTrue(app.player.exo.playWhenReady)
        hear("mere liked videos dikhao")
        settle { seen("Liked videos") }
        hear("paneer recipe")
        settle { seen("Yours 1") }
        assertEquals("paneer recipe", app.youTube.searched.last())
    }

    @Test fun theAssistantCanPlayAndSearchAndIsHeardOnce() {
        open(Intent("com.google.android.gms.actions.SEARCH_ACTION").putExtra(SearchManager.QUERY, "chai on Duet"))
        settle { app.youTube.searched.contains("chai") && seen("Yours 1") }
        on!!.close()
        open(Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").putExtra(SearchManager.QUERY, "play my watch later"))
        settle { now.startsWith("later11") }
        rule.runOnUiThread { app.player.close() }
        on!!.recreate(); rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        assertNull("not again when the screen is made anew", app.player.video.value)
    }

    @Test fun itSaysWhatItPlays() {
        open()
        hear("play kal ho na ho in duet")
        settle { now.startsWith("found11") && app.speaker.last == "Okay, playing kal ho na ho on Duet" }
        assertEquals("kal ho na ho", app.youTube.searched.last())
        hear("next")
        assertEquals("a command isn't answered", "Okay, playing kal ho na ho on Duet", app.speaker.last)
        hear("play my liked videos")
        settle { now.startsWith("like11") && app.speaker.last == "Okay, playing your liked videos on Duet" }
        app.settings.speak.value = false
        hear("play my watch later")
        settle { now.startsWith("later11") }
        assertEquals("switched off", "Okay, playing your liked videos on Duet", app.speaker.last)
        app.settings.speak.value = true
    }

    @Test fun theAssistantSpeaksForItself() {
        open(Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").putExtra(SearchManager.QUERY, "play kal ho na ho on Duet"))
        settle { now.startsWith("found11") }
        assertEquals("kal ho na ho", app.youTube.searched.last())
        assertNull(app.speaker.last)
    }

    @Test fun aRemotesMicrophoneButton() {
        open()
        on!!.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SEARCH)) }
        settle { seen("Search Duet") }
        assertNull("no recogniser here: the search page", shadowOf(app).nextStartedActivity)
        val ear = ComponentName("some.ear", "Ear")
        shadowOf(app.packageManager).addActivityIfNotPresent(ear)
        shadowOf(app.packageManager).addIntentFilterForActivity(ear, IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        app.settings.voiceLang.value = 2
        on!!.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOICE_ASSIST)) }
        val i = shadowOf(app).nextStartedActivity
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, i.action)
        assertEquals("hi-IN", i.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
    }
}
