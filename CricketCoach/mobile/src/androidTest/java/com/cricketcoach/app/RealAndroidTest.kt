package com.cricketcoach.app

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cricketcoach.app.backup.*
import com.cricketcoach.app.data.*
import com.cricketcoach.app.ui.screens.clipTitle
import com.cricketcoach.app.video.*
import com.cricketcoach.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** the parts only a real Android can answer: camera, video, key store, web view. Needs a device or an emulator */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RealAndroidTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val ctx = ins.targetContext; private val prefs = Prefs(ctx); private val repo get() = (ctx.applicationContext as CricketApp).repo
    private val out = File(ctx.getExternalFilesDir(null), "seen").apply { mkdirs() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) { val t = SystemClock.elapsedRealtime(); while (!ok()) { if (SystemClock.elapsedRealtime() - t > ms) { see("failed"); fail("$what: ${Film.now?.view?.value}") }; Thread.sleep(50) } }
    private fun see(name: String) { ins.uiAutomation.takeScreenshot()?.let { b -> File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun ball(i: Int, at: Long) = BallEvent().apply { id = "real-$i"; sessionId = "real"; timeMs = at + 700; keyMs = at; kind = BallEvent.Kind.BAT; shot = BallEvent.Shot.entries[i % 5]; autoShot = shot; shotSure = .95; contact = true; batSpeedKmh = 91.0 + i; peakVsImpactMs = 30.0 * (i % 3) - 28; peakOmega = 22.0; sampleHz = 100.0; confidence = 1.0; downswingMs = 200.0; backliftDeg = 60.0 }
    /** time stamps of every picture in a file */
    private fun times(f: File): List<Long> { val x = MediaExtractor(); x.setDataSource(f.path); x.selectTrack(0); val l = ArrayList<Long>(); while (x.sampleTime >= 0) { l += x.sampleTime; x.advance() }; x.release(); return l }

    @Before fun ready() = runBlocking<Unit> { ins.uiAutomation.grantRuntimePermission(ctx.packageName, Manifest.permission.CAMERA); prefs.update { Profile(onboarded = true, rightHanded = false, rightArm = false, leftWrist = false, video = true) } }

    @Test fun a_filmsCutsPlaysAndShares() {
        val store = ClipStore.of(ctx); store.clear(); runBlocking { repo.clearSample(); repo.startSession("real", System.currentTimeMillis(), "BAT") }
        ActivityScenario.launch<FilmActivity>(Intent(ctx, FilmActivity::class.java)).use { sc ->
            wait("filming", 40_000) { Film.now?.view?.value?.cam?.step == Recorder.State.Step.FILMING }; val film = Film.now!!; Log.i("SEEN", "filming at ${film.view.value.cam.fps}"); Thread.sleep(4000); see("film-ready")
            for (i in 0..2) { val e = ball(i, System.currentTimeMillis() - 900); runBlocking { repo.addBall(e) }; film.heard("/cc/event", e.toJson()); wait("clip $i") { film.view.value.lastSaved != null }; assertEquals("ball $i on film", true, film.view.value.lastSaved); Thread.sleep(700) }
            see("film-saved"); assertEquals(3, store.all().size)
            film.heard("/cc/event", ball(9, System.currentTimeMillis() - 60_000).toJson()); wait("too old") { film.view.value.lastSaved != null }; assertEquals("a minute ago is gone, and the app says so", false, film.view.value.lastSaved)
            val scr = sc; scr.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }; Thread.sleep(3500); see("film-wide"); wait("still filming") { film.view.value.cam.step == Recorder.State.Step.FILMING }
        }
        wait("camera let go") { Film.now == null }
        store.all().forEach { c -> val t = times(c.file); val kb = c.file.length() / 1000; Log.i("SEEN", "clip ${c.id}: $kb kB, ${t.size} pictures, ${c.lenMs} ms, hit at ${c.hitMs}, starts at ${c.inMs}, ${c.fps} fps, ${c.width}x${c.height} turned ${c.turn}")
            assertTrue("about three seconds", c.lenMs - c.inMs in 2300..3200); assertTrue("small, $kb kB", kb < 5000); assertEquals("the file is as long as promised", c.lenMs / 1000f, t.last() / 1e6f, .1f); val gap = t.zipWithNext().maxOf { (a, b) -> b - a } / 1000; Log.i("SEEN", "longest wait between two pictures $gap ms"); assertTrue("hit inside, with what follows it", c.hitMs >= 1400 && c.lenMs - c.hitMs >= Around.BAT.after / 1000 - 100 - maxOf(gap, 200)) // a clip can only end on a picture that was taken
            assertTrue("in order", t.zipWithNext().all { (a, b) -> b > a }); assertTrue("pictures keep coming, $gap ms", gap < 1500) // a slow emulator stutters
            val r = MediaMetadataRetriever(); r.setDataSource(c.file.path); assertNotNull(r.getFrameAtTime(c.hitMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)); r.release() }
        // the copy for sharing: slower, upright, with the words on it
        val c = store.all().last(); val e = runBlocking { repo.latest.first() }.second.first { it.id == c.id }; val slow = File(out, "slow.mp4"); val f = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.archivo_wide)!!; val t0 = SystemClock.elapsedRealtime()
        SlowClip.make(c, clipTitle(e), "Bat about 93 km/h · Cricket Coach", 0xFFFF7A3D.toInt(), f, f, slow); Log.i("SEEN", "slow copy in ${SystemClock.elapsedRealtime() - t0} ms, ${slow.length() / 1000} kB, ${times(slow).size} pictures")
        val x = MediaExtractor(); x.setDataSource(slow.path); val mf = x.getTrackFormat(0); x.release(); assertEquals("video/avc", mf.getString(MediaFormat.KEY_MIME)); assertEquals(c.upright, mf.getInteger(MediaFormat.KEY_WIDTH) to mf.getInteger(MediaFormat.KEY_HEIGHT)); val want = c.lenMs - c.inMs + 800 * (SlowMap(0, c.fps).factor - 1); assertEquals("slowed down", want / 1000f, times(slow).last() / 1e6f, .5f)
        MediaMetadataRetriever().run { setDataSource(slow.path); getFrameAtTime(1_500_000, MediaMetadataRetriever.OPTION_CLOSEST)!!.let { b -> File(out, "slow-frame.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }; release() }; MediaMetadataRetriever().run { setDataSource(c.file.path); getFrameAtTime(c.hitMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)!!.let { b -> File(out, "clip-frame.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }; release() }
        // the player: plays at the chosen speed and stops on the picture asked for
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)).use { sc -> Thread.sleep(2500); see("app-today"); tap("Balls"); Thread.sleep(2500); see("app-list"); tapBall(); Thread.sleep(6000); see("app-clip"); lateinit var m: com.cricketcoach.app.ui.screens.ClipMachine; val st = android.graphics.SurfaceTexture(1).apply { detachFromGLContext() }
            sc.onActivity { m = com.cricketcoach.app.ui.screens.ClipMachine(c); m.speed = .25f; m.show(android.view.Surface(st)) }; Thread.sleep(1500)
            // timed by the clock at each reading, because a slow emulator can hold a reading up for seconds
            val seen = ArrayList<Pair<Long, Int>>(); repeat(40) { sc.onActivity { m.tick(); seen += SystemClock.elapsedRealtime() to m.at }; Thread.sleep(150) }; Log.i("SEEN", "player: " + seen.joinToString(" ") { "${it.first - seen[0].first}:${it.second}" })
            val steps = seen.zipWithNext().filter { (p, q) -> q.second > p.second }; val rate = steps.sumOf { (p, q) -> q.second - p.second }.toDouble() / steps.sumOf { (p, q) -> q.first - p.first }.coerceAtLeast(1); Log.i("SEEN", "player speed measured %.3f, asked for 0.25".format(rate)); assertFalse(m.broken); sc.onActivity { m.to(c.hitMs); assertEquals(c.hitMs, m.at); assertFalse(m.playing); m.stop() }
            assertTrue("a quarter speed, measured $rate", rate in .17..0.33) }
    }

    @Test fun b_cameraIsNotTouchedWhenOff() = runBlocking<Unit> { prefs.update { it.copy(video = false) }; ctx.startActivity(Intent(ctx, FilmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(1500); assertNull(Film.now) }

    @Test fun c_passwordStaysInTheKeyStore() = runBlocking<Unit> { val s = Backup.box.seal("sécret 12"); assertFalse(s.contains("cret")); assertEquals("sécret 12", Backup.box.open(s)); assertNull(Backup.box.open("rubbish")); assertNotEquals(s, Backup.box.seal("sécret 12"))
        Backup.turnOn(ctx, Backup.fileOnPhone(ctx), "secret1", true); val u = Backup.fileOnPhone(ctx); val n = Backup.read(ctx, u).size; Backup.now(ctx); assertTrue(n > 60); assertTrue(String(BackupCodec.open(Backup.read(ctx, u), "secret1")).contains("cricket-coach")); assertNull(Backup.state(ctx).first().error)
        // someone deletes the file: the next save makes a new one
        ctx.contentResolver.delete(u, null, null); Backup.now(ctx); val u2 = android.net.Uri.parse(Backup.state(ctx).first().uri); assertNotEquals(u, u2); assertEquals(n / 400, Backup.read(ctx, u2).size / 400)
        // by itself, after a change
        val was = Backup.state(ctx).first().doneMs; Backup.schedule(ctx, 1); val t = SystemClock.elapsedRealtime(); while (Backup.state(ctx).first().doneMs == was) { assertTrue("saved by itself", SystemClock.elapsedRealtime() - t < 40_000); Thread.sleep(200) }; Backup.turnOff(ctx) }

    @Test fun d_replayFollowsTheRealSwing() { runBlocking { ClipStore.of(ctx).clear(); prefs.update { it.copy(video = false) }; repo.loadSample(true, false, Swings.sample(ctx, true, true)); repo.startSession("sample-5", System.currentTimeMillis() + 5000, "AUTO") }
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)).use { Thread.sleep(2500); see("sample-today"); tap("Balls"); Thread.sleep(3000); see("sample-list"); tapBall(); Thread.sleep(45_000); see("sample-3d") } }

    private fun all(n: android.view.accessibility.AccessibilityNodeInfo): List<android.view.accessibility.AccessibilityNodeInfo> = listOf(n) + (0 until n.childCount).mapNotNull { n.getChild(it) }.flatMap(::all)
    private fun tap(t: String) = tap(t, false) { it.text?.toString() == t || it.contentDescription?.toString() == t }
    /** the newest batting ball in the list */
    private fun tapBall() { if (all(ins.uiAutomation.rootInActiveWindow).any { it.text?.startsWith("Batting ") == true }) { tap("Batting", true) { it.text?.startsWith("Batting ") == true }; Thread.sleep(1500) }; tap("ball", true) { it.contentDescription?.toString()?.let { d -> d.startsWith("Ball ") && "km/h" in d } == true } }
    private fun tap(t: String, first: Boolean, ok: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean) { var r: android.view.accessibility.AccessibilityNodeInfo? = null; var l = emptyList<android.view.accessibility.AccessibilityNodeInfo>(); val t0 = SystemClock.elapsedRealtime()
        // a slow emulator shows the next screen seconds later
        while (l.isEmpty() && SystemClock.elapsedRealtime() - t0 < 20_000) { ins.uiAutomation.rootInActiveWindow?.let { r = it; l = all(it).filter(ok).sortedBy { x -> android.graphics.Rect().also(x::getBoundsInScreen).top } }; if (l.isEmpty()) Thread.sleep(300) }
        val n = (if (first) l.firstOrNull() else l.lastOrNull()) ?: throw AssertionError("no $t on the screen: ${r?.let(::all).orEmpty().mapNotNull { it.text }.take(30)}").also { see("no-$t") }; val b = android.graphics.Rect(); n.getBoundsInScreen(b); val now = SystemClock.uptimeMillis(); for (a in listOf(0, 1)) ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(now, now + a * 60, a, b.exactCenterX(), b.exactCenterY(), 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, true) }
}
