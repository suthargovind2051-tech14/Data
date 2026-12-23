package com.cricketcoach.app

import android.app.Application
import kotlinx.coroutines.launch
import com.cricketcoach.app.data.AppDb
import com.cricketcoach.app.data.Repo

class CricketApp : Application() {
    lateinit var repo: Repo; private set
    override fun onCreate() {
        super.onCreate()
        repo = Repo(AppDb.get(this), changed = { more -> com.cricketcoach.app.backup.Backup.schedule(this, if (more) 180 else 20) })
        runCatching { com.cricketcoach.app.data.AppIcon.tidy(this) }
        com.cricketcoach.app.backup.Backup.catchUp(this)
        // old clips and those of removed balls go when the app starts, not under your hands
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { val c = com.cricketcoach.app.video.ClipStore.of(this@CricketApp); val ids = c.all().map { it.id }; if (ids.isNotEmpty()) com.cricketcoach.app.video.Film.tidy(this@CricketApp, repo.removed(ids)) } }
    }
}
