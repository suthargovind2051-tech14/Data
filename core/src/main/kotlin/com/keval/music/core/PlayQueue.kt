package com.keval.music.core

import kotlin.random.Random

enum class RepeatMode { OFF, ALL, ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

/**
 * The personal playback queue: shuffle that keeps the current song playing, repeat modes,
 * "play next", and no duplicate songs (one entry per video id).
 *
 * Songs you add ("Add to queue", "Play next") wait in a block right after the current song, in
 * the order you added them; when they've played, the playlist carries on where it was.
 */
class PlayQueue(private val random: Random = Random.Default) {
    /** Songs in the order they will play (shuffled order when [shuffle] is on). */
    var items: List<Track> = emptyList()
        private set

    /** The order the songs were added in, restored when shuffle is turned off. */
    private var original: List<Track> = emptyList()

    var index: Int = -1
        private set
    var shuffle: Boolean = false
        private set
    var repeat: RepeatMode = RepeatMode.OFF

    /** Songs you added that haven't played yet (they sit right after the current song). */
    private val queued = LinkedHashSet<String>()
    val queuedIds: Set<String> get() = queued.toSet()

    /** Songs at or before the current one have played: they're no longer waiting in the queue. */
    private fun settle() {
        if (queued.isEmpty()) return
        queued.removeAll(items.take(index + 1).map { it.videoId }.toSet())
    }

    /** Just after the current song and the songs already waiting in the queue. */
    private fun queueEnd(): Int {
        var i = index + 1
        while (i < items.size && items[i].videoId in queued) i++
        return i
    }

    /** The waiting block, in play order. */
    private fun queuedBlock(): List<Track> = items.filter { it.videoId in queued }

    val current: Track? get() = items.getOrNull(index)
    val upNext: List<Track> get() = if (index < 0) items else items.drop(index + 1)
    val isEmpty: Boolean get() = items.isEmpty()

    fun hasNext(): Boolean = index + 1 < items.size || (repeat == RepeatMode.ALL && items.isNotEmpty())
    fun hasPrevious(): Boolean = index > 0 || (repeat == RepeatMode.ALL && items.size > 1)

    /** Replaces the queue. With [shuffle] on, the song at [startIndex] plays first (or a random one if -1). */
    fun set(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        val unique = tracks.distinctBy { it.videoId }
        original = unique
        queued.clear()
        this.shuffle = shuffle
        if (unique.isEmpty()) {
            items = emptyList(); index = -1; return
        }
        val requested = tracks.getOrNull(startIndex)
        if (shuffle) {
            val first = requested ?: unique[random.nextInt(unique.size)]
            items = listOf(first) + unique.filter { it.videoId != first.videoId }.shuffled(random)
            index = 0
        } else {
            items = unique
            index = requested?.let { r -> unique.indexOfFirst { it.videoId == r.videoId } }?.coerceAtLeast(0) ?: 0
        }
    }

    /** Adds songs at the very end (autoplay topping up the queue); ones already in it are skipped. */
    fun append(tracks: List<Track>): List<Track> {
        val have = items.mapTo(HashSet()) { it.videoId }
        val added = tracks.filter { have.add(it.videoId) }
        if (added.isEmpty()) return added
        items = items + added
        original = original + added
        if (index < 0) index = 0
        return added
    }

    fun toggleShuffle(): Boolean {
        setShuffle(!shuffle)
        return shuffle
    }

    fun setShuffle(enabled: Boolean) {
        if (enabled == shuffle) return
        shuffle = enabled
        val now = current
        // Songs you queued stay right after the current one either way.
        val waiting = queuedBlock()
        if (enabled) {
            val played = if (index > 0) items.take(index) else emptyList()
            val rest = items.drop(index + 1).filter { it.videoId !in queued }.shuffled(random)
            items = played + listOfNotNull(now) + waiting + rest
        } else {
            val base = original.filter { it.videoId !in queued }
            val at = now?.let { c -> base.indexOfFirst { it.videoId == c.videoId } } ?: -1
            items = if (at >= 0) base.take(at + 1) + waiting + base.drop(at + 1) else waiting + base
            index = now?.let { c -> items.indexOfFirst { it.videoId == c.videoId } } ?: -1
            if (index < 0 && items.isNotEmpty()) index = 0
        }
    }

    fun cycleRepeat(): RepeatMode {
        repeat = repeat.next()
        return repeat
    }

    /**
     * Moves forward. [userInitiated] distinguishes the "next" button (always skips) from a song
     * ending on its own (which replays the song in [RepeatMode.ONE]).
     */
    fun next(userInitiated: Boolean = true): Track? {
        if (items.isEmpty()) return null
        if (!userInitiated && repeat == RepeatMode.ONE) return current
        return when {
            index + 1 < items.size -> { index++; settle(); current }
            repeat != RepeatMode.OFF -> { index = 0; settle(); current }
            else -> null
        }
    }

    fun previous(): Track? {
        if (items.isEmpty()) return null
        index = when {
            index > 0 -> index - 1
            repeat == RepeatMode.ALL -> items.lastIndex
            else -> 0
        }
        return current
    }

    fun jumpTo(position: Int): Track? {
        if (position !in items.indices) return null
        index = position
        settle()
        return current
    }

    /** Plays [track] right after the current song (ahead of the songs already queued). Moves it if it's further on. */
    fun addNext(track: Track) {
        if (track.videoId == current?.videoId) return
        if (items.isEmpty()) { set(listOf(track)); return }
        take(track)
        items = items.toMutableList().apply { add(index + 1, track) }
        queued += track.videoId
        placeInOriginal(track)
    }

    /**
     * "Add to queue": [track] plays after the current song and the songs queued before it, then
     * the playlist carries on. A song further on in the playlist moves up. Returns false when it's
     * already playing or waiting in the queue.
     */
    fun enqueue(track: Track): Boolean {
        if (items.isEmpty()) { set(listOf(track)); return true }
        if (track.videoId == current?.videoId || track.videoId in queued) return false
        take(track)
        items = items.toMutableList().apply { add(queueEnd(), track) }
        queued += track.videoId
        placeInOriginal(track)
        return true
    }

    /** How many songs play before [videoId] (0 = it's next), or -1. */
    fun songsBefore(videoId: String): Int = items.indexOfFirst { it.videoId == videoId }.let { if (it < 0) -1 else (it - index - 1).coerceAtLeast(0) }

    /** Takes [track] out of the list (if it's there), keeping the current song current. */
    private fun take(track: Track) {
        val now = current
        items = items.filter { it.videoId != track.videoId }
        index = now?.let { c -> items.indexOfFirst { it.videoId == c.videoId } }?.coerceAtLeast(0) ?: index.coerceAtMost(items.lastIndex)
    }

    /** Keeps the un-shuffled order in step: the song goes right after the current one there too. */
    private fun placeInOriginal(track: Track) {
        original = original.filter { it.videoId != track.videoId }.toMutableList().apply {
            val at = current?.let { c -> indexOfFirst { it.videoId == c.videoId } } ?: -1
            add(at + 1, track)
        }
    }

    /** Adds to the end of the queue. Returns false when the song is already queued. */
    fun addLast(track: Track): Boolean {
        if (items.any { it.videoId == track.videoId }) return false
        if (items.isEmpty()) { set(listOf(track)); return true }
        items = items + track
        original = original + track
        return true
    }

    fun remove(position: Int) {
        if (position !in items.indices) return
        val removed = items[position]
        queued.remove(removed.videoId)
        items = items.toMutableList().apply { removeAt(position) }
        original = original.filter { it.videoId != removed.videoId }
        when {
            items.isEmpty() -> index = -1
            position < index -> index--
            position == index -> index = index.coerceAtMost(items.lastIndex)
        }
    }

    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val now = current
        items = items.toMutableList().apply { add(to, removeAt(from)) }
        index = now?.let { c -> items.indexOfFirst { it.videoId == c.videoId } } ?: index
    }

    fun clear() {
        items = emptyList(); original = emptyList(); index = -1; queued.clear()
    }
}
