package com.keval.music.core.vids

import kotlinx.serialization.Serializable

/** One video, Short or live stream in a list. */
@Serializable
data class Video(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelUrl: String = "",
    val channelAvatar: String = "",
    val thumb: String = "",
    val durationSec: Long = 0,
    val views: Long = -1,
    val uploaded: String = "",
    val uploadedAt: Long = 0,
    val live: Boolean = false,
    val short: Boolean = false,
    val verified: Boolean = false,
    /** How much of it you watched on any device, in percent, when YouTube says. */
    val watched: Int = -1,
    /** A song's music video, by its id, when YouTube Music has one beside it. */
    val clip: String = "",
) {
    val url: String get() = "https://www.youtube.com/watch?v=$id"
    /** The thumbnail, or YouTube's standard one for the id. */
    val image: String get() = if (thumb.isBlank()) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else Covers.atLeast(thumb, 544)
    /** The same picture as large as there is, for a whole screen. A video may not have one: [image] is there then. */
    val largeImage: String get() = Covers.large(image, id)
}

@Serializable
data class Channel(
    val url: String,
    val name: String,
    val avatar: String = "",
    val subscribers: Long = -1,
    val verified: Boolean = false,
    val videos: Long = -1,
)

@Serializable
data class PlaylistItem(val url: String, val name: String, val thumb: String = "", val count: Long = -1, val by: String = "") {
    val id: String get() = YtAccountApi.playlistId(url).orEmpty()
    /** A Mix: made for you by YouTube; it plays at once and goes on as you watch. */
    val mix: Boolean get() = id.startsWith("RD")
    /** The video it starts with, when known. */
    val first: String get() = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1).orEmpty()

    companion object {
        fun url(id: String, first: String = "") = if (first.isBlank()) "https://www.youtube.com/playlist?list=$id" else "https://www.youtube.com/watch?v=$first&list=$id"
    }
}

/** A search or channel result. */
sealed interface Hit {
    data class V(val video: Video) : Hit
    data class C(val channel: Channel) : Hit
    data class P(val playlist: PlaylistItem) : Hit
    /** A row of Shorts between the videos, where YouTube puts one. */
    data class S(val shorts: List<Video>) : Hit
}

/** A page of a list; [more] loads the next page while [hasMore]. [total] is the full count when known. */
class Feed<T>(
    val items: List<T>, private val next: (() -> Feed<T>)? = null, val total: Int = -1,
    /** Why this isn't YouTube's own list for your account, or blank when it is (or you're signed out). */
    val note: String = "",
) {
    val hasMore: Boolean get() = next != null
    fun more(): Feed<T> = next?.invoke() ?: Feed(emptyList())
}

fun <T> Feed<T>.keep(p: (T) -> Boolean): Feed<T> = Feed(items.filter(p), if (hasMore) { { more().keep(p) } } else null, total, note)
fun <T, R> Feed<T>.mapItems(f: (T) -> R?): Feed<R> = Feed(items.mapNotNull(f), if (hasMore) { { more().mapItems(f) } } else null, total, note)
fun <T> Feed<T>.noted(note: String): Feed<T> = Feed(items, if (hasMore) { { more() } } else null, total, note)

/** One from each list in turn. */
fun <T> interleave(lists: List<List<T>>): List<T> {
    val out = ArrayList<T>()
    val longest = lists.maxOfOrNull { it.size } ?: 0
    for (i in 0 until longest) for (l in lists) if (i < l.size) out += l[i]
    return out
}
