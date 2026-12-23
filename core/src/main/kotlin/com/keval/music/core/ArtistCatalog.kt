package com.keval.music.core

import java.time.Instant
import java.time.ZoneOffset

/** A song from an artist's catalog, with when it came out (approximate) and how often it was watched. */
data class CatalogSong(val track: Track, val at: Long, val views: Long) {
    val year: Int? get() = at.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).year }
}

/**
 * Filters on an artist's page. Sort, kind and year are independent, so any mix works:
 * "Popular remixes from 2019", "Latest unplugged", "Oldest songs"...
 */
object ArtistCatalog {
    enum class Sort(val label: String) {
        POPULAR("Popular"), LATEST("Latest"), OLDEST("Oldest"), AZ("A–Z"), LONGEST("Longest"),
    }

    enum class Kind(val label: String, val words: List<String>, val query: String) {
        ALL("All", emptyList(), "songs"),
        ORIGINAL("Originals", emptyList(), "official song"),
        VIDEOS("Videos", listOf("official video", "music video", "full video", "video song"), "official video"),
        REMIX("Remixes", listOf("remix", "dj ", " mix", "mashup"), "remix"),
        LOFI("Lo-fi & slowed", listOf("lofi", "lo-fi", "lo fi", "slowed", "reverb"), "lofi slowed reverb"),
        UNPLUGGED("Unplugged", listOf("unplugged", "acoustic", "reprise", "piano version", "cover"), "unplugged"),
        LIVE("Live", listOf("live", "concert", "performance", "tour"), "live"),
        COLLABS("Collabs", listOf("feat", " ft", " x ", " & ", " with "), "feat"),
        JUKEBOX("Jukebox", listOf("jukebox", "non stop", "nonstop", "non-stop", "mashup", "all songs", "back to back", "audio jukebox"), "jukebox"),
    }

    /** Every version word, for telling an original song from a remix, lofi, live or jukebox. */
    private val VERSION_WORDS = (Kind.REMIX.words + Kind.LOFI.words + Kind.UNPLUGGED.words + Kind.LIVE.words + Kind.JUKEBOX.words)
        .filter { it.trim().length > 2 }

    private fun text(s: CatalogSong) = " " + (s.track.title + " ").lowercase() + " "

    /** The search to run for an artist with these filters (YouTube does the rough part). */
    fun query(artist: String, kind: Kind, year: Int?): String =
        listOfNotNull(artist, kind.query.takeIf { kind != Kind.ALL } ?: "songs", year?.toString()).joinToString(" ")

    /** Not music: news, interviews, reactions, vlogs... (in the title or the channel's name). */
    private val NOT_MUSIC = listOf(
        "news", "interview", "reaction", "react", "podcast", "press conference", "controversy", "speech", "vlog",
        "biography", "lifestyle", "net worth", "samachar", "khabar", " tv ", "shorts", "#shorts", "trailer", "teaser",
    )

    /** It's this artist's (their name in the title or channel), and a song rather than a short or a 3-hour stream. */
    fun isTheirs(s: CatalogSong, artist: String): Boolean {
        val a = norm(artist)
        if (a.isEmpty()) return true
        val words = " " + (s.track.title + " " + s.track.artist).lowercase() + " "
        if (NOT_MUSIC.any { it in words }) return false
        val by = norm(s.track.artist).contains(a) || norm(s.track.title).contains(a)
        val d = s.track.durationSec
        return by && (d == 0L || d in 60L..(if (isJukebox(s)) 4 * 3600L else 20 * 60L))
    }

    private fun isJukebox(s: CatalogSong) = Kind.JUKEBOX.words.any { it in text(s) } || s.track.durationSec > 20 * 60

    fun matches(s: CatalogSong, kind: Kind): Boolean {
        val t = text(s)
        return when (kind) {
            Kind.ALL -> !isJukebox(s)
            Kind.ORIGINAL -> VERSION_WORDS.none { it in t } && !isJukebox(s)
            Kind.JUKEBOX -> isJukebox(s)
            Kind.COLLABS -> kind.words.any { it in t } || s.track.artist.contains(",") || s.track.artist.contains("&")
            else -> kind.words.any { it in t }
        }
    }

    /**
     * Songs from [year]. Dates like "3 years ago" are approximate, so a song a year off still
     * counts when its title names the year.
     */
    fun inYear(s: CatalogSong, year: Int?): Boolean {
        if (year == null) return true
        val y = s.year
        return y == year || (y != null && kotlin.math.abs(y - year) <= 1 && "$year" in s.track.title)
    }

    fun apply(all: List<CatalogSong>, artist: String, sort: Sort, kind: Kind, year: Int?): List<CatalogSong> {
        val kept = all.filter { isTheirs(it, artist) && matches(it, kind) && inYear(it, year) }
        val sorted = when (sort) {
            Sort.POPULAR -> kept.sortedByDescending { it.views }
            Sort.LATEST -> kept.sortedByDescending { it.at }
            Sort.OLDEST -> kept.sortedWith(compareBy<CatalogSong> { if (it.at > 0) it.at else Long.MAX_VALUE })
            Sort.AZ -> kept.sortedBy { TrackText.songKey(it.track.title).ifBlank { it.track.title.lowercase() } }
            Sort.LONGEST -> kept.sortedByDescending { it.track.durationSec }
        }
        // One upload per song: the first one in this order (the most watched for Popular, and so on).
        val seen = HashSet<String>()
        return sorted.filter { seen.add(TrackText.songKey(it.track.title).ifBlank { it.track.videoId }) }
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
}
