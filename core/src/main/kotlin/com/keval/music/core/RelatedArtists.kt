package com.keval.music.core

/**
 * Singers like one you picked: the ones YouTube keeps playing next to their songs (same scene,
 * same kind of music), then popular singers in the same language.
 */
object RelatedArtists {
    /** Words that mean a channel, label or uploader, not a singer. */
    private val NOT_A_SINGER = setOf(
        "music", "records", "series", "official", "topic", "lyrics", "lyric", "lofi", "status", "songs", "song", "hits",
        "jukebox", "vevo", "studio", "studios", "entertainment", "films", "movies", "channel", "media", "company", "tv",
        "audio", "video", "videos", "creation", "creations", "production", "productions", "digital", "world", "india",
        "bollywood", "mashup", "remix", "dj", "nonstop", "vlog", "vlogs", "playz", "aesthetic", "air", "gaming", "tube",
        "yrf", "zee", "saregama", "tips", "sony", "speed", "label", "beats", "vibes", "presents", "box", "hub", "club", "comedy", "factory", "masterpiece", "fan", "fans", "news",
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun looksLikeSinger(name: String): Boolean {
        val words = name.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return name.length in 3..30 && name.none(Char::isDigit) && words.size in 1..4 && words.none { it in NOT_A_SINGER } &&
            !name.contains("(") && name != name.uppercase()
    }

    /** The singers named in a song's artist line ("A, B & C feat. D"). */
    private fun singers(line: String): List<String> = line
        .split(",", "&", " x ", " X ", " feat.", " feat ", " ft.", " ft ", " and ", "|", "/")
        .map { it.trim().trim('-', '–', '.') }
        .filter(::looksLikeSinger)

    /**
     * [related]: songs YouTube plays next to the artist's. [known]: singers the app knows by name
     * (they're trusted even when seen once). [sameLanguage]: fillers in the artist's language.
     */
    fun rank(artist: String, related: List<Track>, sameLanguage: List<String>, known: Collection<String> = PersonalCatalog.ALL_ARTISTS, limit: Int = 8): List<String> {
        val self = norm(artist)
        val knownKeys = known.map(::norm).toSet()
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        for (t in related) for (name in singers(t.artist).distinctBy(::norm)) {
            val k = norm(name)
            if (k.isEmpty() || k == self || self.contains(k) || k.contains(self)) continue
            counts[k] = (counts[k]?.first ?: name) to ((counts[k]?.second ?: 0) + 1)
        }
        val ranked = counts.entries.sortedByDescending { it.value.second }
        val trusted = ranked.filter { it.key in knownKeys }.map { it.value.first }
        val repeated = ranked.filter { it.key !in knownKeys && it.value.second >= 2 }.map { it.value.first }
        val language = sameLanguage.filter { norm(it) != self }
        // Singers it knows first, then its own picks in the language, then other names seen twice.
        return (trusted + language.take(4) + repeated + language.drop(4)).distinctBy(::norm).take(limit)
    }
}
