package com.keval.vids.data

import android.content.Context
import com.keval.music.core.vids.Change
import com.keval.music.core.vids.Outbox
import com.keval.music.core.vids.OutboxData
import com.keval.music.core.vids.Reached
import com.keval.music.core.vids.Seen
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.toVideo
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

data class MusicState(
    /** YouTube put a song into the video history as well, so nothing more is sent. */
    val stopped: Boolean = false,
    /** A song was seen in YouTube Music, and not in the video history. */
    val proved: Boolean = false,
)

/**
 * The songs you play and like, in step with YouTube Music. They go to your own account the way
 * YouTube Music's app does it: only ever as songs played there ([YtSite.MUSIC]), never as videos
 * on YouTube, which is what filled the video suggestions up to 1.0.112. YouTube's own watch page
 * never adds one. The first song is a trial: if it turns up in the video history, nothing more is
 * sent until you say so.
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
    private val old: String? = prefs.getString("to", null)
    private val _state = MutableStateFlow(if (old == "MAIN") MusicState(prefs.getBoolean("stopped", false), prefs.getBoolean("proved", false)) else MusicState())
    val state: StateFlow<MusicState> = _state.asStateFlow()
    /** What YouTube Music still has to hear. */
    val outbox = Outbox(java.io.File(app.filesDir, "music.json"))
    private val _sent = MutableStateFlow(outbox.data).also { f -> outbox.onChange = { f.value = it } }
    val sent: StateFlow<OutboxData> = _sent.asStateFlow()
    /** YouTube Music as you. */
    val web = webOf("")
    /** Goes up when you sign out: what's still on its way isn't for the next account. */
    @Volatile private var round = 0
    /** Songs were kept from YouTube altogether (a choice of 1.0.120): then "Add to YouTube Music history" is switched off. */
    val wasNowhere = old == "NOWHERE"

    init {
        // Up to 1.0.120 songs could go to a channel of their own.
        if (old != "MAIN") {
            val page = prefs.getString("page", "").orEmpty().ifBlank { prefs.getString("beforePage", "").orEmpty() }
            // What was still waiting was meant for that channel; without one, the likes kept here go along.
            if (page.isNotBlank()) outbox.clear() else library.data.value.likedSongs.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
            prefs.edit().clear().putString("to", "MAIN").putString("beforePage", page).apply()
        }
    }

    private fun webOf(page: String) = YtWeb(client, YtSite.MUSIC, cookies, gl = country, page = page)

    /** The likes of the channel songs went to before come along, once. The channel itself isn't touched. */
    private suspend fun bringLikes() {
        val page = prefs.getString("beforePage", "").orEmpty()
        if (page.isBlank() || !on) return
        val tries = prefs.getInt("tries", 0) + 1
        val done = runCatching { copyLikes(webOf(page)) }.onFailure { if (it is CancellationException) throw it }.isSuccess
        // The channel may be gone: then there's nothing to wait for.
        if (done || tries >= TRIES) prefs.edit().remove("beforePage").remove("beforeName").remove("tries").apply() else prefs.edit().putInt("tries", tries).apply()
    }

    /** Something can go now. */
    val waiting: Boolean get() = on && outbox.waiting

    /** Songs and likes go to YouTube Music now. */
    val on: Boolean get() = !state.value.stopped && ready()

    /** You saw that songs show among your videos on YouTube as well, and want them sent all the same. */
    fun sendAnyway() {
        prefs.edit().putBoolean("stopped", false).putBoolean("proved", true).apply()
        _state.update { it.copy(stopped = false, proved = true) }
        flush()
    }

    /** Signed out: nothing of yours stays for the next account. */
    internal fun signedOut() {
        trial = null; links.clear(); outbox.clear()
        prefs.edit().clear().putString("to", "MAIN").apply()
        library.setLikedSongs(emptyList())
        _state.value = MusicState()
        round++
    }

    // ---- What you play and like ----

    inner class Viewing internal constructor(v: Video, at: Double) {
        private val key = outbox.opened(v.id, v.title, v.durationSec, at)
        init { flush() }
        fun part(from: Double, to: Double) { if (!record()) return; outbox.part(key, from, to); flush() }
    }

    fun viewing(v: Video, at: Double): Viewing? = if (on && record()) Viewing(v, at) else null

    internal fun liked(v: Video, on: Boolean) {
        outbox.changed(Change.RATING, v.id, if (on) Change.LIKE else Change.NONE)
        flush()
    }

    /** Likes what's liked at [from], oldest first so the order stays. */
    private suspend fun copyLikes(from: YtWeb) {
        val r = round
        val theirs = withContext(Dispatchers.IO) { from.liked(500) }
        val mine = withContext(Dispatchers.IO) { web.liked(500) }.mapTo(HashSet()) { it.id }
        val new = theirs.filter { it.id !in mine }
        if (r != round) return
        new.asReversed().forEach { outbox.changed(Change.RATING, it.id, Change.LIKE) }
        library.setLikedSongs(new.map { it.toVideo() } + library.data.value.likedSongs.filter { l -> new.none { it.id == l.id } })
        flush()
    }

    /** Brings in what's liked and played in YouTube Music, also from YouTube Music's own app. */
    internal suspend fun sync() {
        if (!ready()) return
        val r = round
        bringLikes()
        val asked = System.currentTimeMillis()
        val liked = runCatching { withContext(Dispatchers.IO) { web.liked(300) } }.getOrElse { if (it is CancellationException) throw it; null }
        if (liked != null && r == round) {
            val waiting = outbox.pending(Change.RATING, asked)
            val here = library.data.value.likedSongs
            library.setLikedSongs(here.filter { waiting[it.id] == Change.LIKE && liked.none { l -> l.id == it.id } } + liked.filter { waiting[it.id] != Change.NONE }.map { it.toVideo() })
        }
        val played = runCatching { withContext(Dispatchers.IO) { web.history(HISTORY) } }.getOrElse { if (it is CancellationException) throw it; null }
        if (!played.isNullOrEmpty() && r == round) {
            library.songsFromYouTube(played.map { it.toVideo() }, outbox.data.seen.filter { it.state != Reached.LISTED || it.sentAt >= asked }.mapTo(HashSet()) { it.id })
        }
        flush()
    }

    // ---- Sending it ----

    private val lock = Mutex()
    private var again = false
    private var retry: Job? = null
    private val links = HashMap<Long, WebViewing>()

    fun flush() { if (ready()) scope.launch { send() } }

    /** Sends all that's waiting; true when nothing is left. */
    suspend fun send(): Boolean {
        if (!on) return !outbox.waiting
        if (!lock.tryLock()) { again = true; return !outbox.waiting }
        try {
            do {
                again = false
                try {
                    val r = round; likes(r); played(r)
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

    private suspend fun <T> ask(r: Int, block: YtWeb.() -> T): T {
        // You signed out meanwhile.
        if (r != round) throw CancellationException("another account")
        return withContext(Dispatchers.IO) { web.block() }
    }

    private suspend fun likes(r: Int) {
        while (on) {
            val c = outbox.nextChange() ?: return
            try {
                ask(r) { if (c.value == Change.LIKE) like(c.id) else removeRating(c.id) }
                outbox.changeDone(c)
            } catch (e: YtWebException) {
                if (e.passing) throw e
                outbox.changeRefused(c)
                if (c.value == Change.LIKE) library.setLikedSong(Video(c.id, ""), false)
            }
        }
    }

    private suspend fun played(r: Int) {
        while (on) {
            // Until one song is known to land in the right place, only one is sent.
            val t = trial
            val s = outbox.data.seen.firstOrNull { it.unsent && (state.value.proved || t == null || it.key == t.key) } ?: break
            if (!state.value.proved && t == null) trial = Trial(s.key, s.id, mainHistory().indexOf(s.id))
            val known = links[s.key]
            val l = known ?: ask(r) { viewing(s.id) }?.also { links[s.key] = it }
            if (l == null) { failed(s); continue }
            try {
                if (!s.told || known == null) { ask(r) { viewingStarted(l, s.parts.firstOrNull()?.from ?: s.start) }; outbox.startTold(s.key) }
                val p = outbox.data.seen.firstOrNull { it.key == s.key }?.parts?.firstOrNull()
                if (p != null) { ask(r) { viewingWatched(l, p.from, p.to, s.seconds) }; outbox.partTold(s.key, p) }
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

    fun checkNow() { scope.launch { send(); if (ready() && !look()) toast("Couldn't reach YouTube Music. Check the internet connection, then try again.") } }

    /** Looks for the last songs in the music channel's history, and for the first one in the video history too. */
    suspend fun look(): Boolean {
        if (!ready()) return false
        val r = round
        val at = System.currentTimeMillis()
        val t = trial
        try {
            if (t != null && outbox.data.seen.any { it.key == t.key && it.state != Reached.WAITING }) {
                val now = mainHistory().indexOf(t.id)
                if (r != round) return false
                // Videos you watch only push it down; it came in, or came back up, because of this app.
                if (now >= 0 && (t.before < 0 || now < t.before)) { stop(); return true }
            }
            val there = ask(r) { history(60) }.map { it.id }
            outbox.listed(there, paused = false, asked = at, page = false)
        } catch (e: CancellationException) {
            if (r != round) return false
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
        private const val TRIES = 5
    }
}
