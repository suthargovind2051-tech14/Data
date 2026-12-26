package com.keval.vids.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDate

/** How long videos and songs played here, day by day, for the last four weeks; it stays on the device. */
class Clock(private val file: File, private val today: () -> LocalDate = LocalDate::now) {
    data class Day(val date: LocalDate, val videoMs: Long = 0, val songMs: Long = 0)

    private val _days = MutableStateFlow(read())
    val days: StateFlow<List<Day>> = _days.asStateFlow()
    private var unsaved = 0L
    /** Time since the last break. */
    private var sat = 0L
    private var last = 0L

    private fun read(): List<Day> = runCatching {
        file.readLines().mapNotNull { l -> l.split(' ').takeIf { it.size == 3 }?.let { Day(LocalDate.parse(it[0]), it[1].toLong(), it[2].toLong()) } }
    }.getOrDefault(emptyList())

    /** Another [ms] played, at [now] on the device's running clock. */
    fun played(ms: Long, song: Boolean, now: Long) {
        val d = today()
        val day = _days.value.firstOrNull { it.date == d } ?: Day(d)
        val new = if (song) day.copy(songMs = day.songMs + ms) else day.copy(videoMs = day.videoMs + ms)
        _days.value = (_days.value.filter { it.date != d && it.date > d.minusDays(28) } + new).sortedBy { it.date }
        // Ten minutes without a video are a break too.
        if (!song) { if (now - last > REST_MS) sat = 0; sat += ms; last = now }
        unsaved += ms
        if (unsaved >= 60_000) save()
    }

    /** Watching for [minutes] on end: time for a break. 0 is never. */
    fun tired(minutes: Int): Boolean = minutes > 0 && sat >= minutes * 60_000L
    fun rested() { sat = 0 }

    fun save() { unsaved = 0; runCatching { file.writeText(_days.value.joinToString("\n") { "${it.date} ${it.videoMs} ${it.songMs}" }) } }

    /** The last seven days, today last; days without anything count as nothing. */
    fun week(): List<Day> = (6 downTo 0).map { n -> today().minusDays(n.toLong()).let { d -> _days.value.firstOrNull { it.date == d } ?: Day(d) } }

    private companion object { const val REST_MS = 10 * 60_000L }
}
