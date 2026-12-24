package com.keval.vids

import android.content.pm.PackageManager
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Screens
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real start screen: which layout a device gets, changing it, and being asked. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], application = FakeApp::class)
class LayoutTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private lateinit var on: ActivityScenario<MainActivity>
    @org.junit.Before fun pictures() = Pictures.install(app)
    @After fun stop() { on.close() }

    private fun open(vararg features: Pair<String, Boolean>) {
        features.forEach { shadowOf(app.packageManager).setSystemFeature(it.first, it.second) }
        on = ActivityScenario.launch(MainActivity::class.java)
        settle()
    }
    private fun settle() { repeat(20) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); Thread.sleep(20) } }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    /** Only the touch layout has a bell. */
    private val touch get() = rule.onAllNodesWithContentDescription("Notifications").fetchSemanticsNodes().isNotEmpty()
    private fun arrow() { on.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)) }; settle() }
    private val phone = arrayOf(PackageManager.FEATURE_TOUCHSCREEN to true, PackageManager.FEATURE_TELEPHONY to true)

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aTvGetsTheTvView() {
        open()
        assertFalse(touch)
        assertFalse("the remote starts on a video, not in the menu", seen("Subscriptions"))
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi-notouch")
    fun aBoxThatDoesntSaySoToo() { open(PackageManager.FEATURE_TOUCHSCREEN to false, PackageManager.FEATURE_TELEPHONY to false); assertFalse(touch) }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi-finger")
    fun aPhoneAndTheChoiceInSettings() {
        open(*phone)
        assertTrue(touch)
        rule.runOnUiThread { app.settings.layout.value = Screens.TV }
        settle()
        assertFalse("changes right away", touch)
        rule.runOnUiThread { app.settings.layout.value = Screens.AUTO }
        settle()
        assertTrue(touch)
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi-finger")
    fun aRemoteOnTheTouchViewIsAskedOnce() {
        open(*phone)
        assertTrue(touch)
        arrow()
        rule.onNodeWithText("Switch to TV view").performClick()
        settle()
        assertEquals(Screens.TV, app.settings.layout.value)
        assertFalse(touch)
        rule.runOnUiThread { app.settings.layout.value = Screens.AUTO }
        settle()
        arrow()
        assertFalse("only once", seen("Switch to TV view"))
    }
}
