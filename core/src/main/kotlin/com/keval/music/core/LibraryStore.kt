package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Friends can see it (when sharing "only the playlists I choose"). */
    val shared: Boolean = false,
)

@Serializable
data class TrackStat(
    val track: Track,
    val plays: Int = 0,
    val seconds: Long = 0,
    val lastPlayed: Long = 0,
)

@Serializable
data class LibraryData(
    val playlists: List<Playlist> = emptyList(),
    val liked: List<Track> = emptyList(),
    val history: List<Track> = emptyList(),
    val searches: List<String> = emptyList(),
    /** Per-song play counts and listening time, keyed by video id. */
    val stats: Map<String, TrackStat> = emptyMap(),
    /** Seconds listened per day ("2026-10-15" → seconds), last [LibraryStore.DAYS_KEPT] days. */
    val daily: Map<String, Long> = emptyMap(),
    /** Recently played: whole lists (playlists, artists, searches) and songs played on their own. */
    val recent: List<RecentItem> = emptyList(),
)

data class ListeningSummary(
    val totalMinutes: Long,
    val songsPlayed: Int,
    val totalPlays: Int,
    val topTracks: List<TrackStat>,
    val topArtists: List<Pair<String, Long>>,
    /** Minutes for each of the last 7 days, oldest first, paired with the day key. */
    val week: List<Pair<String, Long>>,
    val streakDays: Int,
)

/**
 * The on-device library (playlists, liked songs, history), saved as JSON after every change.
 *
 * In the app it is read from the phone in the background ([loadInBackground]) and saved in the
 * background ([saveInBackground]), so neither ever holds up the screen. Listening time, which
 * changes every few seconds while music plays, is saved at most every [saveDelayMs]; likes,
 * playlists and everything else are saved straight away. [flush] saves anything still waiting.
 */
class LibraryStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    loadInBackground: Boolean = false,
    saveInBackground: Boolean = false,
    private val saveDelayMs: Long = 5_000,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val listeners = mutableListOf<(LibraryData) -> Unit>()

    private val ready = CountDownLatch(1)
    @Volatile private var current: LibraryData? = null

    /** The library. The first time, it waits until the file has been read. */
    var data: LibraryData
        get() { current?.let { return it }; ready.await(); return current!! }
        private set(value) { current = value }

    /** True once the file has been read (until then [addListener] waits to call). */
    val isLoaded: Boolean get() = current != null

    private val writer: ScheduledExecutorService? = if (saveInBackground) Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "library-save").apply { isDaemon = true }
    } else null
    private val saveLock = Any()
    private val fileLock = Any()
    private var unsaved: LibraryData? = null
    private var queued: ScheduledFuture<*>? = null

    init {
        if (loadInBackground) Thread({ finishLoad() }, "library-load").apply { isDaemon = true }.start() else finishLoad()
    }

    private fun finishLoad() {
        val loaded = load()
        val toNotify: List<(LibraryData) -> Unit>
        synchronized(this) {
            current = loaded
            toNotify = listeners.toList()
        }
        ready.countDown()
        toNotify.forEach { it(loaded) }
    }

    /**
     * Told about changes you make (not ones a sync brings in), so a linked account can follow:
     * likes, songs added to or taken out of a playlist, and songs played.
     */
    @Volatile var onLike: ((Track, Boolean) -> Unit)? = null
    @Volatile var onPlaylistAdd: ((String, List<Track>) -> Unit)? = null
    @Volatile var onPlaylistRemove: ((String, String) -> Unit)? = null
    @Volatile var onPlay: ((Track) -> Unit)? = null

    /** Called with the library now (or once it has been read) and after every change. */
    fun addListener(listener: (LibraryData) -> Unit) {
        val now: LibraryData?
        synchronized(this) { listeners += listener; now = current }
        if (now != null) listener(now)
    }

    fun playlist(id: String): Playlist? = data.playlists.firstOrNull { it.id == id }
    fun isLiked(videoId: String): Boolean = data.liked.any { it.videoId == videoId }

    fun createPlaylist(name: String, tracks: List<Track> = emptyList()): Playlist {
        val now = clock()
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifBlank { "My playlist" }.take(80),
            tracks.distinctBy { it.videoId }, now, now)
        update { it.copy(playlists = listOf(p) + it.playlists) }
        return p
    }

    fun renamePlaylist(id: String, name: String) = editPlaylist(id) { it.copy(name = name.trim().ifBlank { it.name }.take(80)) }

    fun setShared(id: String, shared: Boolean) = editPlaylist(id) { it.copy(shared = shared) }

    fun deletePlaylist(id: String) = update { d -> d.copy(playlists = d.playlists.filter { it.id != id }) }

    /** Adds songs that aren't already in the playlist. Returns how many were added. */
    fun addToPlaylist(id: String, tracks: List<Track>): Int {
        var added = 0
        editPlaylist(id) { p ->
            val have = p.tracks.map { it.videoId }.toMutableSet()
            val fresh = tracks.filter { have.add(it.videoId) }
            added = fresh.size
            p.copy(tracks = p.tracks + fresh)
        }
        if (added > 0) {
            val have = tracks.map { it.videoId }.toSet()
            onPlaylistAdd?.invoke(id, playlist(id)?.tracks?.filter { it.videoId in have }.orEmpty())
        }
        return added
    }

    /** Replaces a playlist's songs (an imported playlist synced again from where it came from). */
    fun setPlaylistTracks(id: String, tracks: List<Track>) = editPlaylist(id) { it.copy(tracks = tracks.distinctBy { t -> t.videoId }) }

    fun removeFromPlaylist(id: String, videoId: String) {
        editPlaylist(id) { p -> p.copy(tracks = p.tracks.filter { it.videoId != videoId }) }
        onPlaylistRemove?.invoke(id, videoId)
    }

    fun moveInPlaylist(id: String, from: Int, to: Int) = editPlaylist(id) { p ->
        if (from !in p.tracks.indices || to !in p.tracks.indices) p
        else p.copy(tracks = p.tracks.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Toggles a like; returns true when the song is now liked. */
    fun toggleLike(track: Track): Boolean {
        val liked = !isLiked(track.videoId)
        update { d ->
            d.copy(liked = if (liked) listOf(track) + d.liked else d.liked.filter { it.videoId != track.videoId })
        }
        onLike?.invoke(track, liked)
        return liked
    }

    /** Liked songs as a sync left them (doesn't tell [onLike]). */
    fun setLiked(liked: List<Track>) = update { it.copy(liked = liked.distinctBy { t -> t.videoId }) }

    /**
     * Songs you played somewhere else (your YouTube Music history, newest first): they join
     * History after the ones played here lately, so they shape suggestions without taking over.
     */
    fun mergeHistory(elsewhere: List<Track>) = update { d ->
        val have = d.history.map { it.videoId }.toHashSet()
        d.copy(history = (d.history + elsewhere.filter { have.add(it.videoId) }).take(HISTORY_LIMIT))
    }

    /**
     * A song started. Played from a list ([source], with its songs in [list]), Recently played
     * keeps the whole list; on its own, the song.
     */
    fun recordPlay(track: Track, source: PlaySource? = null, list: List<Track> = emptyList()) {
        recordPlayOnly(track, source, list)
        onPlay?.invoke(track)
    }

    private fun recordPlayOnly(track: Track, source: PlaySource?, list: List<Track>) = update(soon = false) { d ->
        val old = d.stats[track.videoId]
        val now = clock()
        val stat = TrackStat(track, (old?.plays ?: 0) + 1, old?.seconds ?: 0, now)
        val item = if (source != null && source.isList) {
            val before = d.recent.firstOrNull { it.key == source.key }
            RecentItem(now, track, source, list.distinctBy { it.videoId }.take(RECENT_TRACKS).ifEmpty { before?.tracks.orEmpty() })
        } else RecentItem(now, track)
        d.copy(
            history = (listOf(track) + d.history.filter { it.videoId != track.videoId }).take(HISTORY_LIMIT),
            stats = trimStats(d.stats + (track.videoId to stat)),
            recent = (listOf(item) + d.recent.filter { it.key != item.key }).take(RECENT_LIMIT),
        )
    }

    /** Recently played, newest first (songs from before lists were kept count as songs). */
    /** What you played lately (songs, and the lists you played them from), newest first. */
    fun recentItems(d: LibraryData = data): List<RecentItem> = d.recent.sortedByDescending { it.at }.ifEmpty { d.history.map { RecentItem(0, it) } }

    /** Adds listening time for [track] on [day] (yyyy-MM-dd). */
    fun addListening(track: Track, seconds: Long, day: String) {
        if (seconds <= 0) return
        update(soon = false) { d ->
            val old = d.stats[track.videoId] ?: TrackStat(track, 0, 0, clock())
            val daily = (d.daily + (day to (d.daily[day] ?: 0) + seconds))
                .entries.sortedByDescending { it.key }.take(DAYS_KEPT).associate { it.key to it.value }
            d.copy(stats = trimStats(d.stats + (track.videoId to old.copy(seconds = old.seconds + seconds))), daily = daily)
        }
    }

    /** [lastDays] are day keys for the last 7 days, oldest first (the caller knows the calendar). */
    fun summary(lastDays: List<String>, d: LibraryData = data): ListeningSummary {
        val stats = d.stats.values
        val artists = stats.filter { it.track.artist.isNotBlank() }
            .groupBy { it.track.artist }
            .mapValues { (_, v) -> v.sumOf { it.seconds } / 60 }
            .entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
        var streak = 0
        for (day in lastDays.reversed()) { if ((d.daily[day] ?: 0) >= 60) streak++ else if (streak > 0 || day != lastDays.last()) break }
        return ListeningSummary(
            totalMinutes = d.daily.values.sum().coerceAtLeast(stats.sumOf { it.seconds }) / 60,
            songsPlayed = stats.count { it.plays > 0 },
            totalPlays = stats.sumOf { it.plays },
            topTracks = stats.sortedWith(compareByDescending<TrackStat> { it.plays }.thenByDescending { it.seconds }).take(10),
            topArtists = artists,
            week = lastDays.map { it to (d.daily[it] ?: 0) / 60 },
            streakDays = streak,
        )
    }

    private fun trimStats(stats: Map<String, TrackStat>): Map<String, TrackStat> =
        if (stats.size <= STATS_LIMIT) stats
        else stats.entries.sortedByDescending { it.value.lastPlayed }.take(STATS_LIMIT).associate { it.key to it.value }

    fun recordSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        update { d -> d.copy(searches = (listOf(q) + d.searches.filter { !it.equals(q, ignoreCase = true) }).take(SEARCH_LIMIT)) }
    }

    /**
     * Adds what a file brought in: playlists become new playlists (an identical one is skipped)
     * and liked songs are merged. Returns the playlists created.
     */
    fun import(imported: LibraryFiles.Imported): List<Playlist> {
        val created = mutableListOf<Playlist>()
        imported.playlists.filter { it.tracks.isNotEmpty() }.forEach { fp ->
            val duplicate = data.playlists.any { p -> p.name == fp.name && p.tracks.map { it.videoId } == fp.tracks.map { it.videoId } }
            if (!duplicate) created += createPlaylist(fp.name, fp.tracks)
        }
        if (imported.liked.isNotEmpty()) update { d ->
            val have = d.liked.map { it.videoId }.toSet()
            d.copy(liked = d.liked + imported.liked.filter { it.videoId !in have })
        }
        return created
    }

    /** Applies a change that came from the account (see [LibrarySync]). */
    fun replace(change: (LibraryData) -> LibraryData) = update(change = change)

    fun clearSearches() = update { it.copy(searches = emptyList()) }
    fun removeSearch(query: String) = update { d -> d.copy(searches = d.searches.filter { !it.equals(query, ignoreCase = true) }) }
    fun clearHistory() = update { it.copy(history = emptyList()) }

    /** Most played-again artists from history, for the home screen. */
    fun topArtists(limit: Int = 8, d: LibraryData = data): List<String> = d.history
        .map { it.artist }.filter { it.isNotBlank() }
        .groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.take(limit).map { it.key }

    private fun editPlaylist(id: String, edit: (Playlist) -> Playlist) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == id) edit(it).copy(updatedAt = clock()) else it })
    }

    /** [soon]: saved straight away; otherwise within [saveDelayMs] (listening time while music plays). */
    private fun update(soon: Boolean = true, change: (LibraryData) -> LibraryData) {
        // Never wait for the file while holding the lock the loader needs.
        if (current == null) ready.await()
        val snapshot: LibraryData
        val toNotify: List<(LibraryData) -> Unit>
        synchronized(this) {
            data = change(data)
            snapshot = data
            if (writer == null) save(snapshot)
            toNotify = listeners.toList()
        }
        if (writer != null) queueSave(snapshot, if (soon) 0 else saveDelayMs)
        toNotify.forEach { it(snapshot) }
    }

    private fun queueSave(d: LibraryData, delayMs: Long) {
        val w = writer ?: return
        synchronized(saveLock) {
            unsaved = d
            val q = queued
            // Already waiting: a save sooner than that one takes its place.
            if (q != null && (delayMs > 0 || q.getDelay(TimeUnit.MILLISECONDS) <= 0)) return
            q?.cancel(false)
            queued = w.schedule({ writeWaiting() }, delayMs, TimeUnit.MILLISECONDS)
        }
    }

    /** Saves a change that is still waiting, now (in the background when saving is). */
    fun flush() {
        val w = writer
        if (w == null) return
        w.execute { writeWaiting() }
    }

    /** Saves a change that is still waiting, on this thread (tests and shutting down). */
    fun flushNow() = writeWaiting()

    private fun writeWaiting() {
        // The newest change is taken and written under one lock, so an older one never lands last.
        synchronized(fileLock) {
            // Clearing [queued] here too: a change after this point always gets a save of its own.
            val d = synchronized(saveLock) { queued = null; unsaved.also { unsaved = null } } ?: return
            runCatching { save(d) }
        }
    }

    private fun load(): LibraryData = try {
        if (file.exists()) json.decodeFromString(LibraryData.serializer(), file.readText()) else LibraryData()
    } catch (e: Exception) {
        // A corrupt file shouldn't brick the app; keep a copy for recovery and start fresh.
        file.copyTo(File(file.parentFile, file.name + ".broken"), overwrite = true)
        LibraryData()
    }

    private fun save(d: LibraryData) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(LibraryData.serializer(), d))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    companion object {
        const val RECENT_LIMIT = 30
        const val RECENT_TRACKS = 60
        const val HISTORY_LIMIT = 100
        const val SEARCH_LIMIT = 15
        const val STATS_LIMIT = 1000
        const val DAYS_KEPT = 60
    }
}
