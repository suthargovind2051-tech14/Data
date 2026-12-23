package com.cricketcoach.wear

import android.util.Log
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService

/** Receives settings and remote start/stop from the phone. */
class PhoneListener : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) {
        handle(this, e.path, String(e.data))
        PhoneLink.flush(this) // the phone is clearly in range: deliver anything still waiting
    }

    // the new app itself, sent by the phone. Android writes it straight to the file, even while this app sleeps
    override fun onChannelOpened(ch: ChannelClient.Channel) {
        val part = WatchUpdate.incoming(this, ch.path); val cc = Wearable.getChannelClient(this)
        if (part == null) { if (ch.path.startsWith("/cc/app/")) cc.close(ch); return }
        cc.receiveFile(ch, android.net.Uri.fromFile(part.first), part.second).addOnFailureListener { Log.w("PhoneListener", "receive", it); WatchUpdate.arrived(this, ch.path) }
    }
    override fun onInputClosed(ch: ChannelClient.Channel, reason: Int, code: Int) { WatchUpdate.arrived(this, ch.path); Wearable.getChannelClient(this).close(ch) }

    companion object {
        fun handle(ctx: android.content.Context, path: String, body: String) {
            // a damaged message is dropped, never allowed to close the app
            runCatching {
                when (path) {
                    "/cc/settings" -> { Settings.apply(ctx, body); AppIcon.entries.firstOrNull { it.name == com.cricketcoach.core.Json.parse(body).str("icon", "") }?.let { AppIcon.choose(ctx, it) } }
                    "/cc/askVersion" -> { WatchUpdate.tellPhone(ctx); Settings.tellModel(ctx) }
                    "/cc/model" -> Settings.restoreModel(ctx, body)
                    // the phone lines up its camera with this watch's clock: answer at once, with the time
                    "/cc/ping" -> { val o = com.cricketcoach.core.Json.parse(body); PhoneLink.now(ctx, "/cc/pong", "{\"t\":${o.num("t", 0.0).toLong()},\"watch\":${System.currentTimeMillis()}}") }
                    "/cc/offer" -> WatchUpdate.offer(ctx, body)
                    "/cc/update" -> WatchUpdate.askedByPhone(ctx)
                    "/cc/start" -> SessionService.startFromPhone(ctx, body)
                    "/cc/stop" -> SessionService.stop(ctx)
                    "/cc/label" -> Settings.learnShot(ctx, body)
                    "/cc/resetShots" -> Settings.resetShots(ctx)
                }
            }.onFailure { Log.w("PhoneListener", "ignored $path", it) }
        }
    }
}
