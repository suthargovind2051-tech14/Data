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
    private var on: ActivityScenario<MainActivity>? = null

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
    private fun open(i: Intent = Intent(app, MainActivity::class.java)) { on = ActivityScenario.launch(i.setClass(app, MainActivity::class.java)); rule.waitForIdle() }
    private fun hear(words: String) { on!!.onActivity { a -> a.heard(words) { a.look(it) } }; rule.waitForIdle() }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private val now get() = app.player.video.value?.id.orEmpty()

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
        open(Intent("com.google.android.gms.actions.SEARCH_ACTION").putExtra(SearchManager.QUERY, "chai on Unskip"))
        settle { app.youTube.searched.contains("chai") && seen("Yours 1") }
        on!!.close()
        open(Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").putExtra(SearchManager.QUERY, "play my watch later"))
        settle { now.startsWith("later11") }
        rule.runOnUiThread { app.player.close() }
        on!!.recreate(); rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        assertNull("not again when the screen is made anew", app.player.video.value)
    }

    @Test fun aRemotesMicrophoneButton() {
        open()
        on!!.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SEARCH)) }
        settle { seen("Search Unskip") }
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
