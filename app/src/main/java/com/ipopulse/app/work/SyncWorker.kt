package com.ipopulse.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Prefs
import com.ipopulse.app.data.Repo
import java.util.concurrent.TimeUnit

/** Runs in the background (even with the app closed) to refresh data and send alerts. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Prefs.init(applicationContext)
        PanStore.init(applicationContext)
        Repo.init(applicationContext)
        val r = Repo.refresh()
        return if (r.isSuccess) Result.success() else if (runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "ipo-sync"

        fun schedule(ctx: Context, minutes: Long) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(minutes.coerceAtLeast(15), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
