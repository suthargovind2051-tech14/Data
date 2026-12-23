package com.keval.music.core.radio

/**
 * Songs and videos the radio brings, described the same way: the song's own name (without
 * "Official Video", the film and the cast), what kind of version it is (remix, slowed, live,
 * a mashup, an hour of songs), and a key that is the same for every upload of one song.
 */
object TitleClean {
    /** Kinds of version. A radio leaves these out unless you're playing that kind yourself. */
    enum class Flag { REMIX, MASHUP, SLOWED, SPED_UP, LIVE, COVER, INSTRUMENTAL, COMPILATION }

    private val FLAG_WORDS: Map<Flag, List<String>> = mapOf(
        Flag.REMIX to listOf("remix", "dance mix", "club mix", "dj mix", "edm mix", "mix)", "rmx", "bootleg"),
        Flag.MASHUP to listOf("mashup", "mash up", "mash-up", "medley"),
        Flag.SLOWED to listOf("slowed", "reverb", "lofi", "lo-fi", "lo fi", "chill mix"),
        Flag.SPED_UP to listOf("sped up", "speed up", "nightcore"),
        Flag.LIVE to listOf("live at", "live in", "(live", "live performance", "concert", "unplugged"),
        Flag.COVER to listOf("cover", "karaoke", "female version", "male version", "reprise"),
        Flag.INSTRUMENTAL to listOf("instrumental", "8d audio", "8d song", "ringtone", "bgm"),
        Flag.COMPILATION to listOf("jukebox", "nonstop", "non stop", "non-stop", "full album", "all songs", "back to back", "best of", "top 10", "top 20", "top 50", " hours", "1 hour", "hour mix", "playlist", "compilation"),
    )

    fun flags(title: String): Set<Flag> {
        val t = " " + title.lowercase() + " "
        return FLAG_WORDS.filterValues { words -> words.any { it in t } }.keys
    }

    /** The same for every upload of one song: "Kesariya (Official Video) | Brahmastra" is "kesariya". */
    fun key(title: String): String = name(title).lowercase()
        .replace(Regex("""\s*(feat\.?|ft\.?|featuring)\s.*$"""), "")
        .replace(Regex("""[^\p{L}\p{N}]+"""), "")

    private val NOISE = Regex(
        """\s*[(\[](?:[^)\]]*?(?:official|video|audio|lyric|lyrical|4k|hd|hq|visuali[sz]er|full song|song|teaser|trailer|from\s|film version|movie version|title track|hindi|tamil|telugu|kannada|malayalam|punjabi|bengali|marathi|english)[^)\]]*)[)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val SKIP_PART = Regex(
        """^(coke studio.*|season\s*\d+.*|lyrical|lyrics?|official.*|full (video|song|audio)|video|audio|song|4k|hd|new song.*|latest.*songs?.*|\d{4})$""",
        RegexOption.IGNORE_CASE,
    )
    private val PREFIX = Regex("""^(lyrical|full video|full song|video|audio|song)\s*[:|\-]\s*""", RegexOption.IGNORE_CASE)
    private val SHOUT_PREFIX = Regex("""^[A-Z0-9 .&']{3,}:\s+""")
    private val TAIL = Regex("""\s+(full video song|full video|video song|full song|official music video|official video|official audio|lyric video|lyrical video|song|video)\s*$""", RegexOption.IGNORE_CASE)

    private val JUNK = Regex(
        """\b(official (music |lyric(al)? )?video|official audio|official|full video songs?|full video|video songs?|full songs?|lyrical video|lyric video|lyrical|4k|hd)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** The song's own name from a video's title. */
    fun name(raw: String): String {
        var t = raw.replace(Regex("""[\p{So}\p{Cn}]"""), "").replace('｜', '|').trim()
        t = t.replace(PREFIX, "").replace(SHOUT_PREFIX, "")
        // "Song | Film | Cast | Composer": the song is the first part that isn't a show or a label.
        val parts = t.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        t = parts.firstOrNull { !SKIP_PART.matches(it.replace(NOISE, "").trim()) } ?: parts.firstOrNull().orEmpty()
        t = t.replace(PREFIX, "")
        // "Song Full Video, Singer": the singer after the comma goes.
        t = t.replace(Regex("""\s*\b(full video|official video|official music video|lyrical video|lyric video|video song|full song)\b\s*,.*$""", RegexOption.IGNORE_CASE), "")
        // Credits after a tag like "(Official Video)": the song is what comes before it.
        NOISE.find(t)?.let { m -> t.substring(0, m.range.first).trim().takeIf { it.isNotEmpty() }?.let { t = it } }
        t = t.replace(NOISE, "").replace(JUNK, " ")
        // "Song - Film" (labels' style): keep the song.
        t = t.split(" - ", " – ", " — ").first().trim()
        // "Song: Singers": keep the song.
        Regex("""\s*:\s*""").find(t)?.let { m ->
            val left = t.substring(0, m.range.first).trim()
            t = if (left.isNotEmpty() && left.split(' ').size <= 4) left else t.substring(m.range.last + 1)
        }
        // "Tum Hi Ho Song Aashiqui 2": the film after "Song" goes.
        if (t.trim().split(Regex("""\s+""")).size >= 4) t = t.replace(Regex("""(?<=\S)\s+song\s+\S.*$""", RegexOption.IGNORE_CASE), "")
        t = t.replace(TAIL, "").replace(Regex("""\s+"""), " ").trim().trim(',', ':', '-', ' ')
        // "JAB TAK" reads as "Jab Tak".
        if (t.length > 3 && t.any { it in 'A'..'Z' } && t == t.uppercase() && t.all { it.code < 0x250 }) {
            t = t.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase() } }
        }
        return t.ifBlank { raw.trim() }
    }

    private val LABELS = setOf(
        "t-series", "sony music india", "saregama music", "yrf", "zee music company", "tips official", "tips music", "speed records",
        "times music", "aditya music", "lahari music", "think music india", "sun music", "white hill music", "desi melodies",
        "geet mp3", "shemaroo", "eros now music", "universal music india", "warner music india", "jjust music", "vyrl originals",
        "top music videos", "sony music", "universal music", "warner records", "atlantic records", "columbia records", "venus",
    )
    private val PLAYLISTY = Regex("""playlist|best of|non ?stop|\bhits\b|collection|\bsongs\b|valentine|special|jukebox|\blofi\b|\bchill\b|\bvibes\b|\blabel\b|records$""", RegexOption.IGNORE_CASE)

    /** The singer from a channel's name: "OneRepublicVEVO" is OneRepublic; labels and playlists say nothing. */
    fun artist(channel: String): String {
        val c = channel.replace(Regex("""\s*-\s*Topic$"""), "").replace(Regex("""VEVO$"""), "")
            .replace(Regex("""\s*(Official|Officiel|Oficial)$""", RegexOption.IGNORE_CASE), "").replace(Regex("""[\p{So}\p{Cn}]"""), "").trim()
        if (c.isEmpty() || c.length > 32 || '|' in c || PLAYLISTY.containsMatchIn(c) || c.lowercase() in LABELS) return ""
        return c
    }

    private fun squash(s: String) = s.lowercase().replace(Regex("""[^\p{L}\p{N}]"""), "")

    /**
     * A video's song and singer. "OneRepublic - Counting Stars" (the singer's way) is Counting
     * Stars by OneRepublic; "Kesariya - Brahmastra | Ranbir..." (a label's way) is Kesariya, with
     * the channel as the singer when it is one.
     */
    fun split(raw: String, channel: String): Pair<String, String> {
        val ch = artist(channel)
        val dash = raw.split(" - ", " – ")
        if (dash.size >= 2) {
            val left = dash[0].trim()
            val rest = dash.drop(1).joinToString(" - ")
            val l = squash(left)
            val c = squash(ch.ifEmpty { channel })
            val sameAsChannel = l.isNotEmpty() && c.isNotEmpty() && (l == c || c.startsWith(l) || l.startsWith(c))
            val singersWay = '|' !in raw && left.split(' ').size <= 4
            if (sameAsChannel || singersWay) return name(rest) to left
        }
        return name(raw) to ch
    }

    /** "3:05" or "1:02:03" in seconds (0 when unknown). */
    fun seconds(text: String): Long {
        val p = text.trim().split(':').mapNotNull { it.toLongOrNull() }
        if (p.isEmpty() || p.size != text.trim().split(':').size) return 0
        return p.fold(0L) { acc, v -> acc * 60 + v }
    }

    /** The writing a title uses, to keep a radio in one language when it can tell. */
    fun script(text: String): String {
        val counts = HashMap<String, Int>()
        for (ch in text) {
            val s = when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.LATIN -> "latin"
                Character.UnicodeScript.DEVANAGARI -> "devanagari"
                Character.UnicodeScript.GURMUKHI -> "gurmukhi"
                Character.UnicodeScript.TAMIL -> "tamil"
                Character.UnicodeScript.TELUGU -> "telugu"
                Character.UnicodeScript.KANNADA -> "kannada"
                Character.UnicodeScript.MALAYALAM -> "malayalam"
                Character.UnicodeScript.BENGALI -> "bengali"
                Character.UnicodeScript.ARABIC -> "arabic"
                Character.UnicodeScript.HANGUL -> "hangul"
                Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> "cjk"
                else -> null
            } ?: continue
            counts[s] = (counts[s] ?: 0) + 1
        }
        return counts.maxByOrNull { it.value }?.key ?: "latin"
    }
}
