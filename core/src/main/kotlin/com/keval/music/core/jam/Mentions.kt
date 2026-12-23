package com.keval.music.core.jam

/**
 * Tagging people in the room chat: "@name" in a message. A person's tag is their username when
 * they have one, otherwise their display name without spaces, so it reads as one word.
 */
object Mentions {
    /** The word typed after "@" for this person. */
    fun handle(name: String, username: String = ""): String =
        username.trim().ifBlank { name.filter { it.isLetterOrDigit() || it == '_' || it == '.' } }.ifBlank { "listener" }

    /**
     * The "@..." being typed right before the cursor ([cursor] = text length when unknown), as
     * (start of the "@", what follows it so far), or null when the cursor isn't in a tag.
     */
    fun typing(text: String, cursor: Int = text.length): Pair<Int, String>? {
        val end = cursor.coerceIn(0, text.length)
        var i = end - 1
        while (i >= 0 && isTagChar(text[i])) i--
        if (i < 0 || text[i] != '@') return null
        // "@" starts a word: at the beginning or after a space ("me@x" is an email, not a tag).
        if (i > 0 && !text[i - 1].isWhitespace()) return null
        return i to text.substring(i + 1, end)
    }

    /** [text] with the tag being typed (from [start] to [cursor]) replaced by "@handle ". */
    fun insert(text: String, start: Int, cursor: Int, handle: String): Pair<String, Int> {
        val end = cursor.coerceIn(start, text.length)
        val rest = text.substring(end).let { if (it.startsWith(" ")) it.drop(1) else it }
        val head = text.substring(0, start) + "@" + handle + " "
        return (head + rest) to head.length
    }

    /** People matching what's typed after "@": names or usernames starting with it first. */
    fun <T> suggest(query: String, people: List<T>, name: (T) -> String, username: (T) -> String): List<T> {
        val q = query.lowercase()
        fun words(p: T) = (name(p).lowercase().split(' ') + username(p).lowercase() + handle(name(p), username(p)).lowercase()).filter { it.isNotBlank() }
        val starts = people.filter { p -> words(p).any { it.startsWith(q) } }
        val contains = people.filter { p -> p !in starts && (name(p).lowercase().contains(q) || username(p).lowercase().contains(q)) }
        return starts + contains
    }

    /** True when [text] tags the person with [handle] ("@handle" as a whole word, any case). */
    fun tags(text: String, handle: String): Boolean {
        if (handle.isBlank()) return false
        var at = text.indexOf("@", 0)
        while (at >= 0) {
            val word = text.substring(at + 1).takeWhile(::isTagChar)
            if ((at == 0 || text[at - 1].isWhitespace() || text[at - 1] in "([{\"'") && word.equals(handle, ignoreCase = true)) return true
            at = text.indexOf("@", at + 1)
        }
        return false
    }

    /** Where the tags are in [text]: (start, end) of each "@word" that names one of [handles]. */
    fun spans(text: String, handles: Collection<String>): List<IntRange> {
        val set = handles.map { it.lowercase() }.toSet()
        val out = ArrayList<IntRange>()
        var at = text.indexOf('@')
        while (at >= 0) {
            val word = text.substring(at + 1).takeWhile(::isTagChar)
            if (word.isNotEmpty() && word.lowercase() in set && (at == 0 || !text[at - 1].isLetterOrDigit())) out += at until at + 1 + word.length
            at = text.indexOf('@', at + 1)
        }
        return out
    }

    private fun isTagChar(c: Char) = c.isLetterOrDigit() || c == '_' || c == '.'
}
