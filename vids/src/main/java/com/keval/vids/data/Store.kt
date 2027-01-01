package com.keval.vids.data

import android.content.Context
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.HiddenHistory
import com.keval.music.core.vids.SongsApart
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.WatchHistory
import com.keval.music.core.vids.Watched
import com.keval.music.core.vids.YtAccountApi
import com.keval.music.core.vids.YtSub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class LibraryData(
    val history: List<Watched> = emptyList(),
    val liked: List<Video> = emptyList(),
    val later: List<Video> = emptyList(),
    val subs: List<Channel> = emptyList(),
    val searches: List<String> = emptyList(),
    /** What you looked for on the Music side. */
    val songSearches: List<String> = emptyList(),
    /** Your YouTube playlists, when signed in. */
    val ytPlaylists: List<PlaylistItem> = emptyList(),
    /** Channel id to YouTube subscription id, to unsubscribe on YouTube. */
    val subIds: Map<String, String> = emptyMap(),
    /** Watch history you cleared or removed here, which YouTube may still list. */
    val hidden: HiddenHistory = HiddenHistory(),
    /** Songs played on the Music side, newest first, with their covers. */
    val songs: List<Video> = emptyList(),
    /** Songs you cleared or removed here, which YouTube Music may still list. */
    val songsHidden: HiddenHistory = HiddenHistory(),
    /** Songs liked on the music channel, when there is one. [liked] is the main channel's. */
    val likedSongs: List<Video> = emptyList(),
) {
    fun likes(id: String): Boolean = liked.any { it.id == id } || likedSongs.any { it.id == id }
    /** Tells songs from videos in [history], which has both, as YouTube's has. */
    val apart: SongsApart by lazy { SongsApart(history, songs) }
    /** Liked videos without the songs: YouTube has one list for both. */
    val likedVideos: List<Video> by lazy { liked.filter { !apart.inMusic(it) && likedSongs.none { s -> s.id == it.id && apart.pictureOnly(it) } } }
    /** The Video side's history: [history] without the songs. */
    val videos: List<Watched> by lazy { history.filter { !apart.inMusic(it.video) } }
}

/** Everything the app keeps about you, on this device only. */
class Library(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _data = MutableStateFlow(load())
    val data: StateFlow<LibraryData> = _data.asStateFlow()
    private var pending: Job? = null

    private fun load(): LibraryData =
        runCatching { json.decodeFromString(LibraryData.serializer(), file.readText()) }.getOrDefault(LibraryData())

    private var due = Long.MAX_VALUE

    /** Changes the library now and writes it down within [ms]. */
    @Synchronized
    private fun change(ms: Long = 1_500, f: (LibraryData) -> LibraryData) {
        _data.update(f)
        val at = System.currentTimeMillis() + ms
        if (pending?.isActive == true && due <= at) return
        due = at
        pending?.cancel()
        pending = scope.launch { delay(ms); save() }
    }

    /** Writes down what's waiting now: the app may be closed any moment. */
    fun saveNow() { if (pending?.isActive == true) { pending?.cancel(); scope.launch { save() } } }

    @Synchronized
    private fun save() {
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(LibraryData.serializer(), _data.value))
            tmp.renameTo(file)
        }
    }

    private fun now() = System.currentTimeMillis()
    private fun same(a: String, b: String) = a.trimEnd('/').equals(b.trimEnd('/'), ignoreCase = true)

    // History and where you stopped.
    /** In private mode no video you watch or look for goes into the lists here. Songs always do. */
    var quiet: () -> Boolean = { false }

    fun watched(v: Video, song: Boolean = false) {
        if (quiet() && !song) return
        change { d ->
            val old = d.history.firstOrNull { it.video.id == v.id }
            d.copy(history = (listOf(Watched(v, old?.positionMs ?: 0, now(), song)) + d.history.filter { it.video.id != v.id }).take(MAX_HISTORY),
                hidden = WatchHistory.watchedAgain(v.id, d.hidden))
        }
    }

    fun played(song: Video) { change { d -> d.copy(songs = (listOf(song) + d.songs.filter { it.id != song.id }).take(MAX_SONGS), songsHidden = WatchHistory.watchedAgain(song.id, d.songsHidden)) } }

    /**
     * The music channel's history, newest first, put together with the songs played here. [unsure]
     * are songs played here that YouTube Music may not list yet, or only from an earlier time.
     */
    fun songsFromYouTube(there: List<Video>, unsure: Set<String>) = change { d ->
        val here = d.songs.map { Watched(it) }
        d.copy(songs = WatchHistory.merge(here, there.filter { it.id !in unsure || d.songs.none { s -> s.id == it.id } }, 0, d.songsHidden, MAX_SONGS).map { it.video })
    }

    /** Forgets the songs played here. They stay marked as songs, so they don't turn up among your videos. */
    fun clearSongs() = change { d -> d.copy(songs = emptyList(), songsHidden = WatchHistory.clear(d.songs.map { it.id }, d.songsHidden), history = d.history.map { if (d.apart.inMusic(it.video)) it.copy(song = true) else it }) }

    fun position(id: String): Long = data.value.history.firstOrNull { it.video.id == id }?.positionMs ?: 0

    fun savePosition(id: String, ms: Long) {
        val had = data.value.history.firstOrNull { it.video.id == id } ?: return
        if (had.positionMs == ms || quiet() && had.song != true) return
        // Called every few seconds while playing: writing the whole library that often would wear and slow a TV box.
        change(PLACE_MS) { d -> d.copy(history = d.history.map { if (it.video.id == id) it.copy(positionMs = ms) else it }) }
    }

    /** Takes a video out of History here, and keeps a sync from putting it back. */
    fun removeHistory(id: String) = change { d ->
        d.copy(history = d.history.filter { it.video.id != id }, songs = d.songs.filter { it.id != id }, songsHidden = if (d.songs.any { it.id == id }) WatchHistory.remove(id, d.songs.map { it.id }, d.songsHidden) else d.songsHidden, hidden = WatchHistory.remove(id, d.history.map { it.video.id }, d.hidden))
    }

    /** Clears History here, and keeps a sync from putting it back. */
    fun clearHistory() = change { d ->
        // The Music side has its own history, and its own button to clear it.
        d.copy(history = d.history.filter { d.apart.inMusic(it.video) }, hidden = WatchHistory.clear(d.history.map { it.video.id }, d.hidden))
    }

    /** What YouTube listed when you cleared History, so videos this app hadn't seen yet count too. */
    fun clearedOnYouTubeList(ids: List<String>) = change { d ->
        val since = d.history.map { it.video.id }.toSet()
        d.copy(hidden = WatchHistory.clear(emptyList(), d.hidden, ids.filter { it !in since }))
    }

    /** Told when you like, subscribe, save for later or watch, so your YouTube account can follow. */
    var onLike: ((Video, Boolean) -> Unit)? = null
    var onLikeSong: ((Video, Boolean) -> Unit)? = null
    var onSub: ((Channel, Boolean) -> Unit)? = null
    var onLater: ((Video, Boolean) -> Unit)? = null

    // Liked and Watch later.
    fun isLiked(id: String) = data.value.liked.any { it.id == id }
    fun toggleLiked(v: Video, song: Boolean = data.value.apart.inMusic(v)): Boolean {
        val here = isLiked(v.id); val there = data.value.likedSongs.any { it.id == v.id }
        val on = !here && !there
        // Taken back wherever it was liked. A song is never liked on the main channel: without one for songs it stays here.
        if (there || on && song) { setLikedSong(v, on); onLikeSong?.invoke(v, on) }
        if (here || on && !song) { setLiked(v, on); onLike?.invoke(v, on) }
        return on
    }

    fun setLikedSong(v: Video, on: Boolean) = change { d -> d.copy(likedSongs = (if (on) listOf(v) else emptyList()) + d.likedSongs.filter { it.id != v.id }) }
    fun setLikedSongs(l: List<Video>) = change { d -> d.copy(likedSongs = l) }

    /** Likes or unlikes here only (no YouTube call). */
    fun setLiked(v: Video, on: Boolean) = change { d ->
        d.copy(liked = if (on) listOf(v) + d.liked.filter { it.id != v.id } else d.liked.filter { it.id != v.id })
    }

    fun isLater(id: String) = data.value.later.any { it.id == id }
    fun toggleLater(v: Video): Boolean {
        val on = !isLater(v.id)
        change { d -> d.copy(later = if (on) listOf(v) + d.later else d.later.filter { it.id != v.id }) }
        onLater?.invoke(v, on)
        return on
    }

    /** Saves for later or takes it out here only (no YouTube call). */
    fun setLater(v: Video, on: Boolean) = change { d -> d.copy(later = if (on) listOf(v) + d.later.filter { it.id != v.id } else d.later.filter { it.id != v.id }) }

    // Subscriptions.
    fun isSubscribed(url: String) = url.isNotBlank() && data.value.subs.any { same(it.url, url) }
    fun toggleSub(c: Channel): Boolean {
        val on = !isSubscribed(c.url)
        setSub(c, on)
        onSub?.invoke(c, on)
        return on
    }

    /** Subscribes or unsubscribes here only (no YouTube call). */
    fun setSub(c: Channel, on: Boolean) = change { d ->
        d.copy(subs = if (on) listOf(c) + d.subs.filter { !same(it.url, c.url) } else d.subs.filter { !same(it.url, c.url) })
    }

    fun rememberSubId(channelId: String, subId: String?) = change { d ->
        d.copy(subIds = if (subId == null) d.subIds - channelId else d.subIds + (channelId to subId))
    }

    /**
     * What your YouTube account has: subscriptions, Liked videos and playlists. The first time
     * after signing in, what you had in Vids is kept too; after that YouTube is the source.
     */
    fun fromYouTube(
        subs: List<YtSub>?, liked: List<Video>?, playlists: List<PlaylistItem>?, merge: Boolean,
        later: List<Video>? = null,
        /** Your YouTube watch history, newest first. */
        history: List<Video>? = null,
        /** When the last sync was: what you watched here since then stays on top until YouTube lists it. */
        since: Long = 0,
        /** Watched here with YouTube not knowing all of it yet: where you stopped here counts. */
        unsent: Set<String> = emptySet(),
    ) = change { d ->
        val ytSubs = subs?.map { s ->
            val old = d.subs.firstOrNull { same(it.url, s.channel.url) }
            s.channel.copy(avatar = s.channel.avatar.ifBlank { old?.avatar.orEmpty() })
        }
        val newSubs = when {
            ytSubs == null -> d.subs
            merge -> ytSubs + d.subs.filter { local -> ytSubs.none { same(it.url, local.url) } }
            else -> ytSubs
        }
        val newLiked = when {
            liked == null -> d.liked
            merge -> liked + d.liked.filter { local -> liked.none { it.id == local.id } }
            else -> liked
        }
        val newLater = when {
            later == null -> d.later
            merge -> later + d.later.filter { local -> later.none { it.id == local.id } }
            else -> later
        }
        val newHistory = if (history == null) d.history else WatchHistory.merge(d.history, history, since, d.hidden, MAX_HISTORY, unsent)
        d.copy(
            subs = newSubs,
            subIds = subs?.mapNotNull { s -> YtAccountApi.channelId(s.channel.url)?.let { it to s.id } }?.toMap() ?: d.subIds,
            liked = newLiked,
            later = newLater,
            history = newHistory,
            ytPlaylists = playlists ?: d.ytPlaylists,
        )
    }

    fun clearYouTube() = change { it.copy(ytPlaylists = emptyList(), subIds = emptyMap()) }

    // Searches.
    fun addSearch(q: String, song: Boolean = false) {
        val t = q.trim()
        if (t.isEmpty() || quiet() && !song) return
        fun List<String>.with() = (listOf(t) + filter { !it.equals(t, ignoreCase = true) }).take(30)
        change { d -> if (song) d.copy(songSearches = d.songSearches.with()) else d.copy(searches = d.searches.with()) }
    }

    fun removeSearch(q: String, song: Boolean = false) = change { d -> if (song) d.copy(songSearches = d.songSearches - q) else d.copy(searches = d.searches - q) }
    fun clearSearches(song: Boolean = false) = change { if (song) it.copy(songSearches = emptyList()) else it.copy(searches = emptyList()) }

    companion object {
        private const val PLACE_MS = 30_000L
        const val MAX_HISTORY = WatchHistory.MAX
        /** As many as the history, so no song in it is taken for a video. */
        const val MAX_SONGS = MAX_HISTORY
    }
}

/** Your settings. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("vids", Context.MODE_PRIVATE)

    inner class IntPref(private val key: String, def: Int) {
        val flow = MutableStateFlow(prefs.getInt(key, def))
        var value: Int
            get() = flow.value
            set(v) { flow.value = v; prefs.edit().putInt(key, v).apply() }
    }

    inner class StringPref(private val key: String, def: String) {
        val flow = MutableStateFlow(prefs.getString(key, null) ?: def)
        var value: String
            get() = flow.value
            set(v) { flow.value = v; prefs.edit().putString(key, v).apply() }
    }

    inner class BoolPref(private val key: String, def: Boolean) {
        val flow = MutableStateFlow(prefs.getBoolean(key, def))
        var value: Boolean
            get() = flow.value
            set(v) { flow.value = v; prefs.edit().putBoolean(key, v).apply() }
    }

    /** The first time, a setting starts as the one it was split from; after that each goes its own way. */
    private fun from(key: String, old: String): Boolean {
        if (!prefs.contains(key)) prefs.edit().putBoolean(key, prefs.getBoolean(old, true)).apply()
        return prefs.getBoolean(key, true)
    }

    /** Video quality on Wi-Fi and on mobile networks: 0 Auto, 1 Higher picture quality, 2 Data saver. */
    val wifiMode = IntPref("wifiMode", 0)
    val mobileMode = IntPref("mobileMode", 0)
    val background = BoolPref("background", true)
    val pip = BoolPref("pip", true)
    val autoplay = BoolPref("autoplay", true)
    val skipSec = IntPref("skipSec", 10)
    /** Add what you watch here to your YouTube history (when signed in). */
    val ytHistory = BoolPref("ytHistory", true)

    // The Music side's own. Those it used to share start as they were.
    /** Songs you play go into the music channel's history on YouTube Music. */
    val musicHistory = BoolPref("musicHistory", from("musicHistory", "ytHistory"))
    val musicBackground = BoolPref("musicBackground", from("musicBackground", "background"))
    /** Songs like yours go on when your list ends. */
    val musicAutoplay = BoolPref("musicAutoplay", true)
    /** Music videos open with their cover, and only their sound. The owner wants music to stay music; the old "songsOnly" was off at first. */
    val songsOnly = BoolPref("musicStaysMusic", true)
    /** The line being sung, on the player. */
    val songWords = BoolPref("songWords", true)
    /** The letters songs' words are shown in: 0 Hindi, 1 English ([com.keval.music.core.Letters]). */
    val letters = IntPref("letters", 0)
    /** The song page: 0 the poster with its ring, 1 the cover with the wave. */
    val songLook = IntPref("songLook", 0)
    /** Which bar lies at the bottom of the Music side: its place in [com.keval.vids.ui.DockLook]. */
    val musicDock = IntPref("musicDock", com.keval.vids.ui.DockLook.FIRST)
    /** The sound of songs on Wi-Fi and on mobile networks: 0 High, 1 Normal, 2 Data saver. */
    val musicWifi = IntPref("musicWifi", 0)
    val musicMobile = IntPref("musicMobile", 0)

    /** The biggest size this device plays smoothly in Auto (found while playing); 0 when nothing stutters. */
    val smoothStep = IntPref("smoothStep", 0)
    /** Which layout to use: [com.keval.music.core.vids.Screens] AUTO, TOUCH or TV. */
    val layout = IntPref("layout", 0)
    /** Already asked once whether to change layout (a remote on the touch one, a finger on the TV one). */
    val layoutAsked = BoolPref("layoutAsked", false)
    /** What you speak to the microphone: 0 the device's own language, 1 English as spoken in India, 2 Hindi. */
    val voiceLang = IntPref("voiceLang", 0)
    /** Says what it plays after you asked with the app's microphone. */
    val speak = BoolPref("speak", true)
    /** Tells you about new versions: a notification, and a message in the app. */
    val updateNews = BoolPref("updateNews", true)
    /** The version the last notification was about. */
    val toldVersion = IntPref("toldVersion", 0)
    /** The update you put off, and when. */
    val laterVersion = IntPref("laterVersion", 0)
    val laterDay = IntPref("laterDay", 0)
    /** 0 follows the phone, 1 white, 2 dark. */
    val theme = IntPref("theme", 0)
    /** Jumps over the sponsor parts of videos. */
    val skipSponsors = BoolPref("skipSponsors", true)
    /** Private mode, for videos: nothing you watch or search for is kept here or told to YouTube. */
    val private = BoolPref("private", false)
    /** The ghost beside the bell that switches it. */
    val privateButton = BoolPref("privateButton", false)
    /** Video Play Preview: a video in a list plays by itself when you stop on it. Off until switched on (1.0.130): every preview asks YouTube for a video, and too much of that gets the connection refused. */
    val preview = BoolPref("preview", false)
    /** Not on mobile data. */
    val previewWifi = BoolPref("previewWifi", false)
    /** Quiet and loud parts of videos come closer together. */
    val videoEven = BoolPref("videoEven", false)
    /** The video's colours glow behind the page under it. */
    val ambient = BoolPref("ambient", true)
    /** Minutes of watching before it asks for a break; 0 is off. */
    val breakMin = IntPref("breakMin", 0)
    /** A TV plays what paired phones on the same Wi-Fi send it. */
    val fromPhone = BoolPref("fromPhone", true)
    /** How many seconds songs fade into each other; 0 is off. */
    val musicMix = IntPref("musicMix", 0)
    /** The equaliser of the Music side: on or off, its ready-made sound, your own one, more bass (0 to 100), and songs equally loud. */
    val soundOn = BoolPref("soundOn", false)
    val soundShape = IntPref("soundShape", 0)
    val soundOwn = StringPref("soundOwn", "0,0,0,0,0")
    val soundBass = IntPref("soundBass", 0)
    val soundEven = BoolPref("soundEven", false)
    /** Links you share start at the moment the video was at. */
    val shareMoment = BoolPref("shareMoment", false)
    /** Music stays off the Video side's Home. */
    val videosOnly = BoolPref("videosOnly", true)
    /** The side of the app you were on: Video or Music. */
    val music = BoolPref("music", false)
}
