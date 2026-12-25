package com.keval.vids.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import com.keval.vids.VidsApp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

object Network {
    /** Calls [then] on the main thread each time the device gets a connection. */
    fun onBack(app: Context, then: () -> Unit) {
        val main = Handler(Looper.getMainLooper())
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { main.postDelayed(then, 1_500) }
            })
        }
    }
}

/** Sends what's waiting for YouTube once there's a connection, also when the app isn't open any more. */
class HistoryJob : JobService() {
    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            val done = runCatching { VidsApp.app.account.let { a -> val videos = a.send(); a.music.send() && videos } }.getOrDefault(false)
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val ID = 71

        /** Asks Android to run this when something is [waiting], and calls it off when nothing is. */
        fun plan(app: Context, waiting: Boolean) {
            runCatching {
                val jobs = app.getSystemService(JobScheduler::class.java)
                if (!waiting) { jobs.cancel(ID); return }
                if (jobs.getPendingJob(ID) != null) return
                jobs.schedule(
                    JobInfo.Builder(ID, ComponentName(app, HistoryJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setMinimumLatency(30_000).setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build(),
                )
            }
        }
    }
}
