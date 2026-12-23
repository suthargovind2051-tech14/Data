package com.cricketcoach.wear

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.CricketEngine
import com.cricketcoach.core.Json
import com.cricketcoach.update.UpdateState
import com.cricketcoach.update.Updater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** The real watch app on a simulated round watch, with a fake phone that can go out of range. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-xhdpi")
class WatchAppTest {
    class FakePhone : PhoneLink.Transport {
        @Volatile var inRange = true; @Volatile var failAfter = Int.MAX_VALUE; val got = java.util.Collections.synchronizedList(ArrayList<Pair<String, String>>())
        override suspend fun nodes() = if (inRange) listOf("phone") else emptyList()
        override suspend fun send(node: String, path: String, data: ByteArray) { if (got.size >= failAfter) error("radio lost"); got.add(path to String(data)) }
    }
    val phone = FakePhone()
    private val store = com.cricketcoach.update.FakeStore("watch").apply { offer(1, 1) }
    init { PhoneLink.transport = { phone } }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = ui.activity
    private fun settle(ms: Long = 1800) { repeat(18) { Thread.sleep(8); ui.mainClock.advanceTimeBy(ms / 18); ShadowLooper.idleMainLooper() } }
    private fun shot(name: String) { val v = ui.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); java.io.File(System.getProperty("java.io.tmpdir"), "cw-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun has(t: String) = ui.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun service(mode: String, sid: String = "s1") = Robolectric.buildService(SessionService::class.java, Intent().putExtra("mode", mode).putExtra("sid", sid).putExtra("t0", 1000L)).create().also { made += it }
    /** a failed test must not leave its session running for the next one */
    private val made = ArrayList<org.robolectric.android.controller.ServiceController<SessionService>>()
    @org.junit.After fun stopAll() { made.forEach { runCatching { it.destroy() } }; LiveState.stop(); store.close() }
    private fun bat(contact: Boolean = true) = BallEvent().apply { id = java.util.UUID.randomUUID().toString(); sessionId = "s1"; kind = BallEvent.Kind.BAT; shot = BallEvent.Shot.COVER_DRIVE; this.contact = contact; batSpeedKmh = 96.0; timingScore = 91; power = 70; peakVsImpactMs = 4.0; timeMs = 2000 }
    private fun front() = BallEvent().apply { id = java.util.UUID.randomUUID().toString(); sessionId = "s1"; kind = BallEvent.Kind.BOWL; frontArm = true; runUpSpm = 171.0; consistency = 93; peakOmega = 12.5; timeMs = 3000 }

    @Before fun setup() { ui.mainClock.autoAdvance = false; runBlocking { PhoneLink.flush(ctx).join() }; java.io.File(ctx.filesDir, "outbox.txt").delete(); java.io.File(ctx.filesDir, "raw").deleteRecursively(); phone.got.clear(); LiveState.stop(); settle() }
    private fun home() { Settings.saveProfile(ctx, false, false, false); settle(); assertTrue("home", has("Bowl") && has("Bat")) }
    /** scroll like a finger does, until the item is well on the glass */
    private fun reach(t: String) { repeat(8) { val n = ui.onAllNodesWithText(t).fetchSemanticsNodes().firstOrNull(); if (n != null && n.boundsInRoot.center.y < 330) return; ui.onRoot().performTouchInput { swipeUp(centerY + 80, centerY - 60, 300) }; settle(900) } }
    private fun desc(d: String) = ui.onNodeWithContentDescription(d)

    @Test fun setupThenHomeThenLiveThenSummary() {
        assertTrue(has("which wrist")); shot("setup")
        ui.onNodeWithText("Right wrist").performClick(); settle(); ui.onNodeWithText("Left-handed").performClick(); settle(); ui.onNodeWithText("Left arm").performClick(); settle()
        assertTrue("home after setup", has("Bowl")); shot("home")
        assertTrue("phone told about the profile", phone.got.any { it.first == "/cc/profile" && it.second.contains("\"leftWrist\":false") })
        val c = Settings.config(ctx); assertFalse(c.watchOnLeftWrist); assertFalse(c.rightHandedBatter); assertFalse(c.rightArmBowler)
        val s = service("BAT").startCommand(0, 1); settle(); assertTrue("live screen", has("Take your stance")); shot("live-ready")
        LiveState.set(true); settle(); assertTrue(has("Play your shot")); shot("live-set"); LiveState.set(false)
        LiveState.add(bat()); settle(3000); assertTrue(has("On time") && has("Cover drive")); shot("live-ontime")
        LiveState.add(bat().apply { peakVsImpactMs = 31.0; shot = BallEvent.Shot.STRAIGHT_DRIVE; shotSure = .5; batSpeedKmh = 104.0 }); settle(3000); assertTrue(has("Late") && has("Straight drive?") && has("Tap to check")); shot("live-late")
        LiveState.add(bat().apply { peakVsImpactMs = -28.0; shot = BallEvent.Shot.PULL }); settle(3000); assertTrue(has("Early")); shot("live-early")
        LiveState.add(bat(false)); settle(3000); assertTrue(has("Missed")); shot("live-miss")
        LiveState.add(bat().apply { peakVsImpactMs = Double.NaN }); LiveState.rate(52); settle(); assertTrue("no timing is claimed from a slow sensor", has("Hit") && has("Sensor slow") && !has("On time")); shot("live-slow")
        repeat(9) { LiveState.add(bat().apply { peakVsImpactMs = listOf(3.0, -30.0, 2.0)[it % 3] }) }; s.destroy(); settle(3000)
        assertTrue("ended from the phone shows the summary", has("of 13") && has("on time")); shot("summary"); ui.onNodeWithText("Done").performClick(); settle(); assertTrue(has("Bowl"))
    }

    @Test fun fixingABallOnTheWatch() {
        home(); val s = service("BAT").startCommand(0, 1); settle(); val e = bat().apply { shotSure = .5; swingPlane = -.2; peakOmega = 24.0 }; LiveState.add(e); settle(3000)
        ui.onNodeWithText("Tap to check").performClick(); settle(); assertTrue(has("Was that a cover drive")); shot("check")
        ui.onNodeWithText("Yes").performClick(); settle(3000); assertFalse("answered: no more asking", has("Tap to check")); assertTrue(LiveState.state.value.last!!.verified)
        val up = phone.got.last { it.first == "/cc/update" }; assertTrue(BallEvent.fromJson(up.second).verified)
        LiveState.add(bat()); settle(3000); ui.onNodeWithText("Cover drive").performClick(); settle(); reach("Not a ball"); ui.onNodeWithText("Not a ball").performClick(); settle(3000)
        assertEquals("removed balls don't count", 1, LiveState.state.value.faced); s.destroy(); settle()
    }

    @Test fun controlsAndMore() {
        home(); desc("More").performClick(); settle(); assertTrue(has("Teach my shots")); shot("more")
        val s = service("BAT").startCommand(0, 1); settle(); LiveState.add(bat()); settle(3000); ui.onRoot().performTouchInput { swipeLeft() }; settle(3000); assertTrue(has("End session")); shot("controls")
        reach("Bowl now"); ui.onNodeWithText("Bowl now").performClick(); settle(3000)
        assertEquals(CricketEngine.Mode.BOWL, LiveState.state.value.mode); assertTrue(has("Run in and bowl")); shot("bowl-ready"); s.destroy(); settle()
    }

    /** real sensor events through the real service: a lesson teaches, isn't counted, and sends labelled recordings */
    @Test fun aLessonTeachesTheWatch() {
        home(); val s = Robolectric.buildService(SessionService::class.java, Intent().putExtra("mode", "BAT").putExtra("sid", "s1").putExtra("teach", true)).create().also { made += it }.startCommand(0, 1); settle(); assertTrue(has("Straight drive") && has("Shot 1 of 5")); shot("lesson")
        LiveState.lesson(Lesson(BallEvent.Shot.CUT, 2, 3, "That one looked different", 2)); settle(); shot("lesson-odd")
        LiveState.lesson(Lesson(null, -1, 0, "", 5, BallEvent.Shot.COVER_DRIVE to BallEvent.Shot.CUT)); settle(); assertTrue(has("look alike")); shot("lesson-done"); ui.onNodeWithText("Done").performClick(); settle()
        s.destroy(); settle(); assertTrue("back home, not to a summary", has("Bowl")); assertTrue("a lesson is not a session", phone.got.none { it.first.startsWith("/cc/session") })
    }

    private fun run(d: Double, top: Double, turns: Int = 0, ball: String = "") = com.cricketcoach.core.Run().apply { sessionId = "s1"; timeMs = 2600; durationMs = 3400; steps = 11; distanceM = d; avgKmh = 15.0; topKmh = top; this.turns = turns; ballId = ball }

    /** running shows between balls, on the controls and at the end, and reaches the phone; the watch answers the camera's clock question and shares what it learned */
    @Test fun runningAndWhatThePhoneNeeds() {
        home(); val s = service("BAT").startCommand(0, 1); settle(); val b = bat(); LiveState.add(b); LiveState.running(true); settle(3000); assertTrue(has("Running")); LiveState.running(false)
        LiveState.addRun(run(35.0, 19.4, 1, b.id)); settle(); assertTrue(has("Ran 2, 19 km/h")); shot("live-ran"); LiveState.addRun(run(52.0, 21.0)); settle(); assertTrue(has("52 m run"))
        ui.onRoot().performTouchInput { swipeLeft() }; settle(3000); assertTrue(has("Ran about 87 m, top 21 km/h")); shot("controls-ran")
        s.destroy(); settle(3000); assertTrue(has("Ran about 87 m")); shot("summary-ran")
        phone.got.clear(); PhoneListener.handle(ctx, "/cc/ping", "{\"t\":12345}"); repeat(100) { if (phone.got.isEmpty()) Thread.sleep(10) }
        phone.got.single { it.first == "/cc/pong" }.let { val o = Json.parse(it.second); assertEquals(12345.0, o.num("t", 0.0), 0.0); assertTrue(Math.abs(o.num("watch", 0.0) - System.currentTimeMillis()) < 5000) }
        // a backup teaches a fresh watch, but never overwrites what it has learned since
        val m = com.cricketcoach.core.ShotModel().apply { learn(BallEvent.Shot.CUT, -1.1, 20.0) }
        PhoneListener.handle(ctx, "/cc/model", "{\"shots\":\"${m.save()}\",\"stride\":1.1}"); assertEquals(1, Settings.config(ctx).shotModel.learnedShots()); assertEquals(1.1, Settings.stride(ctx), 1e-3)
        val m2 = com.cricketcoach.core.ShotModel().apply { learn(BallEvent.Shot.CUT, -1.1, 20.0); learn(BallEvent.Shot.PULL, 1.2, 20.0) }; PhoneListener.handle(ctx, "/cc/model", "{\"shots\":\"${m2.save()}\",\"stride\":0.9}")
        assertEquals("kept", 1, Settings.config(ctx).shotModel.learnedShots()); assertEquals(1.1, Settings.stride(ctx), 1e-3)
        runBlocking { PhoneLink.flush(ctx).join() }; assertTrue(Json.parse(phone.got.last { it.first == "/cc/model" }.second).str("shots", "").contains("CUT:"))
    }

    /** a run made of real sensor readings goes through the service, and GPS is only used when allowed */
    @Test fun gpsOnlyWhenAllowed() {
        home(); val app = ctx.applicationContext as android.app.Application; val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION); var s = service("BAT").startCommand(0, 1); settle(); assertEquals(0, shadowOf(lm).getRequestLocationUpdateListeners().size); s.destroy(); settle()
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION); s = service("BAT", "s2").startCommand(0, 1); settle(); assertEquals(1, shadowOf(lm).getRequestLocationUpdateListeners().size); s.destroy(); settle(); assertEquals("GPS off with the session", 0, shadowOf(lm).getRequestLocationUpdateListeners().size)
        PhoneListener.handle(ctx, "/cc/settings", "{\"leftWrist\":false,\"rightHanded\":false,\"rightArm\":false,\"gps\":false}"); s = service("BAT", "s3").startCommand(0, 1); settle(); assertEquals("switched off on the phone", 0, shadowOf(lm).getRequestLocationUpdateListeners().size); s.destroy(); settle()
    }

    @Test fun frontArmBowlingScreen() {
        home(); val s = service("BOWL").startCommand(0, 1); settle(); val e = front(); LiveState.add(e); settle(); assertTrue(has("Where did it land")); shot("bowl-tag")
        ui.onNodeWithText("Good").performClick(); settle(); assertTrue(has("Run-up") && has("Learning you, 1 of 4")); assertFalse(has("Where did it land")); shot("bowl-front")
        assertTrue(phone.got.any { it.first == "/cc/update" && it.second.contains("GOOD") })
        repeat(8) { val b = front().apply { usualPct = if (it == 7) 6.0 else 1.0; frontArm = it != 7; paceKmh = 98.0 }; LiveState.add(b); LiveState.replace(b); }; settle(); assertTrue(has("1.3 overs") && has("6% faster")); shot("bowl-pace"); s.destroy(); settle(3000); shot("summary-bowl")
    }

    @Test fun lookFollowsThePhone() { fun send(light: Boolean) { PhoneListener.handle(ctx, "/cc/settings", "{\"leftWrist\":false,\"rightHanded\":false,\"rightArm\":false,\"light\":$light}"); settle() }
        fun edge(): Int { val v = ui.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); return b.getPixel((v.width * .1f).toInt(), v.height / 2) }
        home(); send(true); shot("lt-home"); val s = service("BAT").startCommand(0, 1); settle(); LiveState.add(bat()); settle(3000); shot("lt-ontime"); assertEquals("light", 0xFFF3F3F5.toInt(), edge()); send(false); assertEquals("dark, while it's open", 0xFF000000.toInt(), edge()); send(true)
        LiveState.add(bat().apply { peakVsImpactMs = 31.0; shot = BallEvent.Shot.PULL }); settle(3000); shot("lt-late"); s.destroy(); settle(3000); shot("lt-summary") }

    @Test @Config(qualifiers = "w192dp-h192dp-round-watch-xhdpi") fun smallWatch() {
        home(); shot("s-home"); val s = service("BAT").startCommand(0, 1); settle(); LiveState.add(bat().apply { shot = BallEvent.Shot.STRAIGHT_DRIVE; shotSure = .5; batSpeedKmh = 128.0 }); settle(3000); shot("s-live"); LiveState.setMode(CricketEngine.Mode.BOWL); LiveState.add(front()); settle(); shot("s-tag"); s.destroy(); settle(3000); shot("s-summary")
    }

    @Test fun recordingsWaitForThePhoneAndAreSentLast() {
        home(); phone.got.clear(); phone.inRange = false; repeat(3) { PhoneLink.raw(ctx, "r$it", "{\"id\":\"r$it\"}") }; runBlocking { PhoneLink.post(ctx, "/cc/event", "{\"id\":\"b\"}").join() }
        phone.inRange = true; runBlocking { PhoneLink.flush(ctx).join() }; assertEquals(listOf("/cc/event", "/cc/raw", "/cc/raw", "/cc/raw"), phone.got.map { it.first }); assertEquals(0, java.io.File(ctx.filesDir, "raw").list()!!.size)
    }

    @Test fun messagesKeepTheirOrderThroughADroppedConnection() {
        phone.inRange = false; val s = service("BAT").startCommand(0, 1); settle()
        repeat(5) { runBlocking { PhoneLink.post(ctx, "/cc/event", "{\"id\":\"b$it\"}").join() } }
        phone.inRange = true; phone.failAfter = phone.got.size + 3; runBlocking { PhoneLink.flush(ctx).join() }
        assertEquals("radio died after 3", 3, phone.got.size); phone.failAfter = Int.MAX_VALUE
        s.destroy(); runBlocking { PhoneLink.flush(ctx).join() }
        assertEquals(listOf("/cc/session/start", "/cc/event", "/cc/event", "/cc/event", "/cc/event", "/cc/event", "/cc/session/end"), phone.got.map { it.first })
        assertEquals(listOf("b0", "b1", "b2", "b3", "b4"), phone.got.filter { it.first == "/cc/event" }.map { Json.parse(it.second).str("id", "") })
        assertFalse("queue empty", java.io.File(ctx.filesDir, "outbox.txt").exists())
    }

    @Test fun startRefusedByAndroidAsksForATap() {
        val refusing = object : android.content.ContextWrapper(ctx) { override fun startForegroundService(i: Intent) = throw android.app.ForegroundServiceStartNotAllowedException("background") }
        PhoneListener.handle(refusing, "/cc/start", "BOWL") // used to crash the watch app
        val nm = ctx.getSystemService(NotificationManager::class.java); val n = nm.activeNotifications.single { it.id == 8 }
        val open = shadowOf(n.notification.contentIntent).savedIntent; assertEquals("BOWL", open.getStringExtra("start"))
        shadowOf(ctx.applicationContext as android.app.Application).clearStartedServices()
        ui.runOnUiThread { android.app.Instrumentation().callActivityOnNewIntent(ui.activity, open) }; assertEquals("BOWL", shadowOf(ctx.applicationContext as android.app.Application).nextStartedService?.getStringExtra("mode"))
        PhoneListener.handle(ctx, "/cc/stop", ""); assertTrue("asking is withdrawn on stop", nm.activeNotifications.none { it.id == 8 })
    }

    @Test fun secondStartKeepsTheSessionAndShowsTheNotificationAgain() {
        val s = service("BAT").startCommand(0, 1); settle(); val id = LiveState.state.value.sessionId; assertEquals("s1", id)
        shadowOf(s.get()).also { assertNotNull(it.lastForegroundNotification) }
        val r = s.get().onStartCommand(Intent().putExtra("mode", "BOWL").putExtra("sid", "other"), 0, 2)
        assertEquals(android.app.Service.START_REDELIVER_INTENT, r); assertEquals("s1", LiveState.state.value.sessionId); assertEquals(CricketEngine.Mode.BOWL, LiveState.state.value.mode)
        assertEquals(1, phone.got.count { it.first == "/cc/session/start" }); s.destroy(); settle()
        assertEquals(1, phone.got.count { it.first == "/cc/session/end" })
    }

    @Test fun damagedMessagesAreIgnored() {
        for (p in listOf("/cc/settings", "/cc/start", "/cc/label", "/cc/resetShots", "/cc/unknown")) for (b in listOf("", "{", "null", "{\"shot\":\"SCOOP\"}", "\u0000\u0001", "[1,2")) PhoneListener.handle(ctx, p, b)
        SessionService.stop(ctx)
    }

    @Test fun updatingTheWatch() {
        fun step() = Updater.state.value.step
        fun wait(what: String, ok: () -> Boolean) { val t = System.nanoTime(); while (!ok()) { if (System.nanoTime() - t > 20e9) fail("$what, at ${Updater.state.value}"); Thread.sleep(10); ShadowLooper.idleMainLooper() }; settle(900) }
        home(); PhoneListener.handle(ctx, "/cc/askVersion", ""); runBlocking { PhoneLink.flush(ctx).join() }; assertTrue(phone.got.any { it.first == "/cc/version" && it.second.contains("\"name\":\"${Updater.installed(ctx).second}\"") })
        Updater.network = { com.cricketcoach.core.Updates.Opener { it.openConnection() as java.net.HttpURLConnection } }
        // the phone asks, one tap opens the right screen
        store.offer(1, 99); PhoneListener.handle(ctx, "/cc/update", ""); val nm = ctx.getSystemService(NotificationManager::class.java); val open = shadowOf(nm.activeNotifications.single { it.id == 9 }.notification.contentIntent).savedIntent
        ui.runOnUiThread { android.app.Instrumentation().callActivityOnNewIntent(ui.activity, open) }; wait("found") { step() == UpdateState.Step.READY }; settle(3000); assertTrue(has("Version 9.0") && has("Update")); shot("upd-ready")
        // never in the middle of a session
        LiveState.start(CricketEngine.Mode.BAT, "s9"); Updater.go(ctx); assertEquals(0, store.appRequests); assertEquals("End your session first", Updater.state.value.problem); LiveState.stop(); settle(3000); if (has("Done")) { ui.onNodeWithText("Done").performClick(); settle() }
        if (!has("Bowl")) { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; settle(3000) }; shot("upd-home"); ui.onNodeWithContentDescription("More, update ready").performClick(); settle(); assertTrue(has("Update to 9.0")); shot("upd-more"); ui.onNodeWithText("Update to 9.0").performClick(); settle()
        // this watch hides Android's switch: carry on, the installer asks by itself
        store.slow = true; ui.onNodeWithText("Update").performClick(); wait("downloading") { Updater.state.value.percent in 30..60 }; assertTrue(has("Getting 9.0")); shot("upd-down"); store.slow = false; wait("installing") { step() == UpdateState.Step.INSTALLING }; shot("upd-inst")
        assertEquals(1, ctx.applicationContext.packageManager.packageInstaller.allSessions.size)
        // first start of the new version
        phone.got.clear(); UpdatedReceiver().onReceive(ctx, Intent(Intent.ACTION_MY_PACKAGE_REPLACED)); runBlocking { PhoneLink.flush(ctx).join() }; assertTrue(phone.got.any { it.first == "/cc/version" }); assertEquals("Cricket Coach updated", nm.activeNotifications.single { it.id == 9 }.notification.extras.getString("android.title"))
    }

    /** the phone sends the whole app, over a link that drops and lies */
    @Test fun thePhoneSendsAnUpdate() {
        val store = store; store.offer(1, 50); WatchUpdate.setUp(ctx); val pm = shadowOf(ctx.packageManager); val nm = ctx.getSystemService(NotificationManager::class.java); val pi = ctx.applicationContext.packageManager.packageInstaller
        android.content.ComponentName("com.android.settings", "S").let { pm.addActivityIfNotPresent(it); pm.addIntentFilterForActivity(it, android.content.IntentFilter(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply { addDataScheme("package"); addCategory(Intent.CATEGORY_DEFAULT) }) }
        fun upd() = phone.got.filter { it.first == "/cc/upd" }.map { it.second }
        fun heard(s: String) { val t = System.nanoTime(); while (upd().none { it.contains(s) }) { if (System.nanoTime() - t > 5e9) fail("never said $s: ${upd()}"); Thread.sleep(10) }; settle(700) }
        fun offer() { phone.got.clear(); PhoneListener.handle(ctx, "/cc/offer", store.list) }
        fun bring(path: String, b: ByteArray) { val (f, add) = WatchUpdate.incoming(ctx, path)!!; java.io.FileOutputStream(f, add).use { it.write(b) }; WatchUpdate.arrived(ctx, path) }
        home(); pm.setCanRequestPackageInstalls(false); PhoneListener.handle(ctx, "/cc/offer", "junk"); PhoneListener.handle(ctx, "/cc/offer", "{\"watchCode\":50}"); assertNull("nothing was offered yet", WatchUpdate.incoming(ctx, "/cc/app/50/0"))
        // in a session: not now
        LiveState.start(CricketEngine.Mode.BAT, "s9"); offer(); heard("BUSY"); LiveState.stop(); settle(3000)
        // first time: one OK on the watch, straight to the switch
        offer(); heard("ALLOW"); val n = nm.activeNotifications.single { it.id == 9 }.notification; assertEquals("Allow updates", n.extras.getString("android.title")); val app = shadowOf(ctx.applicationContext as android.app.Application); while (app.nextStartedActivity != null) { }
        ui.runOnUiThread { android.app.Instrumentation().callActivityOnNewIntent(ui.activity, shadowOf(n.contentIntent).savedIntent) }; settle(3000); assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app.nextStartedActivity.action); shot("wup-allow")
        WatchUpdate.resumed(ctx); assertTrue("still off", upd().none { it.contains("SEND") }); pm.setCanRequestPackageInstalls(true); Updater.forgetState() /* Android closed the app when it was switched on */; WatchUpdate.resumed(ctx); heard("\"step\":\"SEND\",\"have\":0"); assertEquals("not from the internet", 0, store.appRequests)
        // half arrives, then the rest. The end is reported twice
        val a = store.app; bring("/cc/app/50/0", a.copyOf(100_000)); WatchUpdate.arrived(ctx, "/cc/app/50/0"); heard("\"step\":\"CUT\",\"have\":100000"); assertEquals(1, upd().count { it.contains("CUT") }); assertTrue(pi.allSessions.isEmpty())
        assertNull("a gap is refused", WatchUpdate.incoming(ctx, "/cc/app/50/150000")); heard("\"have\":0"); bring("/cc/app/50/0", a.copyOf(100_000)); bring("/cc/app/50/100000", a.copyOfRange(100_000, a.size)); heard("INSTALLING"); assertEquals(1, pi.allSessions.size); shot("wup-inst")
        // the watch has to ask after all, and the app is not on screen
        WatchUpdate.onScreen = false; nm.cancelAll(); com.cricketcoach.update.InstallReceiver().onReceive(ctx, Intent().putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, Intent("ask.me"))); heard("CONFIRM"); assertEquals("Update Cricket Coach", nm.activeNotifications.single { it.id == 9 }.notification.extras.getString("android.title"))
        com.cricketcoach.update.InstallReceiver().onReceive(ctx, Intent().putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED)); heard("Cancelled on the watch")
        // offered again: it's here already
        offer(); heard("INSTALLING"); assertTrue(upd().none { it.contains("SEND") })
        // damaged on the way, other versions, stopped by hand
        java.io.File(ctx.cacheDir, "update").deleteRecursively(); offer(); heard("SEND"); bring("/cc/app/50/0", a.copyOf().also { it[9]++ }); heard("damaged on the way"); assertTrue(upd().none { it.contains("INSTALLING") })
        for (bad in listOf("/cc/app/51/0", "/cc/app/50", "/cc/app/x/0", "/cc/app/50/-5", "/other")) assertNull(bad, WatchUpdate.incoming(ctx, bad))
        offer(); heard("SEND"); val part = WatchUpdate.incoming(ctx, "/cc/app/50/0")!!.first; part.writeBytes(a.copyOf(150_000)); heard("\"percent\":50"); if (has("Getting 9.0")) shot("wup-down"); WatchUpdate.stop(ctx); part.writeBytes(a); WatchUpdate.arrived(ctx, "/cc/app/50/0"); heard("Stopped on the watch"); assertTrue("stopped is stopped", upd().none { it.contains("INSTALLING") })
        // an older version is never taken
        store.offer(1, 1); offer(); if (Updater.installed(ctx).first > 1) heard("newer version")
    }

    @Test fun iconFollowsThePhone() {
        fun on() = AppIcon.entries.filter { it.isOn(ctx) }
        assertEquals(listOf(AppIcon.ONTIME), on())
        PhoneListener.handle(ctx, "/cc/settings", "{\"icon\":\"GOLD\"}"); assertEquals(listOf(AppIcon.GOLD), on())
        PhoneListener.handle(ctx, "/cc/settings", "{\"icon\":\"NOPE\"}"); PhoneListener.handle(ctx, "/cc/settings", "{}"); assertEquals(listOf(AppIcon.GOLD), on())
        val pm = ctx.packageManager; assertEquals(1, pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName), 0).size)
        PhoneListener.handle(ctx, "/cc/settings", "{\"icon\":\"ONTIME\"}"); assertEquals(listOf(AppIcon.ONTIME), on())
    }

    @Test fun correctionsReachTheWatchAndResetClearsThem() {
        val m = { Settings.config(ctx).shotModel.classify(-0.05, 25.0) }
        assertEquals(BallEvent.Shot.STRAIGHT_DRIVE, m()); PhoneListener.handle(ctx, "/cc/label", "{\"shot\":\"COVER_DRIVE\",\"plane\":-0.05,\"speed\":25}"); assertEquals(BallEvent.Shot.COVER_DRIVE, m())
        PhoneListener.handle(ctx, "/cc/resetShots", ""); assertEquals(BallEvent.Shot.STRAIGHT_DRIVE, m())
    }

    @Test fun missToggleTellsThePhone() { runBlocking { Settings.setCountMisses(ctx, false); PhoneLink.flush(ctx).join() }; assertTrue(phone.got.any { it.first == "/cc/profile" && it.second.contains("\"countMisses\":false") }) }
}
