package com.keval.music.core.vids

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** How far a video you watched here got on its way into your YouTube history. */
@Serializable
enum class Reached {
    /** Not sent yet (no connection, or its turn hasn't come). */
    WAITING,
    /** YouTube took it; its own history hasn't been looked at since. */
    SENT,
    /** YouTube wouldn't take it from the app: its own page adds it when nothing plays. */
    PAGE,
    /** Seen in your YouTube history. */
    LISTED,
    /** Sent both ways, and YouTube's history still doesn't show it. */
    MISSED,
}

/** A stretch you watched, in seconds. */
@Serializable
data class SeenPart(val from: Double, val to: Double)

/** One viewing of a video, and what YouTube hasn't been told about it yet. */
@Serializable
data class Seen(
    val key: Long, val id: String, val title: String = "", val seconds: Long = 0, val at: Long = 0, val start: Double = 0.0,
    val told: Boolean = false, val parts: List<SeenPart> = emptyList(), val state: Reached = Reached.WAITING, val sentAt: Long = 0, val paged: Boolean = false,
) {
    val unsent: Boolean get() = state != Reached.PAGE && (!told || parts.isNotEmpty())
}

/** A like, a subscription or a Watch later change YouTube hasn't taken yet ([doneAt] 0), or took a moment ago. */
@Serializable
data class Change(val kind: String, val id: String, val value: String, val at: Long, val doneAt: Long = 0) {
    companion object {
        const val RATING = "rating"; const val SUB = "sub"; const val LATER = "later"
        const val LIKE = "LIKE"; const val DISLIKE = "DISLIKE"; const val NONE = "NONE"
        const val ON = "ON"; const val OFF = "OFF"
    }
}

@Serializable
data class OutboxData(
    val seen: List<Seen> = emptyList(), val changes: List<Change> = emptyList(),
    /** Your YouTube account has its watch history paused: nothing can go into it. */
    val paused: Boolean = false,
    /** When your YouTube history was last looked at. */
    val checkedAt: Long = 0,
)

/**
 * Everything your YouTube account still has to hear from this app. It's written down at once, so
 * nothing is lost when the connection drops, the app is closed or the device is switched off:
 * what's left goes the next time there's a connection.
 */
class Outbox(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "outbox").apply { isDaemon = true } }
    @Volatile var data: OutboxData = runCatching { json.decodeFromString(OutboxData.serializer(), file.readText()) }.getOrDefault(OutboxData())
        private set
    /** Told after each change, on the thread that made it. */
    @Volatile var onChange: (OutboxData) -> Unit = {}

    @Synchronized private fun change(f: (OutboxData) -> OutboxData) {
        val old = data
        val new = tidy(f(old))
        if (new == old) return
        data = new
        onChange(new)
        writer.execute { save() }
    }

    private fun save() = runCatching {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(OutboxData.serializer(), data))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    /** Waits until everything is on the disk (before the system may end the app). */
    fun settle() { runCatching { writer.submit { }.get(2, TimeUnit.SECONDS) } }

    /** What went through stays a while to show it; what didn't is kept for a month. */
    private fun tidy(d: OutboxData): OutboxData {
        val now = clock()
        val seen = d.seen.filter { !(it.unsent || it.state == Reached.PAGE) || now - it.at < MONTH_MS }
        val done = seen.filter { !it.unsent && it.state != Reached.PAGE }
        val drop = done.dropLast(DONE).mapTo(HashSet()) { it.key }
        return d.copy(seen = seen.filter { it.key !in drop }.takeLast(MAX), changes = d.changes.filter { it.doneAt == 0L || now - it.doneAt < JUST_MS })
    }

    private fun edit(key: Long, f: (Seen) -> Seen) = change { d -> d.copy(seen = d.seen.map { if (it.key == key) f(it) else it }) }

    // ---- What you watch ----

    /** You opened a video at [start] seconds; the answer names this viewing. */
    fun opened(id: String, title: String, seconds: Long, start: Double): Long {
        val now = clock()
        var key = now
        change { d ->
            while (d.seen.any { it.key == key }) key++
            d.copy(seen = d.seen + Seen(key, id, title, seconds, now, start))
        }
        return key
    }

    /** You watched from [from] to [to] seconds. */
    fun part(key: Long, from: Double, to: Double) = edit(key) { s ->
        val last = s.parts.lastOrNull()
        val parts = if (last != null && kotlin.math.abs(last.to - from) < 0.5) s.parts.dropLast(1) + SeenPart(last.from, to) else s.parts + SeenPart(from, to)
        s.copy(parts = parts.takeLast(200))
    }

    /** YouTube took the start of it. */
    fun startTold(key: Long) = edit(key) { it.copy(told = true, state = Reached.SENT, sentAt = clock()) }

    /** YouTube took one stretch. */
    fun partTold(key: Long, p: SeenPart) = edit(key) { s ->
        // The stretch may have grown while it was on its way: what came after it stays.
        s.copy(sentAt = clock(), state = if (s.state == Reached.WAITING) Reached.SENT else s.state,
            parts = s.parts.mapNotNull { if (it == p) null else if (it.from == p.from && it.to > p.to) SeenPart(p.to, it.to) else it })
    }

    /** YouTube wouldn't take it from the app: its own page has to add it. */
    fun needsPage(key: Long) = edit(key) { it.copy(state = Reached.PAGE, parts = emptyList()) }

    /** The next video for YouTube's own page. */
    fun nextPage(): Seen? = data.seen.firstOrNull { it.state == Reached.PAGE }
    fun pageDone(key: Long) = edit(key) { it.copy(state = Reached.SENT, told = true, paged = true, sentAt = clock()) }

    /** Neither way worked, and there's no other. */
    fun missed(key: Long) = edit(key) { it.copy(told = true, state = Reached.MISSED, parts = emptyList()) }

    /** Your YouTube history as it was at [asked], newest first: what's in it has arrived. [page]: YouTube's own page can add the rest. */
    fun listed(ids: List<String>, paused: Boolean, asked: Long, page: Boolean = true) = change { d ->
        var newer = 0
        val seen = d.seen.asReversed().map { s ->
            // An old viewing of the same video further down the list proves nothing.
            val there = ids.indexOf(s.id).let { it >= 0 && it <= newer + 25 }
            newer++
            when {
                s.state == Reached.WAITING || s.state == Reached.LISTED || s.sentAt >= asked -> s
                there && s.state != Reached.PAGE -> s.copy(state = Reached.LISTED)
                s.state == Reached.SENT && asked - s.sentAt > PATIENCE_MS -> if (s.paged || paused || !page) s.copy(state = Reached.MISSED) else s.copy(state = Reached.PAGE)
                else -> s
            }
        }.asReversed()
        d.copy(seen = seen, paused = paused, checkedAt = asked)
    }

    /** Doesn't go to YouTube after all: [id], or everything not sent yet. */
    fun forget(id: String? = null) = change { d -> d.copy(seen = d.seen.filter { id != null && it.id != id || !(it.unsent || it.state == Reached.PAGE) }) }

    // ---- Likes, subscriptions and Watch later ----

    /** The newest change for the same thing is the one that counts. */
    fun changed(kind: String, id: String, value: String) = change { d -> d.copy(changes = d.changes.filter { it.kind != kind || it.id != id } + Change(kind, id, value, clock())) }

    fun nextChange(): Change? = data.changes.firstOrNull { it.doneAt == 0L }

    /** YouTube took it. It's remembered a moment longer, for a list read just before that. */
    fun changeDone(c: Change) = change { d -> d.copy(changes = d.changes.map { if (it == c) it.copy(doneAt = clock()) else it }) }
    fun changeRefused(c: Change) = change { d -> d.copy(changes = d.changes - c) }

    /** What you changed here that a list asked for at [asked] can't know yet: id to value. */
    fun pending(kind: String, asked: Long = Long.MIN_VALUE): Map<String, String> =
        data.changes.filter { it.kind == kind && (it.doneAt == 0L || it.doneAt >= asked) }.associate { it.id to it.value }

    /** There's something to send now. */
    val waiting: Boolean get() = data.let { d -> d.seen.any { it.unsent } || d.changes.any { it.doneAt == 0L } }

    /** Someone else signed in, or you signed out: nothing of yours goes to another account. */
    fun clear() = change { OutboxData() }

    companion object {
        private const val DONE = 40
        private const val MAX = 400
        private const val MONTH_MS = 30 * 86_400_000L
        private const val JUST_MS = 120_000L
        /** YouTube's history gets this long to show a video. */
        const val PATIENCE_MS = 3 * 60_000L

        /** One plain line on whether what you watched lately reached YouTube. */
        fun line(d: OutboxData): String {
            val last = d.seen.takeLast(20)
            val listed = last.count { it.state == Reached.LISTED }
            val waiting = last.count { it.unsent }
            val checking = last.count { it.state == Reached.SENT && !it.unsent }
            val page = last.count { it.state == Reached.PAGE }
            val missed = last.count { it.state == Reached.MISSED }
            fun n(k: Int) = if (k == 1) "1 video" else "$k videos"
            return when {
                d.paused -> "Watch history is paused in your YouTube account, so nothing can be added to it"
                last.isEmpty() -> "Nothing watched here yet"
                missed > 0 -> "${n(missed)} sent, but YouTube's history doesn't show ${if (missed == 1) "it" else "them"}"
                waiting > 0 -> "${n(waiting)} waiting to be sent. ${if (listed > 0) "${n(listed)} arrived" else "They go as soon as there's a connection"}"
                page > 0 -> "${n(page)} will be added when nothing is playing"
                checking > 0 -> if (listed == 0) "Sent. Checking YouTube's history" else "${n(listed)} arrived, checking ${n(checking)}"
                listed == 1 -> "The last video you watched is in your YouTube history"
                else -> "The last $listed videos you watched are in your YouTube history"
            }
        }

        /** The same for songs, which go to the music channel. */
        fun songs(d: OutboxData): String {
            val last = d.seen.takeLast(20)
            val listed = last.count { it.state == Reached.LISTED }
            val waiting = last.count { it.unsent && it.state != Reached.SENT }
            val missed = last.count { it.state == Reached.MISSED }
            fun n(k: Int) = if (k == 1) "1 song" else "$k songs"
            return when {
                last.isEmpty() -> "Play a song, and the app checks that it arrives"
                missed == last.size -> "YouTube Music doesn't show the songs sent to it yet"
                waiting > 0 -> if (listed > 0) "${n(listed)} arrived, ${n(waiting)} waiting" else "${n(waiting)} waiting to be sent"
                listed == 0 -> "Sent. Checking your music channel"
                listed == 1 -> "The last song you played is in your music channel"
                else -> "$listed of the last ${last.size} songs are in your music channel"
            }
        }

        fun word(s: Seen, song: Boolean = false): String = when {
            s.unsent && s.state != Reached.SENT -> "Waiting to be sent"
            s.state == Reached.LISTED -> if (song) "In your music channel" else "In your YouTube history"
            s.state == Reached.PAGE -> "Added when nothing is playing"
            s.state == Reached.MISSED -> "Not shown by YouTube"
            else -> "Sent, not seen there yet"
        }
    }
}
