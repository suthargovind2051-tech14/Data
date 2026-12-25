package app.cricfy

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import app.cricfy.data.FirebaseConfig
import app.cricfy.data.Repo
import app.cricfy.data.Settings
import app.cricfy.data.json
import app.cricfy.data.openDb
import app.cricfy.notify.Alarms
import app.cricfy.notify.Notifier
import app.cricfy.notify.SyncWorker
import app.cricfy.notify.VoteWorker
import app.cricfy.ui.Feel
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString

class App : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    override val workManagerConfiguration = Configuration.Builder().build()
    lateinit var repo: Repo private set
    lateinit var notifier: Notifier private set
    lateinit var alarms: Alarms private set
    lateinit var feel: Feel private set

    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = Settings(this)
        repo = Repo(this, settings, openDb(this).dao(), scope, BuildConfig.SERVER_URL, BuildConfig.LOCAL_SERVER)
        notifier = Notifier(this, repo)
        notifier.channels()
        alarms = Alarms(this, repo, notifier)
        feel = Feel(this)
        repo.onChange = { alarms.schedule(it) }
        repo.onWaitingVote = { VoteWorker.start(this) }
        repo.onLogin = { SyncWorker.start(this); scope.launch { connectPush() } }
        settings.firebase?.let { runCatching { startFirebase(json.decodeFromString(it)) } }
        scope.launch {
            repo.start()
            if (repo.signedIn) { SyncWorker.start(this@App); if (repo.hasWaitingVotes) VoteWorker.start(this@App) }
        }
    }

    private fun startFirebase(f: FirebaseConfig) {
        if (FirebaseApp.getApps(this).isNotEmpty()) return
        FirebaseApp.initializeApp(this, FirebaseOptions.Builder().setApiKey(f.apiKey).setApplicationId(f.appId).setProjectId(f.projectId).setGcmSenderId(f.senderId).build())
    }

    /**
     * Asks the server how pushes are set up, and gives it this phone's address.
     * Until pushes work, the phone looks for news itself every 15 minutes.
     */
    suspend fun connectPush() {
        if (!repo.signedIn) return
        val h = repo.checkHealth() ?: return
        val f = h.firebase
        if (f == null || !h.pushReady) { repo.settings.pushOn(false); return }
        repo.settings.firebase = json.encodeToString(f)
        val ok = runCatching {
            startFirebase(f)
            repo.pushToken(FirebaseMessaging.getInstance().token.await()).getOrThrow().pushReady
        }.getOrDefault(false)
        repo.settings.pushOn(ok)
    }

    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { repo.net.http })) }.build()
}

val Context.app get() = applicationContext as App
