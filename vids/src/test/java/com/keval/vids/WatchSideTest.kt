package com.keval.vids

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.ListAnswer
import com.keval.music.core.watch.ListAsk
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.WatchLink
import com.keval.music.core.watch.WatchLists
import com.keval.vids.watch.WatchSide
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The phone's end of the watch app, with a stand-in for the watch. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class WatchSideTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val side: WatchSide get() = app.watchSide
    @org.junit.Before fun ready() = org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
    @After fun stop() { app.playerNow?.close() }

    /** The clock goes on too: the watch is told a moment later. */
    private fun until(what: String, so: () -> Boolean) = com.keval.vids.until(what) { org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS); so() }
    private fun ask(a: Ask) = side.received("watch", WatchLink.DO, WatchLink.pack(a))
    private fun last(): PhoneNow? = app.wire.sent.lastOrNull { it.first == WatchLink.NOW }?.let { WatchLink.read<PhoneNow>(it.second) }

    @Test fun theWatchStartsAndSteersWhatPlaysHere() {
        app.wire.there = true
        val l = listOf(video("one"), video("two"), video("three"))
        ask(Ask(Ask.OPEN, l[0], l, "Liked songs", song = true))
        until("it opens") { app.player.video.value?.id == l[0].id }
        assertTrue(app.player.upNext.value.song); assertEquals(l.map { it.id }, app.player.upNext.value.queue.map { it.id }.take(3))
        until("the watch hears") { last()?.video?.id == l[0].id }
        assertTrue(last()!!.song); assertEquals(l[1].id, last()!!.next.first().id); assertFalse(last()!!.liked)
        ask(Ask(Ask.LIKE)); assertTrue(app.library.data.value.likes(l[0].id))
        ask(Ask(Ask.REPEAT)); assertTrue(app.player.loop.value)
        ask(Ask(Ask.SLEEP, number = 30)); until("the timer shows") { last()?.sleep == "30 minutes" }
        ask(Ask(Ask.SLEEP, number = -1)); assertNull(app.player.sleep.value)
        ask(Ask(Ask.NEXT)); until("the next one") { app.player.video.value?.id == l[1].id }
        val before = side.now().volume; ask(Ask(Ask.VOLUME, number = 1)); assertEquals(before + 1, side.now().volume); ask(Ask(Ask.VOLUME, number = -1)); assertEquals(before, side.now().volume); ask(Ask(Ask.VOLUME, number = 3)); assertEquals(before + 3, side.now().volume); ask(Ask(Ask.VOLUME, number = -3)); assertEquals(before, side.now().volume)
    }

    @Test fun aClosedPhoneSaysSo() {
        app.wire.there = true; side.held = { false }
        ask(Ask(Ask.OPEN, video("one"), listOf(video("one")), song = true)); until("it opens") { app.player.video.value != null }
        assertFalse(side.now().closed)
        side.received("watch", WatchLink.HELLO, ByteArray(0)); until("told") { last() != null }; assertFalse("only when it can't go on", last()!!.closed)
    }

    @Test fun aGoodbyeEndsTheTelling() {
        app.wire.there = true
        side.received("watch", WatchLink.HELLO, ByteArray(0)); until("hello is answered") { last() != null }
        side.received("watch", WatchLink.BYE, ByteArray(0)); app.wire.sent.clear()
        ask(Ask("nonsense")); side.received("watch", WatchLink.BYE, ByteArray(0))
        side.received("watch", WatchLink.DO, "rubbish".toByteArray())
        assertNull(app.playerNow?.video?.value)
    }

    @Test fun yourListsAreCopiedOnceAndOnlyWithAWatch() {
        app.library.played(video("tune")); app.library.setLikedSong(video("liked"), true); app.library.setLater(video("later"), true)
        app.library.watched(video("film")); app.library.savePosition(video("film").id, 61_000)
        app.library.played(video("mine").copy(id = "local:7"))
        app.scope.launch { side.give() }; until("nobody there") { true }; assertTrue(app.wire.put.isEmpty())
        app.wire.there = true
        app.scope.launch { side.give() }; until("copied") { app.wire.put.size == 1 }
        val l = WatchLink.read<WatchLists>(app.wire.put[0])!!
        assertEquals(listOf("tune_______"), l.recent.map { it.id }); assertEquals(listOf("liked______"), l.liked.map { it.id }); assertEquals(listOf("later______"), l.later.map { it.id })
        assertEquals(60_000, l.stopped.single().posMs); assertTrue("liked______" in l.likes); assertTrue(l.at > 0)
        app.scope.launch { side.give() }; until("again") { true }; assertEquals(1, app.wire.put.size)
    }

    @Test fun whatTheWatchPlayedGoesIntoYourHistory() {
        ask(Ask(Ask.HEARD, video("film"), number = 0, until = 90_000))
        assertEquals("film_______", app.library.data.value.videos.first().video.id); assertEquals(90_000, app.library.position("film_______"))
        ask(Ask(Ask.HEARD, video("tune"), song = true, number = 0, until = 60_000))
        assertEquals("tune_______", app.library.data.value.songs.first().id)
        ask(Ask(Ask.LIKED, video("tune"), song = true, number = 1)); ask(Ask(Ask.LIKED, video("tune"), song = true, number = 1))
        assertTrue("said twice is still liked", app.library.data.value.likes("tune_______"))
        ask(Ask(Ask.LIKED, video("tune"), song = true, number = 0)); assertFalse(app.library.data.value.likes("tune_______"))
        assertNull("nothing starts here for it", app.playerNow?.video?.value)
        app.settings.private.value = true
        ask(Ask(Ask.HEARD, video("secret"), number = 0, until = 90_000)); assertFalse(app.library.data.value.history.any { it.video.id == "secret_____" })
    }

    @Test fun aListIsOpenedForTheWatch() {
        app.wire.there = true
        side.received("watch", WatchLink.OPEN, WatchLink.pack(ListAsk(PlaylistItem.url("PLabcdefghijklmnop"), 7)))
        until("an answer") { app.wire.sent.any { it.first == WatchLink.LIST } }
        val a = WatchLink.read<ListAnswer>(app.wire.sent.last { it.first == WatchLink.LIST }.second)!!
        assertEquals(7, a.number); assertTrue(a.videos.isNotEmpty() || a.problem.isNotBlank())
    }
}
