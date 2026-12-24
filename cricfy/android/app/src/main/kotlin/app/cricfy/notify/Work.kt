package app.cricfy.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.cricfy.R
import app.cricfy.app
import app.cricfy.data.ApiError
import app.cricfy.data.Event
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

/** Keeps the saved matches fresh. Without pushes it also fetches what's new and shows it. */
class SyncWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.repo.start()
        if (!app.repo.signedIn) return Result.success()
        val r = app.repo.refresh()
        app.repo.tidy()
        if (!app.repo.settings.pushOn()) { app.connectPush(); if (!app.repo.settings.pushOn()) news(applicationContext) }
        return if (r.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        fun start(c: Context) {
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build())
        }

        /** Shows what happened since the last look, but not what the person already saw in the app. */
        suspend fun news(c: Context) {
            val repo = c.app.repo
            val last = repo.settings.lastEvent()
            if (last == null) { repo.events().getOrNull()?.let { repo.settings.lastEvent(it.firstOrNull()?.id ?: "0") }; return }
            val list = repo.eventsAfter(last).getOrNull() ?: return
            val top = list.maxByOrNull { it.id.toLong() } ?: return
            list.filter { it.readAt == null && !stale(it) }.sortedBy { it.id.toLong() }.takeLast(8).forEach { c.app.notifier.show(it.forPhone()) }
            repo.settings.lastEvent(top.id)
        }
        private fun stale(e: Event) = when (e.type) {
            "match_2h", "match_1h" -> e.createdAt < Instant.now().minus(Duration.ofMinutes(20))
            "pay_reminder" -> e.createdAt < Instant.now().minus(Duration.ofHours(2))
            else -> e.createdAt < Instant.now().minus(Duration.ofHours(24))
        }
    }
}

fun Event.forPhone(): Map<String, String> = buildMap {
    for ((k, v) in data) if (v is JsonPrimitive && v.content != "null") put(k, v.content)
    put("type", type); put("event_id", id); matchId?.let { put("match_id", it) }
}

/** Sends votes that were cast offline, as soon as there is a connection. */
class VoteWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val repo = applicationContext.app.repo
        repo.start()
        return if (!repo.signedIn || repo.sendVotes()) Result.success() else Result.retry()
    }
    companion object {
        fun start(c: Context) {
            WorkManager.getInstance(c).enqueueUniqueWork("votes", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<VoteWorker>().setConstraints(online).setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS).build())
        }
    }
}

/** IN, OUT, Accept and Decline work here, without opening the app. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = work(c) {
        val app = c.app
        app.repo.start()
        val tag = i.getStringExtra("tag").orEmpty(); val id = i.getIntExtra("id", 1); val ch = i.getStringExtra("channel") ?: Notifier.Channel.Invites.id
        when (val a = i.action) {
            IN, OUT -> {
                val vote = if (a == IN) "in" else "out"
                val r = app.repo.vote(i.getStringExtra("match_id").orEmpty(), vote, i.getIntExtra("time_version", 1))
                r.onSuccess { sent -> app.notifier.answered(tag, id, ch, c.getString(if (!sent) R.string.vote_will_send else if (a == IN) R.string.youre_in else R.string.youre_out)) }
                    .onFailure { app.notifier.answered(tag, id, ch, (it as? ApiError)?.message ?: c.getString(R.string.error_offline), 15) }
            }
            ACCEPT, DECLINE -> app.repo.answer(i.getStringExtra("user_id").orEmpty(), a == ACCEPT)
                .onSuccess { app.notifier.answered(tag, id, ch, c.getString(if (a == ACCEPT) R.string.friends_now else R.string.declined)) }
                .onFailure { app.notifier.answered(tag, id, ch, app.repo.explain(it), 15) }
        }
    }
    companion object { const val IN = "in"; const val OUT = "out"; const val ACCEPT = "accept"; const val DECLINE = "decline" }
}

class PushService : FirebaseMessagingService() {
    /** Runs on Firebase's own thread, which keeps the phone awake until it returns. */
    override fun onMessageReceived(m: RemoteMessage) {
        val app = applicationContext.app
        runBlocking { app.repo.start(); if (app.repo.signedIn) app.notifier.show(m.data) }
        app.repo.scope.launch { app.repo.refresh() }
    }
    override fun onNewToken(token: String) { val app = applicationContext.app; app.repo.scope.launch { app.repo.start(); if (app.repo.signedIn) app.repo.pushToken(token) } }
}
