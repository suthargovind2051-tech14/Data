package com.keval.vids.data

import android.content.Context
import android.webkit.CookieManager
import android.widget.Toast
import com.keval.music.core.vids.Change
import com.keval.music.core.vids.Outbox
import com.keval.music.core.vids.OutboxData
import com.keval.music.core.vids.Reached
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.YtAccountApi
import com.keval.music.core.vids.YtSub
import com.keval.music.core.vids.feedOf
import com.keval.music.core.vids.historyFeed
import com.keval.music.core.vids.keep
import com.keval.music.core.vids.hitsOf
import com.keval.music.core.vids.toVideo
import com.keval.music.core.yt.WebAccount
import com.keval.music.core.yt.WebProfile
import com.keval.music.core.yt.YtAuth
import com.keval.music.core.yt.WebNext
import com.keval.music.core.yt.WebPage
import com.keval.music.core.yt.WebSearch
import com.keval.music.core.yt.WebVideo
import com.keval.music.core.yt.WebViewing
import com.keval.music.core.yt.YtSite
import com.keval.music.core.yt.YtWeb
import com.keval.music.core.yt.YtWebException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** Who's signed in, and how the last sync went. */
data class AccountState(
    val signedIn: Boolean = false,
    val name: String = "",
    val handle: String = "",
    val avatar: String = "",
    val email: String = "",
    val syncing: Boolean = false,
    val lastSync: Long = 0,
    val error: String? = null,
    val signingIn: Boolean = false,
    /** YouTube ended the sign-in: sign in again. */
    val ended: Boolean = false,
    /** What failed, for the person to copy or send (no email, password or key in it). */
    val details: String = "",
    /** Goes up with each sign-in, so your lists load again after signing in once more or as someone else. */
    val signIns: Int = 0,
)

/**
 * Your YouTube account in the app. You sign in on Google's own page inside the app (no Google
 * Cloud setup), and the app then works with your account through YouTube's web API, the way free
 * apps like Metrolist and SimpMusic do: your watch history, subscriptions, Liked videos, Watch
 * later and playlists come in when the app opens and every few minutes; liking, disliking,
 * subscribing, saving, Watch later and comments happen on YouTube at once; and what you watch
 * here is added to your YouTube history. What can't be sent right away waits in the [Outbox].
 */
class YtAccount(private val app: Context, private val library: Library, private val client: OkHttpClient, private val country: String = "IN") {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = app.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val vault = SessionVault(app, "youtube")
    private val web = YtWeb(client, YtSite.YOUTUBE, { vault.load() }, gl = country)
    /** The same sign-in at YouTube Music. */
    val mainMusic = YtWeb(client, YtSite.MUSIC, { vault.load() }, gl = country)
    /** YouTube Music as the channel songs go to; as the main one while there's none. */
    val musicWeb: YtWeb get() = music.web ?: mainMusic
    private val _state = MutableStateFlow(
        AccountState(
            signedIn = vault.load() != null,
            name = prefs.getString("name", "").orEmpty(),
            handle = prefs.getString("handle", "").orEmpty(),
            avatar = prefs.getString("avatar", "").orEmpty(),
            email = prefs.getString("email", "").orEmpty(),
            lastSync = prefs.getLong("lastSync", 0),
        ),
    )
    val state: StateFlow<AccountState> = _state.asStateFlow()

    private val _disliked = MutableStateFlow<Set<String>>(emptySet())
    /** Videos you disliked (on YouTube too). */
    val disliked: StateFlow<Set<String>> = _disliked.asStateFlow()

    private val _signInRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Screens ask for sign-in here; the activity opens the sign-in page. */
    val signInRequests: SharedFlow<Unit> = _signInRequests.asSharedFlow()

    /** Songs, told to YouTube Music and never as videos. */
    val music = MusicSide(app, library, client, country, { vault.load() }, scope,
        ready = { state.value.signedIn && !state.value.ended }, record = { recordSongs() }, mainHistory = { call { watchHistory(60) }.videos.map { it.id } }, toast = ::toast)

    private val syncLock = Mutex()
    /** True while something plays (the history helper waits until it stops). */
    var playing: () -> Boolean = { false }
    /** Add what you watch here to your YouTube history (Settings). */
    var recordHistory: () -> Boolean = { true }
    /** Add the songs you play to the music channel's history (Music settings). */
    var recordSongs: () -> Boolean = { true }
    /** What YouTube still has to hear, and how what you watched lately got there. */
    val outbox = Outbox(java.io.File(app.filesDir, "outbox.json"))
    private val _sent = MutableStateFlow(outbox.data).also { f -> outbox.onChange = { f.value = it } }
    /** The same, for the screens that show it. */
    val sent: StateFlow<OutboxData> = _sent.asStateFlow()
    /** The video open now, whose place here is newer than YouTube's. */
    var watching: () -> String? = { null }
    private val marker by lazy {
        WatchMarker(app, vault, busy = { playing() || state.value.signingIn || !state.value.signedIn }, next = { outbox.nextPage()?.let { it.key to it.id } }, done = { outbox.pageDone(it); away = false; checkSoon() },
            page = { id -> "https://m.youtube.com/watch?v=$id".let { if (away) MAIN_CHANNEL + java.net.URLEncoder.encode(it, "UTF-8") else it } })
    }

    init {
        library.onLike = { v, on ->
            if (on) _disliked.update { s -> s - v.id }
            change(Change.RATING, v.id, if (on) Change.LIKE else Change.NONE)
        }
        library.onLikeSong = { v, on -> music.liked(v, on) }
        library.onSub = { c, on -> YtAccountApi.channelId(c.url)?.let { change(Change.SUB, it, if (on) Change.ON else Change.OFF) } }
        library.onLater = { v, on -> change(Change.LATER, v.id, if (on) Change.ON else Change.OFF) }
        // A connection came back: what was waiting goes now.
        Network.onBack(app) { flush(); music.flush() }
    }

    fun requestSignIn() {
        _signInRequests.tryEmit(Unit)
    }

    /** The sign-in page is open: nothing else touches the in-app browser's cookies meanwhile. */
    fun signingIn(on: Boolean) { _state.update { it.copy(signingIn = on) } }

    /** Which of [hosts] this device can't reach at all, while it can reach others (any answer counts as reached). */
    suspend fun unreachable(hosts: List<String>): List<String> = withContext(Dispatchers.IO) {
        val quick = client.newBuilder().callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()
        val shut = hosts.map { h -> async { h.takeIf { runCatching { quick.newCall(okhttp3.Request.Builder().url("https://$h/favicon.ico").head().build()).execute().close() }.isFailure } } }.mapNotNull { it.await() }
        // Nothing answers: that's the connection, not a blocker.
        if (shut.size == hosts.size) emptyList() else shut
    }

    /** Asks YouTube who [cookies] belong to, before they're kept. Fails with YouTube's reason. */
    suspend fun check(cookies: String): WebAccount = withContext(Dispatchers.IO) { YtWeb(client, YtSite.YOUTUBE, { cookies }, gl = country).account() }

    /** The sign-in page finished: keep the session and bring your account in. */
    fun onWebSignIn(cookies: String, me: WebAccount? = null) {
        val kept = vault.save(cookies)
        val first = !prefs.getBoolean("signedIn", false)
        // Someone else's account: nothing that waited for the other one goes into it.
        if (me != null && (prefs.getString("email", "").orEmpty() to prefs.getString("handle", "").orEmpty()).let { (e, h) -> e.isNotBlank() && me.email.isNotBlank() && e != me.email || h.isNotBlank() && me.handle.isNotBlank() && h != me.handle }) { outbox.clear(); music.signedOut() }
        prefs.edit().putBoolean("signedIn", true).putBoolean("merged", !first && prefs.getBoolean("merged", false)).apply()
        if (me != null) saveMe(me)
        _state.update { it.copy(signedIn = true, signingIn = false, error = null, ended = false, details = "", signIns = it.signIns + 1) }
        toast(
            if (kept) "Signed in to YouTube. Bringing in your history and playlists..."
            else "Signed in. This device couldn't keep the sign-in safely, so you'll sign in again after closing the app.",
        )
        // One still running belongs to the sign-in before this one.
        scope.launch { syncLock.lock(); syncLock.unlock(); sync() }
    }

    private fun saveMe(me: WebAccount) {
        prefs.edit().putString("name", me.name).putString("handle", me.handle).putString("avatar", me.photo).putString("email", me.email).apply()
        _state.update { it.copy(name = me.name, handle = me.handle, avatar = me.photo, email = me.email) }
    }

    /** [of] is the sign-in that was asked with: its end says nothing about a newer one. */
    private fun failed(e: Exception, message: String, ended: Boolean, of: Int) = _state.update {
        if (it.signIns != of) it else it.copy(error = message, ended = ended, details = SignInReport.sync(app, e, web.clockOff))
    }

    fun signOut() {
        vault.clear()
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        prefs.edit().clear().apply()
        _disliked.value = emptySet()
        asked = null
        outbox.clear()
        music.signedOut()
        library.clearYouTube()
        _state.value = AccountState()
    }

    /** Runs [block] with your account; a sign-in that ended is reported (sign in again). */
    private suspend fun <T> call(block: YtWeb.() -> T): T = withContext(Dispatchers.IO) {
        val of = state.value.signIns
        try {
            web.block()
        } catch (e: YtWebException) {
            if (e.signedOut) withContext(Dispatchers.Main) { failed(e, ENDED, ended = true, of) }
            throw e
        }
    }

    // ---- What waits to go to YouTube ----

    private fun change(kind: String, id: String, value: String) {
        if (!state.value.signedIn) return
        outbox.changed(kind, id, value)
        flush()
    }

    private val flushLock = Mutex()
    private var again = false
    private var retry: Job? = null
    /** The links YouTube gave out for a viewing, while they work. */
    private val links = HashMap<Long, WebViewing>()

    /** Sends what's waiting, in the order it happened. */
    fun flush() {
        if (!state.value.signedIn) return
        scope.launch { send() }
    }

    /** Sends all that's waiting; true when nothing is left. Whatever fails stays for the next time. */
    suspend fun send(): Boolean {
        if (!state.value.signedIn) return !outbox.waiting
        if (!flushLock.tryLock()) { again = true; return !outbox.waiting }
        try {
            do {
                again = false
                try {
                    sendChanges(); sendSeen()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No connection, or YouTube is busy or signed you out: everything left waits.
                    if (!again) retryLater()
                }
            } while (again)
        } finally {
            flushLock.unlock()
        }
        HistoryJob.plan(app, outbox.waiting || music.waiting)
        return !outbox.waiting
    }

    private fun retryLater() {
        if (retry?.isActive == true || state.value.ended) return
        retry = scope.launch { delay(60_000); send() }
    }

    private suspend fun sendChanges() {
        while (true) {
            val c = outbox.nextChange() ?: return
            try {
                call {
                    when (c.kind) {
                        Change.RATING -> when (c.value) { Change.LIKE -> like(c.id); Change.DISLIKE -> dislike(c.id); else -> removeRating(c.id) }
                        Change.SUB -> if (c.value == Change.ON) subscribe(c.id) else unsubscribe(c.id)
                        else -> if (c.value == Change.ON) addToPlaylist("WL", c.id) else removeFromPlaylist("WL", c.id)
                    }
                }
                outbox.changeDone(c)
            } catch (e: YtWebException) {
                if (e.passing) throw e
                // YouTube said no: put it back the way YouTube has it, and say so.
                outbox.changeRefused(c)
                undo(c)
                toast(e.message ?: "Couldn't update YouTube.")
            }
        }
    }

    private fun undo(c: Change) {
        val on = c.value == Change.ON || c.value == Change.LIKE
        when (c.kind) {
            Change.RATING -> { _disliked.update { it - c.id }; if (on) library.setLiked(Video(c.id, ""), false) }
            Change.SUB -> library.data.value.subs.firstOrNull { YtAccountApi.channelId(it.url) == c.id }?.let { if (on) library.setSub(it, false) }
            else -> if (on) library.setLater(Video(c.id, ""), false)
        }
    }

    private suspend fun sendSeen() {
        if (!recordHistory()) { outbox.forget(); return }
        while (true) {
            val s = outbox.data.seen.firstOrNull { it.unsent } ?: break
            val known = links[s.key]
            val l = known ?: call { viewing(s.id) }?.also { links[s.key] = it }
            // YouTube didn't take it from the app: its own page will (when nothing's playing).
            if (l == null) { outbox.needsPage(s.key); marker.wake(); continue }
            try {
                if (!s.told || known == null) { call { viewingStarted(l, s.parts.firstOrNull()?.from ?: s.start) }; outbox.startTold(s.key) }
                val p = outbox.data.seen.firstOrNull { it.key == s.key }?.parts?.firstOrNull()
                if (p != null) { call { viewingWatched(l, p.from, p.to, s.seconds) }; outbox.partTold(s.key, p) }
            } catch (e: YtWebException) {
                links.remove(s.key)
                if (e.passing) throw e
                // The links had run out: once more with new ones, then YouTube's own page.
                if (known == null) { outbox.needsPage(s.key); marker.wake() }
            }
        }
        links.keys.retainAll(outbox.data.seen.takeLast(5).map { it.key }.toSet())
        checkSoon()
    }

    /** Passes by itself: no connection to speak of, YouTube busy, or a sign-in that ended. */
    private val YtWebException.passing get() = signedOut || code == 429 || code >= 500

    private var check: Job? = null

    /** A little later, looks in your YouTube history whether what you watched arrived. */
    private fun checkSoon() {
        if (outbox.data.seen.none { it.state == Reached.SENT && !it.unsent }) return
        if (check?.isActive == true) return
        check = scope.launch { delay(45_000); checkHistory() }
    }

    /** Sends what's waiting and looks whether it arrived, because you asked. */
    fun checkNow() {
        scope.launch {
            send()
            if (!checkHistory()) toast("Couldn't reach YouTube. Check the internet connection, then try again.")
        }
    }

    /** Looks in your YouTube history now. */
    suspend fun checkHistory(): Boolean {
        val at = System.currentTimeMillis()
        val h = runCatching { call { watchHistory(60) } }.getOrElse { if (it is CancellationException) throw it; return false }
        outbox.listed(h.videos.map { it.id }, h.paused, at)
        marker.wake()
        return true
    }

    /** Dislike (or take the dislike back) on YouTube. */
    fun dislike(v: Video, on: Boolean) {
        _disliked.update { if (on) it + v.id else it - v.id }
        if (on && library.isLiked(v.id)) library.setLiked(v, false)
        change(Change.RATING, v.id, if (on) Change.DISLIKE else Change.NONE)
    }

    /** How you rated a video on YouTube; fills in likes and dislikes made elsewhere. */
    fun checkRating(v: Video) {
        if (!state.value.signedIn) return
        scope.launch {
            val asked = System.currentTimeMillis()
            val rating = next(v.id)?.rating ?: return@launch
            // A tap of yours that's still on its way counts more than what YouTube knew.
            if (v.id in outbox.pending(Change.RATING, asked - 60_000)) return@launch
            when (rating) {
                "LIKE" -> if (!library.isLiked(v.id)) library.setLiked(v, true)
                "DISLIKE" -> { _disliked.update { it + v.id }; if (library.isLiked(v.id)) library.setLiked(v, false) }
                else -> { _disliked.update { it - v.id }; if (library.isLiked(v.id) && state.value.lastSync > 0) library.setLiked(v, false) }
            }
        }
    }

    /** One video being watched here: it goes into your YouTube history, with the parts you really saw. */
    inner class Viewing internal constructor(v: Video, at: Double) {
        private val key = outbox.opened(v.id, v.title, v.durationSec, at)
        init { flush() }

        /** You watched from [from] to [to] seconds. */
        fun part(from: Double, to: Double) { outbox.part(key, from, to); flush() }
    }

    /** You opened [v] at [at] seconds; null when it doesn't go into your YouTube history. */
    fun viewing(v: Video, at: Double): Viewing? = if (state.value.signedIn && recordHistory()) Viewing(v, at) else null

    /** Brings in your history, subscriptions, Liked videos, Watch later and playlists. */
    suspend fun sync() {
        if (!state.value.signedIn) return
        if (!syncLock.tryLock()) return
        _state.update { it.copy(syncing = true) }
        val of = state.value.signIns
        try {
            // Your name failing to load is no reason to leave the lists out; an ended sign-in is.
            try { saveMe(call { account() }) } catch (e: YtWebException) { if (e.signedOut) throw e }
            val asked = System.currentTimeMillis()
            var failure: Throwable? = null
            fun <T> kept(r: Result<T>): T? = r.onFailure { if (it is CancellationException) throw it; failure = failure ?: it }.getOrNull()
            coroutineScope {
                val subs = async { kept(runCatching { call { subscriptions() } }) }
                val liked = async { kept(runCatching { call { liked(300) } }) }
                val later = async { kept(runCatching { call { watchLater(300) } }) }
                val lists = async { kept(runCatching { call { playlists() } }) }
                val history = async { kept(runCatching { call { watchHistory(200) } }) }
                if (listOf(subs, liked, later, lists, history).map { it.await() }.all { it == null }) throw failure ?: IllegalStateException("Couldn't sync with YouTube.")
                val merge = !prefs.getBoolean("merged", false)
                history.await()?.let { h -> outbox.listed(h.videos.map { it.id }, h.paused, asked) }
                // What you changed here that YouTube's lists don't know yet stays as you left it.
                val ratings = outbox.pending(Change.RATING, asked); val subbed = outbox.pending(Change.SUB, asked); val saved = outbox.pending(Change.LATER, asked)
                val lib = library.data.value
                val soon = outbox.data.seen.filter { it.unsent || asked - it.sentAt < Outbox.PATIENCE_MS }.mapTo(HashSet()) { it.id }.also { s -> watching()?.let(s::add) }
                library.fromYouTube(
                    subs = subs.await()?.map { YtSub(it.id, Channel("https://www.youtube.com/channel/${it.id}", it.name, it.avatar)) }?.let { l ->
                        lib.subs.mapNotNull { c -> YtAccountApi.channelId(c.url)?.takeIf { id -> subbed[id] == Change.ON && l.none { it.id == id } }?.let { YtSub(it, c) } } + l.filter { subbed[it.id] != Change.OFF }
                    },
                    liked = liked.await()?.map { it.toVideo() }?.let { l -> lib.liked.filter { ratings[it.id] == Change.LIKE && l.none { x -> x.id == it.id } } + l.filter { (ratings[it.id] ?: Change.LIKE) == Change.LIKE } },
                    playlists = lists.await()?.map { PlaylistItem("https://www.youtube.com/playlist?list=${it.id}", it.title, it.thumb, it.count.toLong()) },
                    merge = merge,
                    later = later.await()?.map { it.toVideo() }?.let { l -> lib.later.filter { saved[it.id] == Change.ON && l.none { x -> x.id == it.id } } + l.filter { saved[it.id] != Change.OFF } },
                    history = history.await()?.videos?.map { it.toVideo() },
                    unsent = soon,
                    since = state.value.lastSync,
                )
                if (merge && liked.await() != null && subs.await() != null) {
                    // What you had in the app before signing in goes to YouTube too.
                    val ytLiked = liked.await()?.map { it.id }?.toSet().orEmpty()
                    val ytSubs = subs.await()?.map { it.id }?.toSet().orEmpty()
                    library.data.value.liked.filter { it.id !in ytLiked }.forEach { v -> change(Change.RATING, v.id, Change.LIKE) }
                    library.data.value.subs.filter { YtAccountApi.channelId(it.url) !in ytSubs }.forEach { c -> YtAccountApi.channelId(c.url)?.let { change(Change.SUB, it, Change.ON) } }
                    prefs.edit().putBoolean("merged", true).apply()
                }
            }
            val now = System.currentTimeMillis()
            prefs.edit().putLong("lastSync", now).apply()
            music.sync()
            _state.update { it.copy(syncing = false, lastSync = now, error = null, ended = false, details = "") }
            flush()
            marker.wake()
        } catch (e: CancellationException) {
            throw e
        } catch (e: YtWebException) {
            failed(e, if (e.signedOut) ENDED else e.message ?: "Couldn't sync with YouTube.", ended = e.signedOut, of)
        } catch (e: Exception) {
            failed(e, if (e is java.io.IOException) "Couldn't reach YouTube. Check the internet connection, then try again." else e.message ?: "Couldn't sync with YouTube.", ended = false, of)
        } finally {
            _state.update { if (it.syncing) it.copy(syncing = false) else it }
            syncLock.unlock()
        }
    }

    fun syncNow() { scope.launch { sync() } }

    /** Syncs when the last one is a while ago (the car opened the app without its screen). */
    fun syncIfStale() { if (System.currentTimeMillis() - state.value.lastSync > EVERY_MS) syncNow() }

    // ---- A channel for songs ----

    /** The app's own browser may still act as another channel than the main one. */
    private var away: Boolean
        get() = prefs.getBoolean("away", false)
        set(v) { prefs.edit().putBoolean("away", v).apply() }

    /**
     * The channels of your Google account. While YouTube's own page is open ([browser]) its newer
     * cookies are used. Nothing here ends the sign-in: this only looks.
     */
    suspend fun channels(browser: Boolean = false, told: (String) -> Unit = {}): List<WebProfile> = withContext(Dispatchers.IO) {
        val c = CookieManager.getInstance().takeIf { browser }?.getCookie("https://www.youtube.com")?.takeIf { YtAuth.signedIn(it) } ?: vault.load()
        YtWeb(client, YtSite.YOUTUBE, { c }, gl = country).channels(told)
    }

    /** Puts the sign-in into the app's own browser, for YouTube's page that makes a channel. */
    fun lendToBrowser() { away = true; WatchMarker.restore(vault) }

    /** Takes the sign-in back from it: the old one may have stopped working. */
    fun takeFromBrowser(back: Boolean) {
        if (back) away = false
        CookieManager.getInstance().getCookie("https://www.youtube.com")?.takeIf { YtAuth.signedIn(it) && it != vault.load() }?.let { vault.save(it) }
    }

    /** Copies your liked songs to where songs go now, because you asked for it: from the main account to the channel, or from the channel you had to the main account. */
    fun copyLikes() {
        scope.launch {
            val n = runCatching { music.copyLikes(if (music.state.value.channel != null) mainMusic else music.before() ?: return@launch) }.getOrElse { if (it is CancellationException) throw it; toast("Couldn't read your liked songs. Try again."); return@launch }
            toast(if (n == 0) "They're all there already" else "Copying $n liked songs")
        }
    }

    // ---- Playlists and comments ----

    /** The videos in one of your playlists (private ones too), a page at a time. */
    fun playlistFeed(p: PlaylistItem): Feed<Video>? {
        if (p.mix && state.value.signedIn) return mixFeed(p.id, p.first, emptySet())
        val id = YtAccountApi.playlistId(p.url) ?: return null
        if (!state.value.signedIn || library.data.value.ytPlaylists.none { it.url == p.url }) return null
        return feedOf(read { playlistPage(id) }, ::page)
    }

    /** A Mix as YouTube makes it for you; the page after is asked for from its last video, so it goes on. */
    private fun mixFeed(id: String, from: String, seen: Set<String>): Feed<Video> {
        val videos = read { watchList(id, from) }.map { it.toVideo() }.filter { it.id !in seen }
        val last = videos.lastOrNull()?.id
        return Feed(videos, if (last != null) { { mixFeed(id, last, seen + videos.map { it.id }) } } else null)
    }

    /** The videos of the Mix [id] around [videoId]. */
    suspend fun mix(id: String, videoId: String): List<Video> = call { watchList(id, videoId) }.map { it.toVideo() }

    // ---- YouTube's own lists for you. These block, and fail with a reason. ----

    /** Runs [block] with your account on this thread. */
    private fun <T> read(block: YtWeb.() -> T): T {
        val of = state.value.signIns
        return try {
            web.block()
        } catch (e: YtWebException) {
            if (e.signedOut) failed(e, ENDED, ended = true, of)
            throw e
        }
    }

    private fun page(token: String): WebPage = read { nextPage(token) }

    /** YouTube's home for you: suggestions, Shorts and your topics. */
    fun home(): WebPage = read { home() }
    fun homeFeed(first: WebPage): Feed<Hit> = hitsOf(first, ::page)
    fun topicFeed(token: String): Feed<Hit> = hitsOf(page(token), ::page)

    /** YouTube's search results for you. YouTube keeps the words in your search history, as on its own site. */
    fun search(q: String, filter: SearchFilter): Feed<Hit> {
        val kind = when (filter) {
            SearchFilter.ALL -> WebSearch.ALL
            SearchFilter.VIDEOS -> WebSearch.VIDEOS
            SearchFilter.CHANNELS -> WebSearch.CHANNELS
            SearchFilter.PLAYLISTS -> WebSearch.PLAYLISTS
        }
        return hitsOf(read { search(q, kind) }) { token -> read { searchNext(token) } }
    }
    fun subscriptionFeed(): Feed<Video> = feedOf(read { subscriptionVideos() }, ::page)

    /** Shorts picked for you; [start] are the ones already on your home. */
    fun shortsFeed(start: List<WebVideo>): Feed<Video> {
        fun more(token: String) = read { shortsNext(token) }
        val first = runCatching { read { shortsStart() } }.getOrNull()
        val all = (start + first?.shorts.orEmpty()).distinctBy { it.id }
        return feedOf(WebPage(emptyList(), first?.next, all), ::more) { it.shorts }
    }

    /** All of your history, Liked videos or Watch later on YouTube, from the top. */
    fun savedFeed(kind: String): Feed<Video> = when (kind) {
        "history" -> historyFeed(read { historyPage() }, ::page, library.data.value.hidden).keep { !library.data.value.apart.inMusic(it) }
        "liked" -> feedOf(read { playlistPage("LL") }, ::page)
        else -> feedOf(read { playlistPage("WL") }, ::page)
    }

    /** Your past searches and YouTube's suggestions for [text]; null signed out or when YouTube doesn't answer. */
    fun searchSuggestions(text: String): List<String>? =
        if (!state.value.signedIn) null else runCatching { read { searchSuggestions(text) } }.getOrNull()?.takeIf { it.isNotEmpty() }

    private class Asked(val id: String, val at: Long, val answer: Deferred<WebNext?>)
    @Volatile private var asked: Asked? = null

    /** What YouTube suggests after a video, for you, and how you rated it (asked once per video, unless [fresh]). */
    suspend fun next(videoId: String, fresh: Boolean = false): WebNext? {
        if (!state.value.signedIn) return null
        val now = System.currentTimeMillis()
        val a = asked?.takeIf { !fresh && it.id == videoId && now - it.at < 60_000 }
            ?: Asked(videoId, now, scope.async { runCatching { call { next(videoId) } }.getOrNull() }).also { asked = it }
        return a.answer.await()
    }

    suspend fun moreRelated(token: String): WebPage = call { nextRelated(token) }

    // ---- Clearing history ----

    /**
     * Clears your watch history in the app, and on YouTube too when [onYouTube]. Clearing it on
     * YouTube reaches every device and can't be undone, so that's only ever your choice.
     */
    fun clearHistory(onYouTube: Boolean) {
        if (!state.value.signedIn) { library.clearHistory(); return }
        if (!onYouTube) {
            library.clearHistory()
            // YouTube's list right now, so nothing watched elsewhere since the last sync slips back in.
            scope.launch { runCatching { call { history(200) } }.getOrNull()?.let { l -> library.clearedOnYouTubeList(l.map { it.id }) } }
            return
        }
        toast("Clearing your YouTube history...")
        scope.launch {
            try {
                call { clearHistory() }
                outbox.forget()
                library.clearHistory()
                toast("Watch history cleared here and on YouTube")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("${e.message ?: "Couldn't reach YouTube."} Nothing was cleared here.")
            }
        }
    }

    /** Takes one video out of your history here, and on YouTube too when [onYouTube]. */
    fun removeFromHistory(v: Video, onYouTube: Boolean) {
        library.removeHistory(v.id)
        if (onYouTube) outbox.forget(v.id)
        if (!onYouTube || !state.value.signedIn) return
        scope.launch {
            val done = runCatching { call { removeFromHistory(v.id) } }.getOrDefault(false)
            toast(if (done) "Removed here and on YouTube" else "Removed here. YouTube still lists it.")
        }
    }

    /** Adds a video to one of your YouTube playlists. */
    suspend fun addToPlaylist(p: PlaylistItem, v: Video): Result<Unit> = runCatching {
        val id = YtAccountApi.playlistId(p.url) ?: error("That playlist can't be changed.")
        call { addToPlaylist(id, v.id) }
        library.fromYouTube(null, null, library.data.value.ytPlaylists.map { if (it.url == p.url) it.copy(count = it.count + 1, thumb = it.thumb.ifBlank { v.image }) else it }, merge = false)
    }

    /** Makes a playlist on YouTube with the video in it. */
    suspend fun createPlaylist(title: String, privacy: String, v: Video): Result<Unit> = runCatching {
        val id = call { createPlaylist(title, privacy, listOf(v.id)) }
        val item = PlaylistItem("https://www.youtube.com/playlist?list=$id", title, v.image, 1, privacy.lowercase().replaceFirstChar { it.uppercase() })
        library.fromYouTube(null, null, listOf(item) + library.data.value.ytPlaylists, merge = false)
    }

    suspend fun comment(videoId: String, text: String): Result<String> = runCatching { call { comment(videoId, text) } }

    suspend fun reply(videoId: String, parentId: String, text: String): Result<String> = runCatching { call { reply(videoId, parentId, text) } }

    private fun toast(message: String) {
        scope.launch { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
    }

    companion object {
        /** Sync this often while the app is open. */
        const val EVERY_MS = 3 * 60_000L
        /** YouTube's page that makes a browser act as the account's main channel, then goes on to the address after it. */
        const val MAIN_CHANNEL = "https://www.youtube.com/signin?action_handle_signin=true&authuser=0&next="
        private const val ENDED = "Your YouTube sign-in ended. Sign in again to keep syncing."
    }
}
