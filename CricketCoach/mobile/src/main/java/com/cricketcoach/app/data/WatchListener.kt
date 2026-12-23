package com.cricketcoach.app.data

import com.cricketcoach.app.CricketApp
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Json
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking

/** Receives balls and session markers from the watch, even when the app is closed. */
class WatchListener : WearableListenerService() {
    override fun onMessageReceived(m: MessageEvent) {
        val repo = (application as CricketApp).repo
        val body = String(m.data)
        // a damaged message is dropped, never allowed to close the app
        runCatching { runBlocking {
            when (m.path) {
                "/cc/event" -> repo.addBall(BallEvent.fromJson(body))
                "/cc/update" -> repo.updateBall(BallEvent.fromJson(body))
                "/cc/session/start" -> { val o = Json.parse(body); repo.startSession(o.str("sessionId", ""), o.num("startMs", 0.0).toLong(), o.str("mode", "BAT")) }
                "/cc/profile" -> { val o = Json.parse(body); Prefs(this@WatchListener).update { it.copy(leftWrist = o.bool("leftWrist", it.leftWrist), rightHanded = o.bool("rightHanded", it.rightHanded), rightArm = o.bool("rightArm", it.rightArm), countMisses = o.bool("countMisses", it.countMisses), onboarded = true) } }
                "/cc/version" -> { val o = Json.parse(body); Prefs(this@WatchListener).watchVersion(o.num("code", 0.0).toInt(), o.str("name", "")); WatchUpdater.version(this@WatchListener, o.num("code", 0.0).toInt(), o.bool("fresh", false)) }
                "/cc/upd" -> WatchUpdater.heard(this@WatchListener, m.sourceNodeId, body)
                "/cc/run" -> repo.addRun(com.cricketcoach.core.Run.fromJson(body))
                "/cc/model" -> { val o = Json.parse(body); Prefs(this@WatchListener).learned(o.str("shots", ""), o.num("stride", 1.0)) }
                "/cc/raw" -> Recordings.save(this@WatchListener, body)
                "/cc/session/end" -> { val o = Json.parse(body); repo.endSession(o.str("sessionId", ""), o.num("endMs", 0.0).toLong()) }
            }
            Prefs(this@WatchListener).flushOutbox() // the watch is clearly in range: deliver anything waiting for it
        } }.onFailure { android.util.Log.w("WatchListener", "ignored ${m.path}", it) }
    }
}
