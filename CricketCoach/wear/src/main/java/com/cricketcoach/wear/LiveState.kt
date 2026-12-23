package com.cricketcoach.wear

import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Timing
import com.cricketcoach.core.CricketEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A guided lesson in progress. [note] is what to tell the player about the swing just made. */
data class Lesson(val shot: BallEvent.Shot?, val step: Int, val count: Int, val note: String = "", val learned: Int = 0, val tooClose: Pair<BallEvent.Shot, BallEvent.Shot>? = null) { val finished get() = shot == null }

/** What the watch screens show. Written by SessionService, read by the UI. */
data class Live(
    val running: Boolean = false,
    val mode: CricketEngine.Mode = CricketEngine.Mode.BAT,
    val sessionId: String = "",
    /** everything counted in this session, oldest first */
    val balls: List<BallEvent> = emptyList(),
    val heartRate: Int = 0,
    val phoneConnected: Boolean = false,
    val sampleRateHz: Int = 0,
    val awaitingLengthTag: Boolean = false,
    /** the wrist is still, as in a stance: a swing from here will count */
    val set: Boolean = false,
    val lesson: Lesson? = null,
    /** running while batting, oldest first */
    val runs: List<com.cricketcoach.core.Run> = emptyList(),
    /** running at this moment */
    val onTheRun: Boolean = false,
) {
    val ranM get() = runs.sumOf { it.distanceM }
    val topKmh get() = runs.maxOfOrNull { it.topKmh } ?: 0.0
    /** the run after the ball on screen */
    val lastRun get() = runs.lastOrNull()?.takeIf { it.timeMs >= (last?.timeMs ?: 0L) - 6000 }
    private val kept get() = balls.filter { !it.removed }
    val bat get() = kept.filter { it.kind == BallEvent.Kind.BAT }
    val bowl get() = kept.filter { it.kind == BallEvent.Kind.BOWL }
    val last get() = kept.lastOrNull()
    val faced get() = bat.size
    val bowled get() = bowl.size
    fun count(t: Timing) = bat.count { it.timing() == t }
    /** too few readings a second to judge timing (known only once the sensors have run for a moment) */
    val slowSensor get() = sampleRateHz in 1..79
    val showsBowling get() = mode == CricketEngine.Mode.BOWL || mode == CricketEngine.Mode.AUTO && last?.kind == BallEvent.Kind.BOWL
}

object LiveState {
    private val _s = MutableStateFlow(Live())
    val state: StateFlow<Live> = _s.asStateFlow()

    fun start(mode: CricketEngine.Mode, sessionId: String, lesson: Lesson? = null) = _s.update { Live(running = true, mode = mode, sessionId = sessionId, phoneConnected = it.phoneConnected, lesson = lesson) }
    fun stop() = _s.update { it.copy(running = false, set = false, onTheRun = false) }
    fun addRun(r: com.cricketcoach.core.Run) = _s.update { it.copy(runs = it.runs + r) }
    fun running(on: Boolean) = _s.update { it.copy(onTheRun = on) }
    fun setMode(m: CricketEngine.Mode) = _s.update { it.copy(mode = m) }
    fun heartRate(bpm: Int) = _s.update { it.copy(heartRate = bpm) }
    fun phone(connected: Boolean) = _s.update { it.copy(phoneConnected = connected) }
    fun rate(hz: Int) = _s.update { it.copy(sampleRateHz = hz) }
    fun set(on: Boolean) = _s.update { it.copy(set = on) }
    fun lesson(l: Lesson) = _s.update { it.copy(lesson = l) }
    fun add(e: BallEvent) = _s.update { it.copy(balls = it.balls + e, awaitingLengthTag = e.kind == BallEvent.Kind.BOWL) }
    /** a tag or a correction: swap in the changed copy so the screens notice */
    fun replace(e: BallEvent) = _s.update { s -> s.copy(balls = s.balls.map { if (it.id == e.id) e else it }, awaitingLengthTag = s.awaitingLengthTag && s.last?.id != e.id) }
}
