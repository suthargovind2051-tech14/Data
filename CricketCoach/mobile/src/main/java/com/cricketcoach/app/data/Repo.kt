package com.cricketcoach.app.data

import androidx.room.withTransaction
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Run
import com.cricketcoach.core.Projection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

class Repo(private val db: AppDb, private val now: () -> Long = System::currentTimeMillis,
           /** something worth backing up changed; true when it can wait because more is coming */ private val changed: (Boolean) -> Unit = {}) {
    private val dao = db.dao()

    /** the session to show: the newest one with balls in it, or one that has just started on the watch */
    @OptIn(ExperimentalCoroutinesApi::class)
    val latest: Flow<Pair<SessionRow?, List<BallEvent>>> = dao.sessions()
        .map { list -> list.firstOrNull { it.balls > 0 || isLive(it.session, null, now()) }?.session }
        .distinctUntilChanged()
        .flatMapLatest { s -> if (s == null) flowOf(null to emptyList()) else dao.balls(s.id).map { rows -> s to rows.mapNotNull { it.event() } } }

    /** sessions with something in them, newest first; sample and real sessions never appear together */
    fun sessions(sample: Boolean): Flow<List<SessionCount>> = dao.sessions().map { l -> l.filter { it.session.sample == sample && it.balls > 0 } }.distinctUntilChanged()
    fun session(id: String): Flow<List<BallEvent>> = dao.balls(id).map { r -> r.mapNotNull { it.event() } }
    fun history(sample: Boolean): Flow<List<BallEvent>> = dao.history(sample).map { r -> historyLoads++; r.mapNotNull { it.event() } }
    suspend fun allReal() = dao.allReal()
    fun runs(sample: Boolean): Flow<List<Run>> = dao.runs(sample).map { r -> r.mapNotNull { it.run() } }
    /** a finished run. Sent again after a lost connection it is the same run */
    suspend fun addRun(r: Run) {
        if (r.sessionId.isEmpty() || !(r.distanceM in 1.0..2000.0) || !(r.topKmh in 1.0..45.0)) return
        if (r.durationMs < 500 || r.distanceM / r.durationMs * 3600 > r.topKmh + 1) return // nobody averages more than their top speed
        if (dao.session(r.sessionId) == null) dao.upsertSession(SessionRow(r.sessionId, r.timeMs))
        dao.upsertRun(RunRow.of(r)); changed(true)
    }

    // ---- backup ----
    class All(val sessions: List<SessionRow>, val balls: List<BallRow>, val runs: List<RunRow>)
    suspend fun everything() = All(dao.realSessions(), dao.allReal(), dao.realRuns())
    /** puts back what is missing; anything already here is newer and stays. @return sessions, balls and runs that came back */
    suspend fun merge(a: All): Triple<Int, Int, Int> = db.withTransaction { Triple(dao.addSessions(a.sessions).count { it >= 0 }, dao.addBalls(a.balls).count { it >= 0 }, dao.addRuns(a.runs).count { it >= 0 }) }
    /** which of these the player has marked as not a ball */
    suspend fun removed(ids: Collection<String>): Set<String> = ids.filter { id -> dao.ball(id)?.event()?.removed == true }.toSet()

    /** a new ball. If it is already stored this is a repeat delivery: keep ours, it may carry a length tag or a corrected shot */
    suspend fun addBall(e: BallEvent) {
        if (dao.ball(e.id) != null) return
        if (dao.session(e.sessionId) == null) dao.upsertSession(SessionRow(e.sessionId, e.timeMs))
        dao.upsertBall(BallRow.of(e)); changed(true)
    }
    /** the player tagged, corrected or removed a ball on the watch: change only what they said */
    suspend fun updateBall(e: BallEvent) {
        val old = dao.ball(e.id)?.event() ?: return addBall(e)
        if (e.length != null) old.length = e.length
        if (e.verified) { old.shot = e.shot; old.directionDeg = e.directionDeg; old.projectedDistanceM = e.projectedDistanceM; old.projectedRuns = e.projectedRuns; old.verified = true }
        if (e.removed) old.removed = true
        dao.upsertBall(BallRow.of(old)); changed(true)
    }
    /** the player says which shot this was; the same shot again is a confirmation */
    suspend fun relabel(e: BallEvent, shot: BallEvent.Shot, lefty: Boolean) = edit(e) { if (this.shot != shot) { this.shot = shot; Projection.apply(this, !lefty) }; verified = true }
    /** "not a ball": kept for learning, never counted. Can be undone. */
    suspend fun setRemoved(e: BallEvent, removed: Boolean) = edit(e) { this.removed = removed }
    private suspend fun edit(e: BallEvent, f: BallEvent.() -> Unit) { val fixed = dao.ball(e.id)?.event() ?: return; fixed.f(); dao.upsertBall(BallRow.of(fixed)); changed(false) } // a copy: the screens are still showing e

    // start and end can arrive in any order when the phone was out of range, so neither may undo the other
    suspend fun startSession(id: String, startMs: Long, mode: String) { if (id.isNotEmpty()) dao.upsertSession(SessionRow(id, startMs, dao.session(id)?.endMs ?: 0, mode)) }
    suspend fun endSession(id: String, endMs: Long) { if (id.isNotEmpty()) dao.upsertSession((dao.session(id) ?: SessionRow(id, endMs)).copy(endMs = endMs)); changed(false) }

    suspend fun loadSample(lefty: Boolean = false, onBowlingArm: Boolean = true, path: (BallEvent) -> String = { "" }) {
        clearSample()
        SampleData.sessions(now(), lefty, onBowlingArm).forEach { (s, balls) -> dao.upsertSession(s); balls.forEach { it.path = if (it.kind == BallEvent.Kind.BAT) path(it) else ""; dao.upsertBall(BallRow.of(it)) }; SampleData.runs(balls).forEach { dao.upsertRun(RunRow.of(it)) } }
    }
    suspend fun clearSample() { dao.deleteSampleBalls(); dao.deleteSampleRuns(); dao.deleteSampleSessions() }

    /** how often history was read from the database; the tests check this stays still while the app is idle */
    @Volatile internal var historyLoads = 0

    companion object {
        private const val QUIET_MS = 45 * 60_000L
        /** running right now? A watch that ran out of battery never says goodbye, so silence also ends a session */
        fun isLive(s: SessionRow?, lastBallMs: Long?, now: Long) = s != null && s.endMs == 0L && !s.sample && now - maxOf(s.startMs, lastBallMs ?: 0L) < QUIET_MS
    }
}
