package com.keval.vids.wear

import android.os.SystemClock
import com.keval.music.core.Lyrics
import com.keval.music.core.LyricLine
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.MusicCatalog
import com.keval.music.core.vids.MusicFilter
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicParse
import com.keval.music.core.vids.RefusedException
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.ListAsk
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.WatchLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Out { WATCH, PHONE }

/** What stands in the way, shown over everything else until you choose. */
enum class Trouble { AWAY, NO_BUDS, NO_NET, REFUSED, FAILED, ONLY_PHONE, PHONE_CLOSED }

/** What the screens show, wherever it plays. */
data class Playing(
    val out: Out = Out.WATCH,
    val video: Video? = null,
    val song: Boolean = true,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val posMs: Long = 0,
    val atMs: Long = 0,
    val durMs: Long = 0,
    val liked: Boolean = false,
    val repeat: Boolean = false,
    /** Null where it isn't known: the phone only mixes what's left. */
    val shuffled: Boolean? = false,
    val captions: Boolean = false,
    val sleep: String = "",
    val next: List<Video> = emptyList(),
    val volume: Int = 0,
    val volumeMax: Int = 15,
    val buds: Boolean = false,
    val near: Boolean = false,
    val shape: Float = 16 / 9f,
    val line: List<com.keval.music.core.watch.Cue> = emptyList(),
) {
    fun now(clock: Long = SystemClock.elapsedRealtime()): Long = (posMs + if (playing) clock - atMs else 0).coerceIn(0, if (durMs > 0) durMs else Long.MAX_VALUE)
    fun part(clock: Long = SystemClock.elapsedRealtime()): Float = if (durMs > 0) (now(clock) / durMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/** Opened list or search. */
sealed interface Got {
    data object Wait : Got
    data class Songs(val list: List<Video>) : Got
    /** [refused]: YouTube says no for now; else there's no internet, or it needs the phone. */
    data class No(val trouble: Trouble?) : Got
}

/**
 * The one place the screens talk to. Whether the watch or the phone plays, the same buttons do the
 * same things, and what's playing can move from one to the other.
 */
class Deck(
    val player: WatchPlayer,
    private val store: Store,
    private val link: Link,
    private val around: Around,
    private val catalog: VideoCatalog,
    private val music: MusicCatalog,
    private val words: (Video) -> Lyrics?,
    private val scope: CoroutineScope,
) {
    private val out = MutableStateFlow(Out.WATCH)
    private val _trouble = MutableStateFlow<Trouble?>(null)
    val trouble: StateFlow<Trouble?> = _trouble
    /** The watch's own speaker is fine too, until earbuds are connected. */
    private var speaker = false
    /** You chose where it plays, so nothing else does. */
    private var chosen = false
    /** What to do once what stood in the way is gone. */
    private var then: (() -> Unit)? = null
    private var phoneAt = 0L
    /** What the phone played when it went out of reach. */
    private var last: PhoneNow? = null
    private val told = MutableStateFlow<PhoneNow?>(null)

    private val base = combine(player.state, told, out, store.data, around.buds) { h, p, o, k, b ->
        if (o == Out.PHONE && p != null) Playing(
            o, p.video, p.song, p.playing, p.loading, p.posMs, phoneAt, p.durMs, p.liked, p.repeat, null, p.captions, p.sleep, p.next, p.volume, p.volumeMax, b,
        ) else if (o == Out.PHONE) Playing(o, buds = b) else Playing(
            o, h.video, h.video == null || h.song, h.playing, h.loading, h.posMs, h.atMs, h.durMs, h.video?.id in k.lists.likes, h.repeat, h.shuffled, h.captions,
            h.sleep?.let { com.keval.music.core.watch.Sleep.words(it, h.song) }.orEmpty(), h.up.left, buds = b, shape = h.shape, line = h.cues,
        )
    }
    val state: StateFlow<Playing> = combine(base, around.volume, link.near) { p, v, n -> if (p.out == Out.PHONE) p.copy(near = n) else p.copy(volume = v, volumeMax = around.volumeMax, near = n) }
        .stateIn(scope, SharingStarted.Eagerly, Playing())

    init {
        player.heard = { a -> store.owe(a); pay() }
        scope.launch {
            link.now.collect { p ->
                phoneAt = SystemClock.elapsedRealtime()
                if (p != null) last = p
                told.value = p
                if (p == null) return@collect
                if (!chosen && p.playing && !player.state.value.playing && !player.state.value.loading) out.value = Out.PHONE
                if (out.value == Out.PHONE) when {
                    p.closed -> stopBy(Trouble.PHONE_CLOSED)
                    p.refused -> stopBy(Trouble.REFUSED)
                    p.playing && _trouble.value in setOf(Trouble.AWAY, Trouble.PHONE_CLOSED, Trouble.REFUSED) -> _trouble.value = null
                }
            }
        }
        scope.launch {
            link.near.collect { near ->
                if (near) { pay(); if (_trouble.value == Trouble.AWAY) _trouble.value = null }
                else if (out.value == Out.PHONE) {
                    val was = last
                    if (was?.playing == true && was.video != null) stopBy(Trouble.AWAY) { here(was) } else out.value = Out.WATCH
                    last = null
                }
            }
        }
        scope.launch {
            around.buds.collect { on ->
                if (on) {
                    speaker = false
                    if (_trouble.value == Trouble.NO_BUDS) goOn()
                }
            }
        }
        scope.launch {
            player.state.collect { h ->
                if (out.value != Out.WATCH) return@collect
                when (h.stop) {
                    Stop.NO_NET -> stopBy(Trouble.NO_NET) { player.play() }
                    Stop.REFUSED -> stopBy(Trouble.REFUSED)
                    Stop.FAILED -> stopBy(Trouble.FAILED) { player.play() }
                    Stop.ONLY_PHONE -> stopBy(Trouble.ONLY_PHONE)
                    null -> if (h.playing) _trouble.value = null
                }
            }
        }
    }

    private fun stopBy(t: Trouble, next: (() -> Unit)? = null) { _trouble.value = t; then = next }
    fun leaveTrouble() { _trouble.value = null; then = null }

    // The app opens and closes.
    private var greeting: Job? = null
    fun opened() {
        link.look()
        greeting?.cancel()
        greeting = scope.launch { while (true) { if (!link.near.value) link.look(); link.send(WatchLink.HELLO); delay(if (link.near.value) HELLO_MS else 4_000) } }
        if (!chosen && !player.state.value.playing) out.value = if (around.buds.value || !link.near.value) Out.WATCH else Out.PHONE
    }
    fun closed() { greeting?.cancel(); scope.launch { link.send(WatchLink.BYE) }; store.save() }

    private val paying = Mutex()
    /** Tells the phone what it hasn't heard yet. */
    private fun pay() { scope.launch { paying.withLock { for (a in store.data.value.owed) { if (!link.near.value || !link.ask(a)) break; store.paid(a) } } } }

    private fun ask(a: Ask) { scope.launch { if (!link.ask(a) && !link.near.value) stopBy(Trouble.AWAY) } }

    /** Does [block] if the watch may play now; else says what's missing. */
    private fun here(own: Boolean, block: () -> Unit) {
        when {
            !own && !around.online.value -> stopBy(Trouble.NO_NET) { here(own, block) }
            !around.buds.value && !speaker -> stopBy(Trouble.NO_BUDS) { here(own, block) }
            else -> { _trouble.value = null; then = null; block() }
        }
    }
    /** Goes on with what was in the way: internet is back, earbuds are in. */
    fun goOn() { val t = then; _trouble.value = null; then = null; t?.invoke() }
    fun useSpeaker() { speaker = true; goOn() }
    /** The phone is out of reach: goes on here from the same second. */
    private fun here(p: PhoneNow) {
        val v = p.video ?: return
        chosen = true; out.value = Out.WATCH
        val at = if (p.durMs > 0) p.posMs.coerceAtMost(p.durMs) else p.posMs
        here(v.own) { player.open(v, listOf(v) + p.next, song = p.song, startMs = at) }
    }
    fun playHere() { val p = last; if (then != null) goOn() else if (p != null) here(p) else { _trouble.value = null; out.value = Out.WATCH } }

    // Playing.
    fun open(v: Video, list: List<Video>, title: String, song: Boolean) {
        if (!chosen && !around.buds.value && link.near.value && !v.own) out.value = Out.PHONE
        if (v.own && store.has(v.id)) out.value = Out.WATCH
        if (out.value == Out.PHONE && !link.near.value) out.value = Out.WATCH
        val l = WatchLink.small(list.dropWhile { it.id != v.id }.ifEmpty { list })
        if (out.value == Out.PHONE) {
            told.update { (it ?: PhoneNow()).copy(video = v, song = song, playing = false, loading = true, posMs = 0, durMs = v.durationSec * 1000, next = l.drop(1), liked = store.likes(v.id), closed = false, refused = false) }
            ask(Ask(Ask.OPEN, WatchLink.small(v), l, title, song))
        } else {
            if (told.value?.playing == true) ask(Ask(Ask.PAUSE))
            here(v.own) { player.open(v, list, title, song) }
        }
    }

    fun toggle() {
        val s = state.value
        if (s.out == Out.PHONE) {
            told.update { it?.copy(playing = !s.playing, posMs = s.now()) }; phoneAt = SystemClock.elapsedRealtime()
            ask(Ask(if (s.playing) Ask.PAUSE else Ask.PLAY))
        } else if (s.playing || s.loading) player.pause() else s.video?.let { here(it.own) { player.play() } }
    }
    fun next() = if (out.value == Out.PHONE) ask(Ask(Ask.NEXT)) else ifOnline { player.next() }
    fun previous() = if (out.value == Out.PHONE) ask(Ask(Ask.PREVIOUS)) else ifOnline { player.previous() }
    private fun ifOnline(block: () -> Unit) { player.state.value.video?.let { here(it.own, block) } }
    fun seekBy(ms: Long) {
        if (out.value == Out.WATCH) { player.seekBy(ms); return }
        val s = state.value
        phoneAt = SystemClock.elapsedRealtime(); told.update { it?.copy(posMs = (s.now() + ms).coerceIn(0, maxOf(s.durMs, 0))) }
        ask(Ask(Ask.SEEK_BY, number = ms))
    }
    fun pick(v: Video) {
        val s = state.value
        if (s.out == Out.PHONE) ask(Ask(Ask.OPEN, WatchLink.small(v), WatchLink.small(listOf(v) + s.next.dropWhile { it.id != v.id }.drop(1)), "", s.song)) else here(v.own) { player.pick(v) }
    }
    fun like() {
        val s = state.value; val v = s.video ?: return
        if (v.own) return
        if (s.out == Out.PHONE) { told.update { it?.copy(liked = !s.liked) }; ask(Ask(Ask.LIKE)); return }
        store.like(WatchLink.small(v), !s.liked, s.song)
        store.owe(Ask(Ask.LIKED, WatchLink.small(v), song = s.song, number = if (s.liked) 0 else 1)); pay()
    }
    fun volume(step: Int) {
        if (out.value == Out.WATCH) { around.volume(step); return }
        told.update { it?.copy(volume = (it.volume + step).coerceIn(0, it.volumeMax)) }
        ask(Ask(Ask.VOLUME, number = step.toLong()))
    }
    fun shuffle() { val s = state.value; if (s.out == Out.PHONE) ask(Ask(Ask.SHUFFLE)) else player.shuffle(s.shuffled != true) }
    fun repeat() { val s = state.value; if (s.out == Out.PHONE) { told.update { it?.copy(repeat = !s.repeat) }; ask(Ask(Ask.REPEAT)) } else player.repeat(!s.repeat) }
    fun radio() { if (out.value == Out.PHONE) ask(Ask(Ask.RADIO)) else ifOnline { player.radio() } }
    fun captions() { val s = state.value; if (s.out == Out.PHONE) { told.update { it?.copy(captions = !s.captions) }; ask(Ask(Ask.CAPTIONS)) } else player.captions(!s.captions) }
    /** [minutes]: 0 when this one ends, null not at all. */
    fun sleep(minutes: Int?) {
        val s = state.value
        if (s.out == Out.PHONE) { told.update { it?.copy(sleep = minutes?.let { m -> com.keval.music.core.watch.Sleep.words(m, s.song) }.orEmpty()) }; ask(Ask(Ask.SLEEP, number = (minutes ?: -1).toLong())) } else player.sleep(minutes)
    }

    /** "Play on": what plays goes on there, at the same second. */
    fun moveTo(to: Out) {
        val s = state.value
        chosen = true
        if (to == s.out) return
        val v = s.video
        if (to == Out.PHONE) {
            if (!link.near.value) { chosen = false; stopBy(Trouble.AWAY); return }
            out.value = to
            // A file that's only on this watch can't go along; the phone's own songs have the same names there.
            if (v != null && player.state.value.video != null && (s.playing || s.loading)) {
                player.pause()
                told.value = (told.value ?: PhoneNow()).copy(video = v, song = s.song, playing = false, loading = true, posMs = s.now(), durMs = s.durMs, next = s.next, liked = s.liked)
                ask(Ask(Ask.OPEN, WatchLink.small(v), WatchLink.small(listOf(v) + s.next), "", s.song, number = s.now()))
            }
            return
        }
        out.value = to
        if (v == null || !(s.playing || s.loading)) return
        ask(Ask(Ask.PAUSE))
        here(v.own) { player.open(v, listOf(v) + s.next, song = s.song, startMs = s.now()) }
    }
    val nearNow get() = link.near.value

    // Lists and search.
    val kept get() = store.data
    fun own() = store.own()
    fun removeOwn(id: String) { if (player.state.value.video?.id == id) player.release(); store.remove(id) }

    /** A playlist, or your subscriptions: from the phone when it's near, which knows your private ones too. */
    suspend fun list(id: String): Got {
        if (link.near.value) link.open(id)?.let { a ->
            if (a.videos.isNotEmpty()) { store.opened(id, a.videos); return Got.Songs(a.videos) }
        }
        val before = store.data.value.opened[id]
        if (!around.online.value) return if (before != null) Got.Songs(before) else Got.No(Trouble.NO_NET)
        if (id != ListAsk.SUBSCRIPTIONS) {
            val r = withContext(Dispatchers.IO) { runCatching { WatchLink.small(catalog.playlist(id).items) } }
            r.getOrNull()?.takeIf { it.isNotEmpty() }?.let { store.opened(id, it); return Got.Songs(it) }
            if (before == null && r.exceptionOrNull()?.let(RefusedException::means) == true) return Got.No(Trouble.REFUSED)
        }
        return if (before != null) Got.Songs(before) else Got.No(null)
    }

    suspend fun find(q: String, videos: Boolean): Got {
        if (!around.online.value) return Got.No(Trouble.NO_NET)
        return withContext(Dispatchers.IO) {
            runCatching {
                if (videos) catalog.search(q, SearchFilter.VIDEOS).items.mapNotNull { (it as? Hit.V)?.video }
                else {
                    val page = runCatching { music.searchPhone(q) }.getOrElse { if (RefusedException.means(it)) throw it; null }?.takeIf { !it.empty }
                    val items = page?.shelves.orEmpty().flatMap { it.items }
                    val more = if (page != null && MusicParse.sure(items, q, page.meant)) emptyList() else music.search(q, MusicFilter.SONGS).shelves.flatMap { it.items }
                    MusicParse.found(items.ifEmpty { more }, q, page?.meant.orEmpty(), more).mapNotNull { (it as? MusicItem.Song)?.video }
                }
            }.fold({ l -> if (l.isEmpty()) Got.No(null) else Got.Songs(l.distinctBy { it.id }.take(20)) }, { e -> Got.No(if (RefusedException.means(e)) Trouble.REFUSED else if (!around.online.value) Trouble.NO_NET else Trouble.FAILED) })
        }
    }

    /** "Your mix": the radio of a song you know, another one each time. */
    fun mix() {
        val l = store.data.value.lists
        val seeds = (l.recent.take(10) + l.liked.take(20)).filter { !it.own }.distinctBy { it.id }
        if (seeds.isEmpty()) return
        val v = seeds.random()
        open(v, listOf(v), "Your mix", true)
    }
    val canMix get() = store.data.value.lists.let { l -> (l.recent + l.liked).any { !it.own } }

    private var worded: Pair<String, Lyrics>? = null
    /** The words of [v]; null when there are none. */
    suspend fun lyrics(v: Video): Lyrics? {
        worded?.takeIf { it.first == v.id }?.let { return it.second }
        if (!around.online.value) return null
        return withContext(Dispatchers.IO) {
            val timed = async { runCatching { words(v) }.getOrNull()?.takeIf { !it.isEmpty && !it.instrumental } }
            timed.await() ?: if (v.own) null else runCatching { music.words(v.id) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { Lyrics(emptyList<LyricLine>(), it) }
        }?.also { worded = v.id to it }
    }

    private companion object { const val HELLO_MS = 45_000L }
}
