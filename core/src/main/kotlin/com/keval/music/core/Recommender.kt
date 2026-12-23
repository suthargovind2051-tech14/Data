package com.keval.music.core

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What kind of song a track is, read from its title, artist and length: who sings it, which
 * language, the mood or style (romantic, sad, party, lo-fi, devotional, Sufi, rap, retro…), and
 * whether it's a remix / slowed / unplugged version.
 */
object SongFeatures {
    private val MOODS = mapOf(
        "romantic" to listOf("love", "ishq", "pyaar", "pyar", "mohabbat", "dil", "romantic", "jaan", "sanam", "tujhe", "tera", "tere", "humsafar", "kesariya"),
        "sad" to listOf("sad", "broken", "dard", "bewafa", "judaai", "alvida", "tanha", "rona", "aansu", "heartbreak", "yaad", "breakup"),
        "party" to listOf("party", "dance", "club", "dj", "nachle", "naach", "bhangra", "dhol", "thumka", "tamma", "item"),
        "chill" to listOf("lofi", "lo-fi", "chill", "slowed", "reverb", "acoustic", "unplugged", "mashup", "relax", "calm"),
        "devotional" to listOf("bhajan", "aarti", "mantra", "shiv", "shiva", "krishna", "ganesh", "ganpati", "hanuman", "ram", "durga", "mata", "devotional", "bhakti", "chalisa", "gurbani", "shabad"),
        "sufi" to listOf("sufi", "qawwali", "khwaja", "maula", "ali"),
        "rap" to listOf("rap", "hip hop", "hiphop", "drill", "freestyle", "cypher"),
        "retro" to listOf("old", "retro", "90s", "80s", "70s", "classic", "evergreen", "purane"),
        "festive" to listOf("garba", "navratri", "diwali", "holi", "wedding", "shaadi", "sangeet", "mehendi", "baraat"),
        "motivation" to listOf("motivation", "motivational", "workout", "gym", "power", "zinda", "jeet"),
    )
    private val VERSIONS = mapOf(
        "remix" to listOf("remix", "dj", "mix"),
        "slowed" to listOf("slowed", "reverb", "lofi", "lo-fi"),
        "unplugged" to listOf("unplugged", "acoustic", "cover", "reprise"),
        "live" to listOf("live", "concert"),
    )

    /** Feature keys, e.g. artist:arijit singh, lang:Hindi, mood:romantic, ver:slowed, len:mid. */
    fun of(t: Track): Set<String> {
        val out = HashSet<String>()
        val text = " " + (t.title + " " + t.artist).lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ") + " "
        Habits.primaryArtist(t.artist)?.lowercase()?.let { out += "artist:$it" }
        t.artist.split(",", "&", " x ", " feat", " ft.").map { it.trim().lowercase() }.filter { it.isNotBlank() }.drop(1).forEach { out += "artist:$it" }
        (PersonalCatalog.languageOf(t.artist)
            ?: PersonalCatalog.LANGUAGES.firstOrNull { l -> text.contains(" ${l.lowercase()} ") })?.let { out += "lang:$it" }
        MOODS.forEach { (mood, words) -> if (words.any { w -> text.contains(" $w ") }) out += "mood:$mood" }
        VERSIONS.forEach { (v, words) -> if (words.any { w -> text.contains(" $w ") }) out += "ver:$v" }
        out += when {
            t.durationSec <= 0 -> "len:unknown"
            t.durationSec < 180 -> "len:short"
            t.durationSec <= 330 -> "len:mid"
            else -> "len:long"
        }
        if (!t.isYouTube) out += "src:indie"
        return out
    }
}

/** A suggested song and why it was picked. */
data class Recommendation(val track: Track, val score: Double, val reason: String)

data class Recommendations(
    /** The best new songs for you overall. */
    val forYou: List<Recommendation>,
    /** "Because you listened to X": a favourite and songs like it. */
    val becauseOf: List<Pair<Track, List<Track>>>,
    /** Artists that keep turning up next to your favourites, but you don't play yet. */
    val similarArtists: List<String>,
    /** Your tastes, as [TasteSpectrum] found them (strongest first); empty until there's enough listening. */
    val tastes: List<TasteSpectrum.Direction> = emptyList(),
    /** The model behind [tastes], for ranking elsewhere (the radio, the session mix). */
    val spectrum: TasteSpectrum.Model? = null,
)

/**
 * Suggests songs by what kind of music you listen to, not only what you replay.
 *
 * 1. **Taste profile**: every listen adds the song's features (singer, language, mood, style,
 *    length), weighted by how recent it was and how much of it you heard. Skips subtract.
 * 2. **Seeds**: the songs that best represent you lately (played a lot, played fully, recently).
 * 3. **Candidates**: songs YouTube plays next after your seeds ("related"), and songs by your
 *    top singers, that you haven't heard lately.
 * 4. **Score** = how many of your seeds lead to the song (stronger seeds count more)
 *    + how well its features match your profile + how much you like its singer + a bonus for
 *    something new. Songs from singers you keep skipping sink.
 * 5. **Variety**: at most two songs per singer near the top, one upload per song.
 *
 * Like the big music apps, it also uses:
 * - **Your account elsewhere**: songs you liked or played on YouTube Music count toward your
 *   taste (lightly), and are the first seeds for someone new here; YouTube Music's own picks for
 *   you join the candidates with a head start.
 * - **The time of day**: songs like the ones you play around this hour rise a little.
 * - **What you pass over**: a song shown on Home again and again without being played sinks, so
 *   Home doesn't keep offering the same songs; a singer you skipped three times this week rests.
 *
 * Then [TasteSpectrum] (from 1.3): your listening split into a few tastes and noise, the MUSIC way;
 * each song's fit to your tastes counts in its score, what you skip sinks, and the list takes turns
 * across your tastes with a near-taste discovery now and then.
 */
object Recommender {
    private const val HALF_LIFE_DAYS = 21.0
    private const val DAY = 86_400_000L
    /** How much a song liked or played on YouTube Music says, next to a full listen here (1). */
    private const val ELSEWHERE = 0.35
    private const val ELSEWHERE_SEED = 0.5
    private const val CONTEXT_SHARE = 0.25

    private fun recency(at: Long, now: Long): Double = 0.5.pow((now - at).coerceAtLeast(0) / DAY / HALF_LIFE_DAYS)

    /** How much each event says about your taste ([TasteSignals]' grades), fading with age. */
    private fun signals(events: List<PlayEvent>, now: Long): List<Pair<PlayEvent, Double>> =
        TasteSignals.graded(events).map { (e, g) -> e to g * recency(e.at, now) }

    /**
     * Your taste as feature weights, -1..1: listens (graded), likes, playlist adds, downloads
     * and shares, fading with age; singers and kinds of song you said no to are at -1.
     */
    fun profile(
        events: List<PlayEvent>,
        now: Long,
        actions: List<TasteAction> = emptyList(),
        hidden: Map<String, Long> = emptyMap(),
        /** Songs you liked or played on YouTube Music, newest first. */
        elsewhere: List<Track> = emptyList(),
    ): Map<String, Double> {
        val w = HashMap<String, Double>()
        for ((e, s) in signals(events, now)) {
            for (f in SongFeatures.of(e.track)) w[f] = (w[f] ?: 0.0) + s
        }
        for (a in actions) {
            val s = TasteSignals.actionWeight(a.kind) * recency(a.at, now)
            for (f in SongFeatures.of(a.track)) w[f] = (w[f] ?: 0.0) + s
        }
        elsewhere.forEachIndexed { i, t ->
            val s = ELSEWHERE * 0.98.pow(i)
            for (f in SongFeatures.of(t)) w[f] = (w[f] ?: 0.0) + s
        }
        // Squash so a few heavy favourites don't drown everything else, then scale to -1..1.
        val squashed = w.mapValues { (_, v) -> if (v >= 0) ln(1 + v) else -ln(1 - v) }
        val top = squashed.values.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0 }
        val scaled = if (top == null) squashed.toMutableMap() else squashed.mapValues { it.value / top }.toMutableMap()
        for ((key, until) in hidden) {
            if (until <= now) continue
            when {
                key.startsWith("artist:") -> scaled[key] = -1.0
                key.startsWith("feat:") -> scaled[key.removePrefix("feat:")] = -1.0
            }
        }
        return scaled
    }

    /**
     * Songs that represent you best right now, strongest first. Songs from YouTube Music
     * ([elsewhere]) are light: they lead for someone new here and step back as you listen.
     */
    fun seeds(events: List<PlayEvent>, now: Long, limit: Int = 8, elsewhere: List<Track> = emptyList()): List<Pair<Track, Double>> {
        val byTrack = HashMap<String, Pair<Track, Double>>()
        for ((e, s) in signals(events, now)) {
            val id = e.track.videoId
            byTrack[id] = e.track to ((byTrack[id]?.second ?: 0.0) + s)
        }
        val skipped = events.filter { it.skipped }.map { it.track.videoId }.toSet()
        elsewhere.filter { it.videoId !in skipped }.take(40).forEachIndexed { i, t ->
            byTrack[t.videoId] = (byTrack[t.videoId]?.first ?: t) to ((byTrack[t.videoId]?.second ?: 0.0) + ELSEWHERE_SEED * 0.94.pow(i))
        }
        return byTrack.values.filter { it.second > 0 }.sortedByDescending { it.second }
            .distinctBy { TrackText.songKey(it.first.title).ifBlank { it.first.videoId } }
            // No more than two seeds per singer, so one artist doesn't steer everything.
            .let { capPerArtist(it, 2) { p -> p.first } }
            .take(limit)
    }

    /** Your favourite singers, strongest first (with YouTube Music's, lightly). */
    fun topArtists(events: List<PlayEvent>, now: Long, limit: Int = 5, elsewhere: List<Track> = emptyList()): List<String> {
        val w = HashMap<String, Double>()
        for ((e, s) in signals(events, now)) Habits.primaryArtist(e.track.artist)?.let { a -> w[a] = (w[a] ?: 0.0) + s }
        elsewhere.forEachIndexed { i, t -> Habits.primaryArtist(t.artist)?.let { a -> w[a] = (w[a] ?: 0.0) + ELSEWHERE * 0.98.pow(i) } }
        return w.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key }.take(limit)
    }

    fun recommend(
        events: List<PlayEvent>,
        related: Map<String, List<Track>>,
        artistSongs: Map<String, List<Track>>,
        now: Long,
        limit: Int = 40,
        actions: List<TasteAction> = emptyList(),
        hidden: Map<String, Long> = emptyMap(),
        /** Songs you liked or played on YouTube Music, newest first. */
        elsewhere: List<Track> = emptyList(),
        /** YouTube Music's own picks for you (its Home), best first. */
        picks: List<Track> = emptyList(),
        /** Times each song (video id) was offered on Home lately without being played. */
        shown: Map<String, Int> = emptyMap(),
        /** Your time zone: songs like the ones you play around this hour rise a little. */
        zone: java.time.ZoneId? = null,
    ): Recommendations {
        val profile = profile(events, now, actions, hidden, elsewhere)
        val context = if (zone != null) contextProfile(events, now, zone) else emptyMap()
        val seeds = seeds(events, now, elsewhere = elsewhere)
        val seedWeight = seeds.associate { it.first.videoId to it.second }
        val maxSeed = seeds.maxOfOrNull { it.second } ?: 1.0

        // Heard in the last 3 days, or skipped twice: not suggested.
        val recent = events.filter { !it.skipped && now - it.at < 3 * DAY }.map { it.track.videoId }.toSet()
        val skippedTwice = events.filter { it.skipped }.groupingBy { it.track.videoId }.eachCount().filter { it.value >= 2 }.keys
        val everHeard = events.filter { !it.skipped }.map { it.track.videoId }.toSet()
        val heardKeys = events.filter { !it.skipped && now - it.at < 3 * DAY }.map { TrackText.songKey(it.track.title) }.filter { it.isNotBlank() }.toSet()

        val graph = HashMap<String, Double>()
        val leadsFrom = HashMap<String, Track>()
        val bestLead = HashMap<String, Double>()
        val tracks = HashMap<String, Track>()
        for ((seedId, list) in related) {
            val sw = (seedWeight[seedId] ?: continue) / maxSeed
            list.forEachIndexed { rank, t ->
                tracks.putIfAbsent(t.videoId, t)
                val add = sw / (1 + rank * 0.15)
                graph[t.videoId] = (graph[t.videoId] ?: 0.0) + add
                // Remember the seed that leads to it most strongly, for "Because you listened to…".
                if (add > (bestLead[t.videoId] ?: 0.0)) {
                    bestLead[t.videoId] = add
                    seeds.firstOrNull { it.first.videoId == seedId }?.let { leadsFrom[t.videoId] = it.first }
                }
            }
        }
        val fromArtist = HashMap<String, String>()
        for ((artist, list) in artistSongs) list.forEach { t -> tracks.putIfAbsent(t.videoId, t); fromArtist.putIfAbsent(t.videoId, artist) }
        // YouTube Music's picks for you: a head start that fades down its list.
        val prior = HashMap<String, Double>()
        picks.distinctBy { it.videoId }.forEachIndexed { i, t -> tracks.putIfAbsent(t.videoId, t); prior[t.videoId] = 0.55 / (1 + i * 0.04) }
        val maxGraph = graph.values.maxOrNull() ?: 1.0
        // A singer skipped three times or more this week rests for now.
        val weekSkips = events.filter { it.skipped && now - it.at < 7 * DAY }
            .mapNotNull { Habits.primaryArtist(it.track.artist)?.lowercase() }.groupingBy { it }.eachCount()

        val scored = tracks.values
            .filter { it.videoId !in recent && it.videoId !in skippedTwice && it.videoId !in seedWeight }
            .filter { !TasteSignals.isHidden(it, hidden, now) }
            .filter { TrackText.songKey(it.title).let { k -> k.isBlank() || k !in heardKeys } }
            .map { t ->
                val feats = SongFeatures.of(t)
                val norm = sqrt(feats.size.toDouble().coerceAtLeast(1.0))
                val general = feats.sumOf { profile[it] ?: 0.0 } / norm
                val featureMatch = if (context.isEmpty()) general else (1 - CONTEXT_SHARE) * general + CONTEXT_SHARE * feats.sumOf { context[it] ?: 0.0 } / norm
                val artist = Habits.primaryArtist(t.artist)?.lowercase()
                val artistLike = artist?.let { profile["artist:$it"] } ?: 0.0
                val g = (graph[t.videoId] ?: 0.0) / maxGraph
                val novelty = if (t.videoId !in everHeard) 0.25 else 0.0
                val base = 1.0 * g + 0.6 * featureMatch + 0.4 * artistLike + novelty + (prior[t.videoId] ?: 0.0)
                // Passed over on Home again and again: sinks a little each time (up to five).
                val passedOver = 0.88.pow((shown[t.videoId] ?: 0).coerceAtMost(5))
                val resting = if ((weekSkips[artist] ?: 0) >= 3) 0.7 else 1.0
                val score = (if (base >= 0) base * passedOver * resting else base)
                val reason = leadsFrom[t.videoId]?.let { "Because you listened to ${it.title}" }
                    ?: fromArtist[t.videoId]?.let { "More from $it" }
                    ?: if (t.videoId in prior) "Picked for you on YouTube Music" else TasteSpectrum.GENERIC
                Recommendation(t, score, reason)
            }
            .sortedByDescending { it.score }

        val unique = scored.distinctBy { TrackText.songKey(it.track.title).ifBlank { it.track.videoId } }
        // Taste Spectrum: your tastes found the MUSIC way, then the list dealt across them.
        val spectrum = TasteSpectrum.build(events, now, actions, elsewhere)
        val forYou = TasteSpectrum.arrange(unique, spectrum, limit, perArtist = 2)

        // "Because you listened to …": the two strongest seeds that YouTube gave songs for.
        val because = seeds.mapNotNull { (seed, _) ->
            val list = related[seed.videoId].orEmpty()
                .filter { it.videoId !in recent && it.videoId !in skippedTwice && it.videoId != seed.videoId }
                .filter { !TasteSignals.isHidden(it, hidden, now) }
                .distinctSongs()
            if (list.size >= 4) seed to capPerArtist(list, 3) { it }.take(15) else null
        }.take(2)

        // Singers who keep appearing next to your favourites but you don't play yet.
        val yours = topArtists(events, now, 20).map { it.lowercase() }.toSet()
        val similar = related.values.flatten().mapNotNull { Habits.primaryArtist(it.artist) }
            .filter { it.lowercase() !in yours && it.length in 2..40 }
            .groupingBy { it }.eachCount().entries
            .filter { it.value >= 2 }.sortedByDescending { it.value }.map { it.key }.take(10)

        return Recommendations(forYou, because, similar, spectrum?.directions.orEmpty(), spectrum)
    }

    /**
     * Your taste around this hour (within two hours either side, the last 60 days), -1..1: what
     * you play in the morning isn't what you play at night.
     */
    fun contextProfile(events: List<PlayEvent>, now: Long, zone: java.time.ZoneId): Map<String, Double> {
        val hour = java.time.Instant.ofEpochMilli(now).atZone(zone).hour
        val w = HashMap<String, Double>()
        for ((e, s) in signals(events.filter { now - it.at < 60 * DAY }, now)) {
            val h = java.time.Instant.ofEpochMilli(e.at).atZone(zone).hour
            val apart = kotlin.math.abs(h - hour).let { minOf(it, 24 - it) }
            if (apart > 2) continue
            for (f in SongFeatures.of(e.track)) w[f] = (w[f] ?: 0.0) + s
        }
        val squashed = w.mapValues { (_, v) -> if (v >= 0) ln(1 + v) else -ln(1 - v) }
        val top = squashed.values.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0 } ?: return emptyMap()
        return squashed.mapValues { it.value / top }
    }

    private fun <T> capPerArtist(list: List<T>, cap: Int, track: (T) -> Track): List<T> {
        val count = HashMap<String, Int>()
        val kept = ArrayList<T>()
        val later = ArrayList<T>()
        for (x in list) {
            val a = Habits.primaryArtist(track(x).artist)?.lowercase() ?: ""
            val n = count[a] ?: 0
            if (a.isEmpty() || n < cap) { kept += x; count[a] = n + 1 } else later += x
        }
        return kept + later
    }
}
