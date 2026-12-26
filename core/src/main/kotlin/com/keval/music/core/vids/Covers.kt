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

    private val VIDEO = Regex("https://i\\d*\\.ytimg\\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/(?:default|mqdefault|hqdefault|sddefault|hq720)\\.(?:jpg|webp)(?:\\?.*)?")

    /** The full picture (1280 by 720) of the video whose usual one is [url]; null for pictures of another kind. */
    fun sharp(url: String): String? = VIDEO.matchEntire(url)?.let { "https://i.ytimg.com/vi_webp/${it.groupValues[1]}/hq720.webp" }

    fun large(url: String, id: String): String =
        if ("i.ytimg.com/vi/" in url) "https://i.ytimg.com/vi/$id/maxresdefault.jpg" else atLeast(url, LARGE)
}
