package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow

/** One song you really listened to (at least [Habits.MIN_LISTEN_SEC]), and when. */
@Serializable
data class PlayEvent(
    val track: Track,
    /** When the song started, epoch ms. */
    val at: Long,
    /** Seconds actually listened. */
    val secs: Int,
    /** Skipped within the first seconds: a "not this one" signal for recommendations. */
    val skipped: Boolean = false,
    /**
     * Where it was played from: "search", "jam" (a guest in someone's Jam), or the list
     * ("playlist:<id>", "artist:<name>", "mix:home:<shelf>"); empty when not known.
     */
    val src: String = "",
    /** You moved on to another song after the first 30 seconds, before half of it. */
    val movedOn: Boolean = false,
)

/** What Home suggests from your habits right now. */
data class HabitPicks(
    /** "Your Friday nights", "Your weekday mornings"… */
    val momentTitle: String,
    /** Songs you tend to play at this time of day / week / year. */
    val forThisMoment: List<Track>,
    /** Your most played songs of the last two weeks. */
    val onRepeat: List<Track>,
    /** Songs you loved a while ago and haven't played lately. */
    val rediscover: List<Track>,
    /** Artists you play most at this kind of moment (for fetching their newer songs). */
    val momentArtists: List<String>,
)

/** Your listening, summed up for the Stats screen. */
data class HabitStats(
    /** Minutes per hour of the day (0..23). */
    val byHour: List<Int>,
    /** Minutes per day of the week, Monday first. */
    val byWeekday: List<Int>,
    /** Minutes per month of the last 12 months, oldest first, with "Oct" style labels. */
    val byMonth: List<Pair<String, Int>>,
    /** Hour you listen most (0..23), or null with no listening yet. */
    val peakHour: Int?,
    /** Day you listen most, or null. */
    val peakDay: DayOfWeek?,
    /** This month's favourite artists with minutes. */
    val topArtistsThisMonth: List<Pair<String, Int>>,
    /** Songs you've played most at night (10 PM – 4 AM) and in the morning (5 – 11 AM). */
    val nightSongs: List<Track>,
    val morningSongs: List<Track>,
    val totalEvents: Int,
)

/**
 * Learns your listening habits over time: which songs and artists you play, at what hour, on
 * which day of the week and in which month, and suggests music for the moment you're in.
 *
 * Every real listen is kept (up to [MAX_EVENTS]). A suggestion's score adds up past listens,
 * each weighted by how similar its moment was to now (hour of day, weekday vs weekend, month)
 * and how recent it was, so habits that change are followed within a few weeks.
 */
object Habits {
    const val MIN_LISTEN_SEC = 30
    const val MAX_EVENTS = 6000
    private const val HALF_LIFE_DAYS = 30.0

    /** How close two hours of the day are (wrapping round midnight), 0..1. */
    fun hourSimilarity(a: Int, b: Int): Double {
        val d = min(abs(a - b), 24 - abs(a - b)).toDouble()
        return exp(-(d * d) / (2 * 2.2 * 2.2))
    }

    private fun weekend(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY

    private fun daySimilarity(a: DayOfWeek, b: DayOfWeek): Double = when {
        a == b -> 1.0
        weekend(a) == weekend(b) -> 0.75
        else -> 0.4
    }

    private fun monthSimilarity(a: Int, b: Int): Double {
        val d = min(abs(a - b), 12 - abs(a - b))
        return when (d) { 0 -> 1.0; 1 -> 0.85; else -> 0.65 }
    }

    private fun recency(ageDays: Double): Double = 0.5.pow(ageDays / HALF_LIFE_DAYS)

    /** How much a past listen counts for [now]. */
    fun weight(event: ZonedDateTime, now: ZonedDateTime): Double {
        val ageDays = (now.toInstant().toEpochMilli() - event.toInstant().toEpochMilli()).coerceAtLeast(0) / 86_400_000.0
        return hourSimilarity(event.hour, now.hour) * daySimilarity(event.dayOfWeek, now.dayOfWeek) *
            monthSimilarity(event.monthValue, now.monthValue) * recency(ageDays)
    }

    fun momentTitle(now: ZonedDateTime): String {
        val part = when (now.hour) {
            in 5..11 -> "mornings"
            in 12..16 -> "afternoons"
            in 17..20 -> "evenings"
            else -> "nights"
        }
        val day = now.dayOfWeek
        return when {
            day == DayOfWeek.FRIDAY && now.hour >= 17 -> "Your Friday $part"
            weekend(day) -> "Your weekend $part"
            else -> "Your weekday $part"
        }
    }

    fun picks(all: List<PlayEvent>, now: ZonedDateTime, zone: ZoneId = now.zone, limit: Int = 30): HabitPicks {
        val events = all.filter { !it.skipped }
        val times = events.map { it to Instant.ofEpochMilli(it.at).atZone(zone) }
        // Songs you played in the last couple of hours aren't suggested again straight away.
        val justNow = now.toInstant().toEpochMilli() - 2 * 3_600_000L
        val recentIds = events.filter { it.at >= justNow }.map { it.track.videoId }.toSet()

        // For this moment: songs scored by similar past moments; at least two listens to count as a habit.
        val byTrack = HashMap<String, Pair<Track, Double>>()
        val counts = HashMap<String, Int>()
        val byArtist = HashMap<String, Double>()
        for ((e, at) in times) {
            val w = weight(at, now) * (0.5 + min(e.secs, 300) / 300.0)
            val id = e.track.videoId
            byTrack[id] = e.track to ((byTrack[id]?.second ?: 0.0) + w)
            counts[id] = (counts[id] ?: 0) + 1
            primaryArtist(e.track.artist)?.let { byArtist[it] = (byArtist[it] ?: 0.0) + w }
        }
        val moment = byTrack.entries
            .filter { (counts[it.key] ?: 0) >= 2 && it.key !in recentIds }
            .sortedByDescending { it.value.second }
            .map { it.value.first }
            .distinctSongs().take(limit)

        // On repeat: plays in the last 14 days.
        val twoWeeks = now.toInstant().toEpochMilli() - 14 * 86_400_000L
        val onRepeat = events.filter { it.at >= twoWeeks }.groupBy { it.track.videoId }
            .filter { it.value.size >= 2 }
            .entries.sortedByDescending { it.value.size }
            .map { it.value.first().track }.distinctSongs().take(limit)

        // Rediscover: three or more listens, none in the last 30 days.
        val month = now.toInstant().toEpochMilli() - 30 * 86_400_000L
        val rediscover = events.groupBy { it.track.videoId }
            .filter { (_, list) -> list.size >= 3 && list.maxOf { it.at } < month }
            .entries.sortedByDescending { it.value.size }
            .map { it.value.first().track }.distinctSongs().take(limit)

        val artists = byArtist.entries.sortedByDescending { it.value }.map { it.key }.take(5)
        return HabitPicks(momentTitle(now), moment, onRepeat, rediscover, artists)
    }

    fun stats(all: List<PlayEvent>, now: ZonedDateTime, zone: ZoneId = now.zone): HabitStats {
        val events = all.filter { !it.skipped }
        val hours = IntArray(24)
        val days = IntArray(7)
        val months = LinkedHashMap<String, Int>()
        // Last 12 months, oldest first.
        val labels = (11 downTo 0).map { now.minusMonths(it.toLong()) }
        labels.forEach { months[key(it)] = 0 }
        val artistsThisMonth = HashMap<String, Int>()
        val night = HashMap<String, Pair<Track, Int>>()
        val morning = HashMap<String, Pair<Track, Int>>()
        for (e in events) {
            val at = Instant.ofEpochMilli(e.at).atZone(zone)
            val mins = (e.secs + 30) / 60
            hours[at.hour] += mins
            days[at.dayOfWeek.value - 1] += mins
            months.computeIfPresent(key(at)) { _, v -> v + mins }
            if (at.year == now.year && at.monthValue == now.monthValue) {
                primaryArtist(e.track.artist)?.let { artistsThisMonth[it] = (artistsThisMonth[it] ?: 0) + mins }
            }
            val bucket = when (at.hour) { in 22..23, in 0..4 -> night; in 5..11 -> morning; else -> null }
            bucket?.let { b -> b[e.track.videoId] = e.track to ((b[e.track.videoId]?.second ?: 0) + 1) }
        }
        fun top(m: Map<String, Pair<Track, Int>>) = m.values.sortedByDescending { it.second }.map { it.first }.distinctSongs().take(10)
        return HabitStats(
            byHour = hours.toList(),
            byWeekday = days.toList(),
            byMonth = labels.map { m -> m.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH) to (months[key(m)] ?: 0) },
            peakHour = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 },
            peakDay = days.indices.maxByOrNull { days[it] }?.takeIf { days[it] > 0 }?.let { DayOfWeek.of(it + 1) },
            topArtistsThisMonth = artistsThisMonth.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value },
            nightSongs = top(night),
            morningSongs = top(morning),
            totalEvents = events.size,
        )
    }

    private fun key(t: ZonedDateTime) = "${t.year}-${t.monthValue}"

    /** "Arijit Singh, Shreya Ghoshal" → "Arijit Singh". */
    fun primaryArtist(artist: String): String? = artist
        .split(",", "&", " x ", " X ", " feat", " ft.", " ft ")
        .firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
}

/** Your listens, saved on the phone as JSON. */
class HabitsStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Read the file on a background thread (the app), so starting up never waits for it. */
    loadInBackground: Boolean = false,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PlayEvent.serializer())

    private val ready = java.util.concurrent.CountDownLatch(1)
    @Volatile private var current: List<PlayEvent> = emptyList()

    /** Every listen and skip kept. The first time, it waits until the file has been read. */
    var events: List<PlayEvent>
        get() { ready.await(); return current }
        private set(value) { current = value }

    init {
        if (loadInBackground) Thread({ current = load(); ready.countDown() }, "habits-load").apply { isDaemon = true }.start()
        else { current = load(); ready.countDown() }
    }
    private var savedAt = 0L

    /**
     * Records a listen that started at [startedAt] once it reaches [Habits.MIN_LISTEN_SEC]; later
     * calls for the same listen update how long it was. New listens are saved at once, updates
     * at most every couple of minutes.
     */
    @Synchronized fun record(track: Track, startedAt: Long, secs: Int, src: String = "") {
        if (secs < Habits.MIN_LISTEN_SEC) return
        val i = events.indexOfLast { it.track.videoId == track.videoId && it.at == startedAt && !it.skipped }
        val isNew = i < 0
        events = if (!isNew) events.toMutableList().also { it[i] = it[i].copy(secs = secs) }
        else (events + PlayEvent(track, startedAt, secs, src = src)).takeLast(Habits.MAX_EVENTS)
        if (isNew || clock() - savedAt > 120_000) { save(); savedAt = clock() }
    }

    /** A song skipped within its first seconds (not counted as a listen; recommendations learn from it). */
    @Synchronized fun recordSkip(track: Track, at: Long, src: String = "") {
        events = (events + PlayEvent(track, at, 0, skipped = true, src = src)).takeLast(Habits.MAX_EVENTS)
        if (clock() - savedAt > 120_000) { save(); savedAt = clock() }
    }

    /** You moved on from the listen that started at [startedAt], after 30 seconds but before half. */
    @Synchronized fun markMovedOn(track: Track, startedAt: Long) {
        val i = events.indexOfLast { it.track.videoId == track.videoId && it.at == startedAt && !it.skipped }
        if (i < 0) return
        events = events.toMutableList().also { it[i] = it[i].copy(movedOn = true) }
        if (clock() - savedAt > 120_000) { save(); savedAt = clock() }
    }

    /** First run: start from what the library already knows (plays and when each song was last played). */
    @Synchronized fun seedIfEmpty(stats: Collection<TrackStat>) {
        if (events.isNotEmpty()) return
        val seeded = stats.filter { it.plays > 0 && it.lastPlayed > 0 }.flatMap { st ->
            val n = st.plays.coerceAtMost(3)
            val secs = (st.seconds / st.plays.coerceAtLeast(1)).toInt().coerceAtLeast(Habits.MIN_LISTEN_SEC)
            // Spread a song's earlier plays a day apart before its last one, at the same time of day.
            (0 until n).map { k -> PlayEvent(st.track, st.lastPlayed - k * 86_400_000L, secs) }
        }.sortedBy { it.at }.takeLast(Habits.MAX_EVENTS)
        if (seeded.isEmpty()) return
        events = seeded
        save()
    }

    /** Forgets every listen and skip ("Start fresh"). */
    @Synchronized fun clear() {
        events = emptyList()
        save()
    }

    private fun load(): List<PlayEvent> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, events))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }
}
