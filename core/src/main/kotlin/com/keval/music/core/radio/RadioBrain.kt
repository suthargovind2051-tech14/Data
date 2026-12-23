package com.keval.music.core.radio

import com.keval.music.core.Track
import com.keval.music.core.radio.TitleClean.Flag
import kotlin.math.pow

/**
 * Autoplay that works like YouTube Music's and Spotify's: it starts from YouTube Music's own
 * radio for the song you play, then steers it by how you listen.
 *
 * - **The radio**: songs YouTube Music would play next, in its order. When the queue runs low it
 *   asks again, from the song you most recently liked or heard to the end, so the music follows
 *   where your session goes (the way YouTube Music's radio drifts). Songs that turn up in more
 *   than one of these radios fit you best and move up; older radios slowly count for less.
 * - **Steering**: skipping a song early moves that singer and that kind of version down;
 *   hearing songs through or liking them moves that singer up.
 * - **A clean queue**: one upload per song, and never the song you started in another version;
 *   no remixes, mashups, slowed, live or cover versions, or hours-long mixes, unless that's what
 *   you're playing; nothing you heard lately; nothing you said "not interested" to; at most two
 *   songs by one singer in a row, with a nudge away from even two; songs in the writing of what
 *   you're playing first.
 * - **Familiar and new**: now and then one of your favourites that fits the radio's singers,
 *   as often as the Familiar to New setting says.
 */
class RadioBrain(
    seed: Track,
    /** Songs heard lately: not suggested again. */
    heard: Collection<Track> = emptyList(),
    /** Your favourites (liked, most played), newest first; a few that fit get mixed in. */
    private val favourites: List<Track> = emptyList(),
    /** Share of familiar songs, 0..0.5 (Settings, Familiar to New). */
    familiar: Double = 0.12,
    /** "Not interested": songs and singers you turned down. */
    private val hidden: (Track) -> Boolean = { false },
) {
    private class Candidate(val track: Track, val key: String, val flags: Set<Flag>, val artist: String, val script: String) {
        /** What each radio (by its number) gave this song. */
        val votes = HashMap<Int, Double>()
    }

    private val candidates = LinkedHashMap<String, Candidate>()
    private val usedKeys = HashSet<String>()
    private val usedIds = HashSet<String>()
    private val seeds = ArrayList<Track>()
    private val seedIds = HashSet<String>()
    /** Each list of songs added (a radio, or a second opinion), and which seed it belongs to. */
    private val sources = ArrayList<String>()
    private val sourceSeed = ArrayList<Int>()
    private val picked = ArrayList<Track>()
    /** Your long-term tastes ([com.keval.music.core.TasteSpectrum]): how well a song fits them, about 0..1. */
    @Volatile var tasteFit: ((Track) -> Double)? = null
    private val artistTaste = HashMap<String, Double>()
    private val flagTaste = HashMap<Flag, Double>()
    private val allowed = HashSet<Flag>()
    private val pendingSeeds = ArrayDeque<Track>()
    private val script: String = TitleClean.script(seed.title)
    private val familiarEvery: Int = if (familiar <= 0.01) Int.MAX_VALUE else (1 / familiar.coerceIn(0.05, 0.5)).toInt().coerceAtLeast(2)
    private var sinceFamiliar = 0

    /** The song the radio started from. */
    val seed: Track = seed

    init {
        allowed += TitleClean.flags(seed.title)
        markUsed(seed)
        heard.forEach { markUsed(it) }
    }

    private fun markUsed(t: Track) {
        usedIds += t.videoId
        TitleClean.key(t.title).takeIf { it.isNotEmpty() }?.let { usedKeys += it }
    }

    private fun mainArtist(t: Track): String =
        t.artist.split(",", "&", " x ", " X ", " feat", " ft.", " and ").first().trim().lowercase()

    /**
     * Songs suggested after [from], best first: a page of its radio ([source] "radio"), or a second
     * opinion such as the app's own related songs. A new [from] starts a new radio, and older ones
     * fade a little. Songs suggested by more than one list move up.
     */
    fun add(from: Track, songs: List<Track>, weight: Double = 1.0, source: String = "radio") {
        if (from.videoId !in seedIds) { seedIds += from.videoId; seeds += from }
        val gen = seeds.indexOfFirst { it.videoId == from.videoId }
        val name = "$source:${from.videoId}"
        var idx = sources.indexOf(name)
        if (idx < 0) { sources += name; sourceSeed += gen; idx = sources.size - 1 }
        // Later pages of the same list rank after its first ones.
        val offset = candidates.values.count { idx in it.votes }
        songs.forEachIndexed { i, t ->
            if (!t.isYouTube || t.videoId.length != 11) return@forEachIndexed
            val key = TitleClean.key(t.title).ifEmpty { t.videoId }
            val c = candidates.getOrPut(key) { Candidate(t, key, TitleClean.flags(t.title), mainArtist(t), TitleClean.script(t.title)) }
            val vote = weight / (1 + (offset + i) * 0.035)
            c.votes[idx] = maxOf(c.votes[idx] ?: 0.0, vote)
        }
    }

    private val seedKey = TitleClean.key(seed.title)

    private fun usable(c: Candidate): Boolean {
        if (c.key in usedKeys || c.track.videoId in usedIds) return false
        // Another version of the song you started ("Maan Meri Jaan (Afterlife)").
        if (seedKey.length >= 5 && c.key.startsWith(seedKey)) return false
        if (hidden(c.track)) return false
        if ((c.flags - allowed).isNotEmpty()) return false
        val s = c.track.durationSec
        if (s in 1..59 || s > 12 * 60) return false
        return true
    }

    private fun score(c: Candidate): Double {
        val newest = seeds.size - 1
        var s = c.votes.entries.sumOf { (src, v) -> v * 0.8.pow(newest - sourceSeed[src]) }
        // In more than one list: it fits the whole session, not just one song or one opinion.
        if (c.votes.size > 1) s *= 1 + 0.25 * (c.votes.size - 1)
        s *= artistTaste[c.artist] ?: 1.0
        c.flags.forEach { s *= flagTaste[it] ?: 1.0 }
        if (c.script != script) s *= 0.6
        // Your long-term tastes only break ties: the radio follows the song you started, not your
        // usual music. Songs like the ones you keep skipping sink more.
        tasteFit?.let { fit -> s *= 0.92 + 0.16 * fit(c.track).coerceIn(-1.0, 1.0) }
        return s
    }

    /** How many songs are left to suggest without asking YouTube Music again. */
    fun left(): Int = candidates.values.count { usable(it) }

    /** True when it's time to fetch more radio (keep this many ahead). */
    fun wantsMore(ahead: Int = 12): Boolean = left() < ahead

    /**
     * The song the next radio should start from: the last one you liked, or else the last one
     * you heard to the end, if it hasn't had its own radio yet. Null: carry on with the radio
     * you have (its next page).
     */
    fun nextSeed(): Track? {
        while (pendingSeeds.isNotEmpty()) {
            val t = pendingSeeds.removeLast()
            if (t.videoId !in seedIds) { pendingSeeds.clear(); return t }
        }
        return null
    }

    /** The next [n] songs for the queue, in order. */
    fun take(n: Int): List<Track> {
        val out = ArrayList<Track>()
        while (out.size < n) {
            val next = pickOne() ?: break
            out += next
        }
        return out
    }

    private fun pickOne(): Track? {
        sinceFamiliar++
        if (sinceFamiliar >= familiarEvery) familiarPick()?.let { sinceFamiliar = 0; return use(it) }
        val last = picked.takeLast(2).map { mainArtist(it) }
        val best = candidates.values.filter { usable(it) }.map { c ->
            var s = score(c)
            // At most two in a row by one singer, and a nudge away from even two.
            if (last.size == 2 && last.all { it == c.artist && it.isNotEmpty() }) s = -1.0
            else if (last.lastOrNull() == c.artist && c.artist.isNotEmpty()) s *= 0.7
            c to s
        }.filter { it.second >= 0 }.maxByOrNull { it.second }?.first ?: return null
        return use(best.track)
    }

    private fun familiarPick(): Track? {
        val radioArtists = candidates.values.filter { usable(it) }.map { it.artist }.toSet()
        val last = picked.lastOrNull()?.let { mainArtist(it) }
        return favourites.firstOrNull { f ->
            val a = mainArtist(f)
            f.videoId !in usedIds && TitleClean.key(f.title) !in usedKeys && !hidden(f) &&
                a in radioArtists && a != last && (TitleClean.flags(f.title) - allowed).isEmpty()
        }
    }

    private fun use(t: Track): Track {
        picked += t
        markUsed(t)
        return t
    }

    /**
     * A song from the queue ended or was skipped after [heardSec] seconds. Skipped early: that
     * singer and that kind of version move down. Heard through: that singer moves up.
     */
    fun played(t: Track, heardSec: Long) {
        val dur = t.durationSec.takeIf { it > 0 } ?: 210
        val a = mainArtist(t)
        when {
            heardSec < 30 && heardSec < dur * 0.4 -> {
                if (a.isNotEmpty()) artistTaste[a] = (artistTaste[a] ?: 1.0) * 0.55
                TitleClean.flags(t.title).forEach { flagTaste[it] = (flagTaste[it] ?: 1.0) * 0.5 }
            }
            heardSec >= dur * 0.8 -> {
                // Heard through: that singer moves up a little. The radio stays on the song you
                // started (finishing a song doesn't move the station; liking one does).
                if (a.isNotEmpty()) artistTaste[a] = ((artistTaste[a] ?: 1.0) * 1.15).coerceAtMost(1.6)
            }
        }
        markUsed(t)
    }

    /** You liked [t]: its singer moves up, its kind of version is welcome, and it starts the next radio. */
    fun liked(t: Track) {
        val a = mainArtist(t)
        if (a.isNotEmpty()) artistTaste[a] = ((artistTaste[a] ?: 1.0) * 1.3).coerceAtMost(1.8)
        allowed += TitleClean.flags(t.title)
        pendingSeeds.remove(t)
        pendingSeeds.addLast(t)
    }

    /** What Up next says about where the songs come from. */
    fun label(): String = "Radio from ${seed.title}"
}
