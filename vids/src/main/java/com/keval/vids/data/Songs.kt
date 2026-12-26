package com.keval.vids.data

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
    fun related(id: String): Feed<MusicShelf> = Feed(catalog.related(id))

    fun search(q: String, filter: MusicFilter): Feed<MusicItem> {
        fun feed(p: MusicPage): Feed<MusicItem> = Feed(p.shelves.flatMap { it.items }.distinctBy { it.key }, p.next?.let { n -> { feed(catalog.searchMore(n)) } })
        val f = feed(catalog.search(q, filter))
        return if (filter == MusicFilter.ALL) Feed(MusicParse.found(f.items), if (f.hasMore) { { f.more() } } else null) else f
    }

    /** The words of [v], in time with the song where they're known; null when nobody has them. */
    fun words(v: Video): Lyrics? = known.get(v.id) ?: find(v)?.also { known.put(v.id, it) }
    internal val known = android.util.LruCache<String, Lyrics>(20)

    private fun find(v: Video): Lyrics? {
        val track = Track(v.id, v.title, v.channel, durationSec = v.durationSec)
        val timed = runCatching { lyrics.fetch(track) }.getOrNull()
        if (timed != null && timed.synced.isNotEmpty()) return timed
        return timed ?: runCatching { catalog.words(v.id) }.getOrNull()?.let { Lyrics(plain = it) }
    }

    companion object {
        const val PICKS = "Quick picks"
        val CHARTS = MusicItem.Group(MusicCatalog.CHARTS, "Charts")
    }
}
