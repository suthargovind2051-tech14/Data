package com.ipopulse.app

import android.app.Application
import com.ipopulse.app.data.DriveSync
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Prefs
import com.ipopulse.app.data.Repo
import com.ipopulse.app.work.Notifier
import com.ipopulse.app.work.SyncWorker

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        PanStore.init(this)
        Repo.init(this)
        DriveSync.init(this)
        Notifier.createChannels(this)
        SyncWorker.schedule(this, Prefs.intervalMin)
    }
}
