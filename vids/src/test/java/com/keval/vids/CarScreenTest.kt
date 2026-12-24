package com.keval.vids

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDisplayManager

/** The app on a parked car's own display, opened, left and closed the way Android Auto does it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = FakeApp::class, qualifiers = "w411dp-h891dp-port-mdpi-finger")
class CarScreenTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private var car: ActivityController<CarActivity>? = null

    @Before fun ready() {
        Pictures.install(app)
        shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        rule.runOnUiThread { app.signIn() }
        settle("sync") { app.account.state.value.lastSync > 0 }
    }
    @After fun stop() {
        rule.runOnUiThread { runCatching { car?.pause()?.stop()?.destroy() }; app.player.close(); app.player.inCar = false }
        // What's still on its way to Compose would be lost with this test's looper, and stall the next one.
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun settle(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!ok()) { check(System.currentTimeMillis() < end) { "timed out: $what" }; rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); Thread.sleep(20) }
    }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private fun shot(n: String) { rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle(); rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/car-screens/$n.png") }

    /** Android Auto puts the app on a display of its own and brings it to the front. */
    private fun open(size: String) {
        val id = ShadowDisplayManager.addDisplay("$size-mdpi")
        rule.runOnUiThread {
            val c = Robolectric.buildActivity(CarActivity::class.java, Intent(Intent.ACTION_MAIN), ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle())
            car = c
            c.create()
            assertEquals("on the car's display", id, c.get().display!!.displayId)
            c.start().resume().visible()
        }
        rule.waitForIdle()
    }
    private val picture get() = C.TRACK_TYPE_VIDEO !in app.player.exo.trackSelectionParameters.disabledTrackTypes

    private fun tour(name: String, size: String) {
        open(size)
        settle("Home") { seen("Suggested 1") }
        shot("$name-1-home")
        rule.onAllNodesWithText("Suggested 1").onFirst().performClick()
        settle("the video") { app.player.watch.value != null }
        assertTrue(app.player.onCar.value && picture)
        shot("$name-2-video")
        // Opened filling the screen, as on any screen shaped like a film: the page is one tap away.
        if (!seen("Subscribe") && !seen("Subscribed")) {
            if (rule.onAllNodesWithContentDescription("Full screen").fetchSemanticsNodes().isEmpty()) rule.onAllNodes(isRoot()).onLast().performClick()
            rule.mainClock.advanceTimeBy(400); rule.onNodeWithContentDescription("Full screen").performClick(); rule.waitForIdle()
        }
        settle("the page") { seen("Subscribe") || seen("Subscribed") }
        shot("$name-3-page")
        assertFalse("sharing is for the phone", seen("Share"))
        rule.runOnUiThread { car!!.get().onBackPressedDispatcher.onBackPressed() }; rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Search").onFirst().performClick()
        settle("the keys") { rule.onAllNodesWithContentDescription("Key q").fetchSemanticsNodes().isNotEmpty() }
        "chai".forEach { rule.onNodeWithContentDescription("Key $it").performClick() }
        shot("$name-4-search")
        rule.onNodeWithContentDescription("Key Search").performClick()
        settle("results") { seen("Yours 1") }
        assertEquals("chai", app.youTube.searched.last())
        shot("$name-5-results")
    }
    /** A sharp but low screen, where little height is left. */
    @Test fun wideAndLow() = tour("low", "w960dp-h300dp-land")
    @Test fun small800x480() = tour("800x480", "w800dp-h480dp-land")
    @Test fun wide() = tour("wide", "w1920dp-h484dp-land")
    @Test fun upright() = tour("upright", "w1042dp-h1080dp-port")
    @Test fun usual1280x720() = tour("1280x720", "w1280dp-h720dp-land")

    /** Sound in the car, then parked with the picture, then off again: one video all along, nothing starts over. */
    @Test fun parkingAndDrivingOffKeepsThePlace() {
        rule.runOnUiThread { app.player.inCar = true; app.settings.background.value = false; app.player.pick(video("song1")) }
        settle("the sound") { app.player.watch.value != null }
        assertFalse("nobody sees a picture yet", picture)
        val watch = app.player.watch.value
        open("w800dp-h480dp-land")
        settle("its picture") { picture && app.player.onCar.value }
        assertTrue("straight to what's playing", rule.onAllNodesWithContentDescription("Full screen").fetchSemanticsNodes().isNotEmpty())
        assertEquals(watch, app.player.watch.value)
        // The phone in your hand meanwhile, and locked again.
        rule.runOnUiThread { app.player.onForeground(); app.player.onBackground() }
        assertTrue("the car keeps its picture", picture && app.player.exo.playWhenReady)
        // The car moves: Android Auto closes the screen.
        rule.runOnUiThread { car!!.pause() }
        assertFalse("no picture from the first moment", picture)
        assertFalse(app.player.onCar.value)
        rule.runOnUiThread { car!!.stop().destroy(); car = null }
        assertTrue("the sound goes on", app.player.exo.playWhenReady)
        assertEquals(watch, app.player.watch.value)
        rule.runOnUiThread { app.settings.background.value = true }
    }

    @Test fun onThePhoneItselfItsThePhonesScreen() {
        rule.runOnUiThread { car = Robolectric.buildActivity(CarActivity::class.java).create() }
        assertTrue(car!!.get().isFinishing)
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        assertFalse(app.player.onCar.value)
        car = null
    }

    @Test fun declaredForAParkedCarAndCanBeSwitchedOff() {
        val pm = app.packageManager
        val parked = Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.CAR_LAUNCHER").setPackage(app.packageName)
        fun found() = pm.queryIntentActivities(parked, 0).map { it.activityInfo.name }
        assertEquals(listOf(CarActivity::class.java.name), found())
        assertEquals("said to be what it is", android.content.pm.ApplicationInfo.CATEGORY_VIDEO, app.applicationInfo.category)
        assertEquals("not a second icon on the phone", 1, pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0).size)
        CarActivity.offer(app, false)
        assertFalse(CarActivity.isOffered(app))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(ComponentName(app, CarActivity::class.java)))
        CarActivity.offer(app, true)
        assertTrue(CarActivity.isOffered(app))
        // And the music side stays as it was.
        val media = pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(app.packageName), 0)
        assertNotEquals(0, media.size)
    }

    @Test fun signingInIsForThePhone() {
        open("w800dp-h480dp-land")
        settle("Home") { seen("Suggested 1") }
        rule.runOnUiThread { app.account.requestSignIn() }
        settle("where to sign in") { seen("Open Vidzee on your phone to sign in.") }
        shot("800x480-6-sign-in")
    }
}
