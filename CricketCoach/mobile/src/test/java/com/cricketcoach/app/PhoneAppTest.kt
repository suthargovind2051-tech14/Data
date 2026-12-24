package com.cricketcoach.app

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.data.*
import com.cricketcoach.core.BallEvent
import com.cricketcoach.update.*
import com.google.android.gms.wearable.MessageEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** The real phone app (screens, database, settings, watch messages) on a simulated Android phone. */
abstract class PhoneBase {
    protected val store = FakeStore("phone").apply { offer(1, 1) } // before the app opens: tests never touch the internet
    @org.junit.After fun closeStore() = store.close()
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    protected val repo get() = (ui.activity.application as CricketApp).repo
    protected val prefs get() = Prefs(ui.activity)
    protected fun settle(ms: Long = 1800) { repeat(18) { Thread.sleep(12); ui.mainClock.advanceTimeBy(ms / 18); ShadowLooper.idleMainLooper() } }
    protected fun shot(name: String) { val v = ui.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); java.io.File(System.getProperty("java.io.tmpdir"), "cc-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    protected fun has(t: String) = ui.onAllNodesWithText(t, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
    protected fun tab(t: String) { ui.onAllNodesWithText(t).onLast().performClick(); settle() }
    /** opens the newest ball in the list whose spoken words contain [w] */
    protected fun ball(w: String = "Ball ") { if (w == "km/h") ui.onAllNodesWithText("Batting ", substring = true).let { if (it.fetchSemanticsNodes().isNotEmpty()) { it.onFirst().performClick(); settle() } }
        ui.onAllNodes(hasContentDescription(w, substring = true)).onFirst().performClick(); settle() }
    protected fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    protected fun watch(path: String, body: String) { val l = Robolectric.buildService(WatchListener::class.java).create().get(); l.onMessageReceived(object : MessageEvent { override fun getPath() = path; override fun getData() = body.toByteArray(); override fun getRequestId() = 1; override fun getSourceNodeId() = "w" }) }
    protected val now get() = System.currentTimeMillis()
    protected fun bat(i: Int, sid: String = "s1", contact: Boolean = true) = BallEvent().apply { id = "$sid-bat$i"; sessionId = sid; timeMs = now - 60_000 + i * 1000; kind = BallEvent.Kind.BAT; shot = BallEvent.Shot.entries[i % 6]; this.contact = contact; batSpeedKmh = 80.0 + i; timingScore = 70 + i % 25; power = 60; peakVsImpactMs = if (contact) (i * 37 % 90) - 45.0 else Double.NaN; swingPlane = .1; peakOmega = 22.0; sampleHz = 100.0; shotSure = .9; autoShot = shot; curveFromMs = -300; curve = List(50) { 20 + it * 4 }.joinToString(",") }
    protected fun front(i: Int, sid: String = "s1") = BallEvent().apply { id = "$sid-bowl$i"; sessionId = sid; timeMs = now - 60_000 + i * 1000; kind = BallEvent.Kind.BOWL; frontArm = true; runUpSpm = 168.0 + i % 6; peakOmega = 12.0; sampleHz = 100.0; usualPct = if (i % 13 < 4) Double.NaN else (i % 5 - 2) * 2.0; curveFromMs = -500; curve = List(80) { 20 + (90 * kotlin.math.exp(-(it - 50) * (it - 50) / 90.0)).toInt() }.joinToString(",") }
    protected suspend fun shown() = repo.latest.first()
    protected fun start(id: String, at: Long = now - 60_000) = watch("/cc/session/start", "{\"sessionId\":\"$id\",\"mode\":\"BAT\",\"startMs\":$at}")
    protected fun end(id: String) = watch("/cc/session/end", "{\"sessionId\":\"$id\",\"endMs\":$now}")

    @Before fun setup() { ui.mainClock.autoAdvance = false; val act = ui.activity; kotlin.concurrent.thread { AppDb.get(act).clearAllTables() }.join(); runBlocking { prefs.forgetWatch(); prefs.update { Profile(onboarded = true, rightHanded = false, rightArm = false, leftWrist = false) } }; settle() }

    /** scrolls the page itself; the test library's own performScrollTo never returns with a stopped clock */
    protected fun scrollTo(t: String) {
        val page = ui.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onLast()
        repeat(3) { val y = ui.onAllNodesWithText(t, substring = true).onFirst().fetchSemanticsNode().layoutInfo.coordinates.localToRootY()
            if (kotlin.math.abs(y - 200) > 40) { page.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, y - 200) }; settle(700) } }
    }
    private fun androidx.compose.ui.layout.LayoutCoordinates.localToRootY() = localToRoot(androidx.compose.ui.geometry.Offset.Zero).y
    protected fun tap(t: String) { scrollTo(t); ui.onAllNodesWithText(t, substring = true).onFirst().performClick(); settle(900) }
    protected fun BallEvent.copyOf() = BallEvent.fromJson(toJson())
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi")
class PhoneTourTest : PhoneBase() {
    @Test fun sampleTourInBothLooks() {
        settle(); tap("Look around with a sample"); settle()
        for (light in listOf(false, true)) { tab("You"); tap(if (light) "Best in full sun" else "Easy on the eyes"); settle(); runBlocking { assertEquals(light, prefs.profile.first().light) }; val x = if (light) "l" else "d"; tab("Today")
            assertTrue(has("Sample session, not your data")); assertTrue("the late pulls are found", has("Your pulls are late")); shot("$x-today1"); scrollTo("Work on this"); shot("$x-today1b"); scrollTo("to check"); shot("$x-today1c"); scrollTo("What you played"); shot("$x-today2b"); scrollTo("Timing by shot"); shot("$x-today2"); scrollTo("Bat speed"); shot("$x-today3"); scrollTo("Play again"); shot("$x-today4")
            scrollTo("Batting"); tap("Bowling"); shot("$x-bowl1"); scrollTo("See every ball"); shot("$x-bowl2"); tab("Balls"); shot("$x-list1"); assertTrue(has("Today, sample")); ui.onNodeWithText("Bowling 20").performClick(); settle(); shot("$x-list2"); ui.onNodeWithText("Running 8").performClick(); settle(); shot("$x-list3"); ui.onNodeWithText("Batting 39").performClick(); settle(); shot("$x-list4"); ball("km/h"); shot("$x-balls1"); scrollTo("Your swing"); shot("$x-balls2"); scrollTo("Not a ball"); shot("$x-balls3")
            tab("Progress"); shot("$x-prog1"); scrollTo("Personal bests"); shot("$x-prog2"); tab("You"); shot("$x-you1"); scrollTo("Make it more accurate"); shot("$x-you2"); scrollTo("App icon"); shot("$x-you3") }
        tab("Today"); tap("Remove"); settle(); assertTrue(has("Ready to play?"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi")
class PhoneFlowTest : PhoneBase() {
    @Test fun everyScreenWithFrontArmBowling() {
        settle(); assertTrue(has("Ready to play?") && has("Teach my shots")); shot("empty")
        start("s1"); settle(); assertTrue("live, no balls yet", has("You're live") && has("First ball")); shot("live-empty")
        repeat(14) { watch("/cc/event", bat(it, contact = it % 5 != 4).toJson()) }; repeat(13) { watch("/cc/event", front(20 + it).toJson()) }; settle(); shot("today-bat")
        assertTrue(has("Live, stop") && has("on time")); tap("Bowling"); shot("today-bowl"); assertTrue(has("2.1") && has("overs bowled") && has("run-up steps")); assertFalse("no made-up pace", has("km/h")); assertTrue(has("can't measure pace"))
        tab("Balls"); shot("list-all"); assertTrue(has("Batting 14") && has("Bowling 13") && has("steps/min") && has("Learning your usual")); ball("km/h"); shot("balls-bat"); assertTrue(has("Your swing") && has("Got it wrong?")); tap("Bowling"); shot("balls-bowl"); assertFalse(has("km/h")); assertTrue(has("Your arm") && has("Ball 2.1")); tap("All balls"); assertTrue(has("Every ball") && !has("Your arm"))
        tab("Progress"); shot("progress"); assertTrue(has("Building your baseline"))
        tab("You"); shot("you"); assertTrue(has("How far to trust")); assertFalse("no speed gun box on the front arm", has("Match a speed gun")); scrollTo("Your height"); shot("you2")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertFalse("back goes to Today, not out", ui.activity.isFinishing); assertTrue(has("Live, stop"))
    }

    @Test fun changingTheAppIcon() {
        fun onHome() = AppIcon.entries.filter { it.isOn(ui.activity) }
        assertEquals(listOf(AppIcon.ONTIME), onHome()); tab("You"); scrollTo("App icon"); shot("you-icon"); tap("Gold"); assertEquals("exactly one icon", listOf(AppIcon.GOLD), onHome())
        val pm = ui.activity.packageManager; val found = pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(ui.activity.packageName), 0)
        assertEquals("the home screen finds the app once", listOf("com.cricketcoach.app.IconGold"), found.map { it.activityInfo.name }); assertNotNull(found[0].loadIcon(pm))
        tap("Swing"); assertEquals(listOf(AppIcon.SWING), onHome()); tap("On time"); assertEquals(listOf(AppIcon.ONTIME), onHome())
        // someone who picked Swing in 6.1 gets the new default next to it: only their pick may stay
        pm.setComponentEnabledSetting(android.content.ComponentName(ui.activity, "com.cricketcoach.app.IconSwing"), 1, 1); pm.setComponentEnabledSetting(android.content.ComponentName(ui.activity, "com.cricketcoach.app.IconOnTime"), 0, 1); assertEquals(2, onHome().size); AppIcon.tidy(ui.activity); assertEquals(listOf(AppIcon.SWING), onHome()); assertFalse(ui.activity.isFinishing)
    }

    @Test fun askingFixingAndRemoving() = runBlocking<Unit> {
        start("s1"); val odd = bat(1).apply { shot = BallEvent.Shot.CUT; autoShot = shot; shotSure = .5 }; watch("/cc/event", bat(0).toJson()); watch("/cc/event", odd.toJson()); settle()
        assertTrue(has("1 ball to check") && has("Was this a cut?")); assertTrue("not counted as a cut until you say so", Analytics(shown().second).shots.none { it.shot == BallEvent.Shot.CUT })
        tap("Yes, cut"); settle(); assertFalse(has("to check")); assertTrue(shown().second[1].verified); assertEquals(1 to 1, Analytics(shown().second).let { it.checkedRight to it.checked.size })
        tab("Balls"); assertTrue(has("Batting 2").not() && has("Cut")); ball("Ball 2,"); tap("Not a ball"); settle(); assertTrue(has("Removed.")); assertEquals(1, Analytics(shown().second).bat.size); tap("Undo"); settle(); assertEquals(2, Analytics(shown().second).bat.size)
        // corrections made on the watch reach the phone too, and don't wipe the length or each other
        val f = front(3); watch("/cc/event", f.toJson()); watch("/cc/update", f.copyOf().apply { length = BallEvent.Length.GOOD }.toJson()); watch("/cc/update", f.copyOf().apply { removed = true }.toJson())
        val got = shown().second.first { it.id == f.id }; assertEquals(BallEvent.Length.GOOD, got.length); assertTrue(got.removed)
        watch("/cc/update", odd.copyOf().apply { shot = BallEvent.Shot.PULL; verified = true }.toJson()); assertEquals(BallEvent.Shot.PULL, shown().second.first { it.id == odd.id }.shot)
    }

    @Test fun recordingsStayAndCanBeShared() = runBlocking<Unit> {
        Recordings.clear(ui.activity); watch("/cc/raw", "{\"id\":\"s1-1\",\"label\":\"\",\"hz\":100,\"data\":\"AAAA\"}"); watch("/cc/raw", "{\"id\":\"../../x\",\"data\":\"\"}"); watch("/cc/raw", "nonsense")
        assertTrue(Recordings.dir(ui.activity).listFiles()!!.all { it.parentFile == Recordings.dir(ui.activity) }); assertEquals(2, Recordings.count(ui.activity))
        repo.loadSample(); start("s1"); watch("/cc/event", bat(1).toJson()); val z = java.util.zip.ZipFile(Recordings.zip(ui.activity, repo.allReal())); assertEquals("only real balls", 1, z.getInputStream(z.getEntry("balls.jsonl")).reader().readLines().size); assertNotNull(z.getEntry("raw/s1-1.json"))
        assertNotNull(Recordings.shareIntent(ui.activity, java.io.File(ui.activity.cacheDir, "share/cricket-coach-recordings.zip")))
        repo.clearSample(); settle(); tab("You"); assertTrue(has("2 raw recordings")); scrollTo("Delete all"); shot("you-rec")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi")
class PhoneUpdateTest : PhoneBase() {
    private val step get() = Updater.state.value.step
    private fun wait(what: String, ok: () -> Boolean) { val t = System.nanoTime(); while (!ok()) { if (System.nanoTime() - t > 8e9) fail("$what, at ${Updater.state.value}"); Thread.sleep(10); ShadowLooper.idleMainLooper() }; settle(700) }
    private fun started() = org.robolectric.Shadows.shadowOf(ui.activity.application).nextStartedActivity
    private fun answer(status: Int, ask: android.content.Intent? = null) { InstallReceiver().onReceive(ui.activity, android.content.Intent().putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, status).putExtra(android.content.Intent.EXTRA_INTENT, ask)); settle(700) }
    private fun allow(v: Boolean) = org.robolectric.Shadows.shadowOf(ui.activity.packageManager).setCanRequestPackageInstalls(v)
    private fun look() { Updater.check(ui.activity); wait("checked") { step != UpdateState.Step.CHECKING } }

    @Test fun fromNewsToInstalled() {
        org.robolectric.Shadows.shadowOf(ui.activity.packageManager).addActivityIfNotPresent(android.content.ComponentName("com.android.settings", "S")); org.robolectric.Shadows.shadowOf(ui.activity.packageManager).addIntentFilterForActivity(android.content.ComponentName("com.android.settings", "S"), android.content.IntentFilter(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply { addDataScheme("package"); addCategory(android.content.Intent.CATEGORY_DEFAULT) })
        store.offer(99, 99); look(); assertTrue(has("Version 9.0 is ready") && has("Clearer replay")); shot("upd-ready"); while (started() != null) { }
        // Android's switch is off: explain, open it, and carry on by itself afterwards. Nothing is downloaded before
        allow(false); tap("Update,"); assertEquals(UpdateState.Step.ALLOW, step); assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, started().action); assertEquals(0, store.appRequests); assertTrue(has("Android needs your OK")); shot("upd-allow")
        Updater.resumed(ui.activity); assertEquals("still off: keeps waiting", UpdateState.Step.ALLOW, step)
        val pi = ui.activity.application.packageManager.packageInstaller // before the app uses it: the simulator can make two at once
        store.slow = true; allow(true); Updater.resumed(ui.activity); wait("downloading") { step == UpdateState.Step.DOWNLOADING && Updater.state.value.percent in 30..60 }; shot("upd-down"); assertTrue(has("Getting version 9.0") && has("Stop")); store.slow = false
        wait("handed to Android") { step == UpdateState.Step.INSTALLING || pi.allSessions.isNotEmpty() }
        wait("one session") { pi.allSessions.size == 1 }; assertEquals(ui.activity.packageName, pi.allSessions[0].appPackageName)
        assertArrayEquals("Android gets exactly the promised file", store.app, java.io.File(ui.activity.cacheDir, "update/app-99.apk").readBytes())
        val q = android.content.Intent("android.content.pm.action.CONFIRM_INSTALL"); answer(android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION, q); assertEquals(UpdateState.Step.CONFIRM, step); assertEquals(q.action, started().action); assertTrue(has("Tap Update when Android asks")); shot("upd-confirm")
        tap("Show it again"); assertEquals(q.action, started().action)
        answer(android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED); assertEquals("said no: still on offer", UpdateState.Step.READY, step); val n = store.appRequests
        tap("Update,"); wait("again") { step == UpdateState.Step.INSTALLING }; assertEquals("not downloaded twice", n, store.appRequests)
        answer(android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT); assertTrue(has("Install this version by hand"))
    }

    @Test fun nothingNewOfflineAndDamaged() {
        tab("You"); scrollTo("Check for updates"); look(); assertTrue(has("This is the newest version")); assertFalse(has("is ready"))
        store.online = false; look(); assertTrue(has("Couldn't check")); store.online = true; store.list = "<html>Sign in to Wi-Fi</html>"; look(); assertTrue(has("Couldn't check"))
        store.offer(99, 1); store.served = store.app.copyOf().also { it[5]++ }; look(); allow(true); tap("Update,"); wait("refused") { step == UpdateState.Step.READY && Updater.state.value.problem != null }; assertTrue(has("The download was damaged")); assertTrue("never offered to Android", ui.activity.application.packageManager.packageInstaller.allSessions.isEmpty())
        // known from last time, even with no internet
        Updater.forget(); store.online = false; Updater.checkQuietly(ui.activity); settle(); assertEquals(UpdateState.Step.READY, step); assertNull(Updater.state.value.problem)
    }

    private class FakeRadio : WatchUpdater.Radio {
        @Volatile var there = true; val said = java.util.Collections.synchronizedList(ArrayList<Pair<String, String>>()); val sent = java.util.Collections.synchronizedList(ArrayList<Pair<String, Long>>()); @Volatile var hung = 0
        override suspend fun nodes() = if (there) listOf("w") else emptyList()
        override suspend fun say(node: String, path: String, body: String) { said.add(path to body) }
        override suspend fun file(node: String, path: String, f: java.io.File, from: Long) { check(f.length() == 300_000L); sent.add(path to from) }
        override fun hangUp() { hung++ }
    }
    /** the whole watch update from the phone, with drops, refusals and a restart in the middle */
    @Test fun updatingTheWatchFromHere() {
        val r = FakeRadio(); WatchUpdater.radio = { r }; WatchUpdater.forget(ui.activity); WatchUpdater.patience = 1000
        fun w() = WatchUpdater.state.value
        fun says(step: String, more: String = "", code: Int = 50) { watch("/cc/upd", "{\"code\":$code,\"step\":\"$step\"$more}"); settle(700) }
        fun offer() { WatchUpdater.go(ui.activity, 11); wait("offered, ${w()}") { w().step == WatchUp.Step.ASKING && r.said.isNotEmpty() } }
        val (code, _) = Updater.installed(ui.activity); store.offer(code, 50); look(); watch("/cc/version", "{\"code\":11,\"name\":\"6.4\"}"); settle()
        assertTrue("on Today too", has("Watch: version 9.0 is ready")); shot("wup-today"); tab("You"); scrollTo("Updates")
        r.there = false; tap("Update the watch"); wait("no watch") { w().problem != null }; assertTrue(has("Watch not connected")); r.there = true
        tap("Try again"); wait("offered") { w().step == WatchUp.Step.ASKING && r.said.isNotEmpty() }; assertEquals("/cc/offer" to store.list, r.said[0])
        says("SEND", code = 49); assertEquals("another version is ignored", WatchUp.Step.ASKING, w().step); says("junk"); watch("/cc/upd", "x")
        says("ALLOW"); assertTrue(has("Your watch needs your OK, just once")); shot("wup-allow")
        says("SEND", ",\"have\":0"); wait("sent") { r.sent.size == 1 }; assertEquals("/cc/app/50/0" to 0L, r.sent[0]); says("SEND", ",\"have\":0"); assertEquals("asked twice, sent once", 1, r.sent.size)
        says("PART", ",\"percent\":42"); assertTrue(has("Sending to your watch") && has("42%")); scrollTo("Sending to your watch"); shot("wup-send")
        says("CUT", ",\"have\":126000"); wait("carries on") { r.sent.size == 2 }; assertEquals("/cc/app/50/126000" to 126000L, r.sent[1])
        says("INSTALLING"); assertTrue(has("Installing on your watch")); says("CONFIRM"); assertTrue(has("Your watch is asking"))
        watch("/cc/version", "{\"code\":11,\"name\":\"6.4\",\"fresh\":true}"); assertEquals("still the old one", WatchUp.Step.CONFIRM, w().step)
        watch("/cc/version", "{\"code\":50,\"name\":\"9.0\",\"fresh\":true}"); settle(); assertTrue(has("Your watch has version 9.0")); scrollTo("Your watch has"); shot("wup-done"); tap("OK"); assertFalse(has("Your watch has version")); assertTrue(has("Send to the watch again"))
        // refusals and silence
        r.said.clear(); offer(); says("BUSY"); assertTrue(has("End the session on your watch first")); r.said.clear(); offer(); says("FAIL", ",\"why\":\"Cancelled on the watch\""); assertTrue(has("Cancelled on the watch"))
        r.said.clear(); WatchUpdater.patience = 20; WatchUpdater.go(ui.activity, 11); wait("silence") { w().problem?.contains("didn't answer") == true }; WatchUpdater.patience = 1000
        r.said.clear(); offer(); val n = r.sent.size; repeat(6) { says("CUT", ",\"have\":0") }; assertTrue("gives up in the end", has("Lost the watch")); assertEquals(n + 5, r.sent.size)
        // stopped: a late answer does nothing. Closed by Android while waiting for the OK: the answer still counts
        r.said.clear(); offer(); WatchUpdater.stop(ui.activity); val m = r.sent.size; says("SEND"); assertEquals(m, r.sent.size); assertEquals(WatchUp.Step.NONE, w().step)
        r.said.clear(); offer(); says("ALLOW"); WatchUpdater.lostMemory(); says("SEND", ",\"have\":0"); wait("still sends") { r.sent.size == m + 1 }; WatchUpdater.forget(ui.activity)
    }

    @Test fun theWatchIsLookedAfterToo() {
        val (code, name) = Updater.installed(ui.activity); store.offer(code, 50); look(); tab("You"); scrollTo("Updates"); assertTrue("never heard from the watch", has("Open the app on your watch once")); assertFalse(has("Update the watch"))
        watch("/cc/version", "{\"code\":10,\"name\":\"$name\"}"); watch("/cc/version", "{\"code\":-1}"); watch("/cc/version", "junk"); settle(); scrollTo("Updates"); assertTrue(has("Version 9.0 is ready") && has("Update the watch")); shot("upd-you"); tap("Update the watch"); settle()
        watch("/cc/version", "{\"code\":50,\"name\":\"9.0\"}"); settle(); assertFalse(has("Update the watch"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi")
class PhoneDataTest : PhoneBase() {
    @Test fun idleAppLeavesTheDatabaseAlone() { runBlocking { repo.loadSample() }; settle(); val before = repo.historyLoads; settle(3000); assertEquals(before, repo.historyLoads) }


    @Test fun insightsAreNotInvented() {
        val r = java.util.Random(5); fun ball(i: Int, sh: BallEvent.Shot, off: Double, sd: Double) = bat(i).apply { shot = sh; autoShot = sh; peakVsImpactMs = off + r.nextGaussian() * sd }
        var found = 0; var made = 0; val n = 1000
        repeat(n) { if (Analytics(List(12) { ball(it, BallEvent.Shot.PULL, 28.0, 14.0) }).insights.any { it.title == "Your pulls are late" }) found++
            if (Analytics(List(40) { ball(it, BallEvent.Shot.entries[it % 5], 0.0, 18.0) }).insights.any { it.tone == com.cricketcoach.app.analytics.Insight.Tone.FIX }) made++ }
        println("INSIGHTS found a real habit $found/$n, invented one $made/$n"); assertTrue("$found", found > n * .9); assertTrue("$made", made < n * .05)
        var luck = 0; repeat(n) { val a = List(25) { r.nextDouble() < .6 }.count { it }; val b = List(25) { r.nextDouble() < .6 }.count { it }; if (Analytics.change(a, 25, b, 25) != com.cricketcoach.app.analytics.Change.SAME) luck++ }; println("PROGRESS called luck a change $luck/$n"); assertTrue("$luck", luck < n * .08)
        assertTrue("too few to say anything", Analytics(List(4) { ball(it, BallEvent.Shot.PULL, 40.0, 1.0) }).insights.isEmpty())
    }

    @Test fun lateAndRepeatedMessages() = runBlocking {
        end("s1"); start("s1"); watch("/cc/event", bat(1).toJson()); var (s, b) = shown()
        assertTrue("start after end must not reopen the session", s!!.endMs > 0); assertEquals(1, b.size)
        val f = front(2); watch("/cc/event", f.toJson()); f.length = BallEvent.Length.GOOD; watch("/cc/update", f.toJson()); f.length = null; watch("/cc/event", f.toJson())
        assertEquals("a repeat must not wipe the tag", BallEvent.Length.GOOD, shown().second.last().length)
        watch("/cc/update", front(3).apply { length = BallEvent.Length.SHORT }.toJson()); b = shown().second; assertEquals("tag before its ball", 3, b.size)
    }

    @Test fun damagedMessagesAreIgnored() = runBlocking {
        for (p in listOf("/cc/event", "/cc/update", "/cc/session/start", "/cc/session/end", "/cc/profile", "/x")) for (m in listOf("", "{", "null", "[1", "\u0000", "{\"id\":5}")) watch(p, m)
        watch("/cc/event", bat(1).toJson().replace("CUT", "SCOOP").replace("COVER_DRIVE", "SCOOP")); settle(); assertFalse(ui.activity.isFinishing)
    }

    @Test fun emptySessionDoesNotHideTheLastOne() = runBlocking {
        start("s1"); repeat(3) { watch("/cc/event", bat(it).toJson()) }; end("s1"); start("s2", now - 5000); assertEquals("just started: show it", "s2", shown().first!!.id)
        end("s2"); assertEquals("ended with nothing in it", "s1", shown().first!!.id)
        assertFalse("a dead watch isn't live forever", Repo.isLive(SessionRow("x", now - 3 * 3_600_000L), now - 2 * 3_600_000L, now))
    }

    @Test fun sampleNeverMixesWithRealBalls() = runBlocking {
        start("s1"); repeat(4) { watch("/cc/event", bat(it).toJson()) }; end("s1"); repo.loadSample()
        assertEquals("sample is what shows", true, shown().first!!.sample)
        assertEquals(4, repo.history(false).first().size); assertTrue(repo.history(true).first().none { it.sessionId == "s1" }); assertEquals(listOf("s1"), repo.sessions(false).first().map { it.session.id }); assertEquals(6, repo.sessions(true).first().size)
        repo.loadSample(lefty = true); assertTrue("a left-hander's off side is on the left", shown().second.filter { it.shot == BallEvent.Shot.CUT }.all { it.directionDeg < 0 })
        repo.clearSample(); assertEquals("s1", shown().first!!.id); assertEquals(4, shown().second.size)
    }

    @Test fun correctingAShotMovesItsDirection() = runBlocking {
        start("s1"); val e = bat(0).apply { shot = BallEvent.Shot.CUT; directionDeg = -95.0; timingScore = 90; batSpeedKmh = 100.0 }; watch("/cc/event", e.toJson())
        val onScreen = shown().second[0]; repo.relabel(onScreen, BallEvent.Shot.PULL, true); val now = shown().second[0]
        assertEquals(BallEvent.Shot.PULL, now.shot); assertTrue("left-hander's pull goes to the off side of a right-hander: ${now.directionDeg}", now.directionDeg > 60); assertEquals("screen copy untouched", BallEvent.Shot.CUT, onScreen.shot)
    }

    @Test fun quickSettingChangesDontUndoEachOther() = runBlocking {
        val p = prefs; (1..10).map { kotlin.concurrent.thread { runBlocking { p.update { it.copy(heightM = it.heightM + 0.01) } } } }.forEach { it.join() }
        val h = prefs.profile.first().heightM; assertEquals(1.75 + 0.10, h, 0.0001)
    }

    @Test fun calibrationRefusesNonsense() = runBlocking {
        assertFalse(prefs.calibratePace(0.0, 90.0)); assertFalse(prefs.calibratePace(100.0, 0.0)); assertTrue(prefs.calibratePace(100.0, 90.0))
        assertEquals(1.42 * 100 / 90, prefs.profile.first().paceFactor, 0.001)
    }

    @Test fun correctionsWaitForTheWatch() = runBlocking { assertFalse("no watch here", prefs.sendLabel("PULL", .5, 22.0)); assertFalse(prefs.flushOutbox()) }

    @Test fun oddSessionsDontBreakTheNumbers() {
        val sets = listOf(emptyList(), listOf(bat(0, contact = false)), listOf(bat(5).apply { shot = BallEvent.Shot.DEFENCE }), listOf(front(1)), List(80) { front(it) }, List(80) { bat(it, contact = it % 2 == 0) }, List(9) { bat(it).apply { shot = null; peakVsImpactMs = Double.NaN } })
        for (l in sets) { val a = Analytics(l); listOf(a.avgBatKmh, a.avgPace, a.topPace, a.avgRunUp).forEach { assertTrue("$it", it.isFinite()) }; assertTrue(a.onTime + a.early + a.late + a.missed + a.noTiming == a.bat.size); a.insights.size
            runBlocking { repo.clearSample(); l.forEach { repo.addBall(it) } }; settle(400); tab("Balls"); tab("Progress"); tab("You"); tab("Today") }
    }

    @Test fun replayDataIsAlwaysValid() {
        val out = org.json.JSONArray()
        val balls = ArrayList<BallEvent>()
        for (sh in BallEvent.Shot.entries + null) for (hit in listOf(true, false)) balls += bat(3, contact = hit).apply { shot = sh; directionDeg = if (hit) -55.0 else Double.NaN; projectedDistanceM = 40.0 }
        for (len in BallEvent.Length.entries + null) { balls += front(4).apply { length = len }; balls += front(5).apply { length = len; frontArm = false; paceKmh = 96.4; armSpeedMs = 17.2; releaseHeightM = 2.02 } }
        balls += bat(9).apply { batSpeedKmh = 210.0; peakVsImpactMs = Double.NaN }; balls += front(6).apply { runUpSpm = 0.0 }
        java.util.Locale.setDefault(java.util.Locale.GERMANY) // decimal commas must not leak into the data
        for (e in balls) for (light in listOf(true, false)) for (lefty in listOf(true, false)) { val t = com.cricketcoach.app.ui.screens.replayConfig(e, 7, light, lefty); val o = org.json.JSONObject(t); assertFalse(t, t.contains("NaN") || t.contains("%%")); assertTrue(o.has("item")); if (!light && lefty) out.put(o) }
        java.util.Locale.setDefault(java.util.Locale.US)
        java.io.File(System.getProperty("java.io.tmpdir"), "cc-configs.json").writeText(out.toString())
    }
}

