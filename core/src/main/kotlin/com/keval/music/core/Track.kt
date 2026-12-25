package com.keval.music.core

import kotlinx.serialization.Serializable

/**
 * A playable song. [videoId] is the unique key everywhere (queue, library, rooms): a YouTube
 * video id, or `au_<id>` for a song from the free Audius catalog.
 */
@Serializable
data class Track(
    val videoId: String,
    val title: String,
    val artist: String = "",
    val durationSec: Long = 0,
    /** [SOURCE_YOUTUBE] or [SOURCE_AUDIUS]. */
    val source: String = SOURCE_YOUTUBE,
    /** Artwork URL for non-YouTube songs (YouTube artwork is derived from the id). */
    val art: String = "",
    /** Web page for sharing non-YouTube songs. */
    val link: String = "",
    /** The id of its music video, when YouTube Music has one beside the song. */
    val clip: String = "",
) {
    val isYouTube: Boolean get() = source == SOURCE_YOUTUBE

    val thumbnailUrl: String get() = sized(art, 226).ifBlank { "https://i.ytimg.com/vi/$videoId/mqdefault.jpg" }

    /** Higher resolution artwork for the full screen player. */
    val artworkUrl: String get() = sized(art, 720).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

    val shareUrl: String get() = link.ifBlank { "https://youtu.be/$videoId" }

    /** The id within its source ("D7KyD" for `au_D7KyD`). */
    val sourceId: String get() = if (source == SOURCE_AUDIUS) videoId.removePrefix(AUDIUS_PREFIX) else videoId

    companion object {
        const val SOURCE_YOUTUBE = "yt"
        const val SOURCE_AUDIUS = "audius"
        const val AUDIUS_PREFIX = "au_"

        /** YouTube Music art (googleusercontent) can be fetched at any size: `=w60-h60` → `=w720-h720`. */
        fun sized(url: String, px: Int): String =
            if ("googleusercontent.com" in url || "ggpht.com" in url) url.replace(Regex("=w\\d+-h\\d+"), "=w$px-h$px") else url

        fun thumbnailFor(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

        /** Valid ids: 11-char YouTube ids or `au_` + Audius id. */
        fun isValidId(id: String): Boolean =
            Regex("^[A-Za-z0-9_-]{11}$").matches(id) || Regex("^au_[A-Za-z0-9]{1,24}$").matches(id)
    }
}

fun formatDuration(totalSeconds: Long): String {
    if (totalSeconds <= 0) return "--:--"
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** A singer or band on YouTube Music. [photo] is a square (usually round-cropped) portrait. */
@kotlinx.serialization.Serializable
data class Artist(
    val name: String,
    val url: String = "",
    val photo: String = "",
    val subscribers: Long = -1,
) {
    fun photoUrl(px: Int = 360): String = Track.sized(photo, px)
}

