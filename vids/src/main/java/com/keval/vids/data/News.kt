package com.keval.vids.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.keval.music.core.vids.AppUpdate
import com.keval.vids.AppActivity
import com.keval.vids.BuildConfig
import com.keval.vids.R
import com.keval.vids.VidsApp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Tells you about a new version while the app is closed. There's no server that could send word, so
 * Android runs [NewsJob] every few hours, when there's a connection; it decides the exact moment.
 */
object News {
    private const val CHANNEL = "versions"
    private const val NOTE = 72
    private const val JOB = 73
    private const val EVERY_MS = 3 * 60 * 60_000L

    /** Looks now and then from here on, or no more when it's switched off. */
    fun plan(app: Context, on: Boolean) {
        runCatching {
            val jobs = app.getSystemService(JobScheduler::class.java)
            if (!on || BuildConfig.UPDATES_FOLDER.isBlank()) { jobs.cancel(JOB); clear(app); return }
            if (jobs.getPendingJob(JOB)?.intervalMillis == EVERY_MS) return
            jobs.schedule(JobInfo.Builder(JOB, ComponentName(app, NewsJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(EVERY_MS).setPersisted(true).build())
        }
    }

    /** Android lets this app show notifications. */
    fun allowed(app: Context): Boolean = NotificationManagerCompat.from(app).areNotificationsEnabled()

    /** One notification for a version, with what's new in it. True when Android took it. */
    fun tell(app: Context, u: AppUpdate): Boolean {
        if (!allowed(app)) return false
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "New versions", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "When there's a new version of ${BuildConfig.APP_NAME}" })
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val open = Intent(app, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(AppActivity.EXTRA_OPEN_UPDATE, true)
        val note = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${BuildConfig.APP_NAME} ${u.versionName} is here")
            .setContentText("Tap to see what's new and update")
            .setStyle(NotificationCompat.BigTextStyle().bigText(u.notes.joinToString("\n").ifBlank { "Tap to update" }))
            .setContentIntent(PendingIntent.getActivity(app, NOTE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build()
        return runCatching { manager.notify(NOTE, note) }.isSuccess
    }

    fun clear(app: Context) { runCatching { app.getSystemService(NotificationManager::class.java).cancel(NOTE) } }

    /** Looks for a version you haven't been told about. With the app open its own pop-up does the telling. */
    suspend fun look(app: VidsApp) {
        val s = app.settings
        if (!s.updateNews.value) return
        val u = app.updater.fresh() ?: return
        if (s.toldVersion.value == u.versionCode || app.screens > 0) return
        if (tell(app, u)) s.toldVersion.value = u.versionCode
    }
}

class NewsJob : JobService() {
    private val scope = MainScope()
    override fun onStartJob(params: JobParameters): Boolean {
        // Without an answer now, it looks again the next time.
        scope.launch { runCatching { News.look(VidsApp.app) }; jobFinished(params, false) }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean = false
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
