package com.keval.music.core

import kotlin.math.pow
import kotlin.math.sqrt

/** How a song went in this listening session. */
data class SessionSignal(val track: Track, val at: Long, val kind: Kind) {
    enum class Kind(val weight: Double) {
        /** Still playing, heard for a while. */
        PLAYING(0.6),
        /** Heard most of it (or to the end). */
        FINISHED(1.0),
        /** Liked while it played. */
        LIKED(1.6),
        /** Played again in the same session. */
        REPEATED(1.3),
        /** Moved on within the first seconds. */
        SKIPPED(-1.2),
    }
}

/**
 * Recommendations that follow what you're listening to right now, updated after every song
 * (and while one plays), on top of your long-term taste ([Recommender.profile]).
 *
 * - **Session taste**: each signal adds the song's features (singer, language, mood, style,
 *   length) with its weight, fading with a [HALF_LIFE_MIN]-minute half-life, so the last few
 *   songs steer and an hour ago barely does. Skips push a style away straight away.
 * - **Candidates**: what YouTube plays after the current song (strongest), after the other
 *   songs you finished or liked this session, plus the long-term "for you" pool.
 * - **Score** = 1.2 × session match + 0.5 × long-term match + where it came from (the current
 *   song's "up next" counts most, by rank) − tiredness of a singer you've heard a lot in the
 *   last songs − a singer you skipped this session.
 * - **Variety**: picked one by one; a singer just picked costs more for the next picks.
 */
object LiveMix {
    const val HALF_LIFE_MIN = 40.0
    private const val MINUTE = 60_000L

    private fun fade(at: Long, now: Long): Double = 0.5.pow((now - at).coerceAtLeast(0) / MINUTE.toDouble() / HALF_LIFE_MIN)

    /** Feature weights of this session, scaled to -1..1. */
    fun sessionProfile(signals: List<SessionSignal>, now: Long): Map<String, Double> {
        val w = HashMap<String, Double>()
        for (s in signals) {
            val v = s.kind.weight * fade(s.at, now)
            for (f in SongFeatures.of(s.track)) w[f] = (w[f] ?: 0.0) + v
        }
        val top = w.values.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0 } ?: return w
        return w.mapValues { it.value / top }
    }

    /**
     * Ranks [candidates] for right now. [related] maps a session song's id to what YouTube plays
     * after it; [current] is what's playing. Songs in [exclude] (heard lately, queued) never show.
     */
    fun rank(
        signals: List<SessionSignal>,
        current: Track?,
        related: Map<String, List<Track>>,
        pool: List<Track>,
        longTerm: Map<String, Double>,
        exclude: Set<String>,
        now: Long,
        limit: Int = 24,
        /** Your tastes ([TasteSpectrum]): songs that fit them rise, songs like the ones you skip sink. */
        spectrum: TasteSpectrum.Model? = null,
    ): List<Recommendation> {
        val session = sessionProfile(signals, now)
        val skippedArtists = signals.filter { it.kind == SessionSignal.Kind.SKIPPED && now - it.at < 90 * MINUTE }
            .mapNotNull { Habits.primaryArtist(it.track.artist)?.lowercase() }.toSet()
        // How often each singer came up in the last eight songs.
        val recentArtists = signals.sortedByDescending { it.at }.take(8)
            .mapNotNull { Habits.primaryArtist(it.track.artist)?.lowercase() }
            .groupingBy { it }.eachCount()
        val excludeKeys = (signals.map { it.track } + listOfNotNull(current))
            .mapNotNull { TrackText.songKey(it.title).takeIf { k -> k.length >= 3 } }.toSet()

        // Where each candidate came from: the current song's radio counts most, by rank.
        val source = HashMap<String, Double>()
        val leadsFrom = HashMap<String, Track>()
        val tracks = LinkedHashMap<String, Track>()
        val seedWeight = HashMap<String, Double>()
        current?.let { seedWeight[it.videoId] = 1.0 }
        for (s in signals) {
            if (s.kind.weight <= 0) continue
            val w = 0.55 * s.kind.weight * fade(s.at, now)
            seedWeight[s.track.videoId] = maxOf(seedWeight[s.track.videoId] ?: 0.0, w.coerceAtMost(0.9))
        }
        val seedTrack = (signals.map { it.track } + listOfNotNull(current)).associateBy { it.videoId }
        for ((seedId, list) in related) {
            val sw = seedWeight[seedId] ?: continue
            list.forEachIndexed { i, t ->
                tracks.putIfAbsent(t.videoId, t)
                val add = sw / (1 + i * 0.12)
                if (add > (source[t.videoId] ?: 0.0)) seedTrack[seedId]?.let { leadsFrom[t.videoId] = it }
                source[t.videoId] = (source[t.videoId] ?: 0.0) + add
            }
        }
        pool.forEach { tracks.putIfAbsent(it.videoId, it) }
        val maxSource = source.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0

        data class Scored(val t: Track, val base: Double, val artist: String, val reason: String)
        val scored = tracks.values
            .filter { it.videoId !in exclude && it.videoId != current?.videoId }
            .filter { TrackText.songKey(it.title).let { k -> k.length < 3 || k !in excludeKeys } }
            .filter { it.durationSec == 0L || it.durationSec in 60..900 }
            .map { t ->
                val feats = SongFeatures.of(t)
                val norm = sqrt(feats.size.toDouble().coerceAtLeast(1.0))
                val sessionMatch = feats.sumOf { session[it] ?: 0.0 } / norm
                val longMatch = feats.sumOf { longTerm[it] ?: 0.0 } / norm
                val artist = Habits.primaryArtist(t.artist)?.lowercase().orEmpty()
                val tired = (recentArtists[artist] ?: 0).let { if (it >= 3) 0.25 * (it - 2) else 0.0 }
                val skipped = if (artist.isNotEmpty() && artist in skippedArtists) 0.8 else 0.0
                val from = (source[t.videoId] ?: 0.0) / maxSource
                val taste = spectrum?.score(t) ?: 0.0
                val base = 1.2 * sessionMatch + 0.5 * longMatch + 1.0 * from + 0.6 * taste - tired - skipped
                val reason = leadsFrom[t.videoId]?.let { s ->
                    if (s.videoId == current?.videoId) "Because you're playing ${s.title}" else "Like ${s.title}, from this session"
                } ?: "Fits what you're listening to"
                Scored(t, base, artist, reason)
            }
            .distinctBy { TrackText.songKey(it.t.title).ifBlank { it.t.videoId } }

        // One at a time, a singer just picked costs a little more for the next picks.
        val left = scored.toMutableList()
        val picks = ArrayList<Recommendation>()
        val used = HashMap<String, Int>()
        while (picks.size < limit && left.isNotEmpty()) {
            val best = left.maxByOrNull { it.base - 0.45 * (used[it.artist] ?: 0) } ?: break
            left.remove(best)
            if (best.artist.isNotEmpty()) used[best.artist] = (used[best.artist] ?: 0) + 1
            picks += Recommendation(best.t, best.base - 0.45 * ((used[best.artist] ?: 1) - 1), best.reason)
        }
        return picks
    }

    /** Adds [signal] to a session, keeping the last [max] and only today's (older than 6 hours drops). */
    fun add(session: List<SessionSignal>, signal: SessionSignal, max: Int = 40): List<SessionSignal> {
        val same = session.indexOfLast { it.track.videoId == signal.track.videoId }
        val updated = when {
            // A song heard on: PLAYING becomes FINISHED or LIKED, never the other way.
            same >= 0 && signal.kind != SessionSignal.Kind.SKIPPED && signal.at - session[same].at < 15 * MINUTE &&
                (signal.kind.weight > session[same].kind.weight || session[same].kind == SessionSignal.Kind.SKIPPED) ->
                session.toMutableList().also { it[same] = signal.copy(at = session[same].at) }
            same >= 0 && signal.at - session[same].at < 15 * MINUTE && signal.kind != SessionSignal.Kind.SKIPPED -> session
            // Back for a second listen later on.
            same >= 0 && signal.kind == SessionSignal.Kind.FINISHED -> session + signal.copy(kind = SessionSignal.Kind.REPEATED)
            else -> session + signal
        }
        return updated.filter { signal.at - it.at < 6 * 60 * MINUTE }.takeLast(max)
    }
}
