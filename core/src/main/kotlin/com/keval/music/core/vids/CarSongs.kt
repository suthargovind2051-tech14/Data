package com.keval.music.core.vids

import java.util.concurrent.ConcurrentHashMap

/** What the car's music menus are made from. Calls block; they run off the main thread. */
interface SongSource {
    val appName: String
    val signedIn: Boolean
    /** You were signed in, but YouTube ended it. */
    val signInEnded: Boolean
    /** Songs played here, newest first. */
    val played: List<Video>
    fun home(): Feed<MusicShelf>
    fun explore(): Feed<MusicShelf>
    fun library(): List<MusicShelf>
    /** What an album, playlist, artist or page holds. */
    fun open(group: MusicItem.Group): Feed<MusicShelf>
    fun search(query: String, filter: MusicFilter): List<MusicItem>
}

/**
 * The app in the car is its Music side: YouTube Music's Home, what you played, Explore and your
 * library, search and voice. A song goes on into its radio, a list plays through first.
 */
class CarSongs(
    private val src: SongSource,
    /** Runs something beside the car's own request. Without it every request waits for the whole list. */
    private val beside: ((() -> Unit) -> Unit)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : CarMenus {
    @Volatile override var changed: (String) -> Unit = {}

    private class Row(val shelf: String, val item: MusicItem)

    /** A page's rows, in YouTube Music's order. */
    private class Kept(val at: Long, feed: Feed<MusicShelf>, private val each: Int) {
        private var feed = feed
        private val seen = HashSet<String>()
        @Volatile var shelves: List<MusicShelf> = emptyList()
            private set
        @Volatile var rows: List<Row> = emptyList()
            private set
        val hasMore: Boolean get() = feed.hasMore
        val songs: List<Video> get() = shelves.flatMap { it.songs }.distinctBy { it.id }
        init { add(feed.items) }

        private fun add(l: List<MusicShelf>) {
            shelves = shelves + l
            rows = rows + l.flatMap { s ->
                val here = s.items.filter { seen.add(s.title + "/" + it.key) }
                here.take(each).map { Row(s.title, it) } + listOfNotNull(s.more?.takeIf { here.isNotEmpty() }?.let { Row(s.title, it.copy(title = "All of ${s.title}")) })
            }
        }

        /** Loads pages until there are [n] rows or no more; a page that fails ends it for now. */
        @Synchronized fun fill(n: Int) {
            var pages = 0
            while (rows.size < n && feed.hasMore && pages++ < 6) {
                val next = runCatching { feed.more() }.getOrElse { if (rows.isEmpty()) throw it else return }
                feed = next
                add(next.items)
            }
        }
    }

    private val kept = ConcurrentHashMap<String, Kept>()
    private val refreshing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val locks = ConcurrentHashMap<String, Any>()
    private val searches = ConcurrentHashMap<String, List<MusicItem>>()
    /** Folders shown, by their id, for their names and pictures. */
    private val groups = ConcurrentHashMap<String, MusicItem.Group>()

    override fun root(limit: Int): List<CarNode> = listOf(
        CarNode(HOME, "Home", icon = CarIcon.HOME),
        CarNode(PLAYED, "Recent", icon = CarIcon.HISTORY),
        CarNode(LIBRARY, "Library", icon = CarIcon.LIBRARY),
        CarNode(EXPLORE, "Explore", icon = CarIcon.EXPLORE),
    ).take(limit.coerceAtLeast(1))

    override fun forget() { kept.clear(); searches.clear() }
    override fun getReady() { val b = beside ?: return; listOf(HOME, LIBRARY).forEach { id -> b { runCatching { open(id) } } } }

    override fun children(id: String): List<CarNode> {
        val real = id.removePrefix(RETRY)
        return try { open(real) } catch (e: InterruptedException) { throw e } catch (e: Exception) {
            listOf(CarNode(RETRY + real, "Try again", VidsText.problem(e, "Couldn't load this. Check your connection."), icon = CarIcon.INFO))
        }
    }

    private fun open(id: String): List<CarNode> {
        val (base, part) = split(id)
        if (base == CarTree.ROOT) return root()
        if (base.startsWith(NOTE)) return emptyList()
        val head = if (part == 1 && base == LIBRARY) yours() else emptyList()
        val rows = part(base, part)
        return if (rows.isNotEmpty() || head.isNotEmpty()) head + rows else listOf(CarNode(NOTE + base, if (base == PLAYED) "Songs you play show here" else "Nothing here yet", icon = CarIcon.INFO))
    }

    private fun yours(): List<CarNode> = buildList {
        when {
            src.signInEnded -> add(CarNode(NOTE + "signin", "Your YouTube sign-in ended", "Sign in again on your phone when you're parked.", icon = CarIcon.INFO))
            !src.signedIn -> add(CarNode(NOTE + "signin", "Sign in on your phone", "Your YouTube Music library shows here after you sign in.", icon = CarIcon.INFO))
        }
        if (src.signedIn) {
            add(folder(MusicCatalog.LIKED).copy(icon = CarIcon.LIKED))
        }
    }

    private fun folder(g: MusicItem.Group, shelf: String = ""): CarNode {
        val id = GROUP + g.id + (if (g.params.isBlank()) "" else BAR + g.params)
        groups[id] = g
        return CarNode(id, g.title, g.sub, art = g.art, icon = if (g.kind == MusicItem.Kind.PAGE) CarIcon.MORE else CarIcon.PLAYLIST, group = shelf)
    }

    private fun node(v: Video, from: String, shelf: String = "") = CarNode(CarTree.videoId(from, v.id), v.title, v.channel, v, v.image, group = shelf)

    private fun part(base: String, n: Int): List<CarNode> {
        val k = list(base)
        k.fill(n * CarTree.PART)
        val rows = k.rows.drop((n - 1) * CarTree.PART).take(CarTree.PART).map { r ->
            when (val i = r.item) { is MusicItem.Song -> node(i.video, base, r.shelf); is MusicItem.Group -> folder(i, r.shelf) }
        }
        val more = k.rows.size > n * CarTree.PART || k.hasMore
        return if (more && rows.isNotEmpty()) rows + CarNode("$base$SEP${n + 1}", "More", icon = CarIcon.MORE, group = "More music") else rows
    }

    private fun list(base: String): Kept {
        val here = base == PLAYED
        fun fresh() = kept[base]?.takeIf { clock() - it.at < (if (here) 5_000 else KEEP_MS) }
        fresh()?.let { return it }
        return synchronized(locks.computeIfAbsent(base) { Any() }) {
            fresh()?.let { return it }
            val old = kept[base]
            // What was there shows at once, and the car hears when there's something newer.
            if (old != null && beside != null && !here && clock() - old.at < OLD_MS) { refresh(base, old); return old }
            try { read(base).also { kept[base] = it } } catch (e: InterruptedException) { throw e } catch (e: Exception) { old?.takeIf { it.rows.isNotEmpty() } ?: throw e }
        }
    }

    private fun refresh(base: String, old: Kept) {
        if (!refreshing.add(base)) return
        beside?.invoke {
            try {
                val new = read(base)
                kept[base] = new
                if (new.rows.map { it.item.key } != old.rows.take(new.rows.size).map { it.item.key }) changed(base)
            } catch (_: Exception) {
            } finally { refreshing.remove(base) }
        }
    }

    private fun read(base: String): Kept {
        val whole = base.startsWith(GROUP) || base == PLAYED
        val feed: Feed<MusicShelf> = when {
            base == HOME -> src.home()
            base == EXPLORE -> src.explore()
            base == LIBRARY -> if (src.signedIn) Feed(src.library()) else Feed(emptyList())
            base == PLAYED -> Feed(listOf(MusicShelf("", src.played.map { MusicItem.Song(it) }, rows = true)))
            base.startsWith(GROUP) -> src.open(group(base))
            base.startsWith(SEARCH) -> Feed(listOf(MusicShelf("", hits(base.removePrefix(SEARCH)))))
            else -> Feed(emptyList())
        }
        return Kept(clock(), feed, if (whole) Int.MAX_VALUE else EACH)
    }

    private fun group(id: String): MusicItem.Group = groups[id]
        ?: id.removePrefix(GROUP).let { MusicItem.Group(it.substringBefore(BAR), "", params = it.substringAfter(BAR, "")) }

    override fun item(id: String): CarNode? {
        CarTree.parseVideo(id)?.let { (from, vid) -> return node(known(from, vid) ?: return null, from) }
        if (id == CarTree.ROOT) return CarNode(id, src.appName)
        val base = split(id.removePrefix(RETRY)).first
        root().firstOrNull { it.id == base }?.let { return it.copy(id = id) }
        return when {
            base.startsWith(GROUP) -> folder(group(base)).let { it.copy(id = id, title = it.title.ifBlank { "Playlist" }) }
            base.startsWith(SEARCH) -> CarNode(id, base.removePrefix(SEARCH))
            base.startsWith(NOTE) -> CarNode(id, "Note")
            else -> null
        }
    }

    private fun known(from: String, vid: String): Video? =
        kept[split(from).first]?.songs?.firstOrNull { it.id == vid } ?: src.played.firstOrNull { it.id == vid } ?: kept.values.firstNotNullOfOrNull { k -> k.songs.firstOrNull { it.id == vid } }

    override fun queue(id: String): CarQueue? {
        val (from, vid) = CarTree.parseVideo(id) ?: return null
        val base = split(from).first
        // After a restart the list is read again; if it's gone or changed, the song plays by itself.
        if (base.startsWith(GROUP)) {
            val songs = runCatching { list(base).apply { if (songs.none { it.id == vid }) fill(CarTree.PART) }.songs }.getOrDefault(emptyList())
            val i = songs.indexOfFirst { it.id == vid }
            if (i >= 0) return CarQueue(songs, i, from, song = true, title = group(base).title)
        }
        // Anything else goes on into the song's radio, as YouTube Music does.
        return CarQueue(listOf(known(base, vid) ?: Video(vid, "")), 0, from, song = true)
    }

    // ---- Search and voice ----

    private fun hits(query: String): List<MusicItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        searches[q.lowercase()]?.let { return it }
        return src.search(q, MusicFilter.ALL).also { if (searches.size > 20) searches.clear(); searches[q.lowercase()] = it }
    }

    override fun search(query: String): List<CarNode> {
        val all = hits(query)
        val from = SEARCH + query.trim()
        kept.remove(from)
        fun of(k: MusicItem.Kind, name: String) = all.filterIsInstance<MusicItem.Group>().filter { it.kind == k }.map { folder(it, name) }
        return all.filterIsInstance<MusicItem.Song>().partition { it.made == MusicItem.Made.SONG }.let { (songs, others) -> songs.map { node(it.video, from, "Songs") } + others.map { node(it.video, from, "More from YouTube") } } +
            of(MusicItem.Kind.ARTIST, "Artists") + of(MusicItem.Kind.ALBUM, "Albums") + of(MusicItem.Kind.PLAYLIST, "Playlists")
    }

    override fun voice(ask: CarAsk): CarQueue? = when (ask) {
        CarAsk.Anything -> resume() ?: suggested()
        CarAsk.Suggestions, CarAsk.Subscriptions -> suggested()
        CarAsk.History -> src.played.takeIf { it.isNotEmpty() }?.let { CarQueue(it, 0, PLAYED, song = true, title = "Recent") }
        CarAsk.Liked -> whole(MusicCatalog.LIKED)
        CarAsk.Later -> suggested()
        is CarAsk.Playlist -> mine(ask.name)?.let(::whole)
            ?: src.search(ask.name, MusicFilter.PLAYLISTS).firstNotNullOfOrNull { it as? MusicItem.Group }?.let(::whole) ?: song(ask.name)
        is CarAsk.Latest -> song(ask.channel)
        // Your own playlist by its exact name first, then YouTube Music.
        is CarAsk.Search -> mine(ask.query)?.let(::whole) ?: song(ask.query)
    }

    private fun mine(name: String): MusicItem.Group? =
        if (!src.signedIn) null else runCatching { list(LIBRARY).shelves }.getOrDefault(emptyList()).flatMap { it.items }.filterIsInstance<MusicItem.Group>().firstOrNull { it.kind == MusicItem.Kind.PLAYLIST && CarVoice.same(it.title, name) }

    /** All of an album, playlist or an artist's songs. */
    private fun whole(g: MusicItem.Group): CarQueue? {
        val id = folder(g).id
        val songs = list(id).songs
        return if (songs.isEmpty()) null else CarQueue(songs, 0, id, song = true, title = g.title)
    }

    /** The best match for [words]: a real song and its radio, or a singer, album or playlist of exactly that name. */
    private fun song(words: String): CarQueue? {
        val all = hits(words)
        (all.firstOrNull() as? MusicItem.Group)?.takeIf { CarVoice.same(it.title, words) }?.let { g -> runCatching { whole(g) }.getOrNull()?.let { return it } }
        val v = best(all.filterIsInstance<MusicItem.Song>(), words) ?: return null
        return CarQueue(listOf(v), 0, SEARCH + words, song = true)
    }

    /**
     * The song itself, not what people put on YouTube: the one on top, else the first of YouTube
     * Music's songs that fits the words, else the official video's sound. Only a version that was
     * asked for ("... slowed", "... live") may be somebody's upload, or a thing nobody released.
     */
    private fun best(all: List<MusicItem.Song>, words: String): Video? {
        val wanted = MusicParse.version(words)
        fun fits(s: MusicItem.Song): Boolean {
            fun plain(t: String) = t.lowercase().map { if (it.isLetterOrDigit() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK) it else ' ' }.joinToString("")
            val said = plain(words).split(' ').filter { it.length > 1 }
            val has = " " + plain(s.title + " " + s.sub)
            return said.count { " $it" in has } * 2 >= said.size && (wanted.isNotEmpty() || MusicParse.version(s.title).isEmpty())
        }
        if (wanted.isNotEmpty()) all.firstOrNull { MusicParse.version(it.title) == wanted }?.let { return it.video }
        all.firstOrNull()?.takeIf { it.made == MusicItem.Made.SONG }?.let { return it.video }
        val songs = runCatching { src.search(words, MusicFilter.SONGS) }.getOrDefault(emptyList()).filterIsInstance<MusicItem.Song>()
        val v = songs.firstOrNull(::fits) ?: all.firstOrNull { it.made == MusicItem.Made.SONG && fits(it) } ?: all.firstOrNull { it.made == MusicItem.Made.VIDEO } ?: all.firstOrNull() ?: songs.firstOrNull()
        return v?.video
    }

    private fun suggested(): CarQueue? {
        val k = list(HOME)
        k.songs.firstOrNull()?.let { return CarQueue(listOf(it), 0, HOME, song = true) }
        return k.rows.firstNotNullOfOrNull { it.item as? MusicItem.Group }?.let(::whole)
    }

    override fun resume(): CarQueue? = src.played.firstOrNull()?.let { CarQueue(listOf(it), 0, PLAYED, song = true) }

    companion object {
        /** Every place in these menus starts with this, so that a pick is known to be a song. */
        const val SONG = "song:"
        const val HOME = SONG + "home"
        const val PLAYED = SONG + "played"
        const val LIBRARY = SONG + "library"
        const val EXPLORE = SONG + "explore"
        const val GROUP = SONG + "g:"
        const val SEARCH = SONG + "search:"
        private const val BAR = "~p"
        private const val NOTE = "note:"
        private const val RETRY = "retry:"
        private const val SEP = "~#"
        /** Of each row on Home, before "All of ...". */
        private const val EACH = 12
        private const val KEEP_MS = 10 * 60_000L
        private const val OLD_MS = 6 * 3_600_000L

        private fun split(id: String): Pair<String, Int> {
            val i = id.lastIndexOf(SEP)
            val n = if (i < 0) null else id.substring(i + SEP.length).toIntOrNull()
            return if (n == null) id to 1 else id.substring(0, i) to n
        }
    }
}
