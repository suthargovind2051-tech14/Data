package com.keval.music.core

import kotlinx.serialization.Serializable

/**
 * Where the music is playing from: a playlist, an artist, a search, a mix... Shown on the player
 * ("Playing from") and kept in Recently played as the whole list, not just the one song.
 */
@Serializable
data class PlaySource(
    val kind: String,
    /** What opens it again (a playlist id, an artist name, a search query); may be empty. */
    val id: String = "",
    val title: String,
) {
    /** One entry per list in Recently played. */
    val key: String get() = kind + ":" + id.ifBlank { title }.lowercase()

    /** A list worth remembering as a whole (a single song or the radio isn't). */
    val isList: Boolean get() = kind != RADIO && kind != SONG && kind != ROOM

    /** "Playlist", "Artist"... for the line under the name. */
    val label: String get() = when (kind) {
        PLAYLIST -> "Playlist"
        LIKED -> "Liked songs"
        ARTIST -> "Artist"
        ALBUM -> "Album"
        SEARCH -> "Search"
        MIX -> "Mix"
        HISTORY -> "Recently played"
        DOWNLOADS -> "Downloads"
        FRIEND -> "Friend's playlist"
        RADIO -> "Song radio"
        ROOM -> "Jam"
        CHART -> "Chart"
        else -> "Songs"
    }

    companion object {
        const val PLAYLIST = "playlist"
        const val LIKED = "liked"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val SEARCH = "search"
        const val MIX = "mix"
        const val HISTORY = "history"
        const val DOWNLOADS = "downloads"
        const val FRIEND = "friend"
        const val RADIO = "radio"
        const val ROOM = "room"
        const val CHART = "chart"
        const val SONG = "song"
    }
}

/**
 * One thing in Recently played: a whole list ([source] with a copy of its songs to play again)
 * or a song played on its own ([track]).
 */
@Serializable
data class RecentItem(
    val at: Long,
    val track: Track? = null,
    val source: PlaySource? = null,
    val tracks: List<Track> = emptyList(),
) {
    val key: String get() = source?.key ?: ("song:" + track?.videoId)
}
