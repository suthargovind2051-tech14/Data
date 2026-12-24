package com.keval.vids

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.Outbox
import com.keval.music.core.vids.Reached
import com.keval.vids.player.WatchTime
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Your account and the app stay the same on both sides, whatever the connection does. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class SyncTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val yt get() = app.youTube
    private val box get() = app.account.outbox
    private val file get() = File(app.filesDir, "outbox.json")

    @Before fun signIn() {
        yt.tracking = true
        app.signIn()
        until("first sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
    }

    private fun send() {
        val done = java.util.concurrent.atomic.AtomicBoolean()
        MainScope().launch { app.account.send(); done.set(true) }
        until("sent") { done.get() }
    }
    private fun sync() {
        val before = app.account.state.value.lastSync
        Thread.sleep(5)
        app.account.syncNow()
        until("sync") { app.account.state.value.lastSync > before && !app.account.state.value.syncing }
    }

    @Test fun whatYouWatchReachesYourHistoryAndThatIsChecked() {
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video("w", sec = 600), 0); p.play(true); p.at(300_000); time.end()
        until("told") { yt.pings.size == 2 }
        assertEquals("w".padEnd(11, '_'), yt.history[0])
        assertEquals("the video's own length, not the link's", listOf("600"), yt.pings[1].queryParameterValues("len"))
        assertEquals("a normal video, once", listOf("detailpage"), yt.pings[0].queryParameterValues("el"))
        assertEquals(Reached.SENT, box.data.seen.last().state)
        sync()
        assertEquals("seen in YouTube's own list", Reached.LISTED, box.data.seen.last().state)
        assertEquals("The last video you watched is in your YouTube history", Outbox.line(box.data))
    }

    @Test fun offlineNothingIsLostAlsoAfterClosingTheApp() {
        yt.offline = true
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video("tunnel", sec = 600), 0); p.play(true); p.at(20_000); time.tick(); p.at(60_000); time.end()
        time.begin(video("second", sec = 600), 0); p.play(true); p.at(15_000); time.end()
        app.library.toggleLiked(video("nice")); app.library.toggleSub(Channel("https://www.youtube.com/channel/UCnewnewnewnewnewnewnew1", "New one"))
        send()
        assertEquals(0, yt.pings.size)
        until("Android sends it later, app open or not") { app.getSystemService(android.app.job.JobScheduler::class.java).getPendingJob(71) != null }
        assertTrue(Outbox.line(box.data).startsWith("2 videos waiting to be sent"))
        // Another start of the app reads the same things back.
        box.settle()
        val again = Outbox(file).data
        assertEquals(listOf("tunnel_____", "second_____"), again.seen.map { it.id })
        assertEquals("one stretch, joined", 1, again.seen[0].parts.size)
        assertEquals(60.0, again.seen[0].parts[0].to, 0.01)
        assertEquals(2, again.changes.size)
        yt.offline = false
        send(); until("all of it") { !box.waiting }
        assertEquals("in the order you watched them", listOf("second_____", "tunnel_____"), yt.history.take(2))
        assertEquals(listOf("like nice_______", "subscribe UCnewnewnewnewnewnewnew1"), yt.changes.toList())
        until("no more job") { app.getSystemService(android.app.job.JobScheduler::class.java).getPendingJob(71) == null }
        sync()
        assertTrue(box.data.seen.all { it.state == Reached.LISTED })
    }

    @Test fun aChangeOnItsWayIsNotUndoneByASync() {
        yt.broken += "like/like"
        app.library.toggleLiked(video("keep"))
        sync()
        assertTrue("still liked here", app.library.isLiked("keep_______"))
        yt.broken.clear()
        sync(); send(); sync()
        assertTrue(app.library.isLiked("keep_______"))
        assertEquals("keep_______", yt.liked[0])
        // Taken back on YouTube: it goes here too.
        yt.liked.remove("keep_______")
        box.data.changes.forEach { box.changeRefused(it) }
        sync()
        assertFalse(app.library.isLiked("keep_______"))
    }

    @Test fun whereYouStoppedElsewhereCountsHere() {
        app.library.watched(video("film", sec = 1000)); app.library.savePosition("film_______", 100_000)
        yt.history.add(0, "film_______"); yt.percent["film_______"] = 10
        Thread.sleep(20); sync(); sync()
        assertEquals("the exact place is kept when YouTube agrees", 100_000, app.library.position("film_______"))
        yt.percent["film_______"] = 60
        sync()
        assertEquals("watched further on another device", 600_000, app.library.position("film_______"))
    }

    @Test fun pausedHistoryAndRefusalsAreSaid() {
        yt.paused = true
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video("w", sec = 600), 0); p.play(true); p.at(30_000); time.end()
        until("told") { yt.pings.size == 2 }
        sync()
        assertEquals("Watch history is paused in your YouTube account, so nothing can be added to it", Outbox.line(box.data))
        yt.paused = false; yt.refuse = 403
        time.begin(video("no", sec = 600), 0); p.play(true); p.at(30_000); time.end()
        until("YouTube's own page does it instead") { box.data.seen.last().state == Reached.PAGE }
    }

    @Test fun switchedOffOrSignedOutNothingGoes() {
        yt.offline = true
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video("w"), 0); p.play(true); p.at(30_000); time.end()
        app.settings.ytHistory.value = false
        yt.offline = false
        send()
        assertEquals(0, yt.pings.size); assertTrue(box.data.seen.isEmpty())
        app.settings.ytHistory.value = true
        yt.offline = true
        app.library.toggleLiked(video("x"))
        app.account.signOut()
        assertFalse("nothing of yours waits for another account", box.waiting)
    }
}
