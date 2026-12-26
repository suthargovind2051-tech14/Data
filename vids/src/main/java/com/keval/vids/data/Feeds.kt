package com.keval.vids.data

import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.interleave
import com.keval.music.core.vids.keep
import com.keval.music.core.vids.mapItems
import com.keval.music.core.vids.noted
import com.keval.music.core.yt.WebChip
import com.keval.music.core.yt.WebVideo
import com.keval.music.core.yt.YtWebException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * What fills Home, Shorts and Subscriptions on the phone, the TV and in the car. Signed in,
 * it's YouTube's own lists for your account, in YouTube's order; signed out it's made here from
 * what you watched and what's popular. When YouTube doesn't answer for your account the lists
 * made here stand in, and say so ([Feed.note]).
 */
class Feeds(private val catalog: VideoCatalog, private val library: Library, private val account: YtAccount, private val last: LastHome? = null) {
    private val _topics = MutableStateFlow(TOPICS)
    /** The topics above Home: YouTube's own for you when signed in. */
    val topics: StateFlow<List<String>> = _topics.asStateFlow()
    @Volatile private var chips: List<WebChip> = emptyList()
    @Volatile private var homeShorts: List<WebVideo> = emptyList()

    private val signedIn get() = account.state.value.signedIn

    /** You signed in or out: the topics of the other state don't fit any more. */
    fun reset() {
        chips = emptyList()
        homeShorts = emptyList()
        _topics.value = TOPICS
        last?.clear()
    }

    private val who get() = account.state.value.let { if (it.signedIn) it.handle.ifBlank { it.name } else "" }

    /** Home as it was last time, when that's no older than [maxAgeMs]. */
    fun lastHome(maxAgeMs: Long): List<Hit> {
        val p = last?.load(who, maxAgeMs) ?: return emptyList()
        if (chips.isEmpty() && p.topics.isNotEmpty()) _topics.value = p.topics
        return p.hits.filter(::onVideoSide)
    }

    private fun searchVideos(q: String): Feed<Video> =
        catalog.search(q, SearchFilter.VIDEOS).mapItems { (it as? Hit.V)?.video }.keep { !it.short }

    private fun Feed<Video>.hits(): Feed<Hit> = mapItems { Hit.V(it) }

    /** Why a list made here stands in for YouTube's own. */
    private fun standIn(what: String, e: Throwable?): String = when {
        !signedIn -> ""
        (e as? YtWebException)?.signedOut == true || account.state.value.ended -> "Your YouTube sign-in ended, so $what."
        e != null -> "YouTube didn't answer for your account, so $what."
        else -> "YouTube has nothing for your account here yet, so $what."
    }

    /** Search: YouTube's own results for you when signed in, everyone's otherwise. */
    fun search(q: String, filter: SearchFilter = SearchFilter.ALL): Feed<Hit> {
        // Searching as you puts the words in your YouTube search history, so it follows the same switch.
        if (!signedIn) return catalog.search(q, filter)
        if (account.quiet()) return catalog.search(q, filter).noted("Private mode is on, so these results are general ones.")
        if (!account.recordHistory()) return catalog.search(q, filter).noted("Add to YouTube history is off, so these results are general ones.")
        val mine = runCatching { account.search(q, filter) }
        mine.getOrNull()?.takeIf { it.items.isNotEmpty() }?.let { return it }
        val all = catalog.search(q, filter)
        return if (all.items.isEmpty()) all else all.noted(standIn("these results are general ones", mine.exceptionOrNull()))
    }

    /** A playlist's videos; a Mix as YouTube makes it for you when signed in. */
    fun playlist(p: PlaylistItem): Feed<Video> {
        if (!p.mix) return account.playlistFeed(p) ?: catalog.playlist(p.url)
        return runCatching { account.playlistFeed(p) }.getOrNull()?.takeIf { it.items.isNotEmpty() } ?: catalog.playlist(p.url)
    }

    /** Home for a topic ("All" is your suggestions). */
    suspend fun home(topic: String): Feed<Hit> = allOf(topic).videosOnly()

    /** Music is kept off the Video side's Home (Settings). */
    var videosOnly: () -> Boolean = { true }

    private fun onVideoSide(h: Hit) = h !is Hit.V || !videosOnly() || !library.data.value.apart.offHome(h.video)

    /** Without songs that are only a cover, and without what you played in Music. A page of nothing else is passed over. */
    private fun Feed<Hit>.videosOnly(pages: Int = 3): Feed<Hit> {
        val kept = keep(::onVideoSide)
        if (kept.items.isNotEmpty() || items.isEmpty() || !hasMore || pages == 0) return kept
        return runCatching { more().videosOnly(pages - 1).noted(note) }.getOrDefault(kept)
    }

    private suspend fun allOf(topic: String): Feed<Hit> {
        if (topic == ALL) return suggestions().also { f -> if (f.note.isBlank()) last?.save(who, _topics.value, f.items) }
        var why: Throwable? = null
        // The topics came from last time's list: how to ask for one comes with a new one.
        if (chips.isEmpty() && signedIn && topic !in TOPICS) runCatching { account.home() }.onFailure { why = it }.getOrNull()?.let { chips = it.chips }
        chips.firstOrNull { it.title == topic }?.let { c ->
            runCatching { account.topicFeed(c.token) }.onFailure { why = it }.getOrNull()?.takeIf { it.items.isNotEmpty() }?.let { return it }
        }
        return general(topic).hits().noted(standIn("these are general picks", why))
    }

    private fun general(topic: String): Feed<Video> {
        KIOSKS[topic]?.let { id ->
            val f = runCatching { catalog.kiosk(id).keep { !it.short } }.getOrNull()
            if (f != null && f.items.isNotEmpty()) return f
        }
        return searchVideos(SEARCHES[topic] ?: topic)
    }

    private suspend fun suggestions(): Feed<Hit> {
        var why: Throwable? = null
        if (signedIn) {
            val page = runCatching { account.home() }.onFailure { why = it }.getOrNull()
            // A new account, or one with history turned off, has no suggestions of its own yet.
            if (page != null && page.items.isNotEmpty()) {
                homeShorts = page.shorts
                if (page.chips.isNotEmpty()) {
                    chips = page.chips
                    _topics.value = listOf(ALL) + page.chips.map { it.title }
                }
                return account.homeFeed(page)
            }
        }
        return mixed().hits().noted(standIn("these are general picks", why))
    }

    /** What follows your recent videos, mixed with what's trending. */
    private suspend fun mixed(): Feed<Video> = coroutineScope {
        val lib = library.data.value
        val recent = lib.videos.filter { !it.video.short }.take(3).map { it.video.id }
        val recs = recent.map { id -> async(Dispatchers.IO) { runCatching { catalog.watch(id).related }.getOrDefault(emptyList()) } }
        val trends = TRENDS.map { id -> async(Dispatchers.IO) { runCatching { catalog.kiosk(id) }.getOrNull() } }
        val r = recs.awaitAll()
        val t = trends.awaitAll()
        val seen = lib.history.take(60).map { it.video.id }.toHashSet()
        val mixed = interleave(r + t.map { it?.items.orEmpty() }).filter { !it.short && it.id !in seen }.distinctBy { it.id }
        if (mixed.isEmpty()) return@coroutineScope searchVideos("trending videos")
        val next = t.firstOrNull { it?.hasMore == true }
        Feed(mixed, next?.let { f -> { f.more().keep { !it.short } } })
    }

    suspend fun shorts(): Feed<Video> {
        if (signedIn) {
            if (homeShorts.isEmpty()) runCatching { account.home() }.getOrNull()?.let { homeShorts = it.shorts }
            val mine = runCatching { account.shortsFeed(homeShorts) }.getOrNull()
            if (mine != null && mine.items.isNotEmpty()) return if (mine.hasMore) mine else then(mine) { channelShorts() }
        }
        return channelShorts()
    }

    /** [first], and [after] once it runs out. */
    private fun then(first: Feed<Video>, after: suspend () -> Feed<Video>): Feed<Video> = Feed(first.items, { runBlocking { after() } })

    /**
     * Shorts from channels' Shorts tabs (search doesn't return them): the channels you
     * subscribe to and watch, then popular ones from the trending lists, a few at a time.
     */
    private suspend fun channelShorts(): Feed<Video> = coroutineScope {
        val lib = library.data.value
        val trending = TRENDS.map { id -> async(Dispatchers.IO) { runCatching { catalog.kiosk(id).items }.getOrDefault(emptyList()) } }.awaitAll()
        val mine = (lib.subs.map { it.url to it.name } + lib.videos.take(40).map { it.video.channelUrl to it.video.channel }).shuffled()
        val popular = interleave(trending).map { it.channelUrl to it.channel }
        val channels = (mine + popular).filter { it.first.isNotBlank() }.distinctBy { it.first.trimEnd('/') }
        shortsFrom(channels, 0)
    }

    private suspend fun shortsFrom(channels: List<Pair<String, String>>, start: Int): Feed<Video> = coroutineScope {
        val batch = channels.drop(start).take(8)
        val gate = Semaphore(4)
        val lists = batch.map { (url, _) ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    runCatching {
                        val page = catalog.channel(url)
                        if (ChannelTab.SHORTS !in page.tabs) emptyList()
                        else catalog.channelTab(page, ChannelTab.SHORTS).items
                            .mapNotNull { (it as? Hit.V)?.video?.copy(short = true) }.take(8).shuffled()
                    }.getOrDefault(emptyList())
                }
            }
        }.awaitAll()
        val items = interleave(lists).distinctBy { it.id }
        val next = start + batch.size
        val more: (() -> Feed<Video>)? = if (next < channels.size) { { runBlocking { shortsFrom(channels, next) } } } else null
        if (items.isEmpty() && more != null) return@coroutineScope shortsFrom(channels, next)
        Feed(items, more)
    }

    /** The newest videos of everyone you subscribe to, newest first. */
    suspend fun subscriptions(): Feed<Video> {
        if (!signedIn) return channelsNewest()
        val mine = runCatching { account.subscriptionFeed() }
        mine.getOrNull()?.takeIf { it.items.isNotEmpty() }?.let { return it }
        return channelsNewest().let { f -> if (f.items.isEmpty()) f else f.noted(standIn("this list is put together from your channels", mine.exceptionOrNull())) }
    }

    private suspend fun channelsNewest(): Feed<Video> = coroutineScope {
        val channels = library.data.value.subs.take(80)
        val gate = Semaphore(6)
        val lists = channels.map { c ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    catalog.latest(c).take(12).map { v ->
                        v.copy(channel = v.channel.ifBlank { c.name }, channelAvatar = v.channelAvatar.ifBlank { c.avatar }, channelUrl = v.channelUrl.ifBlank { c.url })
                    }
                }
            }
        }.awaitAll()
        val all = lists.flatten().filter { !it.short }.distinctBy { it.id }
        val dated = all.count { it.uploadedAt > 0 } >= all.size / 2
        Feed(if (dated) all.sortedByDescending { it.uploadedAt } else interleave(lists).filter { !it.short }.distinctBy { it.id })
    }

    companion object {
        const val ALL = "All"
        val TOPICS = listOf(ALL, "Music", "Gaming", "Live", "Movies", "Podcasts", "Cricket", "Cooking", "Comedy", "Tech", "News", "Travel")
        private val TRENDS = listOf("trending_music", "trending_movies_and_shows", "trending_gaming")
        private val KIOSKS = mapOf(
            "Music" to "trending_music", "Gaming" to "trending_gaming", "Live" to "live",
            "Movies" to "trending_movies_and_shows", "Podcasts" to "trending_podcasts_episodes",
        )
        private val SEARCHES = mapOf(
            "Cricket" to "cricket highlights", "Cooking" to "recipes", "Comedy" to "comedy",
            "Tech" to "tech review", "News" to "news today", "Travel" to "travel vlog 4k",
        )
    }
}
