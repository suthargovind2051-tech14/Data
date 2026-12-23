package com.cricketcoach.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.CricketEngine
import com.cricketcoach.core.Fuser
import com.cricketcoach.core.ImuSample
import com.cricketcoach.core.Recording
import com.cricketcoach.core.Run
import com.cricketcoach.core.ShotTeacher
import java.util.UUID

/**
 * Runs a net session: reads the accelerometer and gyroscope as fast as the watch allows,
 * feeds the detection engine, buzzes on every ball and streams results to the phone.
 */
class SessionService : LifecycleService(), SensorEventListener {

    companion object {
        private const val CH = "session"
        private const val CH_ASK = "ask"
        private const val ID = 7
        private const val ID_ASK = 8
        @Volatile private var engine: CricketEngine? = null

        private fun modeOf(s: String?) = CricketEngine.Mode.entries.firstOrNull { it.name == s } ?: CricketEngine.Mode.BAT

        fun start(ctx: Context, mode: String, teach: Boolean = false) {
            // the session's identity travels with the intent, so if Android restarts the service it continues the same session
            val i = Intent(ctx, SessionService::class.java).putExtra("mode", mode).putExtra("sid", UUID.randomUUID().toString()).putExtra("t0", System.currentTimeMillis()).putExtra("teach", teach)
            ContextCompat.startForegroundService(ctx, i)
        }

        /** Android may refuse a start that comes from the phone while the watch app is closed: then ask for one tap instead */
        fun startFromPhone(ctx: Context, mode: String) {
            val m = modeOf(mode).name
            try { start(ctx, m) } catch (e: IllegalStateException) { ask(ctx, m) } catch (e: SecurityException) { ask(ctx, m) }
        }
        private fun ask(ctx: Context, mode: String) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_ASK, "Start from phone", NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).putExtra("start", mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(ID_ASK, NotificationCompat.Builder(ctx, CH_ASK).setSmallIcon(R.drawable.ic_stat).setContentTitle("Ready to play?").setContentText("Tap to start your net session")
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_WORKOUT).setAutoCancel(true).setTimeoutAfter(10 * 60_000L).setContentIntent(open).build())
        }
        private fun unask(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(ID_ASK)

        fun stop(ctx: Context) { unask(ctx); ctx.stopService(Intent(ctx, SessionService::class.java)) }

        /** settings or learned shots changed: use them from the next ball, not the next session */
        fun refresh(ctx: Context) { engine?.setConfig(config(ctx)) }
        private fun config(ctx: Context) = Settings.config(ctx).also { cfg ->
            // use the real sensor ranges so clipped peaks are detected and repaired correctly
            val sm = ctx.getSystemService(SENSOR_SERVICE) as SensorManager
            sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { if (it.maximumRange > 0) cfg.gyroRangeRad = it.maximumRange.toDouble() }
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { if (it.maximumRange > 0) cfg.accelRange = it.maximumRange.toDouble() }
        }
        fun mayUseGps(ctx: Context) = Settings.gps(ctx) && ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        fun setMode(m: CricketEngine.Mode) { engine?.setMode(m); LiveState.setMode(m) }

        /** the bowler tags where the ball pitched with one tap; the phone uses it for the pitch map */
        fun tagLength(ctx: Context, e: BallEvent, len: BallEvent.Length?) = change(ctx, e) { length = len }

        /** the player confirms or corrects the shot: this ball is fixed and the watch learns from it */
        fun confirmShot(ctx: Context, e: BallEvent, shot: BallEvent.Shot) {
            change(ctx, e) { verified = true; if (this.shot != shot) { this.shot = shot; com.cricketcoach.core.Projection.apply(this, Settings.config(ctx).rightHandedBatter) } }
            Settings.learn(ctx, shot, e.swingPlane, e.peakOmega)
        }
        fun notABall(ctx: Context, e: BallEvent) = change(ctx, e) { removed = true }

        private fun change(ctx: Context, e: BallEvent, f: BallEvent.() -> Unit) {
            val n = BallEvent.fromJson(e.toJson()).apply(f); LiveState.replace(n); PhoneLink.post(ctx, "/cc/update", n.toJson())
        }

        /** the watch missed a ball: keep the movement it threw away, marked as a real ball, so detection can be improved */
        fun missedOne(ctx: Context): Boolean { val r = lastReject ?: return false; lastReject = null; saveRaw(ctx, r, "missed"); return true }
        @Volatile private var lastReject: Triple<String, String, Double>? = null // session, readings, rate

        private fun saveRaw(ctx: Context, r: Triple<String, String, Double>, label: String, id: String = UUID.randomUUID().toString()) {
            val c = Settings.config(ctx)
            PhoneLink.raw(ctx, id, "{\"id\":\"$id\",\"sessionId\":\"${r.first}\",\"label\":\"$label\",\"hz\":${r.third.toInt()},\"leftWrist\":${c.watchOnLeftWrist},\"rightHanded\":${c.rightHandedBatter},\"rightArm\":${c.rightArmBowler},\"data\":\"${r.second}\"}")
        }
        @Volatile private var teacher: ShotTeacher? = null
        fun skipLessonShot(ctx: Context) { val t = teacher ?: return; t.skip(); showLesson(ctx, t, "") }
        private fun showLesson(ctx: Context, t: ShotTeacher, note: String) {
            if (t.finished() && t.learned() > 0) Settings.saveModel(ctx, t.model())
            LiveState.lesson(Lesson(t.shot(), ShotTeacher.ORDER.indexOf(t.shot()), t.count(), note, t.learned(), t.tooClose()?.let { it[0] to it[1] }))
        }
    }

    private lateinit var sm: SensorManager
    private var thread: HandlerThread? = null
    private var wake: PowerManager.WakeLock? = null
    private val fuser = Fuser()
    private var stillSince = 0L
    private var isSet = false
    private var rateCount = 0
    private var rateT0 = 0L
    private lateinit var sessionId: String

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val mode = modeOf(intent?.getStringExtra("mode"))
        // every start must show the notification again, even when already running, or Android closes the app
        try { goForeground() } catch (e: Exception) {
            if (e !is IllegalStateException && e !is SecurityException) throw e
            if (engine == null) { ask(this, mode.name); stopSelf(); return START_NOT_STICKY }
        }
        unask(this)
        if (engine != null) { setMode(mode); return START_REDELIVER_INTENT } // already running: only the mode can change
        sessionId = intent?.getStringExtra("sid") ?: UUID.randomUUID().toString()
        val t0 = intent?.getLongExtra("t0", 0L)?.takeIf { it > 0 } ?: System.currentTimeMillis()
        val teach = intent?.getBooleanExtra("teach", false) == true
        // practice swings hit nothing, so a lesson always accepts misses
        engine = CricketEngine(config(this).also { if (teach) it.countMisses = true }, if (teach) CricketEngine.Mode.BAT else mode, sessionId, Settings.stride(this))
        teacher = if (teach) ShotTeacher(Settings.config(this).shotModel) else null; lastReject = null
        LiveState.start(mode, sessionId, teacher?.let { Lesson(it.shot(), 0, 0) })
        updateNotification()
        wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cc:session").apply { acquire(3 * 60 * 60 * 1000L) }

        sm = getSystemService(SENSOR_SERVICE) as SensorManager
        thread = HandlerThread("imu", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
        val h = Handler(thread!!.looper)
        // SENSOR_DELAY_FASTEST with HIGH_SAMPLING_RATE_SENSORS gives 100-200+ Hz on Galaxy Watch5
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST, h) }
        sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST, h) }
        sm.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, h) }

        if (!teach && mode != CricketEngine.Mode.BOWL) startGps(h)
        if (!teach) PhoneLink.post(this, "/cc/session/start", "{\"sessionId\":\"$sessionId\",\"mode\":\"${mode.name}\",\"startMs\":$t0}")
        return START_REDELIVER_INTENT
    }

    override fun onSensorChanged(ev: SensorEvent) {
        when (ev.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> fuser.accel(ev.timestamp, ev.values[0], ev.values[1], ev.values[2]).forEach(::onReading)
            Sensor.TYPE_GYROSCOPE -> { trackRate(ev.timestamp); fuser.gyro(ev.timestamp, ev.values[0], ev.values[1], ev.values[2]).forEach(::onReading) }
            Sensor.TYPE_HEART_RATE -> { val bpm = ev.values[0].toInt(); if (bpm > 0 && ev.accuracy > SensorManager.SENSOR_STATUS_UNRELIABLE) { engine?.setHeartRate(bpm); LiveState.heartRate(bpm) } }
        }
    }

    private fun onReading(s: ImuSample) {
        if (s.gyroMag() > 1.0) stillSince = s.tNanos
        val still = s.tNanos - stillSince > 600_000_000L
        if (still != isSet) { isSet = still; LiveState.set(still) }
        val en = engine ?: return
        lastNanos = s.tNanos
        for (e in en.push(s)) {
            val late = (SystemClock.elapsedRealtimeNanos() - s.tNanos) / 1_000_000; if (late in 1..3000) e.keyMs -= late // readings arrive in small batches
            onBall(e, en)
        }
        if (teacher == null) { while (true) onRun(en.pollRun() ?: break); val on = en.runs().running() && en.mode() != CricketEngine.Mode.BOWL; if (on != runningNow) { runningNow = on; LiveState.running(on) } }
        if (en.lastRejected) { en.lastRejected = false; lastReject = Triple(sessionId, Recording.encode(en.lastRaw()), LiveState.state.value.sampleRateHz.toDouble()) }
    }

    // ---- running between the wickets ----
    private var runningNow = false
    @Volatile private var lastNanos = 0L
    private fun onRun(r: Run) { LiveState.addRun(r); PhoneLink.post(this, "/cc/run", r.toJson()) }

    /** GPS speed for running, once a second. Without it (no permission, switched off, indoors) speed is worked out from the steps */
    private var gps: LocationListener? = null
    private fun startGps(h: Handler) {
        if (gps != null || !mayUseGps(this)) return
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        val l = object : LocationListener {
            override fun onLocationChanged(f: android.location.Location) {
                val en = engine ?: return; if (!f.hasSpeed()) return
                val t = lastNanos - (SystemClock.elapsedRealtimeNanos() - f.elapsedRealtimeNanos).coerceIn(0, 3_000_000_000L) // on the clock of the movement sensors
                en.runs().fix(t, f.speed.toDouble(), if (f.hasSpeedAccuracy()) f.speedAccuracyMetersPerSecond.toDouble() else 0.0, if (f.hasAccuracy()) f.accuracy.toDouble() else 0.0)
            }
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
            @Deprecated("old Android calls it") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
        }
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l, h.looper); gps = l } catch (e: SecurityException) { } catch (e: IllegalArgumentException) { } // no GPS in this watch
    }

    private fun trackRate(t: Long) {
        if (rateT0 == 0L) rateT0 = t
        rateCount++
        if (t - rateT0 >= 2_000_000_000L) { LiveState.rate((rateCount * 1e9 / (t - rateT0)).toInt()); rateCount = 0; rateT0 = t }
    }

    private fun onBall(e: BallEvent, en: CricketEngine) {
        val raw = Triple(sessionId, Recording.encode(en.lastRaw()), e.sampleHz)
        val t = teacher
        if (t != null) { // a lesson: learn from the swing, don't count it as a ball
            if (t.finished()) return
            val shot = t.shot()
            val r = t.add(e.swingPlane, e.peakOmega, e.contact)
            vibrate(if (r == ShotTeacher.Result.DIFFERENT) longArrayOf(0, 25, 60, 25, 60, 25) else if (r == ShotTeacher.Result.COUNTED) longArrayOf(0, 60) else longArrayOf(0, 60, 60, 200))
            if (r != ShotTeacher.Result.DIFFERENT && Settings.record(this)) saveRaw(this, raw, "teach:$shot")
            showLesson(this, t, if (r == ShotTeacher.Result.DIFFERENT) "That one looked different" else "")
            return
        }
        LiveState.add(e)
        if (Settings.haptics(this)) buzz(e)
        updateNotification()
        PhoneLink.post(this, "/cc/event", e.toJson())
        if (Settings.record(this)) saveRaw(this, raw, "", e.id)
    }

    /** you can feel the verdict without looking: one tap on time, two quick taps early, one long buzz late, three taps a miss */
    private fun buzz(e: BallEvent) = vibrate(when {
        e.kind == BallEvent.Kind.BOWL -> longArrayOf(0, 45)
        e.timing() == BallEvent.Timing.EARLY -> longArrayOf(0, 35, 70, 35)
        e.timing() == BallEvent.Timing.LATE -> longArrayOf(0, 280)
        e.timing() == BallEvent.Timing.MISS -> longArrayOf(0, 25, 60, 25, 60, 25)
        else -> longArrayOf(0, 80)
    })
    private fun vibrate(pattern: LongArray) {
        val vib = if (Build.VERSION.SDK_INT >= 31) (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                  else @Suppress("DEPRECATION") (getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator)
        vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Net session", NotificationManager.IMPORTANCE_LOW))
        val n = buildNotification()
        val health = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
        // GPS is only allowed when the session was started on the watch itself; from the phone it runs without
        if (mayUseGps(this)) try { startForeground(ID, n, health or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); return } catch (e: SecurityException) { }
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, health) else startForeground(ID, n)
    }

    private fun buildNotification(): Notification {
        val s = LiveState.state.value
        val text = if (s.lesson != null) "Learning your shots" else "${s.faced} faced · ${s.bowled} bowled"
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("Net session").setContentText(text)
            .setOngoing(true).setCategory(NotificationCompat.CATEGORY_WORKOUT).setContentIntent(open)
        OngoingActivity.Builder(this, ID, b).setStaticIcon(R.drawable.ic_stat).setTouchIntent(open)
            .setStatus(Status.Builder().addTemplate(text).build()).build().apply(this)
        return b.build()
    }

    private fun updateNotification() = getSystemService(NotificationManager::class.java).notify(ID, buildNotification())

    override fun onDestroy() {
        if (::sm.isInitialized) sm.unregisterListener(this)
        gps?.let { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(it) }; gps = null
        thread?.quitSafely(); thread?.join(500)
        engine?.let { en -> if (teacher == null) { en.end(); while (true) onRun(en.pollRun() ?: break) }; Settings.saveStride(this, en.runs().stride()) }
        wake?.let { if (it.isHeld) it.release() }
        val s = LiveState.state.value
        if (engine != null && teacher == null) {
            val payload = "{\"sessionId\":\"${s.sessionId}\",\"endMs\":${System.currentTimeMillis()},\"faced\":${s.faced},\"bowled\":${s.bowled}}"
            PhoneLink.post(this, "/cc/session/end", payload)
        }
        teacher?.let { if (!it.finished() && it.learned() > 0) Settings.saveModel(this, it.model()) } // left early: keep the shots already learned
        engine = null; teacher = null
        LiveState.stop()
        super.onDestroy()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
