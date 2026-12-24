package com.keval.music.core.vids

import java.util.concurrent.ConcurrentHashMap

/** What the car's menus are made from. Calls block; they run off the main thread. */
interface CarSource {
    val appName: String
    val signedIn: Boolean
    /** You were signed in, but YouTube ended it. */
    val signInEnded: Boolean
    val history: List<Watched>
    val liked: List<Video>
    val later: List<Video>
    val channels: List<Channel>
    val playlists: List<PlaylistItem>
    val topics: List<String>
    /** YouTube's suggestions (your own when signed in). */
    fun suggestions(): Feed<Hit>
    fun subscriptions(): Feed<Video>
    fun topic(name: String): Feed<Hit>
    fun playlist(item: PlaylistItem): Feed<Video>
    fun channel(channel: Channel): Feed<Video>
    fun search(query: String): Feed<Hit>
    /** The rest of "history", "liked" or "later" from your account, or null when there's no more than what's here. */
    fun rest(kind: String): Feed<Video>?
}

enum class CarIcon { HOME, SUBSCRIPTIONS, LIBRARY, EXPLORE, HISTORY, LIKED, LATER, PLAYLIST, MORE, INFO }

/** One row or folder in the car. */
data class CarNode(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val video: Video? = null,
    val art: String = "",
    val icon: CarIcon? = null,
    /** Rows with the same words next to each other sit under one heading. */
    val group: String = "",
    /** How far you got, 0 to 1. */
    val progress: Double? = null,
) {
    val playable: Boolean get() = video != null
}

/** A list to play and where to start in it. */
data class CarQueue(val videos: List<Video>, val index: Int, val from: String)

/**
 * The app's menus in the car: Home, Subscriptions, Library and Explore, search and voice. The
 * car asks for whole lists at once, so long ones come in parts with a "More" folder at the end.
 */
class CarTree(private val src: CarSource, private val clock: () -> Long = System::currentTimeMillis) {
    private class Kept(val at: Long, var feed: Feed<Hit>) {
        val note = feed.note
        /** Videos, and the Mixes and playlists between them, in YouTube's order. */
        val rows = ArrayList<Hit>()
        val videos: List<Video> get() = rows.mapNotNull { (it as? Hit.V)?.video }
        val playlists: List<PlaylistItem> get() = rows.mapNotNull { (it as? Hit.P)?.playlist }
        private val seen = HashSet<String>()
        init { add(feed.items) }
        fun add(l: List<Hit>) = l.forEach {
            when (it) {
                is Hit.V -> if (!it.video.short && seen.add(it.video.id)) rows += it
                is Hit.P -> if (seen.add(it.playlist.url)) rows += it
                else -> Unit
            }
        }

        /** Loads pages until there are [n] rows or no more; a page that fails ends it for now. */
        @Synchronized fun fill(n: Int) {
            var pages = 0
            while (rows.size < n && feed.hasMore && pages++ < 8) {
                val before = rows.size
                val next = runCatching { feed.more() }.getOrElse { if (before == 0) throw it else return }
                feed = next
                add(next.items)
            }
        }
    }

    private val kept = ConcurrentHashMap<String, Kept>()
    private val searches = ConcurrentHashMap<String, List<Hit>>()

    /** The tabs along the car's screen. */
    fun root(limit: Int = 4): List<CarNode> = listOf(
        CarNode(HOME, "Home", icon = CarIcon.HOME),
        CarNode(SUBS, "Subscriptions", icon = CarIcon.SUBSCRIPTIONS),
        CarNode(LIBRARY, "Library", icon = CarIcon.LIBRARY),
        CarNode(EXPLORE, "Explore", icon = CarIcon.EXPLORE),
    ).take(limit.coerceAtLeast(1))

    /** Lists read again next time (you signed in, or pulled to refresh). */
    fun forget() { kept.clear(); searches.clear() }

    /** What's in the folder [id]; when it can't be loaded, a row that says so and tries again. */
    fun children(id: String): List<CarNode> {
        val real = id.removePrefix(RETRY)
        return try {
            open(real)
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            val start = if (real == HOME) keepWatching() else emptyList()
            start + CarNode(RETRY + real, "Try again", e.message ?: "Couldn't load this. Check your connection.", icon = CarIcon.INFO)
        }
    }

    private fun open(id: String): List<CarNode> {
        val (base, part) = split(id)
        if (part > 1) return part(base, part)
        return when {
            base == ROOT -> root()
            base == HOME -> keepWatching() + part(HOME, 1, if (list(HOME).note.isNotBlank()) "General picks, not from your account" else if (src.signedIn) "Suggested for you" else "Recommended")
            base == SUBS -> subscriptions()
            base == LIBRARY -> library()
            base == EXPLORE -> src.topics.map { CarNode(TOPIC + it, it, icon = CarIcon.EXPLORE) }
            base == CHANNELS -> src.channels.map { CarNode(CHANNEL + it.url, it.name, art = it.avatar) }
            base.startsWith(NOTE) -> emptyList()
            else -> part(base, 1)
        }
    }

    private fun keepWatching(): List<CarNode> = started().take(5).map { w -> node(w.video, KEEP, "Continue watching", progress(w)) }

    private fun started() = src.history.filter { w -> !w.video.short && progress(w).let { it != null && it in 0.02..0.95 } && w.positionMs > 10_000 }
    private fun progress(w: Watched): Double? = if (w.video.durationSec > 0 && w.positionMs > 0) (w.positionMs / (w.video.durationSec * 1000.0)).coerceIn(0.0, 1.0) else null

    private fun subscriptions(): List<CarNode> {
        if (src.channels.isEmpty() && !src.signedIn) {
            return listOf(CarNode(NOTE + "subs", "No subscriptions yet", "Subscribe or sign in on your phone when you're parked.", icon = CarIcon.INFO))
        }
        val all = if (src.channels.isEmpty()) emptyList() else listOf(CarNode(CHANNELS, "All channels", count(src.channels.size, "channel"), icon = CarIcon.SUBSCRIPTIONS))
        return all + part(SUBS, 1, "New videos")
    }

    private fun library(): List<CarNode> = buildList {
        when {
            src.signInEnded -> add(CarNode(NOTE + "signin", "Your YouTube sign-in ended", "Sign in again on your phone when you're parked.", icon = CarIcon.INFO))
            !src.signedIn -> add(CarNode(NOTE + "signin", "Sign in on your phone", "Your YouTube history, likes and playlists show here after you sign in.", icon = CarIcon.INFO))
        }
        add(CarNode(HISTORY, "History", icon = CarIcon.HISTORY))
        add(CarNode(LATER, "Watch later", icon = CarIcon.LATER))
        add(CarNode(LIKED, "Liked videos", icon = CarIcon.LIKED))
        src.playlists.forEach { p -> add(folder(p, "Playlists")) }
    }

    private fun folder(p: PlaylistItem, group: String) =
        CarNode(PLAYLIST + p.url, p.name, if (p.mix) "Mix" else if (p.count >= 0) count(p.count.toInt(), "video") else p.by, art = p.thumb, icon = CarIcon.PLAYLIST, group = group)

    private fun count(n: Int, one: String) = "$n $one${if (n == 1) "" else "s"}"

    /** Part [n] of a long list, with a folder for the next part. */
    private fun part(base: String, n: Int, group: String = ""): List<CarNode> {
        val k = list(base)
        k.fill(n * PART)
        val from = (n - 1) * PART
        val here = k.rows.drop(from).take(PART)
        val done = src.history.associate { it.video.id to progress(it) }
        val id = if (n == 1) base else "$base$SEP$n"
        val rows = here.mapNotNull { h -> if (h is Hit.V) node(h.video, id, group, done[h.video.id]) else (h as? Hit.P)?.let { folder(it.playlist, group) } }
        val more = k.rows.size > n * PART || k.feed.hasMore
        return when {
            rows.isEmpty() && n == 1 -> listOf(CarNode(NOTE + base, "Nothing here yet", icon = CarIcon.INFO))
            more && rows.isNotEmpty() -> rows + CarNode("$base$SEP${n + 1}", "More", icon = CarIcon.MORE, group = group)
            else -> rows
        }
    }

    private fun list(base: String): Kept {
        // What's on the phone is always read fresh; YouTube's lists are kept a few minutes.
        val mine = base in setOf(HISTORY, LIKED, LATER, KEEP)
        kept[base]?.let { k -> if (clock() - k.at < (if (mine) 30_000 else KEEP_MS)) return k }
        val feed: Feed<Hit> = when {
            base == HOME -> src.suggestions()
            base.startsWith(TOPIC) -> src.topic(base.removePrefix(TOPIC))
            else -> videos(base).mapItems { Hit.V(it) }
        }
        return Kept(clock(), feed).also { kept[base] = it }
    }

    private fun videos(base: String): Feed<Video> =
        when {
            base == SUBS -> src.subscriptions()
            base == HISTORY -> withRest(src.history.map { it.video }, "history")
            base == LIKED -> withRest(src.liked, "liked")
            base == LATER -> withRest(src.later, "later")
            base == KEEP -> Feed(started().map { it.video })
            base.startsWith(PLAYLIST) -> base.removePrefix(PLAYLIST).let { url -> src.playlist(listed(url) ?: PlaylistItem(url, "")) }
            base.startsWith(CHANNEL) -> base.removePrefix(CHANNEL).let { url -> src.channel(src.channels.firstOrNull { it.url == url } ?: Channel(url, "")) }
            base.startsWith(SEARCH) -> Feed(hits(base.removePrefix(SEARCH)).mapNotNull { (it as? Hit.V)?.video })
            else -> Feed(emptyList())
        }

    /** A playlist or Mix by its address: yours, or one seen in a list or a search. */
    private fun listed(url: String): PlaylistItem? = src.playlists.firstOrNull { it.url == url }
        ?: kept.values.firstNotNullOfOrNull { k -> k.playlists.firstOrNull { it.url == url } }
        ?: searches.values.firstNotNullOfOrNull { l -> l.firstNotNullOfOrNull { h -> (h as? Hit.P)?.playlist?.takeIf { it.url == url } } }

    private fun withRest(here: List<Video>, kind: String): Feed<Video> = Feed(here, if (src.signedIn) { { src.rest(kind) ?: Feed(emptyList()) } } else null)

    private fun node(v: Video, from: String, group: String = "", progress: Double? = null) =
        CarNode(videoId(from, v.id), v.title, if (v.live) listOf("Live", v.channel).filter { it.isNotBlank() }.joinToString(" · ") else VidsText.meta(v), v, v.image, group = group, progress = progress)

    /** One row by its id, for a car or an assistant that asks about just that one. */
    fun item(id: String): CarNode? {
        parseVideo(id)?.let { (from, vid) -> return node(known(from, vid) ?: return null, from) }
        if (id == ROOT) return CarNode(ROOT, src.appName)
        val (base, _) = split(id.removePrefix(RETRY))
        root().firstOrNull { it.id == base }?.let { return it.copy(id = id) }
        val name = when {
            base == HISTORY -> "History"
            base == LIKED -> "Liked videos"
            base == LATER -> "Watch later"
            base == CHANNELS -> "All channels"
            base.startsWith(TOPIC) -> base.removePrefix(TOPIC)
            base.startsWith(PLAYLIST) -> listed(base.removePrefix(PLAYLIST))?.name ?: "Playlist"
            base.startsWith(CHANNEL) -> src.channels.firstOrNull { it.url == base.removePrefix(CHANNEL) }?.name ?: "Channel"
            base.startsWith(SEARCH) -> base.removePrefix(SEARCH)
            base.startsWith(NOTE) -> "Note"
            else -> return null
        }
        return CarNode(id, name)
    }

    private fun known(from: String, vid: String): Video? =
        kept[split(from).first]?.videos?.firstOrNull { it.id == vid }
            ?: (src.history.asSequence().map { it.video } + src.liked + src.later).firstOrNull { it.id == vid }

    /** You picked the row [id]: the list it was in, starting there. */
    fun queue(id: String): CarQueue? {
        val (from, vid) = parseVideo(id) ?: return null
        val base = split(from).first
        // After a restart the list is read again; if it's gone or changed, the video plays by itself.
        val videos = runCatching { list(base).apply { if (videos.none { it.id == vid }) fill(PART) }.videos.toList() }.getOrDefault(emptyList())
        val i = videos.indexOfFirst { it.id == vid }
        // Only a playlist (or Liked, Watch later) plays through: after anything else YouTube picks what follows.
        if (i < 0 || !(base.startsWith(PLAYLIST) || base == LIKED || base == LATER)) return CarQueue(listOf(videos.getOrNull(i) ?: known(from, vid) ?: Video(vid, "")), 0, from)
        return CarQueue(videos, i, from)
    }

    // ---- Search and voice ----

    private fun hits(query: String): List<Hit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        searches[q.lowercase()]?.let { return it }
        return src.search(q).items.also { if (searches.size > 20) searches.clear(); searches[q.lowercase()] = it }
    }

    /** Results under Videos, Channels and Playlists headings. */
    fun search(query: String): List<CarNode> {
        val all = hits(query)
        val from = SEARCH + query.trim()
        kept.remove(from)
        return all.mapNotNull { (it as? Hit.V)?.video }.filter { !it.short }.map { node(it, from, "Videos") } +
            all.mapNotNull { (it as? Hit.C)?.channel }.map { CarNode(CHANNEL + it.url, it.name, VidsText.subscribers(it.subscribers), art = it.avatar, group = "Channels") } +
            all.mapNotNull { (it as? Hit.P)?.playlist }.map { folder(it, "Playlists") }
    }

    /** What to play for a spoken request; null when nothing fits. */
    fun voice(ask: CarAsk): CarQueue? = when (ask) {
        CarAsk.Anything -> resume() ?: first(HOME)
        CarAsk.Suggestions -> first(HOME)
        CarAsk.History -> first(HISTORY)
        CarAsk.Liked -> first(LIKED)
        CarAsk.Later -> first(LATER)
        CarAsk.Subscriptions -> first(SUBS)
        is CarAsk.Playlist -> src.playlists.firstOrNull { CarVoice.same(it.name, ask.name) }?.let { first(PLAYLIST + it.url) }
            ?: hits("${ask.name} playlist").firstNotNullOfOrNull { (it as? Hit.P)?.playlist }?.let { first(PLAYLIST + it.url) }
            ?: first(SEARCH + ask.name)
        is CarAsk.Latest -> (src.channels.firstOrNull { CarVoice.same(it.name, ask.channel) } ?: hits(ask.channel).firstNotNullOfOrNull { (it as? Hit.C)?.channel })
            ?.let { first(CHANNEL + it.url) } ?: first(SEARCH + ask.channel)
        // Your own playlist by its exact name first, then YouTube.
        is CarAsk.Search -> src.playlists.firstOrNull { CarVoice.same(it.name, ask.query) }?.let { first(PLAYLIST + it.url) } ?: first(SEARCH + ask.query)
    }

    private fun first(base: String): CarQueue? {
        val k = list(base)
        k.fill(1)
        val videos = k.videos.toList()
        if (videos.isEmpty()) return null
        return if (base == HOME || base.startsWith(SEARCH)) CarQueue(videos.take(1), 0, base) else CarQueue(videos, 0, base)
    }

    /** What you watched last, to carry on after the car or the phone restarts. */
    fun resume(): CarQueue? = src.history.firstOrNull { !it.video.short }?.let { CarQueue(listOf(it.video), 0, HISTORY) }

    companion object {
        const val ROOT = "root"
        const val HOME = "home"
        const val SUBS = "subs"
        const val LIBRARY = "library"
        const val EXPLORE = "explore"
        const val HISTORY = "history"
        const val LIKED = "liked"
        const val LATER = "later"
        const val KEEP = "continue"
        const val CHANNELS = "channels"
        const val TOPIC = "topic:"
        const val PLAYLIST = "playlist:"
        const val CHANNEL = "channel:"
        const val SEARCH = "search:"
        private const val NOTE = "note:"
        private const val RETRY = "retry:"
        private const val SEP = "~#"
        const val PART = 50
        private const val KEEP_MS = 10 * 60_000L

        /** A row's id: the folder it's in and the video. */
        fun videoId(from: String, id: String) = "v|$from|$id"

        fun parseVideo(id: String): Pair<String, String>? {
            if (!id.startsWith("v|")) return null
            val cut = id.lastIndexOf('|')
            return if (cut <= 1) null else id.substring(2, cut) to id.substring(cut + 1)
        }

        private fun split(id: String): Pair<String, Int> {
            val i = id.lastIndexOf(SEP)
            val n = if (i < 0) null else id.substring(i + SEP.length).toIntOrNull()
            return if (n == null) id to 1 else id.substring(0, i) to n
        }
    }
}
