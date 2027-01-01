package com.keval.vids.data

import com.keval.music.core.script
import com.keval.music.core.Script
import com.keval.music.core.Letters
import com.keval.music.core.Lyrics
import com.keval.music.core.LyricsApi
import com.keval.music.core.Track
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.MusicCatalog
import com.keval.music.core.vids.MusicFilter
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicParse
import com.keval.music.core.vids.MusicPage
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.Video
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** What fills the Music side: YouTube Music's own lists, with what you played here and this country's charts. */
class Songs(val catalog: MusicCatalog, private val library: Library, private val account: YtAccount, private val lyrics: LyricsApi, private val country: String) {
    private val _moods = MutableStateFlow<List<MusicItem.Group>>(emptyList())
    /** The moods above Home. */
    val moods: StateFlow<List<MusicItem.Group>> = _moods.asStateFlow()

    fun reset() { _moods.value = emptyList() }

    private fun MusicPage.feed(): Feed<MusicShelf> = Feed(shelves, next?.let { n -> { catalog.more(n).feed() } })

    suspend fun home(mood: MusicItem.Group? = null): Feed<MusicShelf> = coroutineScope {
        if (mood != null) return@coroutineScope catalog.home(mood).feed()
        fun <T> beside(work: () -> T): Deferred<T?> = async(Dispatchers.IO) { runCatching(work).getOrNull() }
        val signedIn = account.state.value.signedIn
        val last = library.data.value.songs.firstOrNull()
        val charts = beside { chart() }
        // Without an account of YouTube Music's own to go by, picks follow the last song you played.
        val picks = if (signedIn) null else beside {
            if (last != null) MusicShelf(PICKS, catalog.radio(last.id).drop(1).take(20).map { MusicItem.Song(it) }, rows = true)
            else catalog.explore().shelves.firstOrNull { it.rows }?.copy(title = "Trending songs")
        }
        val page = catalog.home()
        if (page.moods.isNotEmpty()) _moods.value = page.moods
        val own = page.shelves
        val first = picks?.await()?.takeIf { s -> s.items.isNotEmpty() && own.none { it.title == s.title } }
        val chart = charts.await()?.takeIf { it.items.isNotEmpty() }
        val all = listOfNotNull(first) + own.take(2) + listOfNotNull(chart) + own.drop(2)
        Feed(all, page.next?.let { n -> { catalog.more(n).feed() } })
    }

    /** This country's charts: its playlists first, as YouTube Music has them. */
    private fun chart(): MusicShelf {
        val lists = catalog.open(CHARTS).shelves.flatMap { it.items }.filterIsInstance<MusicItem.Group>().filter { it.kind == MusicItem.Kind.PLAYLIST }
        val name = Locale("", country).getDisplayCountry(Locale.ENGLISH).ifBlank { country }
        return MusicShelf("Charts in $name", lists)
    }

    fun explore(): Feed<MusicShelf> = catalog.explore().feed()
    fun open(g: MusicItem.Group): MusicPage {
        if (g.id != MusicCatalog.LIKED.id || account.state.value.signedIn && account.music.on) return catalog.open(g)
        // While songs aren't told to YouTube Music, what you like in Duet is only here; the account's own come after.
        val here = library.data.value.likedSongs
        val page = if (account.state.value.signedIn) runCatching { catalog.open(g) }.getOrElse { if (here.isEmpty()) throw it else MusicPage(emptyList()) } else MusicPage(emptyList())
        if (here.isEmpty()) return page
        val mine = MusicShelf("", here.map { MusicItem.Song(it) }, rows = true)
        val theirs = page.shelves.map { s -> s.copy(items = s.items.filter { i -> i !is MusicItem.Song || here.none { it.id == i.video.id } }) }
        return page.copy(shelves = listOf(mine.copy(items = mine.items + theirs.firstOrNull { it.rows }?.items.orEmpty())) + theirs.filter { it !== theirs.firstOrNull { t -> t.rows } }, title = page.title.ifBlank { g.title })
    }
    fun rest(token: String): Feed<MusicShelf> = catalog.more(token).feed()
    fun library(): Feed<MusicShelf> = Feed(catalog.library())
    fun related(id: String): Feed<MusicShelf> = if (id.startsWith(LocalSongs.MARK)) Feed(emptyList()) else Feed(catalog.related(id))

    fun search(q: String, filter: MusicFilter): Feed<MusicItem> {
        fun feed(p: MusicPage): Feed<MusicItem> = Feed(p.shelves.flatMap { it.items }.distinctBy { it.key }, p.next?.let { n -> { feed(catalog.searchMore(n)) } })
        if (filter != MusicFilter.ALL) return feed(catalog.search(q, filter))
        fun <T> aside(f: () -> T) = java.util.concurrent.CompletableFuture.supplyAsync({ runCatching(f) }, beside)
        fun <T> java.util.concurrent.CompletableFuture<Result<T>>.within(sec: Long): Result<T> = runCatching { get(sec, java.util.concurrent.TimeUnit.SECONDS).getOrThrow() }
        // The list is the phone app's own. The account's search runs beside it, so that it's in the
        // history there; the website's knows how often songs are played.
        val signedIn = account.state.value.signedIn
        val phone = aside { catalog.searchPhone(q) }
        val web = aside { catalog.searchPlain(q) }
        val mine = if (signedIn) aside { catalog.search(q, filter) } else null
        val p = phone.within(12).getOrNull()?.takeIf { !it.empty }
        val items = p?.shelves.orEmpty().flatMap { it.items }
        val sure = MusicParse.sure(items, q, p?.meant.orEmpty())
        val w = web.within(if (sure) 3 else if (p != null) 6 else 15)
        val page = p ?: w.getOrNull()?.takeIf { !it.empty } ?: mine?.within(12)?.getOrThrow() ?: w.getOrThrow()
        val say = page.meant.ifBlank { w.getOrNull()?.meant.orEmpty() }
        if (say.isNotBlank() && !say.equals(q, ignoreCase = true)) meant[q] = say
        val others = w.getOrNull()?.shelves.orEmpty().flatMap { it.items }
        val songs = if (sure) emptyList() else runCatching { catalog.search(say.ifBlank { q }, MusicFilter.SONGS).shelves.flatMap { it.items } }.getOrDefault(emptyList())
        val list = MusicParse.found(if (p != null) items else page.shelves.flatMap { it.items }, q, say, others + songs)
        // Further down it goes on as on the website.
        val more = w.getOrNull()?.next
        return Feed(list, more?.let { n -> { feed(catalog.searchMore(n)) } })
    }
    /** "Did you mean", by what was searched for. */
    val meant = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val beside = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "search").apply { isDaemon = true } }

    /** The words of [v] in the letters you chose, in time with the song where they're known; null when nobody has them. */
    fun words(v: Video): Lyrics? = Letters.of(letters()).best(versions(v))
    /** Whether [v]'s words can be shown in Hindi and in English letters. Only once they've been looked up. */
    fun both(v: Video): Boolean = known.get(v.id)?.let(Letters::both) == true
    internal val known = android.util.LruCache<String, List<Lyrics>>(20)
    var letters: () -> Int = { 0 }

    private fun versions(v: Video): List<Lyrics> = known.get(v.id) ?: find(v).also { if (it.isNotEmpty()) known.put(v.id, it) }
    private fun find(v: Video): List<Lyrics> {
        val all = runCatching { lyrics.all(Track(v.id, v.title, v.channel, durationSec = v.durationSec)) }.getOrDefault(emptyList())
        // YouTube Music's own words when there are none, or none in letters that can be read as Hindi or English.
        if (v.local || all.any { it.instrumental || it.script in setOf(Script.HINDI, Script.INDIAN, Script.ENGLISH) }) return all
        return all + listOfNotNull(runCatching { catalog.words(v.id) }.getOrNull()?.let { Lyrics(plain = it) })
    }

    companion object {
        const val PICKS = "Quick picks"
        val CHARTS = MusicItem.Group(MusicCatalog.CHARTS, "Charts")
    }
}
