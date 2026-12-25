package app.cricfy.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.fmtRange
import app.cricfy.core.fmtTime
import app.cricfy.data.Repo
import app.cricfy.data.Snap
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** One reminder that the phone can show by itself when no push arrives. */
data class Backup(val type: String, val matchId: String, val version: Int, val at: Instant)

/** Three minutes behind the push, for each match the user is in or hosts. */
fun backups(s: Snap, now: Instant): List<Backup> = s.matches.filter { it.state == "open" && it.startAt > now && (it.myVote == "in" || it.isHost) }.flatMap { m ->
    listOf("match_2h" to 120L, "match_1h" to 60L).map { (t, min) -> Backup(t, m.id, m.timeVersion, m.startAt.minus(Duration.ofMinutes(min - 3))) }
}.sortedBy { it.at }

/** Android rings at most one of these every 9 minutes while it sleeps, so close ones share one alarm: the last of them. */
fun nextAlarm(l: List<Backup>, now: Instant): Instant? {
    val first = l.firstOrNull { it.at > now } ?: return null
    return l.last { it.at <= first.at.plus(Duration.ofMinutes(9)) }.at
}

class Alarms(private val c: Context, private val repo: Repo, private val notifier: Notifier) {
    private val am = c.getSystemService(AlarmManager::class.java)
    fun allowed() = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    private val pending get() = PendingIntent.getBroadcast(c, 1, Intent(c, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(s: Snap) {
        val at = nextAlarm(backups(s, Instant.now()), Instant.now())
        if (at == null) { am.cancel(pending); return }
        // Without the exact kind, a rough one is still better than none.
        if (allowed()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending)
    }

    suspend fun ring() {
        repo.start()
        val now = Instant.now(); val s = repo.snap.value
        for (b in backups(s, now)) if (b.at <= now && b.at > now.minus(Duration.ofMinutes(20))) {
            val m = s.match(b.matchId) ?: continue
            val two = b.type == "match_2h"
            notifier.show(buildMap {
                put("type", b.type); put("match_id", m.id); put("time_version", "${b.version}")
                put("title", c.getString(if (two) R.string.remind_2h else R.string.remind_1h))
                put("body", if (two) c.getString(R.string.remind_2h_text, m.venue.name, fmtRange(m.startAt, m.endAt), m.going.size) else c.getString(R.string.remind_1h_text, m.venue.name, fmtTime(m.startAt)))
                m.venue.mapUrl?.let { put("map_url", it) }
            })
        }
        schedule(s)
    }
}

/** Gives a receiver up to about 9 seconds for work that can wait on the network. */
fun BroadcastReceiver.work(c: Context, block: suspend () -> Unit) {
    val r = goAsync()
    c.app.repo.scope.launch { try { kotlinx.coroutines.withTimeoutOrNull(9_000) { block() } } finally { r.finish() } }
}

class AlarmReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = work(c) { c.app.alarms.ring() } }

/** After a restart or an update every alarm is gone, so set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action != null) work(c) { c.app.repo.start(); if (c.app.repo.signedIn) { c.app.alarms.ring(); SyncWorker.start(c) } } }
}
