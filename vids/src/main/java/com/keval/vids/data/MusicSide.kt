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

/** Where the songs you play and like go. */
enum class MusicTo {
    /** Your own YouTube Music, as its app does it. */
    MAIN,
    /** Another channel of the same Google account. */
    CHANNEL,
    /** Nowhere: they stay in the app. */
    NOWHERE,
}

data class MusicState(
    /** The channel for songs, when they go to one of their own. */
    val channel: WebProfile? = null,
    /** YouTube put a song into the video history instead, so nothing more is sent. */
    val stopped: Boolean = false,
    /** A song was seen in YouTube Music, and not in the video history. */
    val proved: Boolean = false,
    val to: MusicTo = MusicTo.MAIN,
    /** The name of the channel songs went to before, when there was one. */
    val before: String = "",
)

/**
 * The songs you play and like, in step with YouTube Music. They go to your own account the way
 * YouTube Music's app does it: only ever as songs played there ([YtSite.MUSIC]), never as videos
 * on YouTube, which is what filled the video suggestions up to 1.0.112. YouTube's own watch page
 * never adds one. The first song is a trial: if it turns up in the video history, nothing more is
 * sent until you say so. A channel of their own for songs, or nowhere, are choices in Settings.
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
            prefs.getString("page", "").orEmpty().takeIf { it.isNotBlank() && goes() == MusicTo.CHANNEL }?.let { WebProfile(prefs.getString("name", "").orEmpty(), prefs.getString("handle", "").orEmpty(), prefs.getString("photo", "").orEmpty(), it) },
            goes() != null && prefs.getBoolean("stopped", false), goes() != null && prefs.getBoolean("proved", false), goes() ?: MusicTo.MAIN,
            prefs.getString(if (goes() == null) "name" else "beforeName", "").orEmpty(),
        ),
    )
    /** Null for a version up to 1.0.119, which only knew a channel for songs or none. */
    private fun goes(): MusicTo? = prefs.getString("to", null)?.let { t -> MusicTo.entries.firstOrNull { it.name == t } }
    val state: StateFlow<MusicState> = _state.asStateFlow()
    /** What the music channel still has to hear. */
    val outbox = Outbox(java.io.File(app.filesDir, "music.json"))
    private val _sent = MutableStateFlow(outbox.data).also { f -> outbox.onChange = { f.value = it } }
    val sent: StateFlow<OutboxData> = _sent.asStateFlow()
    /** YouTube Music as the one songs go to; null when they go nowhere. */
    @Volatile var web: YtWeb? = webFor(state.value)
        private set

    init {
        if (goes() == null) {
            val page = prefs.getString("page", "").orEmpty(); val name = prefs.getString("name", "").orEmpty()
            // What was still waiting was meant for that channel.
            if (page.isNotBlank()) outbox.clear() else library.data.value.likedSongs.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
            prefs.edit().clear().putString("to", MusicTo.MAIN.name).putString("beforePage", page).putString("beforeName", name).apply()
        }
    }

    private fun webFor(s: MusicState): YtWeb? = when (s.to) { MusicTo.MAIN -> webOf(""); MusicTo.CHANNEL -> s.channel?.let { webOf(it.pageId) }; MusicTo.NOWHERE -> null }
    /** YouTube Music as the channel songs went to before. */
    internal fun before(): YtWeb? = prefs.getString("beforePage", "").orEmpty().takeIf { it.isNotBlank() }?.let(::webOf)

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
            if (before != null || state.value.to == MusicTo.MAIN) library.setLikedSongs(emptyList())
            else library.data.value.likedSongs.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
        }
        prefs.edit().clear().putString("to", MusicTo.CHANNEL.name).putString("page", c.pageId).putString("name", c.name).putString("handle", c.handle).putString("photo", c.photo).apply()
        trial = null; links.clear()
        web = webOf(c.pageId)
        _state.value = MusicState(c, to = MusicTo.CHANNEL)
        scope.launch { sync() }
    }

    /** Songs go to your own account, or nowhere. A channel they went to stays on YouTube. */
    fun send(to: MusicTo) {
        if (to == MusicTo.CHANNEL || to == state.value.to) return
        val old = state.value.channel
        val page = old?.pageId ?: prefs.getString("beforePage", "").orEmpty(); val name = old?.name ?: state.value.before
        trial = null; links.clear(); outbox.clear()
        prefs.edit().clear().putString("to", to.name).putString("beforePage", page).putString("beforeName", name).apply()
        // Likes kept only here go along; those that came from an account stay there.
        if (state.value.to != MusicTo.NOWHERE) library.setLikedSongs(emptyList())
        else library.data.value.likedSongs.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
        _state.value = MusicState(to = to, before = name)
        web = webFor(state.value)
        scope.launch { sync() }
    }

    /** You saw that songs show among your videos on YouTube as well, and want them sent all the same. */
    fun sendAnyway() {
        prefs.edit().putBoolean("stopped", false).putBoolean("proved", true).apply()
        _state.update { it.copy(stopped = false, proved = true) }
        flush()
    }

    /** Signed out: nothing of yours stays for the next account. */
    internal fun signedOut() {
        trial = null; links.clear(); outbox.clear()
        prefs.edit().clear().putString("to", MusicTo.MAIN.name).apply()
        library.setLikedSongs(emptyList())
        _state.value = MusicState()
        web = webFor(state.value)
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

    /** Likes, where songs go now, what's liked at [from], oldest first so the order stays. */
    suspend fun copyLikes(from: YtWeb): Int {
        val w = web ?: return 0
        val theirs = withContext(Dispatchers.IO) { from.liked(500) }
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
        toast("A song also turned up in your YouTube video history, so no more songs are sent. See Music settings.")
    }

    internal companion object {
        const val CHECK_MS = 45_000L
        /** How much of the music channel's history is read each time. */
        const val HISTORY = 200
    }
}
