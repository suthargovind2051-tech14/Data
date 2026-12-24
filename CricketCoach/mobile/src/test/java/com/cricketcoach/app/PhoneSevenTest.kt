package com.cricketcoach.app

import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.compose.ui.test.*
import com.cricketcoach.app.analytics.*
import com.cricketcoach.app.backup.*
import com.cricketcoach.app.data.*
import com.cricketcoach.app.share.ShareCard
import com.cricketcoach.app.ui.screens.*
import com.cricketcoach.app.ui.theme.Dark
import com.cricketcoach.app.video.*
import com.cricketcoach.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

/** what 7.0 brought: real swings, running, ball video, share card, backup */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi")
class PhoneSevenTest : PhoneBase() {
    private fun run(i: Int, sid: String = "s1", ball: String = "", gps: Boolean = true, m: Double = 17.6) = Run().apply { id = "r$i"; sessionId = sid; timeMs = now - 50_000 + i * 1000; durationMs = (m / 15.8 * 3600).toLong(); steps = 13; distanceM = m; avgKmh = 15.8; topKmh = 19.0 + i; ballId = ball; this.gps = gps; turns = i % 2 }
    private fun act() = ui.activity
    private fun plainBox() { Backup.box = object : Backup.Box { override fun seal(plain: String) = plain.reversed(); override fun open(sealed: String) = sealed.reversed() } }

    @Test fun oldDataSurvivesTheNewDatabase() {
        val f = act().getDatabasePath("old.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d -> // exactly what 6.4 made
            d.execSQL("CREATE TABLE `balls` (`id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `kind` TEXT NOT NULL, `timeMs` INTEGER NOT NULL, `json` TEXT NOT NULL, PRIMARY KEY(`id`))"); d.execSQL("CREATE INDEX `index_balls_sessionId` ON `balls` (`sessionId`)"); d.execSQL("CREATE INDEX `index_balls_timeMs` ON `balls` (`timeMs`)")
            d.execSQL("CREATE TABLE `sessions` (`id` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, `mode` TEXT NOT NULL, `sample` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            val b = bat(1); d.execSQL("INSERT INTO sessions VALUES ('s1', 5, 9, 'BAT', 0)"); d.execSQL("INSERT INTO balls VALUES (?, 's1', 'BAT', 7, ?)", arrayOf(b.id, b.toJson())); d.version = 1 }
        val db = androidx.room.Room.databaseBuilder(act(), AppDb::class.java, "old.db").addMigrations(AppDb.TO_2).build()
        runBlocking { assertEquals(1, db.dao().allReal().size); db.dao().upsertRun(RunRow.of(run(1))); assertEquals(1, db.dao().realRuns().size); assertEquals("s1", db.dao().realSessions().single().id) }; db.close()
    }

    @Test fun runningFromTheWatchToEveryScreen() = runBlocking<Unit> {
        start("s1"); val b = bat(0); watch("/cc/event", b.toJson()); watch("/cc/event", bat(1).toJson()); watch("/cc/run", run(1, ball = b.id, m = 35.2).toJson()); repeat(3) { watch("/cc/run", run(2, gps = false).toJson()) } // sent again after a lost connection
        watch("/cc/run", run(3).apply { distanceM = 9000.0 }.toJson()); watch("/cc/run", run(4).apply { topKmh = 90.0 }.toJson()); watch("/cc/run", run(5).apply { durationMs = 1500 }.toJson()); watch("/cc/run", "rubbish"); settle()
        assertEquals("each run once, nonsense never", 2, repo.runs(false).first().size)
        scrollTo("Running"); shot("seven-running"); assertTrue(has("total distance") && has("top speed") && has("average speed") && has("Speed from GPS for 1 of 2")); assertTrue(has("2 runs after your shots"))
        tab("Balls"); shot("seven-list"); assertTrue(has("Ran 2") && has("35 m, top") && has("Sprint") && has("about 18 m")); ui.onNodeWithText("Running 2").performClick(); settle(); assertTrue(has("After ball 1, cover drive") && has("Not after a shot")); ui.onNodeWithText("All").performClick(); settle(); ball("Ball 1,"); scrollTo("Then you ran 2"); assertTrue(has("Speed from the watch's GPS")); shot("seven-ranball")
        tab("You"); tap("GPS for running"); // the words aren't the switch, so nothing changed
        assertTrue(prefs.profile.first().gps); assertTrue(has("GPS or estimate"))
    }

    @Test fun yourRealSwingAndItsNeighbour() = runBlocking<Unit> {
        val paths = Swings.sample(act(), true, true); start("s1")
        fun drive(i: Int, off: Double, kmh: Double) = bat(i).apply { shot = BallEvent.Shot.COVER_DRIVE; autoShot = shot; shotSure = .95; peakVsImpactMs = off; batSpeedKmh = kmh; downswingMs = 190 + off; backliftDeg = 60.0; path = ""; path = paths(this) }
        val l = listOf(drive(0, 2.0, 95.0), drive(1, -4.0, 104.0), drive(2, 48.0, 90.0), drive(3, 20.0, 99.0)); l.forEach { assertTrue("a swing for the sample", it.path.length > 500); watch("/cc/event", it.toJson()) }
        assertEquals("best: on time, then fastest", l[1].id, Compare.find(l, l[2], Against.BEST)!!.id); assertEquals(l[2].id, Compare.find(l, l[1], Against.WORST)!!.id); assertNull("not next to itself", Compare.find(l, l[1], Against.BEST)); assertEquals(l[1].id to l[2].id, Compare.pair(l)!!.let { it.first.id to it.second.id })
        assertTrue(Compare.words(l[2], l[1]).contains("52 ms later")); assertTrue(Compare.words(l[1], l[2]).contains("earlier")); assertTrue(Compare.words(l[0], l[0]).contains("the same")); assertNull("two on time are no pair", Compare.pair(l.take(2)))
        val j = JSONObject(replayConfig(l[2], 3, false, true, true, l[2].path, Other(l[1], l[1].path, "Your best \"cover\" drive"))); assertEquals(l[2].path, j.getString("path")); assertTrue(j.getBoolean("top")); assertEquals("good", j.getJSONObject("other").getString("tone")); assertEquals("Your best 'cover' drive", j.getJSONObject("other").getString("name")); assertFalse(JSONObject(replayConfig(l[2], 3, false)).has("other"))
        settle(); scrollTo("Your best next to your worst"); shot("seven-pair"); assertTrue(has("Ball 2 and ball 3, 52 ms apart")); tap("See in 3D"); settle(); scrollTo("Next to your best"); shot("seven-side"); assertTrue(has("Your best, ball 2") && has("52 ms later") && has("48 ms late")); tap("Only this ball"); assertFalse(has("Your best, ball 2")); assertTrue(has("your own swing"))
        // an older ball without a swing still has its raw recording
        val e = drive(5, 1.0, 90.0).apply { path = "" }; assertFalse(Swings.has(act(), e)); assertEquals("", Swings.path(act(), e)); File(Recordings.dir(act()), "${e.id}.json").writeText("{\"id\":\"${e.id}\",\"data\":\"AAAA\"}"); assertTrue(Swings.has(act(), e)); Swings.path(act(), e) // damaged: no crash
    }

    // ---- the list of every ball ----
    @Test fun everyBallInOrder() {
        fun at(e: BallEvent, m: Long) = e.apply { timeMs = m }
        val l = List(8) { at(bat(it), 1000L + it * 100) } + List(7) { at(front(it), 5000L + it * 100) } + at(bat(20), 9000)
        val r = listOf(run(1, ball = l[2].id).apply { timeMs = 1210 }, run(2).apply { timeMs = 1350 }, run(3).apply { timeMs = 5250 })
        fun words(x: Entry) = when (x) { is Entry.Ball -> ballNo(x.e.kind, x.no) + (if (x.runs.isEmpty()) "" else "+") ; is Entry.Ran -> if (x.after == null) "run" else "run" + x.after!!.no; is Entry.Spell -> (if (x.bat) "BAT" else "BOWL") + x.n }
        assertEquals("BAT1 9 BOWL7 1.1 0.6 0.5 0.4 run 0.3 0.2 0.1 BAT8 8 7 6 5 run 4 3+ 2 1", timeline(l.shuffled(), r, Part.ALL).joinToString(" ", transform = ::words))
        assertEquals("run run run3", timeline(l, r, Part.RUN).joinToString(" ", transform = ::words)); assertEquals("1.1 0.6 0.5 0.4 0.3 0.2 0.1", timeline(l, r, Part.BOWL).joinToString(" ", transform = ::words))
        val late = timeline(l, r, Part.BAT, BallEvent.Timing.LATE); assertTrue(late.isNotEmpty() && late.all { (it as Entry.Ball).e.timing() == BallEvent.Timing.LATE }); assertTrue(timeline(emptyList(), emptyList(), Part.ALL).isEmpty())
        l[2].removed = true; val gone = timeline(l, r, Part.ALL); assertEquals("its run stays", 3, gone.count { it is Entry.Ran }); assertEquals("numbers close up", 8, gone.filterIsInstance<Entry.Ball>().count { it.e.kind == BallEvent.Kind.BAT }); assertEquals("no two lines share a key", gone.size, gone.map { it.key }.toSet().size)
        assertEquals(listOf("0.1", "0.6", "1.1", "9.6"), listOf(1, 6, 7, 60).map { ballNo(BallEvent.Kind.BOWL, it) })
    }

    @Test fun theListComesBackAsYouLeftIt() = runBlocking<Unit> {
        tab("Balls"); assertTrue(has("Nothing here yet")); start("s1"); repeat(400) { repo.addBall(bat(it)) }; watch("/cc/run", run(1, ball = "s1-bat399", m = 35.0).toJson()); settle(); shot("list-400"); assertTrue(has("Batting 400") && has("400"))
        val drawn = ui.onAllNodes(hasContentDescription("Ball ", substring = true)).fetchSemanticsNodes().size; assertTrue("only what fits is drawn: $drawn", drawn in 5..25)
        val list = { ui.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onLast() }
        ui.onAllNodesWithText("Late", substring = true).onFirst().performClick(); settle()
        fun firstBall() = ui.onAllNodes(hasContentDescription("Ball ", substring = true)).onFirst().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].single()
        assertTrue(firstBall(), firstBall().contains("late")); list().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 3000f) }; settle(); val was = firstBall(); shot("list-late")
        ball(); assertTrue(has("Got it wrong?") && has("All balls")); back(); assertEquals("same place, same filter", was, firstBall())
        // a ball arriving while you read further down doesn't push the list away
        val n = shown().second.size; repo.addBall(bat(401).apply { peakVsImpactMs = 44.0 }); settle(); assertEquals(n + 1, shown().second.size); assertEquals(was, firstBall())
        back(); assertTrue("back from the list is Today", has("bat speed")); assertFalse(act().isFinishing)
        // opened from Today, back goes to Today
        scrollTo("Timing by shot"); ui.onAllNodesWithText("Straight drive").onFirst().performClick(); settle(); if (has("Got it wrong?")) { back(); assertFalse(has("Got it wrong?")); assertFalse(has("Tap a ball to open it")) }
    }

    @Test fun shareCards() = runBlocking<Unit> {
        start("s1"); repeat(14) { watch("/cc/event", bat(it, contact = it % 5 != 4).toJson()) }; repeat(13) { watch("/cc/event", front(20 + it).toJson()) }; watch("/cc/run", run(1, m = 212.0).toJson()); end("s1"); settle()
        tap("Make a share card"); assertTrue(has("Share card") && has("Story or status")); shot("seven-card"); ui.onNodeWithText("Story or status").performClick(); settle(); shot("seven-card-story"); ui.onNodeWithText("Bowling").performClick(); settle(); shot("seven-card-bowl")
        ui.onNodeWithText("Share").performClick(); Thread.sleep(700); settle(); val i = Shadows.shadowOf(act().application).nextStartedActivity ?: Shadows.shadowOf(act()).nextStartedActivity; assertEquals(android.content.Intent.ACTION_CHOOSER, i.action); assertTrue(File(act().cacheDir, "share/cricket-coach.png").length() > 20_000)
        ui.runOnUiThread { act().onBackPressedDispatcher.onBackPressed() }; settle(); assertTrue(has("on time") && !has("Story or status"))
        val none = Analytics(emptyList(), true); val b = Analytics(listOf(bat(1)), true); for (st in listOf(true, false)) { ShareCard(act(), b, emptyList(), "1 May", false, true, Dark).draw(st); ShareCard(act(), none, emptyList(), "1 May", true, false, Dark).draw(st) } // next to nothing to show: still a card
        val many = Analytics(List(130) { bat(it, contact = it % 9 != 0) }, true); ShareCard(act(), many, List(20) { run(it) }, "31 September 2026", true, true, Dark).draw(true).let { File("/tmp/cc-card-story.png").outputStream().use { o -> it.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
        ShareCard(act(), many, List(20) { run(it, gps = false) }, "31 September 2026", false, true, com.cricketcoach.app.ui.theme.Light).draw(false).let { File("/tmp/cc-card-post.png").outputStream().use { o -> it.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
    }

    @Test fun sampleShowsEverything() {
        settle(); tap("Look around with a sample"); settle(); Thread.sleep(400); settle(); scrollTo("Your best next to your worst"); shot("seven-s-pair"); scrollTo("Running"); shot("seven-s-run"); assertTrue(has("top speed")); tab("Balls"); ball("km/h"); shot("seven-s-balls"); scrollTo("Only this ball"); assertTrue(has("Next to your")); tab("Progress"); scrollTo("Personal bests"); shot("seven-s-prog"); assertTrue(has("km/h running")); tab("Today"); tap("Remove"); settle(); assertTrue(runBlocking { repo.runs(true).first() }.isEmpty())
    }

    // ---- backup ----
    @Test fun lockedFile() {
        val t = "hello ".repeat(4000).toByteArray(); val f = BackupCodec.lock(t, "secret1"); assertTrue("squeezed", f.size < 400); assertArrayEquals(t, BackupCodec.open(f, "secret1")); assertFalse(f.contentEquals(BackupCodec.lock(t, "secret1")))
        fun bad(b: ByteArray, p: String) = runCatching { BackupCodec.open(b, p) }.exceptionOrNull()
        assertTrue(bad(f, "secret2") is WrongPassword); assertTrue(bad(f.copyOf().also { it[60] = (it[60] + 1).toByte() }, "secret1") is WrongPassword); assertTrue(bad("PK..not a backup at all, some other file".toByteArray(), "secret1") is NotABackup); assertTrue(bad(ByteArray(3), "secret1") is NotABackup)
    }

    @Test fun backUpLosePhoneRestore() = runBlocking<Unit> {
        plainBox(); Backup.turnOff(act()); start("s1"); repeat(8) { watch("/cc/event", bat(it).apply { path = if (it == 2) "Aa+/=" else "" }.toJson()) }; watch("/cc/run", run(1).toJson()); end("s1"); watch("/cc/model", "{\"shots\":\"CUT:0.1:22.0:3\",\"stride\":1.08}"); repo.setRemoved(shown().second[3], true); prefs.update { it.copy(heightM = 1.81, paceFactor = 1.44) }; val before = repo.everything()
        val f = File(act().filesDir, "b.ccbackup"); f.writeText("x".repeat(90_000)); Backup.turnOn(act(), Uri.fromFile(f), "secret1", false); val st = Backup.state(act()).first(); assertTrue(st.on && st.error == null && !st.stale(now) && st.stale(now + 90_000_000L)); assertTrue("an old longer file leaves nothing behind", f.length() < 30_000)
        repo.loadSample(true, false); Backup.now(act()); val file = f.readBytes(); assertFalse("the password isn't in it", String(file, Charsets.ISO_8859_1).contains("secret1")); assertFalse("samples stay out", String(BackupCodec.open(file, "secret1")).contains("sample-"))
        // a new phone
        val db = AppDb.get(act()); kotlin.concurrent.thread { db.clearAllTables() }.join(); prefs.forgetWatch(); prefs.learned("", 1.0); prefs.update { Profile() }
        assertTrue(runCatching { Backup.restore(act(), file, "nope99") }.exceptionOrNull() is WrongPassword); assertEquals(0, repo.allReal().size)
        val r = Backup.restore(act(), file, "secret1"); assertEquals(Triple(1, 8, 1), Triple(r.sessions, r.balls, r.runs)); val after = repo.everything(); assertEquals("every ball, letter for letter", before.balls.associate { it.id to it.json }, after.balls.associate { it.id to it.json }); assertEquals(before.runs, after.runs); assertEquals(before.sessions, after.sessions)
        prefs.profile.first().let { assertTrue(it.onboarded && it.heightM == 1.81 && it.paceFactor == 1.44 && !it.rightHanded) }; assertEquals("CUT:0.1:22.0:3" to 1.08, prefs.learned())
        // again on a phone in use: nothing doubled, nothing newer overwritten
        repo.setRemoved(shown().second[0], true); prefs.update { it.copy(heightM = 1.7) }; val again = Backup.restore(act(), file, "secret1"); assertEquals(0, again.balls + again.sessions + again.runs); assertTrue(shown().second[0].removed); assertEquals(1.7, prefs.profile.first().heightM, 0.0)
        Backup.turnOff(act()); assertFalse(Backup.state(act()).first().on); assertTrue("the file stays", f.exists())
    }

    @Test fun backupThatFailsSaysSo() = runBlocking<Unit> {
        plainBox(); Backup.turnOff(act()); start("s1"); watch("/cc/event", bat(1).toJson()); val gone = Uri.fromFile(File(act().filesDir, "nowhere/x.ccbackup")); assertNotNull(runCatching { Backup.turnOn(act(), gone, "secret1", false) }.exceptionOrNull()); assertFalse("a place that doesn't work is not switched on", Backup.state(act()).first().on)
        val f = File(act().filesDir, "d/b.ccbackup").apply { parentFile!!.mkdirs() }; Backup.turnOn(act(), Uri.fromFile(f), "secret1", false); f.delete(); f.parentFile!!.delete()
        fun work(n: Int) = runBlocking { androidx.work.testing.TestListenableWorkerBuilder<BackupWorker>(act()).setRunAttemptCount(n).build().doWork() }
        assertEquals(androidx.work.ListenableWorker.Result.retry(), work(0)); assertNull(Backup.state(act()).first().error); assertEquals(androidx.work.ListenableWorker.Result.failure(), work(5)); assertNotNull(Backup.state(act()).first().error)
        tab("You"); scrollTo("The last backup didn't work"); shot("seven-backup-bad"); f.parentFile!!.mkdirs(); assertEquals(androidx.work.ListenableWorker.Result.success(), work(0)); settle(); assertNull(Backup.state(act()).first().error); assertTrue(has("Saved today"))
        Backup.box = object : Backup.Box { override fun seal(plain: String) = plain; override fun open(sealed: String): String? = null }; assertEquals("password gone: trying again won't help", androidx.work.ListenableWorker.Result.failure(), work(0)); assertTrue(Backup.state(act()).first().error!!.contains("Set up backup again")); Backup.turnOff(act())
    }

    @Test fun backupScreens() = runBlocking<Unit> {
        plainBox(); Backup.turnOff(act()); settle(); tab("You"); scrollTo("Every session safe"); shot("seven-backup-off"); tap("Set up backup"); assertTrue(has("Choose a password")); tap("Choose where to save"); assertTrue(has("at least 6 characters"))
        val f = ui.onAllNodes(hasSetTextAction()); f[0].performTextInput("secret1"); f[1].performTextInput("secret2"); settle(); tap("Choose where to save"); assertTrue(has("aren't the same")); shot("seven-backup-set"); f[1].performTextReplacement("secret1"); settle(); tap("Choose where to save"); settle()
        val i = Shadows.shadowOf(act()).nextStartedActivity; assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, i.action); assertEquals("CricketCoach-backup.ccbackup", i.getStringExtra(android.content.Intent.EXTRA_TITLE))
        val out = File(act().filesDir, "picked.ccbackup"); Shadows.shadowOf(act()).receiveResult(i, android.app.Activity.RESULT_OK, android.content.Intent().setData(Uri.fromFile(out))); repeat(6) { Thread.sleep(250); settle(400) }; assertTrue(out.length() > 60); assertTrue(has("Back up now") && has("Saved today")); scrollTo("Back up now"); shot("seven-backup-on")
        tap("Turn off automatic"); assertTrue(has("for sure")); tap("for sure"); settle(); assertTrue(has("Set up backup"))
        // a new phone offers it before the questions
        prefs.update { Profile() }; settle(); assertTrue(has("I have a backup to restore") && has("How do you bat?")); shot("seven-onboard"); ui.onNodeWithText("I have a backup to restore").performClick(); settle(); val o = Shadows.shadowOf(act()).nextStartedActivity; assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, o.action)
        Shadows.shadowOf(act()).receiveResult(o, android.app.Activity.RESULT_OK, android.content.Intent().setData(Uri.fromFile(out))); settle(); ui.onNode(hasSetTextAction()).performTextInput("wrong99"); settle(); ui.onNodeWithText("Restore").performClick(); repeat(6) { Thread.sleep(200); settle(300) }; assertTrue(has("doesn't open this backup")); shot("seven-onboard-wrong")
        ui.onNode(hasSetTextAction()).performTextReplacement("secret1"); settle(); ui.onNodeWithText("Restore").performClick(); repeat(6) { Thread.sleep(200); settle(300) }; assertTrue(prefs.profile.first().onboarded); assertFalse(has("How do you bat?")); tab("Today"); assertTrue(has("Ready to play?"))
    }

}

/** the simulator can't draw video; everything around it is real */
@org.robolectric.annotation.Implements(android.view.TextureView::class)
class NoVideo : org.robolectric.shadows.ShadowView() { @org.robolectric.annotation.Implementation override fun draw(c: android.graphics.Canvas) {} }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi", shadows = [NoVideo::class])
class PhoneVideoTest : PhoneBase() {
    private fun act() = ui.activity
    private fun clip(s: ClipStore, id: String, kb: Int, limit: Int = 500): Boolean { s.draft(id).writeBytes(ByteArray(kb * 1000)); return s.add(Clip(id, s.draft(id), 100, 1700, 2900, 120, 1280, 720, 90, false), limit) }

    @Test fun clipsNeverTakeMoreThanAllowed() {
        var t = now; var free = 9e9.toLong(); val s = ClipStore(File(act().filesDir, "t-clips").apply { deleteRecursively() }, { t }, { free })
        for (i in 0 until 20) { t += 1000; assertTrue(clip(s, "b$i", 100, 1)); if (i == 2) s.keep("b2", true); assertTrue("never above the limit, at $i", s.bytes() <= 1_000_000) }
        assertEquals("b2", s.all().first().id); assertEquals("the newest is there", "b19", s.all().last().id); assertNull(s.get("b10")); val c = s.get("b19")!!; assertEquals(listOf(100, 1700, 2900, 120, 720), listOf(c.inMs, c.hitMs, c.lenMs, c.fps, c.upright.first))
        s.all().forEach { s.keep(it.id, true) }; assertFalse("full of kept ones: nothing is thrown away", clip(s, "x", 200, 1)); assertFalse(s.draft("x").exists()); s.all().forEach { s.keep(it.id, it.id == "b2") }
        free = 500_000_000; assertFalse("the phone is nearly full", clip(s, "y", 10, 1)); free = 9e9.toLong(); assertEquals(null, s.get("../b2x"))
        t += 31 * 86_400_000L; s.tidy(1); assertEquals("a month on, only the kept one", listOf("b2"), s.all().map { it.id }); s.tidy(1, setOf("b2")); assertEquals(0, s.all().size); assertEquals(0L, s.bytes())
        for (i in 0 until 10) { t += 1000; clip(s, "c$i", 200, 500) }; s.tidy(1); assertTrue("a lower limit counts at once", s.bytes() <= 1_000_000 && s.get("c9") != null && s.get("c0") == null)
    }

    @Test fun theRightMomentIsCut() {
        // clocks: the watch is 3 days and 1234 ms ahead, answers take 20 to 900 ms, unevenly
        val r = java.util.Random(4); val c = ClockSync(); val d = 3 * 86_400_000L + 1234; assertFalse(c.known); assertEquals(5000L, c.toPhone(8000, 3000)); var p = 1_000_000L
        repeat(60) { val go = 10 + r.nextInt(450); val back = 10 + r.nextInt(450); c.answer(p, p + go + back, p + go + d); p += 5000 }; c.answer(p, p + 9000, 0); assertTrue("within ${c.offBy} ms", c.offBy <= 60 && kotlin.math.abs(c.toPhone(p + d, 0) - p) <= c.offBy)
        val ring = FrameRing(5_000_000, 3_000_000); for (i in 0 until 2400) ring.add(Frame(i * 8333L, i % 60 == 0, ByteArray(1000))); val z = ring.last; assertTrue("only the last seconds are held", z - ring.first <= 5_000_000)
        val cut = ring.cut(z - 2_000_000, z - 500_000); assertTrue("starts on a whole picture", cut.first().key && cut.first().us <= z - 2_000_000 && cut.first().us > z - 2_600_000); assertTrue(cut.last().us in z - 520_000..z - 500_000); assertEquals(cut.map { it.us }.sorted(), cut.map { it.us })
        assertTrue("too long ago", ring.cut(0, 1_000_000).isEmpty()); ring.add(Frame(z - 5, true, ByteArray(9))); assertEquals("out of order is left out", z, ring.last); val big = FrameRing(99_000_000, 100_000); repeat(500) { big.add(Frame(it * 8333L, true, ByteArray(1000))) }; assertTrue("never more memory than allowed", big.cut(0, Long.MAX_VALUE).sumOf { it.data.size } <= 100_000)
        val m = SlowMap(1_700_000, 120); assertEquals(4, m.factor); var last = -1L; for (u in 0L..2_900_000L step 8333) { val x = m.map(u); assertTrue(x > last); last = x }; assertEquals(1_000_000, m.map(1_000_000)); assertEquals(400_000, m.map(1_800_000) - m.map(1_700_000)); assertEquals(100_000, m.map(2_800_000) - m.map(2_700_000)); assertEquals(2, SlowMap(0, 30).factor)
    }

    @Test fun filmingHearsTheWatch() {
        val s = ClipStore(File(act().filesDir, "f-clips").apply { deleteRecursively() }); val asked = ArrayList<Pair<Long, Around>>(); val film = Film(act(), s, 500) { id, hit, a, out, done -> asked += hit to a; if (asked.size == 2) done(null) else { out.writeBytes(ByteArray(5000)); done(Clip(id, out, 0, 1600, 2800, 120, 1280, 720, 0, false)) } }
        val e = bat(1).apply { keyMs = 777_000_000L }; val t = android.os.SystemClock.elapsedRealtime(); film.heard("/cc/pong", "{\"t\":$t,\"watch\":${777_000_000L + 400}}"); film.heard("/cc/event", e.toJson()); film.heard("/cc/event", e.toJson()); film.heard("/cc/event", "junk"); assertEquals("once per ball", 1, asked.size); assertTrue("400 ms before now", kotlin.math.abs(asked[0].first - (t - 400)) < 60); assertEquals(Around.BAT, asked[0].second); assertNotNull(s.get(e.id)); assertEquals(1, film.view.value.saved)
        film.heard("/cc/event", front(2).toJson()); assertEquals(Around.BOWL, asked[1].second); assertEquals(false, film.view.value.lastSaved); assertEquals(1, film.view.value.saved)
    }

    @Test fun offMeansOff() = runBlocking<Unit> {
        val s = ClipStore.of(act()); s.clear(); start("s1"); val b = bat(0); watch("/cc/event", b.toJson()); clip(s, b.id, 40); Film.changes.value++; settle()
        assertFalse("off unless asked for", prefs.profile.first().video); assertFalse(has("Open the camera")); tab("Balls"); assertEquals(0, ui.onAllNodes(hasContentDescription("filmed", substring = true)).fetchSemanticsNodes().size); ball(); assertFalse(has("3D replay")); tab("You"); scrollTo("Film every ball"); shot("seven-video-off"); assertTrue(has("1 clip is still on this phone")); assertFalse(has("Most room"))
        org.robolectric.Robolectric.buildActivity(FilmActivity::class.java).create().use { assertTrue("the camera screen closes itself when it's off", it.get().isFinishing) }
        ui.onAllNodes(isToggleable()).fetchSemanticsNodes(); prefs.update { it.copy(video = true) }; settle(); scrollTo("Film every ball"); shot("seven-video-on"); assertTrue(has("Most room clips may take") && has("250 MB") && has("2 GB")); tap("250 MB"); settle(); assertEquals(250, prefs.profile.first().videoMb)
        tab("Today"); assertTrue(has("Open the camera")); tab("Balls"); shot("seven-list-film"); ball("filmed"); assertTrue(has("Video") && has("3D replay") && has("speed") && has("Keep")); shot("seven-clip"); tap("Keep"); assertTrue(s.get(b.id)!!.keep); tap("Delete"); assertTrue(has("Sure?")); tap("Sure?"); settle(); assertNull(s.get(b.id)); assertFalse(has("3D replay"))
        clip(s, b.id, 40); clip(s, "other", 40); repo.setRemoved(shown().second[0], true); Film.tidy(act(), repo.removed(s.all().map { it.id })); assertEquals("a removed ball takes its clip along", listOf("other"), s.all().map { it.id }); s.clear()
    }

}
