package com.keval.music.core

/**
 * Picks what autoplay adds when the queue ends, without bringing back anything already heard:
 * not the same upload, and not the same song in another upload (official video, lyric video,
 * audio, live…), which YouTube's "up next" radio is full of.
 */
object AutoplayPicks {
    /** Songs from [candidates] not in [played] (matched by upload and by song), each song once. */
    fun fresh(candidates: List<Track>, played: Collection<Track>, limit: Int = 25): List<Track> {
        val ids = played.mapTo(HashSet()) { it.videoId }
        val songs = played.mapNotNullTo(HashSet()) { key(it) }
        val out = ArrayList<Track>()
        for (t in candidates) {
            if (out.size >= limit) break
            if (t.videoId in ids || (t.durationSec != 0L && t.durationSec !in 60..900)) continue
            val k = key(t)
            if (k != null && k in songs) continue
            ids += t.videoId
            k?.let { songs += it }
            out += t
        }
        return out
    }

    /** The song itself, whatever the upload ("Kesariya (Official Video)" → "kesariya"); null when too short to trust. */
    private fun key(t: Track): String? = TrackText.songKey(t.title).takeIf { it.length >= 3 }
}
