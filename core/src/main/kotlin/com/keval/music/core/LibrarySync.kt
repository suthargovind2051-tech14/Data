package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Keeps the library in step with the signed-in account, one part at a time (liked songs,
 * playlists, listening history), so a change to one part never overwrites another.
 *
 * Each part saved online carries a revision. A phone remembers the revision it last agreed with
 * (the base): if only the account changed since then, the phone takes the account's copy (so a
 * song unliked or a playlist deleted on another phone goes here too); if only the phone changed,
 * it sends its copy; if both changed, the two are merged so nothing is lost.
 */
object LibrarySync {
    enum class Part(val key: String) { LIKED("liked"), PLAYLISTS("playlists"), LISTENING("listening") }

    enum class Action { NOTHING, PUSH, TAKE, MERGE }

    /**
     * What to do with one part. [cloudRev] is the account's revision (null: nothing saved yet),
     * [baseRev] the one this phone last agreed with (null: never synced), [localChanged] whether
     * the phone's copy changed since then.
     */
    fun decide(cloudRev: String?, baseRev: String?, localChanged: Boolean): Action = when {
        cloudRev == null -> Action.PUSH
        cloudRev == baseRev -> if (localChanged) Action.PUSH else Action.NOTHING
        baseRev != null && !localChanged -> Action.TAKE
        else -> Action.MERGE
    }

    @Serializable private data class Liked(val liked: List<Track> = emptyList())
    @Serializable private data class Playlists(val playlists: List<Playlist> = emptyList())
    @Serializable private data class Listening(
        val history: List<Track> = emptyList(),
        val stats: Map<String, TrackStat> = emptyMap(),
        val daily: Map<String, Long> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** The part of [data] as text, for saving online (and for spotting changes). */
    fun encode(part: Part, data: LibraryData): String = when (part) {
        Part.LIKED -> json.encodeToString(Liked.serializer(), Liked(data.liked))
        Part.PLAYLISTS -> json.encodeToString(Playlists.serializer(), Playlists(data.playlists))
        Part.LISTENING -> json.encodeToString(Listening.serializer(), Listening(data.history, data.stats, data.daily))
    }

    /** [data] with the part replaced by the account's copy. */
    fun take(part: Part, data: LibraryData, cloud: String): LibraryData = when (part) {
        Part.LIKED -> data.copy(liked = json.decodeFromString(Liked.serializer(), cloud).liked)
        Part.PLAYLISTS -> data.copy(playlists = json.decodeFromString(Playlists.serializer(), cloud).playlists)
        Part.LISTENING -> json.decodeFromString(Listening.serializer(), cloud).let {
            data.copy(history = it.history, stats = it.stats, daily = it.daily)
        }
    }

    /** [data] with the part merged with the account's copy: nothing on either side is lost. */
    fun merge(part: Part, data: LibraryData, cloud: String): LibraryData = when (part) {
        Part.LIKED -> data.copy(liked = union(data.liked, json.decodeFromString(Liked.serializer(), cloud).liked))
        Part.PLAYLISTS -> data.copy(playlists = mergePlaylists(data.playlists, json.decodeFromString(Playlists.serializer(), cloud).playlists))
        Part.LISTENING -> {
            val c = json.decodeFromString(Listening.serializer(), cloud)
            data.copy(
                history = union(data.history, c.history).take(LibraryStore.HISTORY_LIMIT),
                stats = mergeStats(data.stats, c.stats),
                daily = (data.daily.keys + c.daily.keys)
                    .associateWith { maxOf(data.daily[it] ?: 0, c.daily[it] ?: 0) }
                    .entries.sortedByDescending { it.key }.take(LibraryStore.DAYS_KEPT).associate { it.key to it.value },
            )
        }
    }

    /** This phone's songs first, then the account's that aren't here yet. */
    private fun union(mine: List<Track>, theirs: List<Track>): List<Track> {
        val ids = mine.map { it.videoId }.toMutableSet()
        return mine + theirs.filter { ids.add(it.videoId) }
    }

    /** The same playlist on both sides: the one changed last wins. Playlists only on one side are kept. */
    private fun mergePlaylists(mine: List<Playlist>, theirs: List<Playlist>): List<Playlist> {
        val byId = theirs.associateBy { it.id }
        val merged = mine.map { p -> byId[p.id]?.takeIf { it.updatedAt > p.updatedAt } ?: p }
        val ids = mine.map { it.id }.toSet()
        return merged + theirs.filter { it.id !in ids }
    }

    /**
     * Play counts and time from both sides. The larger of each is kept (not the sum): the two
     * copies usually share most of their past, which adding up would count twice.
     */
    private fun mergeStats(mine: Map<String, TrackStat>, theirs: Map<String, TrackStat>): Map<String, TrackStat> =
        (mine.keys + theirs.keys).associateWith { id ->
            val a = mine[id]
            val b = theirs[id]
            when {
                a == null -> b!!
                b == null -> a
                else -> a.copy(plays = maxOf(a.plays, b.plays), seconds = maxOf(a.seconds, b.seconds), lastPlayed = maxOf(a.lastPlayed, b.lastPlayed))
            }
        }.entries.sortedByDescending { it.value.lastPlayed }.take(LibraryStore.STATS_LIMIT).associate { it.key to it.value }
}
