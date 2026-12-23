package com.keval.music.core

/**
 * What someone said to the assistant ("Play Kal Ho Na Ho on Vibe Music"), as a search: the
 * words around the song taken off, and the best matching song picked from the results.
 */
object VoiceQuery {
    private val APP = Regex("(?i)\\s+(on|in|from|using|with)\\s+vibe\\s*music\\s*$")
    private val WAKE = Regex("(?i)^(hey|ok|okay)\\s+google[,\\s]*")
    private val VERB = Regex("(?i)^(please\\s+)?(play|start|put on|listen to|i want to hear)\\s+(me\\s+)?(the\\s+)?(song\\s+|track\\s+|gaana\\s+|gana\\s+)?")
    private val NOUN = Regex("(?i)\\s+(song|track|gaana|gana)$")
    /** "Play", "play music", "play some songs": nothing in particular. */
    private val ANYTHING = Regex("(?i)^(please\\s+)?(play|start|put on)?\\s*(some\\s+)?(music|songs?|something|anything)?$")

    /** "play the song kal ho na ho on vibe music" to "kal ho na ho". */
    fun clean(raw: String?): String {
        var q = raw.orEmpty().trim().trimEnd('.', '!', '?')
        q = WAKE.replace(q, "")
        q = APP.replace(q, "")
        q = VERB.replace(q, "")
        q = NOUN.replace(q, "")
        q = q.trim().trimEnd('.', '!', '?', ',')
        return if (ANYTHING.matches(q)) "" else q
    }

    /** The search for a request split into a title and a singer by the assistant (either may be missing). */
    fun of(query: String?, title: String?, artist: String?): String {
        val q = clean(query)
        if (q.isNotBlank()) return q
        return listOfNotNull(title?.trim()?.takeIf { it.isNotEmpty() }, artist?.trim()?.takeIf { it.isNotEmpty() }).joinToString(" ")
    }

    /**
     * The result that is the song asked for: its title matches the request (or the request starts
     * with it, as in "kal ho na ho sonu nigam"), else the first result.
     */
    fun best(query: String, results: List<Track>): Track? {
        val want = TrackText.songKey(query)
        if (want.isNotBlank()) {
            results.firstOrNull { TrackText.songKey(it.title) == want }?.let { return it }
            results.firstOrNull { val k = TrackText.songKey(it.title); k.length >= 3 && (want.startsWith(k) || k.startsWith(want)) }?.let { return it }
        }
        return results.firstOrNull()
    }
}
