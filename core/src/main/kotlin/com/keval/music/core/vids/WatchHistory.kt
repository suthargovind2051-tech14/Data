package com.keval.music.core.vids

import kotlinx.serialization.Serializable

/** A video in your history, where you stopped and when you watched it. */
@Serializable
data class Watched(
    val video: Video, val positionMs: Long = 0, val at: Long = 0,
    /** Played on the Music side (true) or as a video (false); null when only YouTube's list or an older version knows it. */
    val song: Boolean? = null,
)

/**
 * Songs kept apart from videos. YouTube has one history for both, and so does the stored one, as
 * a sync needs all of it; this tells which of it belongs on the Video side.
 */
class SongsApart(history: List<Watched>, played: List<Video>) {
    private val asVideo = history.filter { it.song == false }.mapTo(HashSet()) { it.video.id }
    private val songs = played.mapTo(HashSet()) { it.id }.apply { history.forEach { if (it.song == true) add(it.video.id) } }

    /** What YouTube makes itself out of a song: the cover as a still picture, on the artist's "Topic" channel. */
    fun pictureOnly(v: Video): Boolean = v.channel.trimEnd().endsWith(TOPIC)

    /** Belongs in Music's history: played there last, or a song's still picture you didn't open as a video. */
    fun inMusic(v: Video): Boolean = v.id !in asVideo && (v.id in songs || pictureOnly(v))

    private val singers = played.flatMapTo(HashSet()) { s -> s.channel.split(", ", " & ", " and ", " x ").map(::plain).filter { it.length > 3 } }

    /** A singer's own channel: YouTube's "Vevo" ones, and those of singers you play in Music. */
    private fun singer(v: Video): Boolean = v.channel.endsWith("VEVO", ignoreCase = true) || plain(v.channel) in singers

    /** Music kept off the Video side's Home. What you opened as a video yourself is a video. */
    fun offHome(v: Video): Boolean = pictureOnly(v) || inMusic(v) || v.id !in asVideo && singer(v)

    private companion object {
        const val TOPIC = " - Topic"
        fun plain(name: String) = name.lowercase().removeSuffix(" - topic").removeSuffix("vevo").removeSuffix(" official").filter { it.isLetterOrDigit() }
    }
}

/**
 * What you took out of History in this app while your YouTube account still lists it, so a sync
 * doesn't put it back.
 */
@Serializable
data class HiddenHistory(
    /** What was in your history when you cleared it, newest first. */
    val cleared: List<String> = emptyList(),
    /** A video you removed, and the ones that stood just above it (watched later than it). */
    val removed: Map<String, List<String>> = emptyMap(),
)

/**
 * Your watch history here and on YouTube, put together. YouTube's list has no times, only its
 * order (newest first), so that order tells what was watched after you cleared or removed it.
 */
object WatchHistory {
    const val MAX = 400
    /** How many videos in a row are looked at to tell the cleared part of the list from new ones. */
    private const val LOOK = 5

    /** You cleared the history shown as [shown]; [youTube] is YouTube's list then, if it could be read. */
    fun clear(shown: List<String>, hidden: HiddenHistory, youTube: List<String> = emptyList()): HiddenHistory =
        hidden.copy(cleared = (youTube + shown + hidden.cleared).distinct().take(MAX))

    /** You removed [id] from the history shown as [shown]. */
    fun remove(id: String, shown: List<String>, hidden: HiddenHistory): HiddenHistory {
        val i = shown.indexOf(id)
        val above = if (i > 0) shown.subList((i - LOOK).coerceAtLeast(0), i).toList() else emptyList()
        val all = (hidden.removed - id) + (id to above)
        return hidden.copy(removed = if (all.size > MAX) all.entries.drop(all.size - MAX).associate { it.key to it.value } else all)
    }

    /** You watched [id] again: it shows again. */
    fun watchedAgain(id: String, hidden: HiddenHistory): HiddenHistory =
        if (id in hidden.removed || id in hidden.cleared) HiddenHistory(hidden.cleared - id, hidden.removed - id) else hidden

    /**
     * Where the part you cleared starts in YouTube's list ([ids], newest first); its size when
     * none of it is there. One old video near the top was watched again; a run of old ones in
     * their old order is the part you cleared.
     */
    fun clearedFrom(ids: List<String>, cleared: List<String>): Int {
        if (cleared.isEmpty()) return ids.size
        val rank = HashMap<String, Int>()
        cleared.forEachIndexed { i, id -> rank.putIfAbsent(id, i) }
        for (i in ids.indices) {
            if (ids[i] !in rank) continue
            val look = ids.subList(i, minOf(i + LOOK, ids.size))
            val ranks = look.mapNotNull { rank[it] }
            val inOrder = ranks.zipWithNext().all { (a, b) -> a < b }
            if (inOrder && ranks.size * 5 >= look.size * 3) return i
        }
        return ids.size
    }

    /** What of YouTube's list to show: without what you cleared or removed here. */
    fun <T> visible(youTube: List<T>, hidden: HiddenHistory, id: (T) -> String): List<T> {
        if (hidden.cleared.isEmpty() && hidden.removed.isEmpty()) return youTube
        val ids = youTube.map(id)
        val at = HashMap<String, Int>()
        ids.forEachIndexed { i, x -> at.putIfAbsent(x, i) }
        val stillRemoved = ids.filterIndexed { i, x ->
            // Watched again on YouTube: it moved above something that was watched after it.
            hidden.removed[x]?.none { up -> (at[up] ?: -1) > i } ?: false
        }.toHashSet()
        val rest = youTube.filter { id(it) !in stillRemoved }
        return rest.take(clearedFrom(rest.map(id), hidden.cleared))
    }

    /**
     * Where you stopped, when YouTube's list says how much you watched: YouTube only gives whole
     * percents, so a place of our own that fits it is kept as the exact one.
     */
    fun position(v: Video, ours: Long): Long {
        val length = v.durationSec * 1000
        if (v.watched < 0 || length <= 0) return ours
        val theirs = length * v.watched / 100
        return if (ours > 0 && kotlin.math.abs(ours - theirs) <= length * 3 / 200 + 5_000) ours else theirs
    }

    /**
     * Your history after a sync: YouTube's order, keeping where you stopped, with what only this
     * app knows kept where it was. [since] is when the last sync was.
     */
    fun merge(
        here: List<Watched>, youTube: List<Video>, since: Long, hidden: HiddenHistory = HiddenHistory(), max: Int = MAX,
        /** Watched here with YouTube not told everything yet: where you stopped here counts. */
        unsent: Set<String> = emptySet(),
    ): List<Watched> {
        val local = here.associateBy { it.video.id }
        val shown = visible(youTube, hidden) { it.id }.distinctBy { it.id }
        val out = ArrayList<Watched>()
        shown.forEachIndexed { i, v -> 
            val old = local[v.id]
            out += if (old == null) Watched(v, position(v, 0), (since - 1 - i).coerceAtLeast(1))
            else if (old.at >= since || v.id in unsent) old
            else old.copy(positionMs = position(old.video.copy(watched = v.watched, durationSec = if (old.video.durationSec > 0) old.video.durationSec else v.durationSec), old.positionMs))
        }
        val placed = shown.mapTo(HashSet()) { it.id }
        here.forEachIndexed { i, w ->
            if (w.video.id in placed) return@forEachIndexed
            // Right under what stood above it here; on top when it was the newest.
            val above = if (i > 0) out.indexOfFirst { it.video.id == here[i - 1].video.id } else -1
            val below = here.drop(i + 1).firstOrNull { it.video.id in placed }?.let { b -> out.indexOfFirst { it.video.id == b.video.id } } ?: -1
            val spot = when {
                above >= 0 -> above + 1
                w.at >= since - 60_000 -> 0
                below >= 0 -> below
                else -> out.size
            }
            out.add(spot, w)
            placed += w.video.id
        }
        return out.take(max)
    }
}
