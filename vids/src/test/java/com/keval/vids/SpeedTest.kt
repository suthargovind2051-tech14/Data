package com.keval.vids

import android.os.Looper
import androidx.media3.common.Player
import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import com.keval.vids.data.LastHome
import com.keval.vids.player.Pace
import com.keval.vids.ui.Pager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Lists that show at once, and a picture size the connection carries. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SpeedTest {
    private fun v(id: String) = Hit.V(Video(id, "Title $id"))
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun waitFor(what: String, ok: () -> Boolean) {
        repeat(200) { idle(); if (ok()) return; Thread.sleep(10) }
        error("Timed out waiting for $what")
    }

    @Test fun theLastHomeIsKeptForItsOwnerOnly() {
        var now = 1_000L
        val f = File.createTempFile("home", ".json").also { it.delete() }
        val h = LastHome(f) { now }
        assertNull(h.load("me", 1_000))
        h.save("me", listOf("All", "Songs"), listOf(v("a"), Hit.P(PlaylistItem("https://yt/l", "Mix")), Hit.S(listOf(Video("s", "Short", short = true)))))
        val p = LastHome(f) { now }.load("me", 1_000)!!
        assertEquals(listOf("All", "Songs"), p.topics)
        assertEquals(3, p.hits.size)
        assertEquals("Mix", (p.hits[1] as Hit.P).playlist.name)
        assertNull("another account", h.load("someone else", 1_000))
        now += 5_000
        assertNull("too old", h.load("me", 1_000))
        h.clear()
        assertNull(h.load("me", 100_000))
    }

    private fun pager(answer: CompletableDeferred<List<Hit>>, held: Boolean) =
        Pager<Hit>(CoroutineScope(Dispatchers.Main), { (it as Hit.V).video.id }, seed = { listOf(v("old1"), v("old2")) }, held = { held }) { Feed(answer.await()) }

    @Test fun theOldListShowsFirstThenTheNewOne() {
        val a = CompletableDeferred<List<Hit>>()
        val p = pager(a, held = false)
        p.load()
        waitFor("the old list") { p.items.size == 2 }
        assertFalse(p.loading); assertFalse(p.loaded)
        a.complete(listOf(v("new1"), v("old1")))
        waitFor("the new list") { p.loaded }
        assertEquals(listOf("new1", "old1"), p.items.map { (it as Hit.V).video.id })
    }

    @Test fun nothingMovesUnderYourFinger() {
        val a = CompletableDeferred<List<Hit>>()
        val p = pager(a, held = true)
        p.load()
        waitFor("the old list") { p.items.size == 2 }
        a.complete(listOf(v("new1"), v("old1")))
        waitFor("the new list") { p.loaded }
        assertEquals(listOf("old1", "old2", "new1"), p.items.map { (it as Hit.V).video.id })
    }

    @Test fun offlineTheOldListStaysAndSaysSo() {
        val a = CompletableDeferred<List<Hit>>()
        val p = pager(a, held = false)
        p.load()
        waitFor("the old list") { p.items.size == 2 }
        a.completeExceptionally(java.net.UnknownHostException("www.youtube.com"))
        waitFor("the reason") { p.error != null }
        assertEquals("You're offline. Check your internet connection.", p.error)
        assertEquals(2, p.items.size)
        assertTrue(p.note, p.note.contains("your list from last time"))
    }

    private fun source(height: Int, url: String = "https://x/") = VideoSource(height = height, fps = 30, url = url, mimeType = "video/mp4", codec = "avc1", muxed = false, expiresAtMs = 0)

    @Test fun autoGoesDownWhenTheConnectionDoesNotKeepUp() {
        var now = 0L; var stalls = 0
        var hungry = true
        val pace = Pace({ hungry }, { now }) { stalls++ }
        fun load(bits: Int, times: Int = 6) = repeat(times) { pace.sample(); now += 500; pace.got(bits / 16); pace.sample() }
        assertTrue("not measured yet", pace.fits(source(2160)))
        load(3_000_000)
        assertEquals(3_000_000, pace.speed)
        // With enough ahead the player only sips, which says nothing about the connection.
        hungry = false; load(200_000, 20); hungry = true
        assertEquals(3_000_000, pace.speed)
        assertFalse(pace.fits(source(1080)))
        assertTrue(pace.fits(source(720)))
        // The link's own size counts more than what's usual: a talking head at 1080p can be small.
        assertTrue(pace.fits(source(1080, "https://x/?clen=15000000&dur=100.0")))

        pace.state(Player.STATE_BUFFERING, true); pace.state(Player.STATE_READY, true)
        now += 5_000; pace.state(Player.STATE_BUFFERING, true); pace.state(Player.STATE_READY, true)
        idle(); assertEquals("one short stop is nothing", 0, stalls)
        now += 20_000; pace.state(Player.STATE_BUFFERING, true)
        idle(); assertEquals("two within a minute", 1, stalls)
        pace.slower(1080)
        assertEquals(720, pace.cap)

        pace.state(Player.STATE_READY, true); pace.jumped(); pace.state(Player.STATE_BUFFERING, true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        assertEquals("loading after a jump isn't the connection's fault", 1, stalls)
        pace.state(Player.STATE_READY, true); pace.state(Player.STATE_BUFFERING, true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        assertEquals("one long stop", 2, stalls)

        pace.fresh(); assertEquals("still slow", 720, pace.cap)
        load(30_000_000, 12); pace.fresh(); assertEquals("a better connection", 0, pace.cap)
    }

    /** What plays next was asked for while the last one played, so opening it waits for nothing. */
    @Test fun theNextVideoIsReadyBeforeItsTurn() {
        val catalog = FakeCatalog(); var now = 0L
        val d = com.keval.vids.player.Details(CoroutineScope(Dispatchers.Main), catalog) { now }
        d.ahead("next1______"); d.ahead("next1______")
        waitFor("its details") { d.ready("next1______") }
        catalog.offline = true
        val w = kotlinx.coroutines.runBlocking { d.get("next1______") }
        assertEquals("next1______", w.video.id)
        assertEquals("asked once", 1, catalog.opened.count { it == "next1______" })
        // One that failed is asked for again, and so is one whose links are old.
        assertTrue(runCatching { kotlinx.coroutines.runBlocking { d.get("other______") } }.isFailure)
        catalog.offline = false
        assertEquals("other______", kotlinx.coroutines.runBlocking { d.get("other______") }.video.id)
        now += 2 * 3_600_000L
        kotlinx.coroutines.runBlocking { d.get("next1______") }
        assertEquals(2, catalog.opened.count { it == "next1______" })
    }
}
