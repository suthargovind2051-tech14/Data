package com.keval.music.core.radio

import com.keval.music.core.Track

/**
 * One autoplay radio from start to finish: YouTube Music's radio steered by [RadioBrain]. The
 * player asks [next] for songs when its queue runs low and tells it what you did ([played],
 * [liked]). [backup] is the app's older way of finding songs: it gives each new radio a second
 * opinion, and fills in when YouTube Music doesn't answer, so the music never stops. Calls block; run them off the main thread.
 */
class RadioSession(
    private val radio: YtmRadio,
    val seed: Track,
    heard: Collection<Track> = emptyList(),
    favourites: List<Track> = emptyList(),
    familiar: Double = 0.12,
    hidden: (Track) -> Boolean = { false },
    private val backup: (Track) -> List<Track> = { emptyList() },
) {
    val brain = RadioBrain(seed, heard, favourites, familiar, hidden)
    /** The next page of each song's radio. */
    private val nextPage = HashMap<String, String?>()
    private var current: Track = seed
    @Volatile var failures = 0
        private set

    /** The next [n] songs to queue (fetching more radio first when it's running low). */
    @Synchronized
    fun next(n: Int = 10): List<Track> {
        var tries = 0
        while (brain.wantsMore(n + 6) && tries++ < 3) {
            if (!fetch()) break
        }
        val out = brain.take(n)
        if (out.size >= n) return out
        // YouTube Music didn't give enough: the older way fills the rest.
        val extra = runCatching { backup(current) }.getOrDefault(emptyList())
        if (extra.isEmpty()) return out
        brain.add(current, extra, weight = 0.5, source = "related")
        return out + brain.take(n - out.size)
    }

    /** Asks YouTube Music for more: a new radio from the song you're into now, or the next page. */
    private fun fetch(): Boolean = try {
        val fresh = brain.nextSeed()?.takeIf { it.isYouTube }
        if (fresh != null) current = fresh
        val page = when {
            current.videoId !in nextPage -> radio.start(current.videoId)
            nextPage[current.videoId] != null -> radio.more(nextPage[current.videoId]!!)
            else -> null // this radio has no more pages
        }
        failures = 0
        if (page == null || page.songs.isEmpty()) false
        else {
            nextPage[current.videoId] = page.next
            brain.add(current, page.songs)
            // Only YouTube Music's radio while it answers (as in its own app): YouTube's general
            // "related videos" list wanders off, so it's used only when the radio gives too little.
            true
        }
    } catch (e: Exception) {
        failures++
        false
    }

    fun played(t: Track, heardSec: Long) = brain.played(t, heardSec)
    fun liked(t: Track) = brain.liked(t)
    fun label(): String = brain.label()
}
