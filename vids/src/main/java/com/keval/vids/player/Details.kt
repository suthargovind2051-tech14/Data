package com.keval.vids.player

import com.keval.music.core.vids.RefusedException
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
        return scope.async(Dispatchers.IO) { runCatching { if (id.startsWith(com.keval.vids.data.LocalSongs.MARK)) com.keval.vids.data.LocalSongs.watch(id) else catalog.watch(id) }.also { heed(it.exceptionOrNull()) } }.also { kept[id] = Kept(clock(), it) }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun Kept.failed() = watch.isCompleted && (watch.isCancelled || watch.getCompleted().isFailure)

    /** Gets [id] ready. */
    fun ahead(id: String) { if (id.isNotBlank() && !resting) ask(id) }

    /** Links alone, for previews. */
    private val quick = LinkedHashMap<String, Kept>()

    @Synchronized private fun askLinks(id: String): Deferred<Result<Watch>> {
        quick[id]?.let { k -> if (clock() - k.at < FRESH_MS && !k.failed()) return k.watch }
        quick.remove(id)
        while (quick.size >= 40) quick.remove(quick.keys.first())
        return scope.async(Dispatchers.IO) { runCatching { catalog.links(id) }.also { heed(it.exceptionOrNull()) } }.also { quick[id] = Kept(clock(), it) }
    }
    /** They stopped working. */
    @Synchronized fun forgetLinks(id: String) { quick.remove(id) }

    /** YouTube asked for a pause: until then nothing is fetched that nobody tapped. */
    @Volatile private var quietUntil = 0L
    val resting: Boolean get() = clock() < quietUntil
    private fun heed(e: Throwable?) { if (e != null && RefusedException.means(e)) quietUntil = clock() + QUIET_MS }

    /** When links for previews were asked for lately: there's a limit, whatever is scrolled past. */
    private val asked = ArrayDeque<Long>()
    @Synchronized private fun mayAsk(): Boolean {
        val now = clock()
        while (asked.isNotEmpty() && now - asked.first() > SPAN_MS) asked.removeFirst()
        return !resting && asked.size < MOST_LINKS
    }

    /** What a preview of [id] plays; null when it shouldn't be asked for now. Never the long way: that's for videos you open. */
    suspend fun links(id: String): Watch? {
        if (ready(id)) return get(id)
        val had = synchronized(this) { quick[id]?.takeIf { clock() - it.at < FRESH_MS && !it.failed() } }
        if (had == null) { if (!mayAsk()) return null; synchronized(this) { asked.addLast(clock()) } }
        return askLinks(id).await().getOrNull()
    }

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
        const val QUIET_MS = 60 * 60_000L
        /** Previews in half an hour. */
        const val MOST_LINKS = 30
        const val SPAN_MS = 30 * 60_000L
    }
}
