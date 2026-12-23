package com.cricketcoach.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.Locale

private val FLUSH = kotlinx.coroutines.sync.Mutex()
private val Context.store by preferencesDataStore("settings")

data class Profile(
    val light: Boolean = false,
    val leftWrist: Boolean = true,
    val rightHanded: Boolean = true,
    val rightArm: Boolean = true,
    val heightM: Double = 1.75,
    val batLeverM: Double = 1.18,
    val paceFactor: Double = 1.42,
    val batSpeedFactor: Double = 1.0,
    val haptics: Boolean = true,
    val countMisses: Boolean = true,
    /** keep the raw sensor readings of every ball, on this phone only */
    val record: Boolean = true,
    /** a speed gun reading has been entered, so pace is more than a textbook estimate */
    val paceCalibrated: Boolean = false,
    val onboarded: Boolean = false,
    /** the watch's GPS for running speed */
    val gps: Boolean = true,
    /** film every ball with this phone. Off until switched on: no button, no camera, nothing stored */
    val video: Boolean = false,
    /** the most room clips may take */
    val videoMb: Int = 500,
) {
    val onBowlingArm get() = rightArm != leftWrist
    val onTopHand get() = rightHanded == leftWrist
}

/** Settings live on the phone and are pushed to the watch whenever they change. */
class Prefs(private val ctx: Context) {
    private object K {
        val light = booleanPreferencesKey("light"); val leftWrist = booleanPreferencesKey("leftWrist")
        val rightHanded = booleanPreferencesKey("rightHanded"); val rightArm = booleanPreferencesKey("rightArm")
        val height = doublePreferencesKey("heightM"); val lever = doublePreferencesKey("batLeverM")
        val pace = doublePreferencesKey("paceFactor"); val bat = doublePreferencesKey("batSpeedFactor"); val haptics = booleanPreferencesKey("haptics"); val misses = booleanPreferencesKey("countMisses"); val onboarded = booleanPreferencesKey("onboarded")
        val record = booleanPreferencesKey("record"); val calibrated = booleanPreferencesKey("paceCalibrated"); val outbox = stringPreferencesKey("outbox")
        val gps = booleanPreferencesKey("gps"); val video = booleanPreferencesKey("video"); val videoMb = intPreferencesKey("videoMb"); val shots = stringPreferencesKey("learnedShots"); val stride = doublePreferencesKey("learnedStride")
        val watchCode = intPreferencesKey("watchCode"); val watchName = stringPreferencesKey("watchName")
    }

    val profile: Flow<Profile> = ctx.store.data.map { read(it) }.distinctUntilChanged()
    private fun read(p: Preferences) = Profile(p[K.light] ?: false, p[K.leftWrist] ?: true, p[K.rightHanded] ?: true, p[K.rightArm] ?: true,
            p[K.height] ?: 1.75, p[K.lever] ?: 1.18, p[K.pace] ?: 1.42, p[K.bat] ?: 1.0, p[K.haptics] ?: true, p[K.misses] ?: true, p[K.record] ?: true, p[K.calibrated] ?: false, p[K.onboarded] ?: false, p[K.gps] ?: true, p[K.video] ?: false, p[K.videoMb] ?: 500)

    suspend fun update(f: (Profile) -> Profile) {
        var n = Profile()
        ctx.store.edit { p -> // read and write together, so two quick changes can't undo each other
            n = f(read(p))
            p[K.light] = n.light; p[K.leftWrist] = n.leftWrist; p[K.rightHanded] = n.rightHanded; p[K.rightArm] = n.rightArm
            p[K.height] = n.heightM; p[K.lever] = n.batLeverM; p[K.pace] = n.paceFactor; p[K.bat] = n.batSpeedFactor; p[K.haptics] = n.haptics; p[K.misses] = n.countMisses; p[K.record] = n.record; p[K.calibrated] = n.paceCalibrated; p[K.onboarded] = n.onboarded; p[K.gps] = n.gps; p[K.video] = n.video; p[K.videoMb] = n.videoMb
        }
        com.cricketcoach.app.backup.Backup.schedule(ctx)
        pushToWatch(n)
    }

    /** speed-gun calibration: you bowled at [measuredKmh], the app estimated [estimatedKmh] */
    suspend fun calibratePace(measuredKmh: Double, estimatedKmh: Double): Boolean {
        if (measuredKmh !in 30.0..170.0 || estimatedKmh <= 30) return false
        update { it.copy(paceFactor = (it.paceFactor * measuredKmh / estimatedKmh).coerceIn(0.8, 2.4), paceCalibrated = true) }
        return true
    }

    suspend fun pushToWatch(p: Profile) {
        if (!p.onboarded) return // before setup these are only defaults: don't overwrite what was set on the watch
        val json = String.format(Locale.US,
            "{\"light\":%b,\"leftWrist\":%b,\"rightHanded\":%b,\"rightArm\":%b,\"heightM\":%.3f,\"batLeverM\":%.3f,\"paceFactor\":%.4f,\"batSpeedFactor\":%.4f,\"haptics\":%b,\"countMisses\":%b,\"record\":%b,\"gps\":%b,\"icon\":\"%s\"}",
            p.light, p.leftWrist, p.rightHanded, p.rightArm, p.heightM, p.batLeverM, p.paceFactor, p.batSpeedFactor, p.haptics, p.countMisses, p.record, p.gps, AppIcon.current(ctx).name)
        try {
            val nodes = Wearable.getNodeClient(ctx).connectedNodes.await()
            nodes.forEach { Wearable.getMessageClient(ctx).sendMessage(it.id, "/cc/settings", json.toByteArray()).await() }
        } catch (_: Throwable) { /* watch not connected; it will get settings next time */ }
    }

    /** teach the watch: this swing was really [shot] */
    suspend fun sendLabel(shot: String, plane: Double, speed: Double) =
        sendOrKeep("/cc/label", String.format(Locale.US, "{\"shot\":\"%s\",\"plane\":%.4f,\"speed\":%.3f}", shot, plane, speed))
    suspend fun resetShots() = sendOrKeep("/cc/resetShots", "")

    /** corrections are kept until the watch is in range, in order, so none is lost */
    private suspend fun sendOrKeep(path: String, body: String): Boolean {
        ctx.store.edit { it[K.outbox] = ((it[K.outbox] ?: "").lines().filter(String::isNotBlank) + "$path\t$body").takeLast(200).joinToString("\n") }
        return flushOutbox()
    }
    suspend fun flushOutbox(): Boolean = FLUSH.withLock {
        for (line in (ctx.store.data.first()[K.outbox] ?: "").lines().filter(String::isNotBlank)) {
            if (!sendWatch(line.substringBefore('\t'), line.substringAfter('\t', ""))) return@withLock false
            ctx.store.edit { it[K.outbox] = (it[K.outbox] ?: "").lines().drop(1).joinToString("\n") }
        }
        true
    }

    // ---- what the watch has learned about this player, kept here so a backup has it too ----
    suspend fun learned(shots: String, stride: Double) { ctx.store.edit { it[K.shots] = shots.take(2000); it[K.stride] = stride }; com.cricketcoach.app.backup.Backup.schedule(ctx) }
    suspend fun learned(): Pair<String, Double> = ctx.store.data.first().let { (it[K.shots] ?: "") to (it[K.stride] ?: 1.0) }
    /** gives a new or reset watch back what it knew; the watch keeps anything it has learned since */
    suspend fun teachWatch(shots: String, stride: Double) = sendOrKeep("/cc/model", String.format(Locale.US, "{\"shots\":\"%s\",\"stride\":%.4f}", shots.filter { it != '"' && it != '\\' }, stride))

    /** the version the watch last said it has */
    val watch: Flow<Pair<Int, String>?> = ctx.store.data.map { p -> p[K.watchName]?.let { (p[K.watchCode] ?: 0) to it } }.distinctUntilChanged()
    suspend fun watchVersion(code: Int, name: String) { if (code > 0 && name.isNotBlank()) ctx.store.edit { it[K.watchCode] = code; it[K.watchName] = name.take(12) } }
    internal suspend fun forgetWatch() { ctx.store.edit { it.remove(K.watchCode); it.remove(K.watchName) } } // tests start clean
    suspend fun askWatchVersion() = sendWatch("/cc/askVersion", "")
    suspend fun updateWatch() = sendWatch("/cc/update", "")
    suspend fun startOnWatch(mode: String) = sendWatch("/cc/start", mode)
    suspend fun stopOnWatch() = sendWatch("/cc/stop", "")
    private suspend fun sendWatch(path: String, body: String): Boolean = try {
        val nodes = Wearable.getNodeClient(ctx).connectedNodes.await()
        nodes.forEach { Wearable.getMessageClient(ctx).sendMessage(it.id, path, body.toByteArray()).await() }
        nodes.isNotEmpty()
    } catch (_: Throwable) { false }
}
