package com.keval.vids

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.vids.player.Mixer
import kotlinx.coroutines.MainScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.time.Duration

/** Songs fading into each other, with players that only keep time. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], manifest = Config.NONE, application = android.app.Application::class)
class MixerTest {
    private class Sim(var length: Long, at: Long = 0, var ready: Boolean = true) {
        private var base = at; private var since = SystemClock.elapsedRealtime()
        var wants = false; var volume = 1f; var gone = false
        val sounds get() = wants && ready && !gone && pos < length
        val pos: Long get() = if (moving) minOf(length, base + SystemClock.elapsedRealtime() - since) else base
        private var moving = false
        fun settle() { base = pos; since = SystemClock.elapsedRealtime(); moving = wants && ready && !gone }
        fun load(ms: Long, isReady: Boolean) { base = 0; moving = false; length = ms; ready = isReady; settle() }
        val player: Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, m, a ->
            when (m.name) {
                "getCurrentPosition" -> pos; "getDuration" -> length; "getBufferedPosition" -> length
                "isPlaying" -> sounds; "getPlayWhenReady" -> wants; "getPlaybackState" -> if (!ready) Player.STATE_BUFFERING else if (pos >= length) Player.STATE_ENDED else Player.STATE_READY
                "getVolume" -> volume; "setVolume" -> { volume = a[0] as Float; null }
                "play" -> { settle(); wants = true; settle(); null }; "pause" -> { settle(); wants = false; settle(); null }
                "seekTo" -> { settle(); base = a[0] as Long; since = SystemClock.elapsedRealtime(); null }
                "release" -> { settle(); gone = true; settle(); null }
                else -> null
            }
        } as Player
    }

    private val main = Sim(200_000, 170_000).also { it.player.play() }
    private var tail: Sim? = null; private var went = 0; private var slow = false
    private val mixer = Mixer(main.player, MainScope()) { _, at -> Sim(200_000, at).also { it.volume = 0f; tail = it }.player }
    private val plan = Mixer.Plan("a", { error("not needed") }) { went++; main.load(180_000, !slow) }
    private var now: Mixer.Plan? = plan
    private val heard = ArrayList<Pair<Float, Float>>()

    /** Lets [ms] go by, looking twice a second as the player does. */
    private fun pass(ms: Long, sec: Long = 8) {
        var t = 0L
        while (t < ms) { if (t % 500 == 0L) mixer.watch(now, sec * 1_000); shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); t += 20
            heard += (if (main.sounds) main.volume else 0f) to (tail?.let { if (it.sounds) it.volume else 0f } ?: 0f) }
    }

    @Test fun theOldOneGoesAsTheNewOneComes() {
        pass(21_000); assertEquals("not yet", 0, went); assertTrue("ready for it", tail != null && !tail!!.sounds)
        heard.clear(); pass(4_000); assertEquals(1, went); now = null
        assertTrue("both are heard", heard.any { (a, b) -> a > 0.3f && b > 0.3f })
        pass(8_000); assertTrue(tail!!.gone); assertEquals(1f, main.volume); assertTrue(main.sounds)
        assertTrue("never silent", heard.none { (a, b) -> a * a + b * b < 0.45f }); assertTrue("never too loud", heard.none { (a, b) -> a * a + b * b > 1.7f })
        assertEquals("once only", 1, went)
    }

    @Test fun aSlowNextSongLeavesNoSilence() {
        slow = true; pass(24_000); assertEquals(1, went); now = null
        heard.clear(); pass(3_000); assertTrue("the old one goes on at full volume", heard.all { it.second == 1f })
        main.load(180_000, true); heard.clear(); pass(9_000)
        assertTrue(heard.none { (a, b) -> a * a + b * b < 0.45f }); assertEquals(1f, main.volume); assertTrue(tail!!.gone)
    }

    @Test fun pausingOrPickingEndsItAtOnce() {
        pass(24_000); now = null; main.player.pause(); pass(200); assertTrue(tail!!.gone); assertEquals(1f, main.volume)
        val again = Sim(1); assertFalse(again.gone)
    }

    @Test fun stopLeavesOnlyTheMainOne() { pass(24_000); mixer.stop(); assertTrue(tail!!.gone); assertEquals(1f, main.volume); pass(500); assertEquals(1f, main.volume) }

    @Test fun jumpingBackFromTheEndLetsGo() { pass(10_000); assertTrue(tail != null); main.player.seekTo(20_000); pass(1_000); assertTrue(tail!!.gone); assertEquals(0, went) }

    @Test fun offOrShortNothingHappens() {
        pass(40_000, sec = 0); assertEquals(0, went); assertEquals(null, tail)
        main.load(30_000, true); pass(40_000); assertEquals(0, went)
    }
}
