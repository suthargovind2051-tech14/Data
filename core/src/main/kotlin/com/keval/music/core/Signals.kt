package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlin.math.pow

/** Something you did with a song besides listening; it says more about your taste than a play. */
@Serializable
data class TasteAction(val track: Track, val kind: String, val at: Long) {
    companion object {
        const val LIKE = "like"
        const val PLAYLIST = "playlist"
        const val DOWNLOAD = "download"
        const val SHARE = "share"
    }
}

/**
 * How much each thing you do says about your taste (graded, the way Spotify reads listening):
 *
 * | What happened                         | Weight |
 * |---------------------------------------|--------|
 * | Skipped in the first 30 s             | -1.0   |
 * | Skipped after 30 s, before half       | -0.3   |
 * | Heard for a while (stopped, not skipped) | +0.3 |
 * | Heard more than half                  | +0.6   |
 * | Heard to the end                      | +1.0   |
 * | Played again the same day             | +1.4   |
 * | Searched for and played               | +1.2   |
 * | Shared                                | +1.5   |
 * | Added to a playlist or downloaded     | +1.8   |
 * | Liked                                 | +2.0   |
 *
 * Listening as a guest in someone's Jam counts for little (x0.3) and never as a skip. "Not
 * interested" hides a song, a singer or a kind of song for [HIDE_DAYS] days.
 */
object TasteSignals {
    const val HIDE_DAYS = 90
    /** [PlayEvent.src] for songs played from a search. */
    const val SEARCH = "search"
    /** [PlayEvent.src] for songs heard as a guest in someone's Jam. */
    const val JAM = "jam"
    private const val DAY = 86_400_000L
    /** India time, for "the same day". */
    private const val IST_MS = 19_800_000L

    fun grade(e: PlayEvent, replay: Boolean = false): Double {
        val jam = e.src == JAM
        if (e.skipped) return if (jam) 0.0 else -1.0
        val dur = e.track.durationSec.takeIf { it > 0 } ?: 240
        val heard = e.secs.toDouble() / dur
        var g = when {
            heard >= 0.9 -> 1.0
            heard >= 0.5 -> 0.6
            e.movedOn -> -0.3
            else -> 0.3
        }
        if (g > 0) {
            if (replay) g = maxOf(g, 1.4)
            if (e.src.startsWith(SEARCH)) g = maxOf(g, 1.2)
        }
        return if (jam) (g * 0.3).coerceAtLeast(0.0) else g
    }

    fun actionWeight(kind: String): Double = when (kind) {
        TasteAction.LIKE -> 2.0
        TasteAction.PLAYLIST, TasteAction.DOWNLOAD -> 1.8
        TasteAction.SHARE -> 1.5
        else -> 0.0
    }

    /** Every event with its grade ("played again the same day" worked out), in order. */
    fun graded(events: List<PlayEvent>): List<Pair<PlayEvent, Double>> {
        val seen = HashSet<String>()
        return events.sortedBy { it.at }.map { e ->
            val replay = !e.skipped && !seen.add(e.track.videoId + "|" + (e.at + IST_MS) / DAY)
            e to grade(e, replay)
        }
    }

    /** Fades with age: half as much every [halfLifeDays]. */
    fun recency(at: Long, now: Long, halfLifeDays: Double = 21.0): Double =
        0.5.pow((now - at).coerceAtLeast(0) / DAY.toDouble() / halfLifeDays)

    // ---- Not interested ----------------------------------------------------------------------

    fun songKey(t: Track) = "song:${t.videoId}"
    fun artistKey(name: String) = "artist:${name.trim().lowercase()}"
    fun featureKey(feature: String) = "feat:$feature"

    /** What's hidden now (each key until its time). */
    fun active(hidden: Map<String, Long>, now: Long): Map<String, Long> = hidden.filterValues { it > now }

    /** Hidden for [now]: the song, its singer, or (with [features]) a kind of song you turned off. */
    fun isHidden(t: Track, hidden: Map<String, Long>, now: Long, features: Boolean = true): Boolean {
        if (hidden.isEmpty()) return false
        fun on(key: String) = (hidden[key] ?: 0L) > now
        if (on(songKey(t))) return true
        val artist = Habits.primaryArtist(t.artist)
        if (artist != null && on(artistKey(artist))) return true
        if (features && hidden.keys.any { it.startsWith("feat:") }) {
            if (SongFeatures.of(t).any { on(featureKey(it)) }) return true
        }
        return false
    }

    /**
     * Share of new songs you skip in the first seconds (0..1): someone who skips most new
     * things gets fewer of them.
     */
    fun newSkipRate(events: List<PlayEvent>): Double {
        val firsts = events.sortedBy { it.at }.distinctBy { it.track.videoId }
        if (firsts.size < 8) return 0.0
        return firsts.count { it.skipped }.toDouble() / firsts.size
    }
}

/**
 * A corner of your taste: songs that go together by language and mood, like "Arijit Romance",
 * "Punjabi Party" or "Lo-fi Chill". Mixes are made one per corner, in proportion to how much you
 * play each.
 */
@Serializable
data class TasteCorner(
    val id: String,
    val name: String,
    val lang: String? = null,
    val mood: String? = null,
    /** Its singers, most played first. */
    val artists: List<String> = emptyList(),
    /** How much of your listening it is (0..1). */
    val share: Double = 0.0,
    /** Your songs in it, most played first. */
    val songs: List<Track> = emptyList(),
) {
    /** Does [t] belong in this corner? */
    fun matches(t: Track, feats: Set<String> = SongFeatures.of(t)): Boolean {
        val artist = Habits.primaryArtist(t.artist)?.lowercase()
        if (artist != null && artists.take(5).any { it.lowercase() == artist }) return true
        val songLang = Corners.langOf(feats)
        // Another language: not this corner. A song whose language isn't known can still fit by mood.
        if (lang != null && songLang != null && songLang != lang) return false
        if (mood == null) return lang != null && songLang == lang
        return "mood:$mood" in feats || (mood == "chill" && "ver:slowed" in feats)
    }
}

object Corners {
    /** Most telling first: a Sufi song that's also romantic belongs with Sufi. */
    private val MOOD_ORDER = listOf("devotional", "sufi", "rap", "festive", "party", "motivation", "sad", "romantic", "retro", "chill")
    private val MOOD_NAMES = mapOf(
        "romantic" to "Romance", "sad" to "Heartbreak", "party" to "Party", "chill" to "Chill",
        "devotional" to "Devotional", "sufi" to "Sufi", "rap" to "Rap", "retro" to "Retro",
        "festive" to "Festive", "motivation" to "Workout",
    )

    fun moodName(mood: String?): String? = mood?.let { MOOD_NAMES[it] }

    /** The mood a song is filed under (or null). */
    fun moodOf(feats: Set<String>): String? =
        MOOD_ORDER.firstOrNull { "mood:$it" in feats } ?: if ("ver:slowed" in feats) "chill" else null

    fun langOf(feats: Set<String>): String? = feats.firstOrNull { it.startsWith("lang:") }?.removePrefix("lang:")

    /** "Arijit Singh" is "Arijit"; short first words ("AP Dhillon") keep the whole name. */
    private fun shortName(artist: String): String {
        val words = artist.trim().split(Regex("\\s+"))
        return if (words.size >= 2 && words[0].length >= 4) words[0] else artist.trim()
    }

    private class Bucket(val lang: String?, val mood: String?) {
        var weight = 0.0
        val songs = LinkedHashMap<String, Pair<Track, Double>>()
        val artists = HashMap<String, Double>()
        fun add(t: Track, w: Double) {
            weight += w
            songs[t.videoId] = t to ((songs[t.videoId]?.second ?: 0.0) + w)
            Habits.primaryArtist(t.artist)?.let { artists[it] = (artists[it] ?: 0.0) + w }
        }
        fun merge(o: Bucket) { o.songs.values.forEach { (t, w) -> add(t, w) } }
    }

    /**
     * Your corners, biggest first (at most [max]): what you play, grouped by language and mood,
     * weighted by how much and how lately you played it. Small groups join the bigger group of
     * their language, so each corner has enough songs to make a mix.
     */
    fun of(
        events: List<PlayEvent>,
        now: Long,
        actions: List<TasteAction> = emptyList(),
        hidden: Map<String, Long> = emptyMap(),
        max: Int = 6,
    ): List<TasteCorner> {
        val perTrack = HashMap<String, Pair<Track, Double>>()
        for ((e, g) in TasteSignals.graded(events)) {
            val w = g * TasteSignals.recency(e.at, now, 30.0)
            perTrack[e.track.videoId] = e.track to ((perTrack[e.track.videoId]?.second ?: 0.0) + w)
        }
        for (a in actions) {
            val w = TasteSignals.actionWeight(a.kind) * TasteSignals.recency(a.at, now, 30.0) * 0.5
            perTrack[a.track.videoId] = a.track to ((perTrack[a.track.videoId]?.second ?: 0.0) + w)
        }
        val buckets = LinkedHashMap<String, Bucket>()
        for ((t, w) in perTrack.values) {
            if (w <= 0 || TasteSignals.isHidden(t, hidden, now)) continue
            val f = SongFeatures.of(t)
            val lang = langOf(f)
            val mood = moodOf(f)
            buckets.getOrPut("${lang ?: "-"}|${mood ?: "-"}") { Bucket(lang, mood) }.add(t, w)
        }
        val total = buckets.values.sumOf { it.weight }.takeIf { it > 0 } ?: return emptyList()
        // Small groups join their language's general group (or the general one).
        for (key in buckets.keys.toList()) {
            val b = buckets[key] ?: continue
            if (b.mood == null && b.lang == null) continue
            if (b.songs.size >= 4 && b.weight / total >= 0.06) continue
            val intoKey = if (b.mood != null) "${b.lang ?: "-"}|-" else "-|-"
            if (intoKey == key) continue
            buckets.remove(key)
            buckets.getOrPut(intoKey) { Bucket(if (b.mood != null) b.lang else null, null) }.merge(b)
        }
        val names = HashSet<String>()
        return buckets.values.filter { it.songs.size >= 4 }.sortedByDescending { it.weight }.take(max).map { b ->
            val artists = b.artists.entries.sortedByDescending { it.value }.map { it.key }
            val topShare = (b.artists.values.maxOrNull() ?: 0.0) / b.weight
            val lead = when {
                artists.isNotEmpty() && topShare >= 0.45 -> shortName(artists[0])
                b.lang != null -> b.lang
                else -> "Your"
            }
            var name = "$lead ${moodName(b.mood) ?: "Mix"}"
            if (!names.add(name)) { name = "${b.lang ?: "Your"} ${moodName(b.mood) ?: "Mix"}"; names.add(name) }
            TasteCorner(
                id = "${b.lang ?: "any"}-${b.mood ?: "any"}".lowercase(),
                name = name, lang = b.lang, mood = b.mood, artists = artists.take(8),
                share = b.weight / total,
                songs = b.songs.values.sortedByDescending { it.second }.map { it.first }.distinctSongs(),
            )
        }
    }
}
