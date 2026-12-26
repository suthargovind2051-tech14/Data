package com.keval.vids.data

import android.content.Context
import com.keval.music.core.vids.Change
import com.keval.music.core.vids.Outbox
import com.keval.music.core.vids.OutboxData
import com.keval.music.core.vids.Reached
import com.keval.music.core.vids.Seen
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.toVideo
import com.keval.music.core.yt.WebProfile
import com.keval.music.core.yt.WebViewing
import com.keval.music.core.yt.YtSite
import com.keval.music.core.yt.YtWeb
import com.keval.music.core.yt.YtWebException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** The channel your songs go to. */
data class MusicState(
    /** Null until you pick one: songs are then not reported anywhere. */
    val channel: WebProfile? = null,
    /** YouTube put a song into the video history instead, so nothing more is sent. */
    val stopped: Boolean = false,
    /** A song was seen in the music channel, and not in the video history. */
    val proved: Boolean = false,
)

/**
 * Songs on a channel of their own. YouTube and YouTube Music share one history per channel, so
 * songs played on your main channel fill its video suggestions with still pictures. Here songs you
 * play and like go to YouTube Music as another channel of the same Google account, whose taste is
 * then only about music. Nothing about a song is ever told to the main channel: without a music
 * channel it isn't sent at all, and YouTube's own page (which acts as the main one) never adds it.
 */
class MusicSide internal constructor(
    private val app: Context, private val library: Library, private val client: OkHttpClient, private val country: String,
    private val cookies: () -> String?, private val scope: CoroutineScope,
    /** Signed in, and the sign-in still works. */
    private val ready: () -> Boolean,
    /** "Add to YouTube history" is on. */
    private val record: () -> Boolean,
    /** The main channel's history as it is on YouTube now. */
    private val mainHistory: suspend () -> List<String>,
    private val toast: (String) -> Unit,
) {
    private val prefs = app.getSharedPreferences("music_channel", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        MusicState(
            prefs.getString("page", "").orEmpty().takeIf { it.isNotBlank() }?.let { WebProfile(prefs.getString("name", "").orEmpty(), prefs.getString("handle", "").orEmpty(), prefs.getString("photo", "").orEmpty(), it) },
            prefs.getBoolean("stopped", false), prefs.getBoolean("proved", false),
        ),
    )
    val state: StateFlow<MusicState> = _state.asStateFlow()
    /** What the music channel still has to hear. */
    val outbox = Outbox(java.io.File(app.filesDir, "music.json"))
    private val _sent = MutableStateFlow(outbox.data).also { f -> outbox.onChange = { f.value = it } }
    val sent: StateFlow<OutboxData> = _sent.asStateFlow()
    /** YouTube Music as the music channel; null without one. */
    @Volatile var web: YtWeb? = state.value.channel?.let { webOf(it.pageId) }
        private set

    private fun webOf(page: String) = YtWeb(client, YtSite.MUSIC, cookies, gl = country, page = page)

    /** Something can go now. */
    val waiting: Boolean get() = on && outbox.waiting

    /** Songs go to the music channel now. */
    val on: Boolean get() = web != null && !state.value.stopped && ready()

    /** Makes [c] the channel for songs, after YouTube agrees to act as it. Fails with the reason. */
    suspend fun choose(c: WebProfile) {
        require(!c.main) { "That's your main channel, which your videos use. Pick another one for songs." }
        val me = withContext(Dispatchers.IO) { YtWeb(client, YtSite.YOUTUBE, cookies, gl = country, page = c.pageId).account() }
        val same = if (me.handle.isNotBlank() && c.handle.isNotBlank()) me.handle.equals(c.handle, true) else me.name == c.name
        if (!same) error("YouTube didn't switch to that channel, so nothing was changed.")
        val before = state.value.channel
        if (before?.pageId != c.pageId) {
            outbox.clear()
            // Songs liked before there was a channel go to it now; another channel's own likes don't.
            if (before != null) library.setLikedSongs(emptyList())
            else library.data.value.likedSongs.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
        }
        prefs.edit().clear().putString("page", c.pageId).putString("name", c.name).putString("handle", c.handle).putString("photo", c.photo).apply()
        trial = null; links.clear()
        web = webOf(c.pageId)
        _state.value = MusicState(c)
        scope.launch { sync() }
    }

    /** No music channel any more: songs aren't sent anywhere. The channel itself stays on YouTube. */
    fun drop() {
        web = null
        trial = null; links.clear()
        outbox.clear()
        prefs.edit().clear().apply()
        library.setLikedSongs(emptyList())
        _state.value = MusicState()
    }

    // ---- What you play and like ----

    inner class Viewing internal constructor(v: Video, at: Double) {
        private val key = outbox.opened(v.id, v.title, v.durationSec, at)
        init { flush() }
        fun part(from: Double, to: Double) { outbox.part(key, from, to); flush() }
    }

    fun viewing(v: Video, at: Double): Viewing? = if (on && record()) Viewing(v, at) else null

    internal fun liked(v: Video, on: Boolean) {
        if (web == null) return
        outbox.changed(Change.RATING, v.id, if (on) Change.LIKE else Change.NONE)
        flush()
    }

    /** Likes on the music channel what you already liked on the main one, oldest first so the order stays. */
    suspend fun copyLikes(main: YtWeb): Int {
        val w = web ?: return 0
        val theirs = withContext(Dispatchers.IO) { main.liked(500) }
        val mine = withContext(Dispatchers.IO) { w.liked(500) }.mapTo(HashSet()) { it.id }
        val new = theirs.filter { it.id !in mine }
        if (w !== web) return 0
        new.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
        library.setLikedSongs(new.map { it.toVideo() } + library.data.value.likedSongs.filter { l -> new.none { it.id == l.id } })
        flush()
        return new.size
    }

    /** Brings in what's liked and played on the music channel, also from YouTube Music's own app. */
    internal suspend fun sync() {
        val w = web ?: return
        if (!ready()) return
        val asked = System.currentTimeMillis()
        val liked = runCatching { withContext(Dispatchers.IO) { w.liked(300) } }.getOrElse { if (it is CancellationException) throw it; null }
        if (liked != null && w === web) {
            val waiting = outbox.pending(Change.RATING, asked)
            val here = library.data.value.likedSongs
            library.setLikedSongs(here.filter { waiting[it.id] == Change.LIKE && liked.none { l -> l.id == it.id } } + liked.filter { waiting[it.id] != Change.NONE }.map { it.toVideo() })
        }
        val played = runCatching { withContext(Dispatchers.IO) { w.history(HISTORY) } }.getOrElse { if (it is CancellationException) throw it; null }
        if (!played.isNullOrEmpty() && w === web) {
            library.songsFromYouTube(played.map { it.toVideo() }, outbox.data.seen.filter { it.state != Reached.LISTED || it.sentAt >= asked }.mapTo(HashSet()) { it.id })
        }
        flush()
    }

    // ---- Sending it ----

    private val lock = Mutex()
    private var again = false
    private var retry: Job? = null
    private val links = HashMap<Long, WebViewing>()

    fun flush() { if (web != null) scope.launch { send() } }

    /** Sends all that's waiting; true when nothing is left. */
    suspend fun send(): Boolean {
        val w = web ?: return true
        if (!on) return !outbox.waiting
        if (!lock.tryLock()) { again = true; return !outbox.waiting }
        try {
            do {
                again = false
                try {
                    likes(w); played(w)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!again && retry?.isActive != true && ready()) retry = scope.launch { delay(60_000); send() }
                }
            } while (again)
        } finally {
            lock.unlock()
        }
        if (waiting) HistoryJob.plan(app, true)
        return !outbox.waiting
    }

    private suspend fun <T> ask(w: YtWeb, block: YtWeb.() -> T): T {
        // The channel changed meanwhile: what's on its way isn't for the new one.
        if (w !== web) throw CancellationException("another channel")
        return withContext(Dispatchers.IO) { w.block() }
    }

    private suspend fun likes(w: YtWeb) {
        while (on) {
            val c = outbox.nextChange() ?: return
            try {
                ask(w) { if (c.value == Change.LIKE) like(c.id) else removeRating(c.id) }
                outbox.changeDone(c)
            } catch (e: YtWebException) {
                if (e.passing) throw e
                outbox.changeRefused(c)
                if (c.value == Change.LIKE) library.setLikedSong(Video(c.id, ""), false)
            }
        }
    }

    private suspend fun played(w: YtWeb) {
        while (on) {
            // Until one song is known to land in the right place, only one is sent.
            val t = trial
            val s = outbox.data.seen.firstOrNull { it.unsent && (state.value.proved || t == null || it.key == t.key) } ?: break
            if (!state.value.proved && t == null) trial = Trial(s.key, s.id, mainHistory().indexOf(s.id))
            val known = links[s.key]
            val l = known ?: ask(w) { viewing(s.id) }?.also { links[s.key] = it }
            if (l == null) { failed(s); continue }
            try {
                if (!s.told || known == null) { ask(w) { viewingStarted(l, s.parts.firstOrNull()?.from ?: s.start) }; outbox.startTold(s.key) }
                val p = outbox.data.seen.firstOrNull { it.key == s.key }?.parts?.firstOrNull()
                if (p != null) { ask(w) { viewingWatched(l, p.from, p.to, s.seconds) }; outbox.partTold(s.key, p) }
            } catch (e: YtWebException) {
                links.remove(s.key)
                if (e.passing) throw e
                if (known == null) failed(s)
            }
        }
        links.keys.retainAll(outbox.data.seen.takeLast(5).map { it.key }.toSet())
        checkSoon()
    }

    private fun failed(s: Seen) { outbox.missed(s.key); if (trial?.key == s.key) trial = null }

    private val YtWebException.passing get() = signedOut || code == 429 || code >= 500

    // ---- Did it land in the right place? ----

    /** The song that's followed until it shows up, and where the video history had it before (-1: nowhere). */
    private class Trial(val key: Long, val id: String, val before: Int)
    private var trial: Trial? = null
    private var check: Job? = null

    private fun checkSoon() {
        if (outbox.data.seen.none { it.state == Reached.SENT } || check?.isActive == true) return
        check = scope.launch { do { delay(CHECK_MS); look() } while (on && outbox.data.seen.any { it.state == Reached.SENT }) }
    }

    fun checkNow() { scope.launch { send(); if (web != null && !look()) toast("Couldn't reach YouTube Music. Check the internet connection, then try again.") } }

    /** Looks for the last songs in the music channel's history, and for the first one in the video history too. */
    suspend fun look(): Boolean {
        val w = web ?: return false
        val at = System.currentTimeMillis()
        val t = trial
        try {
            if (t != null && outbox.data.seen.any { it.key == t.key && it.state != Reached.WAITING }) {
                val now = mainHistory().indexOf(t.id)
                if (w !== web) return false
                // Videos you watch only push it down; it came in, or came back up, because of this app.
                if (now >= 0 && (t.before < 0 || now < t.before)) { stop(); return true }
            }
            val there = ask(w) { history(60) }.map { it.id }
            outbox.listed(there, paused = false, asked = at, page = false)
        } catch (e: CancellationException) {
            if (w !== web) return false
            throw e
        } catch (e: Exception) {
            return false
        }
        if (t != null) when (outbox.data.seen.firstOrNull { it.key == t.key }?.state) {
            Reached.LISTED -> { trial = null; prefs.edit().putBoolean("proved", true).apply(); _state.update { it.copy(proved = true) }; flush() }
            // Nowhere to be seen: the next song tries again.
            Reached.MISSED, null -> { trial = null; flush() }
            else -> Unit
        }
        return true
    }

    private fun stop() {
        trial = null
        outbox.forget()
        prefs.edit().putBoolean("stopped", true).apply()
        _state.update { it.copy(stopped = true) }
        toast("YouTube put a song into your video history, so no more songs are sent.")
    }

    internal companion object {
        const val CHECK_MS = 45_000L
        /** How much of the music channel's history is read each time. */
        const val HISTORY = 200
    }
}
