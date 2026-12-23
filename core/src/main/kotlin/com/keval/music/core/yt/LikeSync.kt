package com.keval.music.core.yt

import com.keval.music.core.Track

/**
 * Keeps liked songs the same in the app and on YouTube Music, both ways. [base] is what YouTube
 * had at the last sync, which tells a like added on one side apart from one taken away on the
 * other:
 * - on YouTube, not here: liked on YouTube since (added here), or unliked here (unliked there);
 * - here, not on YouTube: liked here since (liked there), or unliked on YouTube (taken off here).
 * The first sync has no [base]: both sides are joined and nothing is taken away.
 */
object LikeSync {
    data class Result(
        /** The app's liked songs after the sync, newest first. */
        val liked: List<Track>,
        /** To like on YouTube. */
        val toLike: List<Track>,
        /** To unlike on YouTube. */
        val toUnlike: List<String>,
        /** What YouTube has once those are sent: the next sync's [base]. */
        val base: Set<String>,
    )

    /**
     * [remote] is YouTube's list, newest first. [remoteComplete]: the whole list was read (when
     * it was cut short, a song missing from it may just be further down, so nothing is taken
     * away here for that).
     */
    fun merge(local: List<Track>, remote: List<Track>, base: Set<String>?, remoteComplete: Boolean = true): Result {
        val localIds = local.map { it.videoId }.toHashSet()
        val remoteIds = remote.map { it.videoId }.toHashSet()
        if (base == null) {
            val toLike = local.filter { it.isYouTube && it.videoId !in remoteIds }
            val liked = local + remote.filter { it.videoId !in localIds }
            return Result(liked, toLike, emptyList(), remoteIds + toLike.map { it.videoId })
        }
        // Liked on YouTube since the last sync: on top, in YouTube's order.
        val added = remote.filter { it.videoId !in localIds && it.videoId !in base }
        // Unliked here since the last sync (YouTube still has them).
        val toUnlike = remote.filter { it.videoId !in localIds && it.videoId in base }.map { it.videoId }
        // Unliked on YouTube since the last sync.
        val gone = if (remoteComplete) local.filter { it.videoId !in remoteIds && it.videoId in base }.map { it.videoId }.toHashSet() else emptySet()
        // Liked here since the last sync (or a like that didn't reach YouTube).
        val toLike = local.filter { it.isYouTube && it.videoId !in remoteIds && it.videoId !in base }
        val liked = added + local.filter { it.videoId !in gone }
        val nextBase = (remoteIds - toUnlike.toSet()) + toLike.map { it.videoId } +
            // Cut short: keep what was known beyond the part read.
            if (remoteComplete) emptySet() else base.filter { it in localIds }
        return Result(liked, toLike, toUnlike, nextBase)
    }
}
