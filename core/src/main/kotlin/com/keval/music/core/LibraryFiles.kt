package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Export/import as plain files: one playlist to send to a friend, or the whole library as a
 * backup. No server or account involved — the file is the share.
 */
object LibraryFiles {
    const val KIND_PLAYLIST = "playlist"
    const val KIND_LIBRARY = "library"
    const val EXTENSION = ".vibe.json"
    const val MIME = "application/json"
    private const val MAX_TRACKS = 10_000

    @Serializable
    data class FilePlaylist(val name: String, val tracks: List<Track> = emptyList())

    @Serializable
    data class VibraFile(
        val app: String = "vibra",
        val kind: String = KIND_PLAYLIST,
        val version: Int = 1,
        val exportedAt: Long = 0,
        val playlists: List<FilePlaylist> = emptyList(),
        val liked: List<Track> = emptyList(),
    )

    data class Imported(val kind: String, val playlists: List<FilePlaylist>, val liked: List<Track>) {
        val trackCount get() = playlists.sumOf { it.tracks.size } + liked.size
    }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    fun exportPlaylist(name: String, tracks: List<Track>, now: Long = System.currentTimeMillis()): String =
        json.encodeToString(VibraFile.serializer(), VibraFile(kind = KIND_PLAYLIST, exportedAt = now, playlists = listOf(FilePlaylist(name, tracks))))

    fun exportLibrary(data: LibraryData, now: Long = System.currentTimeMillis()): String =
        json.encodeToString(
            VibraFile.serializer(),
            VibraFile(
                kind = KIND_LIBRARY,
                exportedAt = now,
                playlists = data.playlists.map { FilePlaylist(it.name, it.tracks) },
                liked = data.liked,
            ),
        )

    /** A safe file name like "Road Trip.vibe.json". */
    fun fileName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ").trim().take(60).ifBlank { "playlist" } + EXTENSION

    /** Reads a Vibe Music file (or an old shared-playlist message). Null when it isn't one. */
    fun parse(text: String): Imported? {
        val trimmed = text.trim().removePrefix("")
        if (trimmed.startsWith("{")) {
            val f = runCatching { json.decodeFromString(VibraFile.serializer(), trimmed) }.getOrNull() ?: return null
            if (f.playlists.isEmpty() && f.liked.isEmpty()) return null
            var budget = MAX_TRACKS
            val playlists = f.playlists.map { p ->
                val tracks = clean(p.tracks).take(budget).also { budget -= it.size }
                FilePlaylist(p.name.trim().take(80).ifBlank { "Imported playlist" }, tracks)
            }
            return Imported(f.kind, playlists, clean(f.liked).take(budget.coerceAtLeast(0)))
        }
        // Playlists shared as text by older versions.
        return ShareCodes.parsePlaylist(trimmed)?.let { Imported(KIND_PLAYLIST, listOf(FilePlaylist(it.name, it.tracks)), emptyList()) }
    }

    private fun clean(tracks: List<Track>): List<Track> = tracks
        .filter { Track.isValidId(it.videoId) && it.title.isNotBlank() }
        .map {
            it.copy(
                title = it.title.take(200),
                artist = it.artist.take(120),
                art = it.art.takeIf { a -> a.startsWith("https://") }.orEmpty(),
                link = it.link.takeIf { l -> l.startsWith("https://") }.orEmpty(),
            )
        }
        .distinctBy { it.videoId }
}
