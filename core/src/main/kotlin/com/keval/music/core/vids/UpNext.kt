package com.keval.music.core.vids

/**
 * What plays now, before it and after it: the list you started (a playlist, your history, a
 * row in the car), else what YouTube suggests after this video. The app, the notification and
 * the car all step through this same list.
 */
data class UpNext(
    val current: Video? = null,
    /** The list you started, or empty. */
    val queue: List<Video> = emptyList(),
    /** Where the list came from (a place in the car's menus), or blank. */
    val from: String = "",
    /** What played before, oldest first (when there's no list). */
    val back: List<Video> = emptyList(),
    /** Videos YouTube suggests after this one. */
    val related: List<Video> = emptyList(),
    /** The one YouTube itself would play next. */
    val autoplayId: String? = null,
) {
    private val at = queue.indexOfFirst { it.id == current?.id }

    /** Suggestions that can follow by themselves: no live streams or Shorts. */
    private val after: List<Video> by lazy {
        val seen = (queue.map { it.id } + listOfNotNull(current?.id)).toHashSet()
        val ok = related.filter { !it.live && !it.short && it.id !in seen }.distinctBy { it.id }
        val first = ok.firstOrNull { it.id == autoplayId } ?: return@lazy ok.take(SUGGESTED)
        (listOf(first) + ok.filter { it.id != first.id }).take(SUGGESTED)
    }

    /** The list as shown in the car and to other devices, around what's playing. */
    val items: List<Video> by lazy {
        val now = current ?: return@lazy emptyList()
        if (at < 0) return@lazy back.filter { it.id != now.id } + now + after.filter { a -> back.none { it.id == a.id } }
        val list = queue.subList((at - BEFORE).coerceAtLeast(0), minOf(queue.size, at + AFTER))
        if (at == queue.lastIndex) list + after else list
    }
    val index: Int get() = items.indexOfFirst { it.id == current?.id }

    fun next(): Video? = if (at in 0 until queue.lastIndex) queue[at + 1] else after.firstOrNull()
    fun previous(): Video? = if (at >= 0) queue.getOrNull(at - 1) else back.lastOrNull { it.id != current?.id }

    /** [v] starts: in [list], in the list already playing when it's there, or by itself. */
    fun open(v: Video, list: List<Video>? = null, source: String? = null): UpNext {
        val q = (list ?: queue).distinctBy { it.id }.let { l -> if (l.any { it.id == v.id }) l else emptyList() }
        val old = current
        val stepsBack = q.isEmpty() && back.lastOrNull()?.id == v.id
        val newBack = when {
            old == null || old.id == v.id -> back
            stepsBack -> back.dropLast(1)
            else -> (back.filter { it.id != old.id } + old).takeLast(BEFORE)
        }
        return UpNext(v, q, source ?: if (list == null && q.isNotEmpty()) from else "", newBack)
    }

    /** The details arrived: a fuller title, picture and channel for what's playing. */
    fun fill(v: Video): UpNext = if (v.id != current?.id) this else copy(current = v, queue = queue.map { if (it.id == v.id) v else it })

    fun suggest(videos: List<Video>, autoplay: String? = autoplayId): UpNext = copy(related = videos, autoplayId = autoplay)

    /** Adds to the end of the list. */
    fun add(videos: List<Video>): UpNext {
        val now = current ?: return this
        val base = if (at >= 0) queue else listOf(now)
        return copy(queue = (base + videos).distinctBy { it.id })
    }

    private companion object {
        const val BEFORE = 20
        const val AFTER = 60
        const val SUGGESTED = 20
    }
}
