package com.keval.vids.wear

import android.os.SystemClock
import com.keval.music.core.Letters
import com.keval.music.core.Lyrics
import com.keval.music.core.Script
import com.keval.music.core.script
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Out { WATCH, PHONE, TV }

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
    /** The TV's name, while it plays there. */
    val tv: String = "",
    val shape: Float = 16 / 9f,
    val pictured: Boolean = false,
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
    val tv: Tv,
    private val around: Around,
    private val catalog: VideoCatalog,
    private val music: MusicCatalog,
    private val words: (Video) -> List<Lyrics>,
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
    /** The song you played last, shown and ready on the Music side while nothing else plays. */
    private val rest = MutableStateFlow<LastSong?>(null)

    /** The list that went to the TV. */
    private val sent = MutableStateFlow<List<Video>>(emptyList())
    private val base = combine(player.state, told, out, store.data, around.buds) { h, p, o, k, b ->
        if (o == Out.PHONE && p != null) Playing(
            o, p.video, p.song, p.playing, p.loading, p.posMs, phoneAt, p.durMs, p.liked, p.repeat, null, p.captions, p.sleep, p.next, p.volume, p.volumeMax, b,
        ) else if (o == Out.PHONE) Playing(o, buds = b) else Playing(
            o, h.video, h.video == null || h.song, h.playing, h.loading, h.posMs, h.atMs, h.durMs, h.video?.id in k.lists.likes, h.repeat, h.shuffled, h.captions,
            h.sleep?.let { com.keval.music.core.watch.Sleep.words(it, h.song) }.orEmpty(), h.up.left, buds = b, shape = h.shape, pictured = h.pictured, line = h.cues,
        )
    }
    private val shown = combine(base, rest, store.data) { p, r, k ->
        if (r == null || p.out == Out.TV || p.playing || p.loading || p.video != null && p.song) p
        else Playing(p.out, r.video, true, posMs = r.posMs, durMs = if (r.durMs > 0) r.durMs else r.video.durationSec * 1000, liked = r.video.id in k.lists.likes, repeat = p.repeat, next = r.list.drop(1), volume = p.volume, volumeMax = p.volumeMax, buds = p.buds)
    }
    private val also = combine(shown, tv.doing, tv.state, sent) { p, d, t, l ->
        if (p.out != Out.TV) p
        else Playing(Out.TV, d.video, d.song, d.playing, d.loading || t is Tv.State.Connecting, d.ms, tv.heardAt, d.length, d.video?.id?.let(store::likes) == true, next = l.dropWhile { it.id != d.video?.id }.drop(1), buds = p.buds, tv = (t as? Tv.State.On)?.tv?.name ?: "TV")
    }
    val state: StateFlow<Playing> = combine(also, around.volume, link.near) { p, v, n -> if (p.out == Out.PHONE) p.copy(near = n) else p.copy(volume = v, volumeMax = around.volumeMax, near = n) }
        .stateIn(scope, SharingStarted.Eagerly, Playing())

    init {
        scope.launch {
            tv.state.collect { t ->
                // The TV was closed or switched off: the watch is the place again, with nothing playing.
                if (out.value == Out.TV && (t is Tv.State.Failed || t == Tv.State.Off)) { out.value = Out.WATCH; chosen = false }
                if (t is Tv.State.On && out.value != Out.TV) { out.value = Out.TV; chosen = true }
            }
        }
        player.heard = { a -> store.owe(a); pay() }
        scope.launch {
            link.now.collect { p ->
                phoneAt = SystemClock.elapsedRealtime()
                if (p != null) last = p
                told.value = p
                if (p == null) return@collect
                if (p.playing) rest.value = null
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
        link.look(); tv.again()
        greeting?.cancel()
        greeting = scope.launch { while (true) { if (!link.near.value) link.look(); link.send(WatchLink.HELLO); delay(if (link.near.value) HELLO_MS else 4_000) } }
    }
    fun closed() { greeting?.cancel(); scope.launch { link.send(WatchLink.BYE) }; store.save() }

    private val paying = Mutex()
    /** Tells the phone what it hasn't heard yet. */
    private fun pay() { scope.launch { paying.withLock { for (a in store.data.value.owed) { if (!link.near.value || !link.ask(a)) break; store.paid(a) } } } }

    private fun ask(a: Ask) { scope.launch { if (!link.ask(a) && !link.near.value) stopBy(Trouble.AWAY) } }

    /** Does [block] if the watch may play now; else says what's missing. */
    private fun here(own: Boolean, film: Boolean = false, block: () -> Unit) {
        when {
            !own && !around.online.value -> stopBy(Trouble.NO_NET) { here(own, film, block) }
            // A video goes on without earbuds: the picture is what you're here for, and its sound comes from the watch.
            !around.buds.value && !speaker && !film -> stopBy(Trouble.NO_BUDS) { here(own, film, block) }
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
        here(v.own, !p.song) { player.open(v, listOf(v) + p.next, song = p.song, startMs = at) }
    }
    fun playHere() { val p = last; if (then != null) goOn() else if (p != null) here(p) else { _trouble.value = null; out.value = Out.WATCH } }

    // Playing.
    fun open(v: Video, list: List<Video>, title: String, song: Boolean, startMs: Long? = null) {
        rest.value = null
        if (out.value == Out.TV && !v.own) {
            val l = WatchLink.small(list, 150)
            sent.value = l; tv.play(WatchLink.small(v), l, startMs ?: if (song) 0 else store.place(v.id), song, title)
            return
        }
        if (out.value == Out.TV) tv.leave(stop = false)
        // What you start on the watch plays on the watch. It goes elsewhere when you tap the phone or the TV.
        out.value = Out.WATCH
        if (told.value?.playing == true) ask(Ask(Ask.PAUSE))
        here(v.own, !song) { player.open(v, list, title, song, startMs) }
        // Held up for want of earbuds, it can go to the phone instead.
        held = if (_trouble.value == Trouble.NO_BUDS) ({ onPhone(v, list, title, song, startMs) }) else null
    }
    private var held: (() -> Unit)? = null
    /** The song that waits for earbuds plays on the phone. */
    fun phoneInstead() {
        val h = held; held = null; _trouble.value = null; then = null
        if (h != null) h() else moveTo(Out.PHONE)
    }
    private fun onPhone(v: Video, list: List<Video>, title: String, song: Boolean, startMs: Long?) {
        val l = WatchLink.small(list.dropWhile { it.id != v.id }.ifEmpty { list })
        rest.value = null; chosen = true; out.value = Out.PHONE; player.pause()
        told.update { (it ?: PhoneNow()).copy(video = v, song = song, playing = false, loading = true, posMs = startMs ?: 0, durMs = v.durationSec * 1000, next = l.drop(1), liked = store.likes(v.id), closed = false, refused = false) }
        ask(Ask(Ask.OPEN, WatchLink.small(v), l, title, song, number = startMs ?: 0))
    }

    /**
     * The Music side opens on the song you played last, on the watch or the phone, ready to go on.
     * Nothing is asked of YouTube until you press play. False when there's no such song.
     */
    fun music(): Boolean {
        val s = state.value
        if (s.video != null && s.song) return true
        if (s.playing || s.loading) return false
        val k = store.data.value
        rest.value = k.last ?: k.lists.recent.firstOrNull()?.let { LastSong(it, k.lists.recent) } ?: return false
        return true
    }
    /** The last song, when it's what shows. */
    private fun resting(): LastSong? = rest.value?.takeIf {
        if (out.value == Out.TV) return@takeIf false
        if (out.value == Out.PHONE) told.value.let { p -> p == null || !p.playing && !p.loading && (p.video == null || !p.song) }
        else player.state.value.let { h -> !h.playing && !h.loading && (h.video == null || !h.song) }
    }
    /** The resting song goes on, or [v] of its list. */
    private fun wake(v: Video? = null, list: List<Video>? = null): Boolean {
        val r = resting() ?: return false
        val o = v ?: r.video
        open(o, list ?: r.list.ifEmpty { listOf(o) }, r.title, true, r.posMs.takeIf { v == null && it > 0 && (r.durMs <= 0 || it < r.durMs - 5_000) })
        return true
    }

    fun toggle() {
        if (out.value == Out.TV) { tv.toggle(); return }
        if (wake()) return
        val s = state.value
        if (s.out == Out.PHONE) {
            told.update { it?.copy(playing = !s.playing, posMs = s.now()) }; phoneAt = SystemClock.elapsedRealtime()
            ask(Ask(if (s.playing) Ask.PAUSE else Ask.PLAY))
        } else if (s.playing || s.loading) player.pause() else s.video?.let { here(it.own, !s.song) { player.play() } }
    }
    fun next() { if (out.value == Out.TV) { tv.next(); return }; val r = resting(); if (r != null && wake(r.list.getOrNull(1) ?: r.video)) return; onward() }
    private fun onward() = if (out.value == Out.PHONE) ask(Ask(Ask.NEXT)) else ifOnline { player.next() }
    fun previous() { if (out.value == Out.TV) { tv.previous(); return }; if (wake()) return; backward() }
    private fun backward() = if (out.value == Out.PHONE) ask(Ask(Ask.PREVIOUS)) else ifOnline { player.previous() }
    private fun ifOnline(block: () -> Unit) { player.state.value.video?.let { here(it.own, !player.state.value.song, block) } }
    fun seekBy(ms: Long) {
        if (out.value == Out.TV) { tv.seekBy(ms); return }
        if (wake()) return
        if (out.value == Out.WATCH) { player.seekBy(ms); return }
        val s = state.value
        phoneAt = SystemClock.elapsedRealtime(); told.update { it?.copy(posMs = (s.now() + ms).coerceIn(0, maxOf(s.durMs, 0))) }
        ask(Ask(Ask.SEEK_BY, number = ms))
    }
    /** To [ms] in what shows, wherever it plays. A song that only rests stays at rest, and begins there. */
    fun seekTo(ms: Long) {
        val r = resting(); val s = state.value
        if (r != null) { rest.value = r.copy(posMs = ms, durMs = s.durMs); return }
        if (out.value == Out.WATCH) { player.seekTo(ms); return }
        seekBy(ms - s.now())
    }
    fun pick(v: Video) {
        if (out.value == Out.TV) { open(v, sent.value, "", state.value.song); return }
        if (wake(v)) return
        val s = state.value
        if (s.out == Out.PHONE) ask(Ask(Ask.OPEN, WatchLink.small(v), WatchLink.small(listOf(v) + s.next.dropWhile { it.id != v.id }.drop(1)), "", s.song)) else here(v.own, !s.song) { player.pick(v) }
    }
    fun like() {
        val s = state.value; val v = s.video ?: return
        if (v.own) return
        if (s.out == Out.PHONE && resting() == null) { told.update { it?.copy(liked = !s.liked) }; ask(Ask(Ask.LIKE)); return }
        store.like(WatchLink.small(v), !s.liked, s.song)
        store.owe(Ask(Ask.LIKED, WatchLink.small(v), song = s.song, number = if (s.liked) 0 else 1)); pay()
    }
    fun volume(step: Int) {
        if (out.value == Out.TV) return
        if (out.value == Out.WATCH) { around.volume(step); return }
        told.update { it?.copy(volume = (it.volume + step).coerceIn(0, it.volumeMax)) }
        ask(Ask(Ask.VOLUME, number = step.toLong()))
    }
    fun shuffle() { resting()?.let { r -> if (wake(null, listOf(r.video) + r.list.drop(1).shuffled())) return }; val s = state.value; if (s.out == Out.PHONE) ask(Ask(Ask.SHUFFLE)) else player.shuffle(s.shuffled != true) }
    fun repeat() { val s = state.value; if (s.out == Out.PHONE) { told.update { it?.copy(repeat = !s.repeat) }; ask(Ask(Ask.REPEAT)) } else player.repeat(!s.repeat) }
    fun radio() { resting()?.let { r -> if (wake(null, listOf(r.video))) return }; if (out.value == Out.PHONE) ask(Ask(Ask.RADIO)) else ifOnline { player.radio() } }
    fun captions() { val s = state.value; if (s.out == Out.PHONE) { told.update { it?.copy(captions = !s.captions) }; ask(Ask(Ask.CAPTIONS)) } else player.captions(!s.captions) }
    /** [minutes]: 0 when this one ends, null not at all. */
    fun sleep(minutes: Int?) {
        val s = state.value
        if (s.out == Out.PHONE) { told.update { it?.copy(sleep = minutes?.let { m -> com.keval.music.core.watch.Sleep.words(m, s.song) }.orEmpty()) }; ask(Ask(Ask.SLEEP, number = (minutes ?: -1).toLong())) } else player.sleep(minutes)
    }

    /** "Play on": what plays goes on there, at the same second. */
    fun moveTo(to: Out) {
        val s = state.value
        if (to == Out.TV || to == s.out) return
        chosen = true
        val v = s.video
        if (s.out == Out.TV) {
            // Back from the TV, from the same second, with what's left of the list.
            val at = tv.place(); val rest = s.next
            tv.leave(stop = true)
            out.value = if (to == Out.PHONE && link.near.value) Out.PHONE else Out.WATCH
            if (v == null) return
            if (out.value == Out.PHONE) ask(Ask(Ask.OPEN, WatchLink.small(v), WatchLink.small(listOf(v) + rest), "", s.song, number = at))
            else here(v.own, !s.song) { player.open(v, listOf(v) + rest, song = s.song, startMs = at) }
            return
        }
        if (to == Out.PHONE) {
            if (!link.near.value) { chosen = false; stopBy(Trouble.AWAY); return }
            resting()?.let { r -> onPhone(r.video, r.list.ifEmpty { listOf(r.video) }, r.title, true, r.posMs.takeIf { it > 0 }); return }
            out.value = to
            // A file that's only on this watch can't go along; the phone's own songs have the same names there.
            if (v != null && player.state.value.video != null && (!s.song || s.playing || s.loading)) {
                player.pause()
                told.value = (told.value ?: PhoneNow()).copy(video = v, song = s.song, playing = false, loading = true, posMs = s.now(), durMs = s.durMs, next = s.next, liked = s.liked)
                ask(Ask(Ask.OPEN, WatchLink.small(v), WatchLink.small(listOf(v) + s.next), "", s.song, number = s.now()))
            }
            return
        }
        out.value = to
        // A paused song stays paused; a video was called here to be seen.
        if (v == null || resting() != null || s.song && !(s.playing || s.loading)) return
        ask(Ask(Ask.PAUSE))
        here(v.own, !s.song) { player.open(v, listOf(v) + s.next, song = s.song, startMs = s.now()) }
    }
    /** What plays goes on on the TV [t]. The first time it shows a code to type. */
    fun toTv(t: FoundTv) = tv.connect(t) {
        val s = state.value; val v = s.video?.takeIf { !it.own }
        val from = out.value; val at = s.now()
        rest.value = null; out.value = Out.TV; chosen = true; _trouble.value = null
        if (from == Out.PHONE) { if (s.playing) ask(Ask(Ask.PAUSE)) } else if (from == Out.WATCH) player.pause()
        if (v != null && from != Out.TV) { val l = listOf(v) + s.next.filter { it.id != v.id }; sent.value = l; tv.play(WatchLink.small(v), WatchLink.small(l, 150), at, s.song, "") }
    }
    /** The watch lets go of the TV, which plays on. */
    fun leaveTv() { tv.leave(stop = false) }

    /** What plays now, for somebody who only looks: also asks the phone, but doesn't wait long for it. */
    suspend fun glance() {
        link.look()
        if (kotlinx.coroutines.withTimeoutOrNull(1_500) { link.near.first { it } } == null) return
        link.send(WatchLink.HELLO)
        kotlinx.coroutines.withTimeoutOrNull(1_200) { link.now.first { it != null } }
    }
    /** Goes on with what there is: what's paused, or the song you played last. False when there's nothing. */
    fun resume(): Boolean {
        val s = state.value
        if (s.playing || s.loading) return true
        if (out.value == Out.TV) { tv.toggle(); return true }
        if (wake()) return true
        val here = if (out.value == Out.PHONE) told.value?.video else player.state.value.video
        if (here != null) { toggle(); return true }
        return music() && wake()
    }
    /** The song you played last, without touching what plays. */
    fun lastSong(): LastSong? = store.data.value.let { k -> k.last ?: k.lists.recent.firstOrNull()?.let { LastSong(it, k.lists.recent) } }
    /** The video you watched last: what's still loaded here, else the last one on this watch or the phone. */
    fun lastFilm(): LastSong? {
        player.state.value.let { h -> val v = h.video; if (v != null && !h.song && !v.own) return LastSong(v, listOf(v) + h.up.left, h.up.title, player.now(), h.durMs) }
        return store.data.value.let { k -> k.film ?: k.lists.stopped.firstOrNull()?.let { LastSong(it.video, listOf(it.video), posMs = it.posMs, durMs = it.video.durationSec * 1000) } }
    }
    /** Goes on with the last video, or the last song, whatever the other side plays. False when there's none. */
    fun goOnWith(film: Boolean): Boolean {
        val s = state.value
        if (s.video != null && s.song != film) return true
        if (!film && !s.playing && !s.loading) return music()
        val l = (if (film) lastFilm() else lastSong()) ?: return false
        val h = player.state.value
        if (film && out.value == Out.WATCH && h.video?.id == l.video.id && !h.song) { rest.value = null; here(l.video.own, film = true) { player.play() }; return true }
        open(l.video, l.list.ifEmpty { listOf(l.video) }, l.title, !film, l.posMs.takeIf { it > 0 && (l.durMs <= 0 || it < l.durMs - 5_000) })
        return true
    }
    fun liked() { val m = store.data.value.lists.liked.shuffled(); if (m.isNotEmpty()) open(m[0], m, "Liked songs", true) }

    /** Why the last one didn't play. */
    val why get() = player.state.value.why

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

    private var worded: Pair<String, List<Lyrics>>? = null
    /** The words of [v] in the letters you chose; null when there are none. */
    suspend fun lyrics(v: Video): Lyrics? {
        val all = worded?.takeIf { it.first == v.id }?.second ?: if (!around.online.value) return null else withContext(Dispatchers.IO) {
            val found = runCatching { words(v) }.getOrDefault(emptyList()).filter { !it.isEmpty && !it.instrumental }
            if (v.own || found.any { it.script in setOf(Script.HINDI, Script.INDIAN, Script.ENGLISH) }) found
            else found + listOfNotNull(runCatching { music.words(v.id) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { Lyrics(emptyList<LyricLine>(), it) })
        }.also { if (it.isNotEmpty()) worded = v.id to it }
        return Letters.of(store.data.value.letters).best(all)
    }
    /** Its words can be shown in Hindi and in English letters. */
    fun both(v: Video) = worded?.takeIf { it.first == v.id }?.let { Letters.both(it.second) } == true
    fun letters() = store.letters(1 - store.data.value.letters.coerceIn(0, 1))

    private companion object { const val HELLO_MS = 45_000L }
}
