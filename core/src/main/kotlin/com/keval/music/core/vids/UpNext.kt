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
    /** The one YouTube itself plays next. */
    val autoplay: Video? = null,
    /** The list's name, when it has one ("Mix - ..."). */
    val title: String = "",
    /** The Mix playing, by its id: it goes on as you near its end. */
    val mix: String = "",
) {
    private val at = queue.indexOfFirst { it.id == current?.id }

    /**
     * What follows by itself: YouTube's own pick for you first, whatever it is, then its other
     * suggestions in its order. Without a pick (signed out), no live streams or Shorts.
     */
    private val after: List<Video> by lazy {
        val seen = (queue.map { it.id } + listOfNotNull(current?.id)).toHashSet()
        // A song is never followed by what YouTube suggests among videos: its radio goes on, or the list ends.
        if (song) return@lazy emptyList()
        val pick = autoplay?.takeIf { it.id !in seen }
        val rest = related.filter { it.id !in seen && (pick != null || !it.live && !it.short) }
        (listOfNotNull(pick) + rest).distinctBy { it.id }.take(SUGGESTED)
    }

    /** The list as shown in the car and to other devices, around what's playing. */
    val items: List<Video> by lazy {
        val now = current ?: return@lazy emptyList()
        val next = after.firstOrNull()?.id
        if (at < 0) return@lazy back.filter { it.id != now.id && it.id != next } + now + after.filter { a -> a.id == next || back.none { it.id == a.id } }
        val list = queue.subList((at - BEFORE).coerceAtLeast(0), minOf(queue.size, at + AFTER))
        if (at == queue.lastIndex) list + after else list
    }
    val index: Int get() = items.indexOfFirst { it.id == current?.id }

    fun next(): Video? = if (at in 0 until queue.lastIndex) queue[at + 1] else after.firstOrNull()
    fun previous(): Video? = if (at >= 0) queue.getOrNull(at - 1) else back.lastOrNull { it.id != current?.id }

    /** [v] starts: in [list], in the list already playing when it's there, or by itself. */
    fun open(v: Video, list: List<Video>? = null, source: String? = null, title: String = ""): UpNext {
        val q = (list ?: queue).distinctBy { it.id }.let { l -> if (l.any { it.id == v.id }) l else emptyList() }
        val old = current
        val stepsBack = q.isEmpty() && back.lastOrNull()?.id == v.id
        val newBack = when {
            old == null || old.id == v.id -> back
            stepsBack -> back.dropLast(1)
            else -> (back.filter { it.id != old.id } + old).takeLast(BEFORE)
        }
        val same = list == null && q.isNotEmpty()
        return UpNext(v, q, source ?: if (same) from else "", newBack, title = if (same) this.title else if (q.isEmpty()) "" else title, mix = if (same) mix else "")
    }

    /** What's playing turned out to be part of a list: the Mix [id] that started with it, or more of that Mix. */
    fun inMix(videos: List<Video>, title: String, id: String): UpNext {
        val now = current ?: return this
        val had = if (mix == id && at >= 0) queue else emptyList()
        val all = (had + videos).distinctBy { it.id }
        return copy(queue = if (all.any { it.id == now.id }) all else listOf(now) + all, title = title, mix = id)
    }

    /** A song from the Music side: when its list ends, the radio that follows it goes on. */
    val song: Boolean get() = mix.startsWith(RADIO)

    /** The song [id] gives its place to [v], its music video (or the other way round). */
    fun swap(id: String, v: Video): UpNext = copy(current = if (current?.id == id) v else current, queue = queue.map { if (it.id == id) v else it }.distinctBy { it.id })

    /** [v] plays right after this one. */
    fun after(v: Video): UpNext {
        val now = current ?: return this
        if (v.id == now.id) return this
        val base = (if (at >= 0) queue else listOf(now)).filter { it.id != v.id }
        val i = base.indexOfFirst { it.id == now.id } + 1
        return copy(queue = base.take(i) + v + base.drop(i))
    }

    /** What's left of the list, in another order. */
    fun shuffled(): UpNext = if (at < 0) this else copy(queue = queue.take(at + 1) + left.shuffled())

    /** What's left of the list after what plays. */
    val left: List<Video> get() = if (at >= 0) queue.drop(at + 1) else emptyList()
    /** Where you are in the list, from 1; 0 when there's no list. */
    val place: Int get() = at + 1

    /** The details arrived: a fuller title, picture and channel for what's playing. */
    fun fill(v: Video): UpNext = if (v.id != current?.id) this else copy(current = v, queue = queue.map { if (it.id == v.id) v else it })

    fun suggest(videos: List<Video>, pick: Video? = autoplay): UpNext = copy(related = videos, autoplay = pick)

    /** Adds to the end of the list. */
    fun add(videos: List<Video>): UpNext {
        val now = current ?: return this
        val base = if (at >= 0) queue else listOf(now)
        return copy(queue = (base + videos).distinctBy { it.id })
    }

    private companion object {
        const val RADIO = MusicCatalog.RADIO
        const val BEFORE = 20
        const val AFTER = 60
        const val SUGGESTED = 20
    }
}
