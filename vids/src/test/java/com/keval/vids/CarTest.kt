package com.keval.vids

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.ListenableFuture
import com.keval.vids.car.ArtProvider
import com.keval.vids.car.Callers
import com.keval.vids.car.CarItems
import com.keval.vids.player.PlaybackService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Drives the app the way a car does: connects to its service, browses, searches, asks and plays. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class CarTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var session: MediaSession
    private lateinit var car: MediaBrowser

    private fun <T> get(f: ListenableFuture<T>): T { until("an answer") { f.isDone }; return f.get() }
    private fun titles(id: String) = rows(id).map { it.mediaMetadata.title.toString() }
    private fun rows(id: String): List<MediaItem> = get(car.getChildren(id, 0, Int.MAX_VALUE, null)).let { r ->
        assertEquals(LibraryResult.RESULT_SUCCESS, r.resultCode); r.value!!
    }
    private fun title() = car.mediaMetadata.title?.toString()

    @Before fun connect() {
        // The app's own link to the service isn't available here; the test holds the service itself.
        shadowOf(app).declareComponentUnbindable(ComponentName(app, PlaybackService::class.java))
        app.signIn()
        until("sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        service = Robolectric.buildService(PlaybackService::class.java).create()
        session = service.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(app.packageName, 0, 0, 1, 1, true, Bundle.EMPTY))!!
        car = get(MediaBrowser.Builder(app, session.token).buildAsync())
    }

    @After fun leave() {
        car.release()
        app.player.close()
        service.destroy()
    }

    @Test fun browsing() {
        val root = get(car.getLibraryRoot(null)).value!!
        assertEquals("Unskip", root.mediaMetadata.title.toString())
        assertEquals(listOf("Home", "Subscriptions", "Library", "Explore"), titles(root.mediaId))
        val home = rows("home")
        assertEquals("Suggested 1", home[0].mediaMetadata.title.toString())
        assertEquals(true, home[0].mediaMetadata.isPlayable)
        assertEquals("content", home[0].mediaMetadata.artworkUri!!.scheme)
        assertEquals("Suggested for you", home[0].mediaMetadata.extras!!.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE))
        assertEquals("More", home.last().mediaMetadata.title.toString())
        assertEquals("Suggested 51", titles(home.last().mediaId)[0])
        assertEquals(listOf("History", "Watch later", "Liked videos", "Road Trip"), titles("library"))
        assertEquals("Watched hist1______", titles("history")[0])
        assertEquals("Liked 1", titles("liked")[0])
        assertEquals("Saved 1", titles("later")[0])
        assertEquals("Road song 1", titles(rows("library").last().mediaId)[0])
        assertEquals(listOf("All channels", "New upload 1"), titles("subs").take(2))
        assertEquals(listOf("Bollywood"), titles("explore"))
        assertEquals("android.resource", rows("library")[0].mediaMetadata.artworkUri!!.scheme)
        assertTrue("nothing plays just by connecting", app.player.video.value == null && !car.isPlaying)
    }

    @Test fun pickingFromAListPlaysTheListAndTheButtonsStepThroughIt() {
        val liked = rows("liked")
        car.setMediaItem(liked[2]); car.prepare(); car.play()
        until("the pick") { title()?.contains("like13") == true }
        assertEquals(Player.STATE_BUFFERING, car.playbackState)
        assertTrue(car.playWhenReady)
        assertEquals("the car marks it in its list", liked[2].mediaId, car.currentMediaItem!!.mediaId)
        assertEquals(2, car.currentMediaItemIndex)
        assertTrue("the whole list, and suggestions only after its end", car.mediaItemCount == 20)
        assertEquals("the phone's screen follows", 1, app.player.picks.value)
        car.seekToNext()
        until("next") { app.player.video.value!!.id.startsWith("like14") && title()!!.contains("like14") }
        car.seekToPrevious()
        until("previous") { app.player.video.value!!.id.startsWith("like13") }
        car.seekTo(10, 0)
        until("a row in the queue") { app.player.video.value!!.id.startsWith("like111") }
        car.pause()
        until("paused") { !app.player.exo.playWhenReady }
        // Next on the phone shows in the car.
        app.player.next()
        until("in step") { title()!!.contains("like112") }
    }

    @Test fun aSuggestionGoesOnWithYouTubesNextOne() {
        car.setMediaItem(rows("home")[0]); car.play()
        until("suggestions") { car.mediaItemCount > 1 && app.player.upNext.value.autoplay != null }
        until("YouTube's pick") { car.hasNextMediaItem() && car.getMediaItemAt(1).mediaId.contains("mine13") }
        assertEquals(0, car.currentMediaItemIndex)
        car.seekToNext()
        until("next") { app.player.video.value!!.id.startsWith("mine13") }
        until("a way back") { car.hasPreviousMediaItem() }
    }

    @Test fun searchAndVoice() {
        get(car.search("lofi beats on Unskip", null))
        val found = get(car.getSearchResult("lofi beats on Unskip", 0, 50, null)).value!!
        assertEquals("your own results", "Yours 1", found[0].mediaMetadata.title.toString())
        assertEquals("Playlists", found.last().mediaMetadata.extras!!.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE))

        fun say(words: String) { car.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build()); car.play() }
        say("play kesariya on unskip")
        until("a search") { app.youTube.searched.contains("kesariya") && app.player.video.value?.id?.startsWith("found11") == true }
        until("then YouTube's pick") { app.player.upNext.value.next()?.id?.startsWith("mine13") == true }
        say("play my watch later")
        until("Watch later") { app.player.video.value!!.id.startsWith("later11") }
        say("play my road trip playlist")
        until("a playlist") { app.player.video.value!!.id.startsWith("trip11") }
        say("")
        until("carries on") { app.player.upNext.value.from == "history" }
    }

    @Test fun nothingFoundAndNoConnectionSayWhy() {
        app.videos.offline = true
        car.setMediaItem(rows("liked")[0]); car.prepare(); car.play()
        until("an error in words") { car.playerError?.message == "Check your internet connection." }
        assertEquals(Player.STATE_IDLE, car.playbackState)
        app.videos.offline = false
        car.prepare(); car.play()
        until("trying again works") { car.playerError == null && title()!!.contains("like11") }
        app.player.close()
        car.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("nothing at all").build()).build())
        until("says it found nothing") { app.player.session.playerError?.message == "Couldn't find that. Try other words." }
    }

    @Test fun likeAndWatchLaterButtons() {
        car.setMediaItem(rows("home")[0]); car.play()
        until("playing") { app.player.watch.value != null }
        until("buttons") { car.customLayout.size == 2 }
        assertEquals(listOf("Like", "Watch later"), car.customLayout.map { it.displayName.toString() })
        car.sendCustomCommand(SessionCommand("com.keval.vids.LIKE", Bundle.EMPTY), Bundle.EMPTY)
        until("liked") { app.library.isLiked(app.player.video.value!!.id) }
        until("the button follows") { car.customLayout.firstOrNull()?.displayName == "Liked" }
        until("YouTube knows") { app.youTube.asked.any { it.contains("like/like") } }
    }

    @Test fun signInThatEndedShowsInTheLibrary() {
        app.youTube.ended = true
        app.account.syncNow()
        until("ended") { app.account.state.value.ended }
        assertEquals("Your YouTube sign-in ended", titles("library")[0])
        assertEquals("what's on the phone still shows", "Watched hist1______", titles("history")[0])
        assertTrue("falls back to what everyone gets", "Popular 1" in titles("home"))
    }

    @Test fun carriesOnAfterARestart() {
        val q = app.car.resume()!!
        assertEquals("hist1".padEnd(11, '_'), q.videos.single().id)
        assertNotNull(app.car.queue(rows("history")[4].mediaId))
    }

    @Test fun onlyTrustedAppsMayBrowse() {
        fun who(name: String, uid: Int, trusted: Boolean = false) = MediaSession.ControllerInfo.createTestOnlyControllerInfo(name, 1, uid, 1, 1, trusted, Bundle.EMPTY)
        assertTrue(Callers.mayBrowse(app, who(app.packageName, android.os.Process.myUid())))
        assertTrue(Callers.mayBrowse(app, who("android", android.os.Process.SYSTEM_UID)))
        assertFalse(Callers.mayBrowse(app, who("com.some.game", 12345)))
        assertFalse("a name alone isn't enough", Callers.mayBrowse(app, who("com.google.android.projection.gearhead", 12345)))
        val info = android.content.pm.PackageInfo().apply {
            packageName = "com.google.android.projection.gearhead"
            applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.google.android.projection.gearhead"; flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM }
        }
        shadowOf(app.packageManager).installPackage(info)
        assertTrue("Android Auto", Callers.mayBrowse(app, who("com.google.android.projection.gearhead", 12345)))
    }

    @Test fun picturesOnlyComeFromYouTube() {
        val good = "https://i.ytimg.com/vi/abc/hq720.jpg?x=1"
        assertEquals(good, ArtProvider.address(CarItems.art(good)))
        for (bad in listOf("http://i.ytimg.com/a.jpg", "https://evil.com/i.ytimg.com", "https://ytimg.com.evil.com/a", "https://a@i.ytimg.com/a", "https://192.168.1.1/", "file:///data/data/com.keval.vids/files/library.json", "https://i.ytimg.com:8080/a"))
            assertNull(bad, ArtProvider.address(CarItems.art(bad)))
        assertNull(ArtProvider.address(Uri.parse("content://com.keval.vids.art/../../library.json")))
    }
}
