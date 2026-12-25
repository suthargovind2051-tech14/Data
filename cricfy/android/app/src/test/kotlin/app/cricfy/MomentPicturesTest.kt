package app.cricfy

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.cricfy.data.Me
import app.cricfy.data.Person
import app.cricfy.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Each big moment at three points in time, and the promise that it ends by itself. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [36], qualifiers = "w392dp-h700dp-notnight-xhdpi")
class MomentPicturesTest {
    @get:Rule val ui = createComposeRule()

    @Test fun moments() {
        val app = ApplicationProvider.getApplicationContext<App>(); val stage = Stage(app.feel, false)
        ui.setContent { CricFyTheme(false, false) { CompositionLocalProvider(LocalStage provides stage, LocalRepo provides app.repo) { Box(Modifier.fillMaxSize().background(pal.bg)) { MomentLayer() } } } }
        val me = Me("1", "Arjun Mehta", "arjun_11", age = 28, phone = "", upiId = ""); val spots = List(6) { Offset(120f + it * 105, 420f + it % 2 * 120) }; val from = Offset(392f, 1150f)
        val shot = Bitmap.createBitmap(300, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2A9D60.toInt()) }.let { it.asImageBitmap() }
        ui.mainClock.autoAdvance = false
        for ((name, play) in listOf<Pair<String, () -> Unit>>("invites" to { stage.invites(from, spots) }, "coins" to { stage.coins(from, spots) }, "plane" to { stage.plane(shot, Rect(240f, 500f, 540f, 1140f), Offset(392f, 90f)) }, "paid" to { stage.paid(Offset(392f, 600f)) }, "settled" to { stage.settled(Rect(40f, 200f, 740f, 650f)) }, "friend" to { stage.newFriend(me, Person("2", "Rahul Shah", "rahul_7")) })) {
            ui.runOnIdle { play() }; ui.mainClock.advanceTimeByFrame(); ui.mainClock.advanceTimeByFrame(); assertEquals(name, 1, stage.playing.size); val ms = stage.playing[0].ms.toLong(); assertTrue(name, ms <= 2600)
            for ((i, part) in listOf(.2f, .3f, .25f).withIndex()) { ui.mainClock.advanceTimeBy((ms * part).toLong()); save("m-$name-$i") }
            ui.mainClock.advanceTimeBy(ms); assertEquals("$name ends", 0, stage.playing.size)
        }
    }
    private fun save(n: String) { val d = File(System.getProperty("CRICFY_SHOTS") ?: return).apply { mkdirs() }; File(d, "$n.png").outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) } }
}
