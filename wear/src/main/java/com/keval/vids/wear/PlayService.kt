package com.keval.vids.wear

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Keeps the sound going with the app closed, and gives the watch and the earbuds their play buttons. */
class PlayService : MediaSessionService() {
    private var session: MediaSession? = null
    private val app get() = application as WatchApp

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().also { it.setSmallIcon(R.drawable.ic_notification) })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, app.player.session).setSessionActivity(open).build()
    }

    override fun onGetSession(c: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (app.player.state.value.playing) return
        app.player.release(); stopSelf()
    }

    override fun onDestroy() { app.store.save(); session?.release(); session = null; super.onDestroy() }
}
