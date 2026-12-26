package com.keval.vids

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.vids.ui.HeroLight
import com.keval.vids.ui.SideTheme
import com.keval.vids.ui.Tints
import com.keval.vids.ui.VidsTheme
import com.keval.vids.ui.aura
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The page's colour, looked at frame by frame: it never jumps. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeApp::class, qualifiers = "w200dp-h400dp-port-night-mdpi")
class MeltTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val red = "https://example.com/red"; private val blue = "https://example.com/blue"; private val pale = "https://example.com/pale"

    private fun colours() {
        val c = mapOf(red to 0xFFE01040.toInt(), blue to 0xFF1540C8.toInt(), pale to 0xFFE8E4DC.toInt())
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(rule.activity).components { add(object : coil3.intercept.Interceptor {
            override suspend fun intercept(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult = coil3.request.SuccessResult(coil3.ColorImage(c.getValue(chain.request.data as String), 32, 32), chain.request) }) }.build())
        kotlinx.coroutines.runBlocking { c.keys.forEach { Tints.of(rule.activity, it) } }
    }
    private fun look(): Int { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(Canvas(b)) }; return b.getPixel(v.width / 2, 40) }
    private fun far(a: Int, b: Int) = listOf(16, 8, 0).maxOf { s -> abs((a shr s and 0xff) - (b shr s and 0xff)) }
    private fun frames(n: Int): List<Int> = List(n) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); look() }
    private fun List<Int>.steepest() = zipWithNext { a, b -> far(a, b) }.max()

    @Test fun aNewColourNeverJumps() {
        colours(); var url by mutableStateOf(red); rule.mainClock.autoAdvance = false
        rule.setContent { VidsTheme(dark = true) { SideTheme(true) { Box(Modifier.fillMaxSize().aura(url)) } } }
        frames(80); val was = look()
        url = blue; val all = listOf(was) + frames(80)
        assertTrue("it changes", far(was, all.last()) > 60); assertTrue("step by step: ${all.steepest()}", all.steepest() <= 9); assertTrue("not at the end either", all.takeLast(30).steepest() <= 2)
        // Changed again on the way, and again: always from what's there.
        url = pale; val a = frames(14); url = red; val b = frames(9); url = blue; val c = frames(80)
        val whole = listOf(all.last()) + a + b + c; assertTrue("interrupted: ${whole.steepest()}", whole.steepest() <= 12); assertTrue(far(all.last(), whole.last()) <= 1)
    }

    @Test fun itGoesAlongWithTheFinger() {
        colours(); val state = PagerState(0) { 3 }; val light = HeroLight(listOf(red, blue, pale), state); var along by mutableStateOf<HeroLight?>(light); rule.mainClock.autoAdvance = false
        rule.setContent { VidsTheme(dark = true) { SideTheme(true) { Box(Modifier.fillMaxSize().aura(pale, along = along)) { HorizontalPager(state, Modifier.size(200.dp, 10.dp)) { Box(Modifier.fillMaxSize()) } } } } }
        frames(80); val start = look()
        val seen = (1..40).map { i -> rule.runOnUiThread { state.dispatchRawDelta(200f / 40) }; rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); look() }
        val end = seen.last(); assertTrue(far(start, end) > 60); assertTrue("with the finger: ${(listOf(start) + seen).steepest()}", (listOf(start) + seen).steepest() <= 9)
        val half = seen[19]; assertTrue("halfway it's both", far(half, start) > 15 && far(half, end) > 15)
        // Leaving Home, the page's own colour comes from there.
        along = null; val left = listOf(end) + frames(80); assertTrue("${left.steepest()}", left.steepest() <= 9); assertTrue(far(end, left.last()) > 30)
        assertEquals(1, state.currentPage)
    }
}
