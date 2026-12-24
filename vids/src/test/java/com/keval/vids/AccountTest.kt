package com.keval.vids

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Hit
import com.keval.vids.data.Feeds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Waits for the app's background work, letting its main thread run meanwhile. */
fun until(what: String, ms: Long = 20_000, check: () -> Boolean) {
    val end = System.currentTimeMillis() + ms
    while (true) {
        shadowOf(Looper.getMainLooper()).idle()
        if (check()) return
        if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
        Thread.sleep(20)
    }
}

/** Your account: history that stays cleared, and YouTube's own lists. YouTube is a stand-in. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class AccountTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val shown get() = app.library.data.value.history.map { it.video.id }

    private fun signIn() {
        app.signIn()
        until("first sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
    }

    private fun sync() {
        val before = app.youTube.asked.count { it.contains("FEhistory") }
        app.account.syncNow()
        until("sync") { app.youTube.asked.count { it.contains("FEhistory") } > before && !app.account.state.value.syncing }
    }

    @Test fun clearingOnlyHereStaysClearedAndLeavesYouTubeAlone() {
        signIn()
        assertEquals("Test Person", app.account.state.value.name)
        assertEquals(120, shown.size)
        app.account.clearHistory(onYouTube = false)
        until("cleared") { shown.isEmpty() }
        repeat(3) { sync(); assertEquals("nothing comes back", emptyList<String>(), shown) }
        assertEquals("YouTube keeps its history", 120, app.youTube.history.size)
        assertFalse(app.youTube.asked.any { it.contains("feedback") })
        // Something watched on YouTube afterwards does come in.
        app.youTube.history.add(0, "brandnew___")
        sync()
        assertEquals(listOf("brandnew___"), shown)
        // And the full history page stops there too.
        val page = runBlocking { withContext(Dispatchers.IO) { app.account.savedFeed("history") } }
        assertEquals(listOf("brandnew___"), page.items.map { it.id })
        assertFalse(page.hasMore)
    }

    @Test fun clearingOnYouTubeToo() {
        signIn()
        app.account.clearHistory(onYouTube = true)
        until("cleared") { shown.isEmpty() }
        assertEquals(0, app.youTube.history.size)
        sync()
        assertEquals(emptyList<String>(), shown)
    }

    @Test fun clearingOnYouTubeThatFailsClearsNothing() {
        signIn()
        app.youTube.ended = true
        app.account.clearHistory(onYouTube = true)
        until("error") { app.account.state.value.ended }
        assertEquals(120, shown.size)
        assertEquals(120, app.youTube.history.size)
    }

    @Test fun removingOneVideo() {
        signIn()
        val (a, b) = app.library.data.value.history.map { it.video }.let { it[3] to it[5] }
        app.account.removeFromHistory(a, onYouTube = false)
        app.account.removeFromHistory(b, onYouTube = true)
        until("removed on YouTube") { b.id !in app.youTube.history }
        sync()
        assertFalse(a.id in shown || b.id in shown)
        assertTrue(a.id in app.youTube.history)
    }

    @Test fun signedInListsAreYouTubesOwnAndKeepLoading() = runBlocking {
        signIn()
        val home = withContext(Dispatchers.IO) { app.feeds.home(Feeds.ALL) }
        assertEquals("Suggested 1", home.items[0].v.title)
        assertEquals("Coke Studio", home.items[0].v.channel)
        assertEquals(listOf("All", "Bollywood"), app.feeds.topics.value)
        var f = home; var n = home.items.size
        while (f.hasMore) { f = withContext(Dispatchers.IO) { f.more() }; n += f.items.size }
        assertEquals("all five pages", 100, n)
        assertEquals("Bollywood 1", withContext(Dispatchers.IO) { app.feeds.home("Bollywood") }.items[0].v.title)
        assertEquals("New upload 1", withContext(Dispatchers.IO) { app.feeds.subscriptions() }.items[0].title)
        assertTrue(withContext(Dispatchers.IO) { app.feeds.shorts() }.items.all { it.short })
        var h = withContext(Dispatchers.IO) { app.account.savedFeed("history") }; n = h.items.size
        while (h.hasMore) { h = withContext(Dispatchers.IO) { h.more() }; n += h.items.size }
        assertEquals(120, n)
    }

    @Test fun signedOutListsStillWork() = runBlocking {
        assertEquals("Popular 1", withContext(Dispatchers.IO) { app.feeds.home(Feeds.ALL) }.items[0].v.title)
        assertEquals("Popular 1", withContext(Dispatchers.IO) { app.feeds.home("Music") }.items[0].v.title)
        assertEquals("recipes result 1", withContext(Dispatchers.IO) { app.feeds.home("Cooking") }.items[0].v.title)
        assertEquals(Feeds.TOPICS, app.feeds.topics.value)
        app.library.watched(video("a")); app.library.watched(video("b"))
        app.account.clearHistory(onYouTube = false)
        assertTrue(shown.isEmpty())
        assertTrue("YouTube isn't asked anything as you", app.youTube.asked.none { it.contains("youtubei") })
    }

    @Test fun suggestionsBesideAVideoAreYours() {
        signIn()
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        app.player.open(video("start"))
        until("your suggestions") { (app.player.side.value.items.firstOrNull() as? Hit.V)?.video?.title == "Picked for you 1" }
        assertEquals("YouTube's own next one", "mine13".padEnd(11, '_'), app.player.upNext.value.next()?.id)
        app.player.loadMoreRelated()
        until("more") { app.player.side.value.items.size > 20 }
        app.player.close()
    }

    @Test fun aNameThatFailsDoesNotStopTheLists() {
        app.youTube.broken += "account_menu"
        signIn()
        assertEquals(120, shown.size)
        assertEquals(null, app.account.state.value.error)
    }

    @Test fun oneListThatFailsLeavesTheOthersAndAllFailingSaysSo() {
        app.youTube.broken += "FEhistory"
        app.account.onWebSignIn("SID=abc; SAPISID=sap; __Secure-3PSID=x")
        until("sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        assertEquals("Coke Studio", app.library.data.value.subs.single().name)
        val synced = app.account.state.value.lastSync
        app.youTube.broken += "/browse"
        app.youTube.broken += "get_add_to_playlist"
        app.account.syncNow()
        until("the error") { app.account.state.value.error != null && !app.account.state.value.syncing }
        assertEquals("a failed sync isn't called synced", synced, app.account.state.value.lastSync)
        assertFalse(app.account.state.value.ended)
        // The lists are fetched side by side, so either can be the one that's named.
        assertTrue(app.account.state.value.details, listOf("browse: 500", "get_add_to_playlist: 500").any { it in app.account.state.value.details })
        app.youTube.broken.clear()
        app.account.syncNow()
        until("well again") { app.account.state.value.error == null && app.account.state.value.lastSync > synced }
        assertEquals("", app.account.state.value.details)
    }

    @Test fun offlineIsSaidPlainlyAndIsNotAnEndedSignIn() {
        signIn()
        app.youTube.offline = true
        app.account.syncNow()
        until("the error") { app.account.state.value.error != null }
        assertEquals("Couldn't reach YouTube. Check the internet connection, then try again.", app.account.state.value.error)
        assertFalse(app.account.state.value.ended)
    }

    @Test fun signingInAgainAfterItEndedBringsEverythingBack() {
        signIn()
        app.youTube.ended = true
        app.account.syncNow()
        until("ended") { app.account.state.value.ended }
        assertFalse("sap" in app.account.state.value.details.substringBefore("There is no"))
        app.youTube.ended = false
        val n = app.account.state.value.signIns
        app.account.onWebSignIn("SID=new; SAPISID=new; __Secure-3PSID=y; LOGIN_INFO=l")
        until("well again") { !app.account.state.value.ended && app.account.state.value.error == null && !app.account.state.value.syncing }
        assertEquals(n + 1, app.account.state.value.signIns)
        assertEquals(120, shown.size)
    }

    @Test fun aBrokenKeyStoreStillSignsInForNow() {
        val held = java.security.Security.getProvider("AndroidKeyStore")
        java.security.Security.removeProvider("AndroidKeyStore")
        try {
            val vault = com.keval.vids.data.SessionVault(app, "test")
            assertFalse(vault.save("SID=abc"))
            assertEquals("SID=abc", vault.load())
            assertFalse("never written down unlocked", app.getSharedPreferences("yt_session", 0).all.toString().contains("SID"))
            assertEquals(null, com.keval.vids.data.SessionVault(app, "test").load())
        } finally { java.security.Security.addProvider(held) }
    }
}
