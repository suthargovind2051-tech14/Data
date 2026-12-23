package com.keval.music.core.vids

/** What someone asked for by voice ("play my liked videos", "play lo-fi beats"). */
sealed interface CarAsk {
    /** Nothing in particular: carry on, or something suggested. */
    data object Anything : CarAsk
    data object Suggestions : CarAsk
    data object History : CarAsk
    data object Liked : CarAsk
    data object Later : CarAsk
    data object Subscriptions : CarAsk
    data class Playlist(val name: String) : CarAsk
    data class Latest(val channel: String) : CarAsk
    data class Search(val query: String) : CarAsk
}

object CarVoice {
    private val WAKE = Regex("(?i)^(hey|ok|okay)\\s+google[,\\s]*")
    private val VERB = Regex("(?i)^(please\\s+)?(play|start|put on|listen to|watch|open|show)\\s+(me\\s+)?")
    private val ANYTHING = Regex("(?i)^(some\\s+)?(music|songs?|videos?|something|anything|it)?$")

    /** The words asked for, without "play" and "on [app]". */
    fun clean(raw: String?, app: String): String {
        var q = raw.orEmpty().trim().trimEnd('.', '!', '?')
        q = WAKE.replace(q, "")
        // Voice typing splits or joins the app's name as it likes: "Play Pro", "PlayPro".
        val name = app.trim().split(Regex("\\s+")).joinToString("\\s*") { Regex.escape(it) }
        q = Regex("(?i)\\s+(on|in|from|using|with)\\s+$name\\s*$").replace(q, "")
        if (Regex("(?i)^((open|start|play)\\s+)?$name$").matches(q)) return ""
        q = VERB.replace(q, "")
        return q.trim().trimEnd('.', '!', '?', ',')
    }

    fun ask(raw: String?, app: String, title: String? = null, artist: String? = null, playlist: String? = null): CarAsk {
        val q = clean(raw, app)
        if (q.isBlank() || ANYTHING.matches(q)) {
            if (!playlist.isNullOrBlank()) return CarAsk.Playlist(playlist.trim())
            val parts = listOfNotNull(title?.trim()?.ifEmpty { null }, artist?.trim()?.ifEmpty { null })
            return if (parts.isEmpty()) CarAsk.Anything else CarAsk.Search(parts.joinToString(" "))
        }
        val t = q.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), "").replace(Regex("\\s+"), " ").removePrefix("from ").removePrefix("my ").removePrefix("the ").trim()
        return when {
            t in setOf("history", "watch history", "recent videos", "recently watched") -> CarAsk.History
            t in setOf("likes", "liked videos", "liked songs", "liked video", "videos i liked", "liked") -> CarAsk.Liked
            t in setOf("watch later", "watch later list", "watch later playlist", "watch later videos") -> CarAsk.Later
            t in setOf("subscriptions", "subscription", "subscribed channels", "new videos", "subscription videos", "videos from my subscriptions") -> CarAsk.Subscriptions
            t in setOf("recommendations", "suggestions", "recommended", "recommended videos", "suggested videos", "home", "something good") -> CarAsk.Suggestions
            else -> {
                Regex("^(?:latest|newest|new) (?:video|videos|episode|upload|uploads) (?:from|by|of) (.+)$").find(t)?.let { return CarAsk.Latest(it.groupValues[1]) }
                Regex("^playlist (.+)$").find(t)?.let { return CarAsk.Playlist(it.groupValues[1]) }
                Regex("^(.+) playlist$").find(t)?.let { return CarAsk.Playlist(it.groupValues[1]) }
                CarAsk.Search(q)
            }
        }
    }

    /** Names compared the way they sound alike: letters and digits only. */
    fun same(a: String, b: String) = key(a).let { it.isNotEmpty() && it == key(b) }
    private fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
}
