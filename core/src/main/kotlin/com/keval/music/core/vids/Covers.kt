package com.keval.music.core.vids

/** YouTube Music's covers come in any size you ask for; its lists of what you played and liked give tiny ones. */
object Covers {
    private val SIZE = Regex("=w(\\d+)-h(\\d+)")
    private const val LARGE = 1200

    /** [url] with at least [px] pixels to a side; other pictures stay as they are. */
    fun atLeast(url: String, px: Int): String {
        if ("=w" !in url || "googleusercontent.com" !in url && "ggpht.com" !in url) return url
        val m = SIZE.find(url) ?: return url
        val w = m.groupValues[1].toIntOrNull() ?: return url
        // Only square ones are covers; a wide one keeps its shape.
        if (m.groupValues[1] != m.groupValues[2] || w >= px) return url
        return url.replaceRange(m.range, "=w$px-h$px")
    }

    fun large(url: String, id: String): String =
        if ("i.ytimg.com/vi/" in url) "https://i.ytimg.com/vi/$id/maxresdefault.jpg" else atLeast(url, LARGE)
}
