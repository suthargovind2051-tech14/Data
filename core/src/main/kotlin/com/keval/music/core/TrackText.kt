package com.keval.music.core

/** Cleans YouTube titles/channel names into something that reads like a music library. */
object TrackText {
    private val NOISE = Regex(
        """\s*[(\[](?:official\s*)?(?:hd\s*|4k\s*|hq\s*)?(?:music\s*|lyric[s]?\s*|audio\s*|video\s*|visuali[sz]er\s*|""" +
            """mv\s*|m/v\s*|lyric\s*video\s*|full\s*audio\s*|audio\s*only\s*)+[)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val ENTITIES = mapOf(
        "&amp;" to "&", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'",
        "&lt;" to "<", "&gt;" to ">", "&nbsp;" to " ",
    )

    fun decodeHtml(text: String): String {
        var out = text
        ENTITIES.forEach { (k, v) -> out = out.replace(k, v) }
        return Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
        }
    }

    fun cleanChannel(channel: String): String = decodeHtml(channel)
        .removeSuffix(" - Topic")
        .replace(Regex("VEVO$"), "")
        .replace(Regex("\\s*Official$", RegexOption.IGNORE_CASE), "")
        .trim()

    /**
     * Returns (title, artist). Splits "Artist - Song (Official Video)" style titles and falls
     * back to the cleaned channel name as the artist.
     */
    fun split(rawTitle: String, rawChannel: String): Pair<String, String> {
        val title = NOISE.replace(decodeHtml(rawTitle), "").trim()
        val channel = cleanChannel(rawChannel)
        val dash = Regex("""\s+[-–—]\s+""").find(title)
        if (dash != null) {
            val left = title.substring(0, dash.range.first).trim()
            val right = title.substring(dash.range.last + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) return right to left
        }
        return title to channel
    }

    private val BRACKETS = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val FEAT = Regex("""\b(ft|feat|featuring)\b.*""")
    private val WORDS_NOT_IN_A_NAME = Regex(
        """\b(official|video|videos|lyric|lyrics|lyrical|audio|full|song|songs|hd|4k|hq|remastered|remaster|version|""" +
            """visualizer|visualiser|mv|music|from|movie|film|ost|soundtrack)\b""",
    )

    /**
     * What makes two uploads "the same song": the title without brackets, "feat." parts, words
     * like "official video / lyrics / full audio", the movie after a "|", and punctuation. So
     * "Kesariya (Official Video) | Brahmastra" and "Kesariya - Lyrical" are one song.
     */
    fun songKey(title: String): String {
        var t = decodeHtml(title).lowercase()
        t = BRACKETS.replace(t, " ")
        t = t.substringBefore('|').substringBefore('｜')
        // "Song - Lyrical" / "Song - From Movie": the part before a dash, when there is one.
        Regex("""\s+[-–—]\s+""").find(t)?.let { m -> t.substring(0, m.range.first).takeIf { it.isNotBlank() }?.let { t = it } }
        t = FEAT.replace(t, " ")
        t = WORDS_NOT_IN_A_NAME.replace(t, " ")
        return t.replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
    }
}

/**
 * Keeps one upload of each song (the first), so "Play all" never plays the official video, the
 * lyric video and the audio of the same song in a row.
 */
fun List<Track>.distinctSongs(): List<Track> {
    val seen = HashSet<String>()
    return filter { t ->
        val key = TrackText.songKey(t.title).ifBlank { t.videoId }
        seen.add(key) && seen.add("id:" + t.videoId)
    }
}

