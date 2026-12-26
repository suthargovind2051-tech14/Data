package com.keval.music.core.vids

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors

/** A song in a month: how long and how often you heard it. */
@Serializable
data class Heard(val video: Video, val ms: Long = 0, val times: Int = 0)

/** One month's songs; [key] is "2026-12". */
@Serializable
data class Month(val key: String, val songs: List<Heard> = emptyList()) {
    val minutes: Long get() = songs.sumOf { it.ms } / 60_000
    val times: Int get() = songs.sumOf { it.times }
    /** Most heard first. */
    val top: List<Heard> get() = songs.filter { it.times > 0 }.sortedWith(compareByDescending<Heard> { it.times }.thenByDescending { it.ms })
    /** Singers with how long you heard them, longest first; a song by two counts for both. */
    val singers: List<Pair<String, Long>> get() {
        val by = LinkedHashMap<String, Pair<String, Long>>()
        songs.forEach { h -> SPLIT.split(h.video.channel.removeSuffix(" - Topic")).map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach { n -> val k = n.lowercase(); by[k] = (by[k]?.first ?: n) to (by[k]?.second ?: 0L) + h.ms } }
        return by.values.sortedByDescending { it.second }
    }
    companion object {
        /** A whole year out of its months, or null when nothing was heard in it. */
        fun year(all: List<Month>, year: String): Month? {
            val of = all.filter { it.key.startsWith("$year-") }.flatMap { it.songs }
            if (of.isEmpty()) return null
            return Month(year, of.groupBy { it.video.id }.values.map { l -> Heard(l.first().video, l.sumOf { it.ms }, l.sumOf { it.times }) })
        }
        private val SPLIT = Regex(",| & | x ")
    }
}

/** Counts what you hear, month by month, in a file on the device; nothing of it is sent anywhere. */
class Months(private val file: File, private val now: () -> String) {
    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "months").apply { isDaemon = true } }
    @Serializable private data class Kept(val months: List<Month> = emptyList())
    @Volatile var all: List<Month> = runCatching { json.decodeFromString(Kept.serializer(), file.readText()).months }.getOrDefault(emptyList())
        private set
    @Volatile var onChange: (List<Month>) -> Unit = {}
    /** The song being heard, how much of it so far, and whether it counted. */
    private var id = ""
    private var part = 0L
    private var counted = false

    /** [v] was heard for another [ms]. Half a minute of a song counts as once. */
    @Synchronized fun heard(v: Video, ms: Long, again: Boolean = false) {
        if (v.id != id || again) { id = v.id; part = 0; counted = false }
        part += ms
        val once = !counted && part >= ONCE_MS
        if (once) counted = true
        val key = now()
        val month = all.firstOrNull { it.key == key } ?: Month(key)
        val had = month.songs.firstOrNull { it.video.id == v.id }
        val slim = Video(v.id, v.title.ifBlank { had?.video?.title.orEmpty() }, v.channel.ifBlank { had?.video?.channel.orEmpty() }, thumb = v.thumb.ifBlank { had?.video?.thumb.orEmpty() }, durationSec = v.durationSec)
        val new = Heard(slim, (had?.ms ?: 0) + ms, (had?.times ?: 0) + if (once) 1 else 0)
        val songs = (month.songs.filter { it.video.id != v.id } + new).let { l -> if (l.size > MOST) l.sortedByDescending { it.ms }.take(MOST - 50).let { k -> if (k.any { it.video.id == v.id }) k else k + new } else l }
        all = (listOf(month.copy(songs = songs)) + all.filter { it.key != key }).sortedByDescending { it.key }.take(25)
        onChange(all)
        if (once) save()
    }

    @Synchronized fun clear() { all = emptyList(); id = ""; onChange(all); save() }

    fun save() {
        val kept = Kept(all)
        writer.execute { runCatching { val t = File(file.path + ".tmp"); t.writeText(json.encodeToString(Kept.serializer(), kept)); if (!t.renameTo(file)) { file.delete(); t.renameTo(file) } } }
    }
    fun settle() { runCatching { writer.submit { }.get(2, java.util.concurrent.TimeUnit.SECONDS) } }

    companion object { const val ONCE_MS = 30_000L; private const val MOST = 500 }
}
