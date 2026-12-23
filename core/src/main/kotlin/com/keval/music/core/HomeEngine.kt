package com.keval.music.core

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A tile in Speed dial: Liked songs, a song, a singer, a playlist or one of your mixes. */
@Serializable
data class DialItem(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    /** A song whose cover stands for it. */
    val cover: Track? = null,
    val pinned: Boolean = false,
) {
    val key: String get() = "$kind:$id"

    companion object {
        const val LIKED = "liked"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val PLAYLIST = "playlist"
        const val MIX = "mix"
    }
}

/** One of your mixes (a corner of your taste), as a card. */
@Serializable
data class MixCard(val id: String, val name: String, val subtitle: String, val tracks: List<Track>)

/** What a friend plays a lot, for "Friends are listening". */
data class FriendPlays(val uid: String, val name: String, val photo: String?, val top: List<Track>, val recent: List<Track>)

data class FriendPick(val uid: String, val name: String, val photo: String?, val track: Track, val note: String)

/** One shelf on Home: what it shows, its name and a line saying why. */
data class HomeShelf(
    val id: String,
    val kind: Kind,
    val title: String,
    val caption: String,
    val tracks: List<Track> = emptyList(),
    val mixes: List<MixCard> = emptyList(),
    val friends: List<FriendPick> = emptyList(),
    /** A short line per song (by video id): "King · 38 plays". */
    val notes: Map<String, String> = emptyMap(),
) {
    enum class Kind { QUICK_PICKS, MIXES, FRESH, CAROUSEL, NEW, FRIENDS, LIST, CHART }
}

/** What stays put for a while: mixes for the day, Fresh finds for the week, New from your artists from Friday. */
@Serializable
data class HomeCache(
    val mixDay: String = "",
    val mixes: List<MixCard> = emptyList(),
    val freshWeek: String = "",
    val fresh: List<Track> = emptyList(),
    val newWeek: String = "",
    val newFrom: List<Track> = emptyList(),
)

data class HomeInput(
    val events: List<PlayEvent>,
    val now: ZonedDateTime,
    val actions: List<TasteAction> = emptyList(),
    val hidden: Map<String, Long> = emptyMap(),
    val liked: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** What YouTube plays after a song (by video id). */
    val related: Map<String, List<Track>> = emptyMap(),
    /** Popular songs of your top singers. */
    val artistSongs: Map<String, List<Track>> = emptyMap(),
    /** Newest songs of your top singers, newest first. */
    val artistLatest: Map<String, List<Track>> = emptyMap(),
    val charts: List<Track> = emptyList(),
    val newReleases: List<Track> = emptyList(),
    val friends: List<FriendPlays> = emptyList(),
    val pins: List<DialItem> = emptyList(),
    /** Speed dial tiles you took off (keys), until you play them a lot again. */
    val dialRemoved: Set<String> = emptySet(),
    /** Singers picked in the first-launch questions (for new listeners). */
    val pickedArtists: List<String> = emptyList(),
    /** 0 = familiar, 1 = new (Settings). */
    val familiarNew: Float = 0.5f,
    val cache: HomeCache = HomeCache(),
    /** Songs you liked or played on YouTube Music, newest first (when it's connected). */
    val elsewhere: List<Track> = emptyList(),
    /** YouTube Music's own picks for you. */
    val picks: List<Track> = emptyList(),
    /** Times each song was offered on Home lately without being played. */
    val shown: Map<String, Int> = emptyMap(),
)

data class HomeModel(
    val speedDial: List<DialItem>,
    /** In the default order (the app reorders them with [ShelfBandit]). */
    val shelves: List<HomeShelf>,
    val corners: List<TasteCorner>,
    val cache: HomeCache,
    /** Quick picks, Fresh finds and mixes all draw on these: the best new songs for you. */
    val forYou: List<Recommendation>,
)

/**
 * Home, worked out on the phone: Speed dial, then shelves made for you (Quick picks, Your
 * Mixes, Fresh finds, the moment's mix, New from your artists, Friends are listening, Because
 * you listened to, Forgotten favourites, Charts), each with a line saying why.
 *
 * Songs come from what YouTube plays after your favourites, your singers' popular and newest
 * songs, the charts and new releases, your library and your friends. They're scored by
 * [Recommender] (graded listens, likes, playlist adds, skips, "not interested"), then each shelf
 * keeps the proportions of your taste, at most two songs per singer, and a share of new things
 * set by the Familiar to New slider (less for people who skip most new songs).
 */
object HomeEngine {
    private const val DAY = 86_400_000L
    const val DIAL_SLOTS = 6

    fun build(input: HomeInput): HomeModel {
        val nowMs = input.now.toInstant().toEpochMilli()
        val hidden = TasteSignals.active(input.hidden, nowMs)
        val events = input.events
        val listens = events.filter { !it.skipped }
        val fresh = listens.size < 15
        val skipNew = TasteSignals.newSkipRate(events)
        val slider = input.familiarNew.coerceIn(0f, 1f).toDouble()
        // How much of each shelf is new: the slider, more for new listeners, less if you skip new things.
        val newShare = ((0.3 + 0.4 * slider) * (1 - 0.5 * skipNew) + if (fresh) 0.25 else 0.0).coerceIn(0.15, 0.85)
        val explore = ((0.08 + 0.2 * slider) * (1 - 0.6 * skipNew) + if (fresh) 0.1 else 0.0).coerceIn(0.05, 0.35)

        val reco = Recommender.recommend(
            events, input.related, input.artistSongs, nowMs, limit = 80, actions = input.actions, hidden = hidden,
            elsewhere = input.elsewhere, picks = input.picks, shown = input.shown, zone = input.now.zone,
        )
        val profile = Recommender.profile(events, nowMs, input.actions, hidden, input.elsewhere)
        val corners = Corners.of(events, nowMs, input.actions, hidden)
        val everHeard = listens.map { it.track.videoId }.toSet()
        val heardKeys = listens.map { TrackText.songKey(it.track.title) }.filter { it.isNotBlank() }.toSet()
        fun isNew(t: Track) = t.videoId !in everHeard && TrackText.songKey(t.title).let { it.isBlank() || it !in heardKeys }
        fun ok(t: Track) = !TasteSignals.isHidden(t, hidden, nowMs)
        fun match(t: Track): Double {
            val f = SongFeatures.of(t)
            return f.sumOf { profile[it] ?: 0.0 } / sqrt(f.size.toDouble().coerceAtLeast(1.0))
        }

        // Everything a shelf can draw new songs from.
        val pool = (reco.forYou.map { it.track } + input.related.values.flatten() + input.artistSongs.values.flatten() +
            input.artistLatest.values.flatten() + input.picks + input.newReleases + input.charts)
            .filter { ok(it) }.distinctBy { it.videoId }.distinctSongs()
        val newPool = pool.filter { isNew(it) }
        // Exploring: popular songs from outside your usual singers.
        val yourArtists = Recommender.topArtists(events, nowMs, 25, input.elsewhere).map { it.lowercase() }.toSet()
        val explorePool = (input.charts + input.newReleases).filter { ok(it) && isNew(it) }
            .filter { Habits.primaryArtist(it.artist)?.lowercase() !in yourArtists }.distinctSongs()

        val shelves = ArrayList<HomeShelf>()
        val cache = input.cache
        val today = input.now.toLocalDate().toString()

        // Quick picks: 20 songs, favourites for this moment and new ones, mixed.
        val familiar = familiarForNow(events, input.now, hidden).ifEmpty { input.liked.filter { ok(it) } }
        val newOnes = reco.forYou.map { it.track }.filter { isNew(it) }.ifEmpty { newPool.sortedByDescending { match(it) } }
        val quick = blend(familiar, newOnes, newShare, 20, explorePool, explore)
            .ifEmpty { (input.artistSongs.values.flatten() + input.charts).filter { ok(it) }.distinctSongs().take(20) }
        if (quick.size >= 4) shelves += HomeShelf("quick", HomeShelf.Kind.QUICK_PICKS, "Quick picks", "START RADIO FROM A SONG", quick)

        // Your Mixes: one per corner of your taste, made fresh each day.
        val mixes = if (cache.mixDay == today && cache.mixes.isNotEmpty()) cache.mixes.map { m -> m.copy(tracks = m.tracks.filter { ok(it) }) }
        else corners.mapNotNull { c ->
            val known = c.songs.filter { ok(it) }
            // What YouTube plays after this corner's songs first, then other new songs that fit it.
            val after = c.songs.take(6).flatMap { input.related[it.videoId].orEmpty() }.filter { ok(it) && isNew(it) && c.matches(it) }
            val more = (after + newPool.filter { c.matches(it) }.sortedByDescending { match(it) }).distinctBy { it.videoId }
            val tracks = dailyShuffle(blend(known, more, newShare.coerceIn(0.3, 0.6), 30, emptyList(), 0.0), today + c.id)
            if (tracks.size < 8) null
            else MixCard(c.id, c.name, c.artists.take(3).joinToString(", ").ifBlank { "Picked from your taste" }, tracks)
        }
        if (mixes.isNotEmpty()) shelves += HomeShelf("mixes", HomeShelf.Kind.MIXES, "Your Mixes", "ONE FOR EACH CORNER OF YOUR TASTE · NEW EVERY DAY", mixes = mixes)

        // Fresh finds: 30 songs new to you, new every Monday.
        val monday = input.now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
        val freshFinds = if (cache.freshWeek == monday && cache.fresh.size >= 10) cache.fresh.filter { ok(it) }
        else {
            val ranked = reco.forYou.map { it.track }.filter { isNew(it) } + newPool.sortedByDescending { match(it) }
            blend(emptyList(), ranked.distinctBy { it.videoId }, 1.0, 30, explorePool, explore).let { capPerArtist(it, 2) }.take(30)
        }
        if (freshFinds.size >= 8) shelves += HomeShelf("fresh", HomeShelf.Kind.FRESH, "Fresh finds", "NEW EVERY MONDAY", freshFinds)

        // The moment's mix: named by when and what you play then.
        moment(events, input.now, hidden, newPool, profile)?.let { shelves += it }

        // New from your artists: their newest songs you haven't heard, from Friday.
        val friday = input.now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY)).toString()
        val newFrom = if (cache.newWeek == friday && cache.newFrom.size >= 4) cache.newFrom.filter { ok(it) && isNew(it) }
        else roundRobin(input.artistLatest.values.map { list -> list.filter { ok(it) && isNew(it) }.distinctSongs().take(3) }).take(20)
        if (newFrom.size >= 4) shelves += HomeShelf("newfrom", HomeShelf.Kind.NEW, "New from your artists", "EVERY FRIDAY", newFrom)

        // Friends are listening: what each friend plays most.
        val picks = input.friends.mapNotNull { f ->
            val t = (f.recent.firstOrNull { it in f.top } ?: f.top.firstOrNull() ?: f.recent.firstOrNull())?.takeIf { ok(it) } ?: return@mapNotNull null
            FriendPick(f.uid, f.name, f.photo, t, "${t.title} · " + if (t in f.top && t in f.recent) "on repeat" else if (t in f.top) "most played" else "played lately")
        }.take(12)
        if (picks.isNotEmpty()) shelves += HomeShelf("friends", HomeShelf.Kind.FRIENDS, "Friends are listening", "FROM YOUR FRIENDS", friends = picks)

        // Because you listened to …
        reco.becauseOf.forEachIndexed { i, (seed, list) ->
            val l = list.filter { ok(it) }
            if (l.size >= 4) shelves += HomeShelf("because$i", HomeShelf.Kind.CAROUSEL, seed.title, "BECAUSE YOU LISTENED TO", l)
        }

        // Forgotten favourites: loved two or more months ago, not played in 30 days.
        forgotten(events, input.now, hidden)?.let { shelves += it }

        // Charts.
        val charts = input.charts.filter { ok(it) }.distinctSongs()
        if (charts.size >= 5) shelves += HomeShelf("charts", HomeShelf.Kind.CHART, "Top charts · India", "WHAT INDIA IS PLAYING", charts)

        val dial = speedDial(input, events, mixes, hidden)
        return HomeModel(
            speedDial = dial,
            shelves = shelves,
            corners = corners,
            cache = HomeCache(today, mixes, monday, freshFinds, friday, newFrom),
            forYou = reco.forYou,
        )
    }

    // ---- Speed dial ----------------------------------------------------------------------------

    /**
     * Six tiles (two rows of three): what you pin first, then Liked songs, then what you play
     * most lately: songs, singers, playlists and your top mix, a few of each kind.
     */
    fun speedDial(input: HomeInput, events: List<PlayEvent>, mixes: List<MixCard>, hidden: Map<String, Long>): List<DialItem> {
        val nowMs = input.now.toInstant().toEpochMilli()
        val out = ArrayList<DialItem>()
        input.pins.take(DIAL_SLOTS).forEach { out += it.copy(pinned = true) }
        fun has(key: String) = out.any { it.key == key } || key in input.dialRemoved
        if (input.liked.isNotEmpty() && !has("${DialItem.LIKED}:")) {
            out += DialItem(DialItem.LIKED, "", "Liked songs", "${input.liked.size} songs", input.liked.first())
        }
        val recent = TasteSignals.graded(events).filter { (e, g) -> g > 0 && nowMs - e.at < 45 * DAY }
        class C(val item: DialItem, val score: Double)
        val cands = ArrayList<C>()
        // Songs you keep coming back to.
        recent.groupBy { it.first.track.videoId }.forEach { (_, list) ->
            if (list.size < 2) return@forEach
            val t = list.last().first.track
            if (TasteSignals.isHidden(t, hidden, nowMs, features = false)) return@forEach
            cands += C(DialItem(DialItem.SONG, t.videoId, t.title, t.artist, t), list.sumOf { (e, g) -> g * TasteSignals.recency(e.at, nowMs, 14.0) })
        }
        // Singers (two or more of their songs).
        recent.groupBy { Habits.primaryArtist(it.first.track.artist) ?: "" }.forEach { (artist, list) ->
            if (artist.isBlank() || list.map { it.first.track.videoId }.distinct().size < 2 || list.size < 3) return@forEach
            if ((hidden[TasteSignals.artistKey(artist)] ?: 0L) > nowMs) return@forEach
            val cover = list.groupBy { it.first.track.videoId }.maxByOrNull { it.value.size }!!.value.first().first.track
            cands += C(DialItem(DialItem.ARTIST, artist, artist, "Artist", cover), list.sumOf { (e, g) -> g * TasteSignals.recency(e.at, nowMs, 14.0) } / 1.6)
        }
        // Playlists you play from.
        recent.filter { it.first.src.startsWith("playlist:") }.groupBy { it.first.src.removePrefix("playlist:") }.forEach { (id, list) ->
            val p = input.playlists.firstOrNull { it.id == id } ?: return@forEach
            if (list.size < 2 || p.tracks.isEmpty()) return@forEach
            cands += C(DialItem(DialItem.PLAYLIST, p.id, p.name, "Playlist · ${p.tracks.size} songs", p.tracks.first()), list.sumOf { (e, g) -> g * TasteSignals.recency(e.at, nowMs, 14.0) } * 1.2)
        }
        // Your biggest mix.
        mixes.firstOrNull()?.let { m -> cands += C(DialItem(DialItem.MIX, m.id, m.name, "Mix", m.tracks.firstOrNull()), 2.5) }

        val caps = mapOf(DialItem.SONG to 3, DialItem.ARTIST to 2, DialItem.PLAYLIST to 2, DialItem.MIX to 1)
        val count = HashMap<String, Int>()
        out.forEach { count[it.kind] = (count[it.kind] ?: 0) + 1 }
        for (c in cands.sortedByDescending { it.score }) {
            if (out.size >= DIAL_SLOTS) break
            if (has(c.item.key)) continue
            val n = count[c.item.kind] ?: 0
            if (n >= (caps[c.item.kind] ?: 2)) continue
            out += c.item
            count[c.item.kind] = n + 1
        }
        // New listeners: the singers you picked, then the charts.
        if (out.size < DIAL_SLOTS) {
            input.pickedArtists.forEach { a ->
                if (out.size >= DIAL_SLOTS) return@forEach
                val cover = input.artistSongs[a]?.firstOrNull()
                if (!has("${DialItem.ARTIST}:$a") && cover != null) out += DialItem(DialItem.ARTIST, a, a, "Artist", cover)
            }
            input.charts.filter { !TasteSignals.isHidden(it, hidden, nowMs) }.forEach { t ->
                if (out.size >= DIAL_SLOTS) return@forEach
                if (!has("${DialItem.SONG}:${t.videoId}")) out += DialItem(DialItem.SONG, t.videoId, t.title, t.artist, t)
            }
        }
        return out.take(DIAL_SLOTS)
    }

    // ---- Shelves --------------------------------------------------------------------------------

    /** Songs you play a lot at this kind of moment, not in the last three hours. */
    private fun familiarForNow(events: List<PlayEvent>, now: ZonedDateTime, hidden: Map<String, Long>): List<Track> {
        val nowMs = now.toInstant().toEpochMilli()
        val score = HashMap<String, Pair<Track, Double>>()
        val lastAt = HashMap<String, Long>()
        for ((e, g) in TasteSignals.graded(events)) {
            val id = e.track.videoId
            lastAt[id] = maxOf(lastAt[id] ?: 0L, e.at)
            if (g <= 0) { score[id] = e.track to ((score[id]?.second ?: 0.0) + g); continue }
            val w = Habits.weight(Instant.ofEpochMilli(e.at).atZone(now.zone), now)
            score[id] = e.track to ((score[id]?.second ?: 0.0) + g * (0.35 + w))
        }
        return score.entries.filter { (id, v) -> v.second > 0.6 && nowMs - (lastAt[id] ?: 0L) > 3 * 3_600_000L }
            .filter { !TasteSignals.isHidden(it.value.first, hidden, nowMs) }
            .sortedByDescending { it.value.second }.map { it.value.first }.distinctSongs()
    }

    private fun dayPart(now: ZonedDateTime): Pair<String, String> {
        val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return when (now.hour) {
            in 5..11 -> "$day morning" to "IN THE MORNING"
            in 12..16 -> "$day afternoon" to "IN THE AFTERNOON"
            in 17..20 -> "$day evening" to "IN THE EVENING"
            21 -> "$day night" to "AT NIGHT"
            else -> "Late night" to "LATE AT NIGHT"
        }
    }

    /** "Late night Sufi", "Monday morning Punjabi": what you play at this time, and more like it. */
    private fun moment(events: List<PlayEvent>, now: ZonedDateTime, hidden: Map<String, Long>, newPool: List<Track>, profile: Map<String, Double>): HomeShelf? {
        val picks = Habits.picks(events, now, limit = 20)
        val nowMs = now.toInstant().toEpochMilli()
        val known = picks.forThisMoment.filter { !TasteSignals.isHidden(it, hidden, nowMs) }
        if (known.size < 4) return null
        val feats = HashMap<String, Double>()
        for ((e, g) in TasteSignals.graded(events)) {
            if (g <= 0) continue
            val w = Habits.weight(Instant.ofEpochMilli(e.at).atZone(now.zone), now) * g
            SongFeatures.of(e.track).forEach { f -> if (f.startsWith("mood:") || f.startsWith("lang:")) feats[f] = (feats[f] ?: 0.0) + w }
        }
        val mood = feats.filterKeys { it.startsWith("mood:") }.maxByOrNull { it.value }
        val lang = feats.filterKeys { it.startsWith("lang:") }.maxByOrNull { it.value }
        val useMood = mood != null && (lang == null || mood.value >= 0.3 * lang.value)
        val label = if (useMood) Corners.moodName(mood!!.key.removePrefix("mood:")) else lang?.key?.removePrefix("lang:")
        val (part, whenText) = dayPart(now)
        val title = if (label != null) "$part $label" else "$part mix"
        val caption = if (label != null) "BECAUSE YOU PLAY ${label.uppercase()} $whenText" else "WHAT YOU PLAY $whenText"
        val key = if (useMood) mood!!.key else lang?.key
        val more = newPool.filter { key == null || key in SongFeatures.of(it) }.sortedByDescending { t ->
            val f = SongFeatures.of(t); f.sumOf { profile[it] ?: 0.0 }
        }
        val tracks = blend(known, more, 0.45, 25, emptyList(), 0.0)
        return HomeShelf("moment", HomeShelf.Kind.CAROUSEL, title, caption, tracks)
    }

    private fun forgotten(events: List<PlayEvent>, now: ZonedDateTime, hidden: Map<String, Long>): HomeShelf? {
        val nowMs = now.toInstant().toEpochMilli()
        val groups = events.filter { !it.skipped }.groupBy { it.track.videoId }
            .filter { (_, l) -> l.size >= 3 && l.maxOf { it.at } < nowMs - 30 * DAY && l.minOf { it.at } < nowMs - 60 * DAY }
            .filter { (_, l) -> !TasteSignals.isHidden(l.first().track, hidden, nowMs) }
            .entries.sortedByDescending { it.value.size }.take(20)
        if (groups.size < 3) return null
        val months = groups.flatMap { it.value }.groupingBy { Instant.ofEpochMilli(it.at).atZone(now.zone).month }.eachCount()
        val month = months.maxByOrNull { it.value }?.key?.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val tracks = groups.map { it.value.last().track }
        val notes = groups.associate { (id, l) -> id to "${l.last().track.artist} · ${l.size} plays" }
        return HomeShelf("forgotten", HomeShelf.Kind.LIST, "Forgotten favourites", if (month != null) "YOU LOVED THESE IN ${month.uppercase()}" else "YOU LOVED THESE", tracks, notes = notes)
    }

    // ---- Mixing ---------------------------------------------------------------------------------

    /**
     * [count] songs: [newShare] of them from [new] and the rest from [known], spread through the
     * list; [exploreShare] of the places go to [explore] (something outside your usual). At most
     * two per singer near the top, no song twice.
     */
    fun blend(known: List<Track>, new: List<Track>, newShare: Double, count: Int, explore: List<Track>, exploreShare: Double): List<Track> {
        // Places for exploring first, then new and familiar share the rest; one kind running
        // short lets the other fill in, and exploring takes whatever is still left.
        val wantExplore = minOf(explore.size, (count * exploreShare).roundToInt())
        val room = count - wantExplore
        var nNew = minOf(new.size, (room * newShare).roundToInt())
        val nKnown = minOf(known.size, room - nNew)
        nNew = minOf(new.size, room - nKnown)
        val seen = HashSet<String>()
        fun keyOf(t: Track) = TrackText.songKey(t.title).ifBlank { t.videoId }
        fun take(list: List<Track>, n: Int): List<Track> {
            val out = ArrayList<Track>()
            for (t in list) {
                if (out.size >= n) break
                if (t.videoId in seen || keyOf(t) in seen) continue
                out += t; seen += t.videoId; seen += keyOf(t)
            }
            return out
        }
        val k = take(known, nKnown)
        val n = take(capPerArtist(new, 2), nNew)
        val x = take(explore, (count - k.size - n.size).coerceAtLeast(0))
        // Spread evenly: each kind's songs at regular places through the list.
        val placed = listOf(k, n, x).filter { it.isNotEmpty() }.flatMap { p -> p.mapIndexed { i, t -> (i + 0.5) / p.size to t } }
        return capPerArtist(placed.sortedBy { it.first }.map { it.second }, 2).take(count)
    }

    /** The same order all day, a new one tomorrow. */
    fun dailyShuffle(list: List<Track>, key: String): List<Track> = list.shuffled(java.util.Random(key.hashCode().toLong()))

    private fun roundRobin(lists: List<List<Track>>): List<Track> {
        val out = ArrayList<Track>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) lists.forEach { l -> l.getOrNull(i)?.let { out += it } }
        return out.distinctSongs()
    }

    fun capPerArtist(list: List<Track>, cap: Int): List<Track> {
        val count = HashMap<String, Int>()
        val kept = ArrayList<Track>()
        val later = ArrayList<Track>()
        for (t in list) {
            val a = Habits.primaryArtist(t.artist)?.lowercase() ?: ""
            val n = count[a] ?: 0
            if (a.isEmpty() || n < cap) { kept += t; count[a] = n + 1 } else later += t
        }
        return kept + later
    }

    /**
     * No song on two shelves: going down the page, a song already in sight on a shelf above is
     * taken off the shelves below (shelves that end up too short go). Mixes and Fresh finds are
     * cards, so they don't take songs.
     */
    fun dedupe(shelves: List<HomeShelf>, inSight: Int = 12): List<HomeShelf> {
        val seen = HashSet<String>()
        fun key(t: Track) = TrackText.songKey(t.title).ifBlank { t.videoId }
        return shelves.mapNotNull { s ->
            when (s.kind) {
                HomeShelf.Kind.MIXES, HomeShelf.Kind.FRESH -> s
                HomeShelf.Kind.FRIENDS -> s.also { it.friends.forEach { f -> seen += key(f.track) } }
                else -> {
                    val kept = s.tracks.filter { key(it) !in seen }
                    if (kept.size < 4) null else s.copy(tracks = kept).also { kept.take(inSight).forEach { seen += key(it) } }
                }
            }
        }
    }
}

/** How often each shelf has been shown and played from, per time of day. */
@Serializable
data class ShelfCount(val shown: Double = 0.0, val played: Double = 0.0)

@Serializable
data class ShelfStats(val byBucket: Map<String, Map<String, ShelfCount>> = emptyMap())

/**
 * Orders Home's shelves for you, like Spotify's BaRT: each shelf's chance that you play from it
 * at this time of day (morning, afternoon, evening, night), starting from the default order and
 * learning from what you actually play (past 30 seconds) after seeing it. Shelves seen less get
 * a small bonus so they keep getting a fair try (explore), and old counts fade, so the order
 * follows you when your habits change.
 */
object ShelfBandit {
    private const val PRIOR_WEIGHT = 6.0
    private const val FADE = 0.97
    private const val EXPLORE = 0.12

    fun bucket(hour: Int): String = when (hour) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..20 -> "evening"
        else -> "night"
    }

    /** Home was opened at [bucket] and these shelves came into view. */
    fun shown(stats: ShelfStats, bucket: String, ids: Collection<String>): ShelfStats {
        if (ids.isEmpty()) return stats
        // Each shelf's own history fades a little every time it's shown again.
        val b = stats.byBucket[bucket].orEmpty().toMutableMap()
        ids.forEach { id -> val c = b[id] ?: ShelfCount(); b[id] = ShelfCount(c.shown * FADE + 1, c.played * FADE) }
        return stats.copy(byBucket = stats.byBucket + (bucket to b))
    }

    /** You played a song from shelf [id] past 30 seconds. */
    fun played(stats: ShelfStats, bucket: String, id: String): ShelfStats {
        val b = stats.byBucket[bucket].orEmpty().toMutableMap()
        val c = b[id] ?: ShelfCount(shown = 1.0)
        b[id] = c.copy(played = minOf(c.played + 1, c.shown.coerceAtLeast(1.0)))
        return stats.copy(byBucket = stats.byBucket + (bucket to b))
    }

    /** [ids] in the default order; returns them in the order to show at [bucket]. */
    fun order(ids: List<String>, stats: ShelfStats, bucket: String): List<String> {
        val here = stats.byBucket[bucket].orEmpty()
        val total = here.values.sumOf { it.shown }
        fun elsewhere(id: String) = stats.byBucket.filterKeys { it != bucket }.values.mapNotNull { it[id] }
        return ids.mapIndexed { i, id ->
            val prior = 0.05 + 0.6 * Math.pow(0.9, i.toDouble())
            val c = here[id] ?: ShelfCount()
            val o = elsewhere(id)
            val shown = c.shown + 0.3 * o.sumOf { it.shown }
            val played = c.played + 0.3 * o.sumOf { it.played }
            val mean = (played + PRIOR_WEIGHT * prior) / (shown + PRIOR_WEIGHT)
            val bonus = EXPLORE * sqrt(ln(1 + total) / (1 + c.shown))
            Triple(id, mean + bonus, i)
        }.sortedWith(compareByDescending<Triple<String, Double, Int>> { it.second }.thenBy { it.third }).map { it.first }
    }
}
