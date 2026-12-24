package com.keval.vids

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.keval.vids.ui.ZoomState
import kotlinx.coroutines.MainScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class ZoomTest {
    private fun zoom(w: Float, h: Float) = ZoomState(MainScope()).also { it.measure(Size(w, h), 16f / 9f) }

    @Test fun thePointBetweenTheFingersStays() {
        val z = zoom(1600f, 900f)
        val finger = Offset(1200f, 300f)
        z.pinch(finger, 2f, Offset.Zero)
        // What was under the fingers: 400 right of and 150 above the middle, now twice as far, less the shift.
        assertEquals(400f, 400f * z.scale + z.at.x, 0.1f)
        assertEquals(-150f, -150f * z.scale + z.at.y, 0.1f)
    }

    @Test fun neverPastTheEdges() {
        val z = zoom(1600f, 900f)
        z.pinch(Offset(800f, 450f), 2f, Offset.Zero)
        z.pan(Offset(9_000f, -9_000f))
        assertEquals(Offset(800f, -450f), z.at)
        z.pinch(Offset(800f, 450f), 100f, Offset.Zero)
        assertEquals(ZoomState.MAX, z.scale, 0f)
    }

    @Test fun aLongPhoneFillsWithoutBars() {
        val z = zoom(2400f, 1080f)
        assertEquals(1.25f, z.fill, 0.001f)
        z.pinch(Offset(1200f, 540f), 1.24f, Offset.Zero)
        assertEquals("the sides still have bars, so no sideways", 0f, z.at.x, 0f)
        assertTrue(z.ticks == 0)
        z.pinch(Offset(1200f, 540f), 1.02f, Offset.Zero)
        assertEquals("a tick on the way past", 1, z.ticks)
    }
}
