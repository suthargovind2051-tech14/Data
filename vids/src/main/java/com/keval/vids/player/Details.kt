package com.keval.vids.player

import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.Watch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/**
 * A video's details and links, which take a second or more to get from YouTube. The one that
 * plays next is asked for ahead of time, and one just closed is remembered, so both start at once.
 */
class Details(private val scope: CoroutineScope, private val catalog: VideoCatalog, private val clock: () -> Long = System::currentTimeMillis) {
    private class Kept(val at: Long, val watch: Deferred<Result<Watch>>)
    private val kept = LinkedHashMap<String, Kept>()

    @Synchronized private fun ask(id: String): Deferred<Result<Watch>> {
        kept[id]?.let { k -> if (clock() - k.at < FRESH_MS && !k.failed()) return k.watch }
        kept.remove(id)
        while (kept.size >= MOST) kept.remove(kept.keys.first())
        return scope.async(Dispatchers.IO) { runCatching { if (id.startsWith(com.keval.vids.data.LocalSongs.MARK)) com.keval.vids.data.LocalSongs.watch(id) else catalog.watch(id) } }.also { kept[id] = Kept(clock(), it) }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun Kept.failed() = watch.isCompleted && (watch.isCancelled || watch.getCompleted().isFailure)

    /** Gets [id] ready. */
    fun ahead(id: String) { if (id.isNotBlank()) ask(id) }

    /** Links alone, for previews: many of them, asked for before anyone stops on the video. */
    private val quick = LinkedHashMap<String, Kept>()

    @Synchronized private fun askLinks(id: String): Deferred<Result<Watch>> {
        quick[id]?.let { k -> if (clock() - k.at < FRESH_MS && !k.failed()) return k.watch }
        quick.remove(id)
        while (quick.size >= 40) quick.remove(quick.keys.first())
        return scope.async(Dispatchers.IO) { runCatching { catalog.links(id) } }.also { quick[id] = Kept(clock(), it) }
    }
    /** They stopped working. */
    @Synchronized fun forgetLinks(id: String) { quick.remove(id) }
    fun linksAhead(id: String) { if (id.isNotBlank() && !ready(id)) askLinks(id) }
    /** What a preview of [id] plays, by the short way or else the long one. */
    suspend fun links(id: String): Watch = if (ready(id)) get(id) else askLinks(id).await().getOrNull() ?: get(id)

    /** The details of [id]; fails with the reason. */
    suspend fun get(id: String): Watch {
        val w = ask(id).await().getOrThrow()
        // A live stream's or a premiere's state changes by the minute.
        if (w.video.live) forget(id)
        return w
    }

    @Synchronized fun forget(id: String) { kept.remove(id) }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Synchronized fun ready(id: String): Boolean = kept[id]?.let { it.watch.isCompleted && !it.failed() } == true

    private companion object {
        /** YouTube's links last about six hours; the counts beside them go stale sooner. */
        const val FRESH_MS = 90 * 60_000L
        const val MOST = 8
    }
}
