package com.keval.vids.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.keval.music.core.YouTubeLinks
import com.keval.music.core.vids.CarNode
import com.keval.music.core.vids.CarQueue
import com.keval.music.core.vids.CarMenus
import com.keval.music.core.vids.CarSongs
import com.keval.music.core.vids.CarTree
import com.keval.music.core.vids.CarVoice
import com.keval.music.core.vids.Video
import com.keval.vids.BuildConfig
import com.keval.vids.AppActivity
import com.keval.vids.R
import com.keval.vids.VidsApp
import com.keval.vids.car.Callers
import com.keval.vids.car.CarItems
import com.keval.vids.data.YtAccount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the sound playing with the screen off, with lock screen and notification controls, and
 * is the app in the car: Android Auto browses, searches and plays through it.
 */
class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var session: MediaLibrarySession? = null
    private val app get() = VidsApp.app

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().also { it.setSmallIcon(R.drawable.ic_notification) },
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(AppActivity.EXTRA_OPEN_WATCH, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val s = MediaLibrarySession.Builder(this, app.player.session, Library())
            .setSessionActivity(open)
            .setSessionExtras(Bundle().apply {
                // Next and previous keep their places, whatever other buttons there are.
                putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
                putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
            })
            .build()
        session = s
        app.car.changed = { id -> scope.launch { s.notifyChildrenChanged(id, Int.MAX_VALUE, null) } }
        // The Like and Watch later buttons follow the video and your account.
        scope.launch {
            combine(app.player.video, app.library.data, app.player.upNext) { v, d, up -> if (v == null) null else Triple(d.likes(v.id), d.later.any { it.id == v.id }, up.song) }
                .distinctUntilChanged()
                .collect { s.setCustomLayout(it?.let { (liked, later, song) -> buttons(liked, later, song) } ?: ImmutableList.of()) }
        }
        // Lists already open in the car follow what changes on the phone or after a sync.
        scope.launch {
            app.library.data.map { it.songs.map { v -> v.id } }
                .distinctUntilChanged().drop(1)
                .collect { s.notifyChildrenChanged(CarSongs.PLAYED, Int.MAX_VALUE, null) }
        }
        scope.launch {
            app.account.state.map { a -> a.signedIn to a.ended }.distinctUntilChanged().drop(1).collect {
                app.car.forget()
                listOf(CarSongs.HOME, CarSongs.PLAYED, CarSongs.LIBRARY, CarSongs.EXPLORE).forEach { id -> s.notifyChildrenChanged(id, Int.MAX_VALUE, null) }
            }
        }
    }

    private fun buttons(liked: Boolean, later: Boolean, song: Boolean): ImmutableList<CommandButton> = ImmutableList.of(
        CommandButton.Builder(if (liked) CommandButton.ICON_THUMB_UP_FILLED else CommandButton.ICON_THUMB_UP_UNFILLED)
            .setDisplayName(if (liked) "Liked" else "Like").setSessionCommand(LIKE).build(),
        if (song) CommandButton.Builder(CommandButton.ICON_RADIO).setDisplayName("Start radio").setSessionCommand(RADIO).build()
        else CommandButton.Builder(if (later) CommandButton.ICON_BOOKMARK_FILLED else CommandButton.ICON_BOOKMARK_UNFILLED)
            .setDisplayName(if (later) "Saved to Watch later" else "Watch later").setSessionCommand(LATER).build(),
    )

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /**
     * The app was swiped away from the recent apps: it ends altogether, sound and notification with
     * it. Only a car goes on playing, as its own screen is still in use.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        app.library.saveNow()
        if (app.player.carThere) return
        app.player.stopForGood()
        app.library.saveNow()
        app.months.save()
        session?.release()
        session = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        com.keval.vids.data.Logo.show(this, com.keval.vids.data.Logo.of(app.settings.logo.value))
        app.endSoon()
    }

    override fun onDestroy() {
        app.car.changed = {}
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }

    /** Runs [block] off the main thread and hands its answer over when it's there. */
    private fun <T> later(block: suspend () -> T): ListenableFuture<T> {
        val f = SettableFuture.create<T>()
        val job = scope.launch {
            try {
                f.set(withContext(Dispatchers.IO) { block() })
            } catch (e: Throwable) {
                f.setException(e)
            }
        }
        f.addListener({ if (f.isCancelled) job.cancel() }, { it.run() })
        return f
    }

    private fun items(nodes: List<CarNode>): List<MediaItem> = nodes.map { CarItems.of(this, it) }

    private inner class Library : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (Callers.isCar(controller)) app.player.inCar = true
            val b = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            val all = if (Callers.mayBrowse(this@PlaybackService, controller)) MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS else SessionCommands.EMPTY
            return b.setAvailableSessionCommands(all.buildUpon().add(LIKE).add(LATER).add(RADIO).build()).build()
        }

        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (Callers.isCar(controller)) app.player.inCar = session.connectedControllers.any { it != controller && Callers.isCar(it) }
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> {
            // The car may start the app without its screen: bring the account in here too.
            app.account.syncIfStale()
            keepSynced()
            if (params?.isRecent != true) app.car.getReady()
            val extras = Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            }
            val root = MediaItem.Builder().setMediaId(if (params?.isRecent == true) RECENT else CarTree.ROOT)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(BuildConfig.APP_NAME).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build())
                .build()
            tabs = params?.extras?.getInt(MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT, 4)?.takeIf { it > 0 } ?: 4
            return Futures.immediateFuture(LibraryResult.ofItem(root, LibraryParams.Builder().setExtras(extras).setRecent(params?.isRecent == true).build()))
        }

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = later {
            val nodes = when (parentId) {
                CarTree.ROOT -> app.car.root(tabs)
                RECENT -> app.car.resume()?.let { q -> listOfNotNull(app.car.item(CarTree.videoId(q.from, q.videos[0].id))) }.orEmpty()
                else -> app.car.children(parentId)
            }
            // The pictures the car asks for next are on their way before it does.
            com.keval.vids.car.ArtProvider.ahead(this@PlaybackService, nodes.take(10).map { it.art })
            LibraryResult.ofItemList(paged(items(nodes), page, pageSize), params)
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> = later {
            val node = if (mediaId == RECENT) CarNode(RECENT, BuildConfig.APP_NAME) else app.car.item(mediaId)
            if (node == null) LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) else LibraryResult.ofItem(CarItems.of(this@PlaybackService, node), null)
        }

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val n = withContext(Dispatchers.IO) { runCatching { app.car.search(CarVoice.clean(query, BuildConfig.APP_NAME)).size }.getOrDefault(0) }
                session.notifySearchResultChanged(browser, query, n, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = later {
            val found = runCatching { app.car.search(CarVoice.clean(query, BuildConfig.APP_NAME)) }.getOrDefault(emptyList())
            LibraryResult.ofItemList(paged(items(found), page, pageSize), params)
        }

        /** Something was picked in the car, or asked for by voice: the video with the list it came from. */
        override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaItemsWithStartPosition> {
            val only = mediaItems.singleOrNull()
                ?: return Futures.immediateFuture(MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
            val asked = only.requestMetadata.searchQuery?.takeIf { CarTree.parseVideo(only.mediaId) == null }
            if (asked != null) app.player.look(CarVoice.clean(asked, BuildConfig.APP_NAME).let { if (it.isBlank()) "Finding something to play" else "Looking for $it" })
            return later {
                val q = runCatching { find(only) }.getOrElse { e -> fail(com.keval.music.core.vids.VidsText.problem(e, "Couldn't load this. Check your connection.")) }
                    ?: fail("Couldn't find that. Try other words.")
                val list = q.videos.map { CarItems.video(it, CarTree.videoId(q.from, it.id)) }
                MediaItemsWithStartPosition(list, q.index, startPositionMs)
            }
        }

        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> = later {
            mediaItems.mapNotNull { m -> find(m)?.let { q -> CarItems.video(q.videos[q.index], CarTree.videoId(q.from, q.videos[q.index].id)) } }
        }

        /** Play was pressed with nothing open (after a restart, from the car or a headset): the last video. */
        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaItemsWithStartPosition> = later {
            val q = app.car.resume() ?: throw UnsupportedOperationException("Nothing played yet")
            MediaItemsWithStartPosition(q.videos.map { CarItems.video(it, CarTree.videoId(q.from, it.id)) }, 0, C.TIME_UNSET)
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            val v = app.player.video.value
            val ok = v != null && when (customCommand.customAction) {
                LIKE.customAction -> { if (app.player.upNext.value.song) app.library.toggleLiked(v, song = true) else app.library.toggleLiked(v); true }
                RADIO.customAction -> { app.player.openRadio(v); true }
                LATER.customAction -> { app.library.toggleLater(v); true }
                else -> false
            }
            return Futures.immediateFuture(SessionResult(if (ok) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE))
        }
    }

    @Volatile private var tabs = 4

    /** Says why nothing started where the car can show it, and stops there. */
    private suspend fun fail(message: String): Nothing {
        withContext(Dispatchers.Main) {
            // With something playing, that goes on and the car shows the words over it.
            if (app.player.video.value != null) runCatching { session?.sendError(SessionError(SessionError.ERROR_UNKNOWN, message)) }
            app.player.report(message)
        }
        throw UnsupportedOperationException(message)
    }

    private fun find(item: MediaItem): CarQueue? {
        val ask = item.requestMetadata
        CarTree.parseVideo(item.mediaId)?.let { (from, _) -> return if (from.startsWith(CarSongs.SONG)) app.car.queue(item.mediaId) else app.videoMenus.queue(item.mediaId) }
        ask.mediaUri?.let { uri -> YouTubeLinks.videoId(uri.toString())?.let { return CarQueue(listOf(Video(it, "")), 0, "") } }
        if (ask.searchQuery == null && item.mediaId.isNotBlank()) return CarItems.video(item)?.let { CarQueue(listOf(it), 0, "") }
        return app.car.asked(ask.searchQuery, ask.extras)
    }

    private var syncing = false

    /** While the service runs for the car, your account stays in step, as it does with the app open. */
    private fun keepSynced() {
        if (syncing) return
        syncing = true
        scope.launch {
            while (true) {
                delay(YtAccount.EVERY_MS)
                app.account.syncIfStale()
            }
        }
    }

    private fun <T> paged(all: List<T>, page: Int, size: Int): List<T> {
        val from = page.toLong() * size
        return if (from >= all.size) emptyList() else all.subList(from.toInt(), minOf(all.size.toLong(), from + size).toInt())
    }

    private companion object {
        val LIKE = SessionCommand("com.keval.vids.LIKE", Bundle.EMPTY)
        val LATER = SessionCommand("com.keval.vids.WATCH_LATER", Bundle.EMPTY)
        val RADIO = SessionCommand("com.keval.vids.RADIO", Bundle.EMPTY)
        const val RECENT = "recent"
    }
}

/** What to play for a spoken request, with what the assistant made of it. */
fun CarMenus.asked(query: String?, extras: Bundle?): CarQueue? = voice(
    CarVoice.ask(
        query, BuildConfig.APP_NAME,
        title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE), artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
        playlist = @Suppress("DEPRECATION") extras?.getString(MediaStore.EXTRA_MEDIA_PLAYLIST),
    ),
)
