package com.keval.vids

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Updates
import com.keval.vids.data.ApkFacts
import com.keval.vids.data.UpdatePhase
import com.keval.vids.data.Updater
import com.keval.vids.ui.updateWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random

/** Puts a version in the stand-in folder the way tools/release.py makes it: a json and pieces found by name. */
fun FakeDrive.publish(code: Int, apk: ByteArray, app: String = BuildConfig.APP_NAME, notes: List<String> = listOf("New things"), piece: Int = 400_000, edit: (String) -> String = { it }) {
    fun sha(b: ByteArray) = Updates.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))
    val parts = apk.toList().chunked(piece).mapIndexed { i, b -> "$app-1.0.$code.apk.part${i + 1}" to b.toByteArray() }
    parts.forEach { (n, b) -> files[n] = b }
    files["$app-1.0.$code.json"] = edit(
        """{"versionCode":$code,"versionName":"1.0.$code","date":"2026-12-25","size":${apk.size},"sha256":"${sha(apk)}","notes":[${notes.joinToString(",") { "\"$it\"" }}],
        "parts":[${parts.joinToString(",") { (n, b) -> """{"name":"$n","size":${b.size},"sha256":"${sha(b)}"}""" }}]}""",
    ).toByteArray()
}

/** Updates from the folder, with a stand-in for Google Drive. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], application = FakeApp::class)
class UpdaterTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val up get() = app.updater
    private val now get() = up.state.value
    private val apk = ByteArray(1_000_000).also { Random(7).nextBytes(it) }
    private val key = setOf("our-key")

    @Before fun ready() {
        Updater.RETRY_MS = 5
        up.own = { ApkFacts("com.keval.vids", 102, key) }
        up.read = { ApkFacts("com.keval.vids", 103, key) }
    }

    private fun wait(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what, at $now")
            shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10)
        }
    }

    private fun check(byHand: Boolean = false) { up.check(byHand); wait("check") { now.phase != UpdatePhase.CHECKING } }
    private fun load() { up.download(); wait("download") { now.phase != UpdatePhase.DOWNLOADING } }

    @Test fun findsDownloadsAndIsReadyToInstall() {
        app.drive.publish(101, ByteArray(10))
        app.drive.publish(103, apk)
        check()
        assertEquals(UpdatePhase.AVAILABLE, now.phase)
        assertEquals("1.0.103", now.update!!.versionName)
        assertTrue("told about it", up.offer.value)
        assertTrue("nothing fetched before a tap", app.drive.asked.none { "part" in it })
        load()
        assertEquals(now.message, UpdatePhase.READY, now.phase)
        val file = File(app.cacheDir, "updates/103/update.apk")
        assertTrue(file.readBytes().contentEquals(apk))
        assertEquals("only the APK is left", listOf("update.apk"), file.parentFile!!.list()!!.toList())
        // Installing opens Android's installer with that file, and only that.
        val from = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        up.install(from)
        var i: android.content.Intent? = null
        wait("the installer") { i = shadowOf(from).nextStartedActivity; i != null }
        assertEquals("application/vnd.android.package-archive", i!!.type)
        assertEquals("content://com.keval.vids.files/updates/103/update.apk", i!!.data.toString())
    }

    /** One notification for each new version while the app is closed; with it open, its own message does. */
    @Test fun tellsAboutANewVersionOnce() {
        val notes = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        fun look() = kotlinx.coroutines.runBlocking { com.keval.vids.data.News.look(app) }
        look(); assertEquals("nothing new", 0, notes.size())
        app.drive.publish(103, apk, notes = listOf("A sleep timer"))
        app.screens = 1; look(); assertEquals("the app is open", 0, notes.size()); app.screens = 0
        look(); assertEquals(1, notes.size())
        val n = notes.allNotifications.single()
        assertEquals("Duet 1.0.103 is here", n.extras.getString("android.title"))
        assertEquals("A sleep timer", n.extras.getCharSequence("android.bigText").toString())
        val open = shadowOf(n.contentIntent).savedIntent
        assertEquals(AppActivity::class.java.name, open.component!!.className); assertTrue(open.getBooleanExtra(AppActivity.EXTRA_OPEN_UPDATE, false))
        com.keval.vids.data.News.clear(app); look(); assertEquals("only once", 0, notes.size())
        app.drive.publish(104, apk); app.settings.updateNews.value = false; look(); assertEquals("switched off", 0, notes.size())
        check(); assertFalse("no message either", up.offer.value)
        app.settings.updateNews.value = true; look(); assertEquals(1, notes.size())
    }

    @Test fun looksNowAndThenUnlessSwitchedOff() {
        val jobs = app.getSystemService(android.app.job.JobScheduler::class.java)
        fun job() = jobs.allPendingJobs.firstOrNull { it.service.className.endsWith("NewsJob") }
        assertTrue(job()!!.isPeriodic && job()!!.isPersisted)
        com.keval.vids.data.News.plan(app, false); assertNull(job())
        com.keval.vids.data.News.plan(app, true); assertTrue(job() != null)
    }

    @Test fun carriesOnAfterTheLineIsCut() {
        app.drive.publish(103, apk)
        check()
        app.drive.cut["Duet-1.0.103.apk.part2"] = 150_000
        load()
        assertEquals(now.message, UpdatePhase.READY, now.phase)
        assertTrue("asked only for the rest", app.drive.asked.any { "part2" in it && "bytes=" in it && !it.endsWith("bytes=0-") })
        assertEquals("the first piece once", 1, app.drive.asked.count { "part1" in it })
    }

    @Test fun offlineHalfwayThenTryAgain() {
        app.drive.publish(103, apk)
        check()
        val second = app.drive.files.remove("Duet-1.0.103.apk.part2")!!
        load()
        assertEquals(UpdatePhase.FAILED, now.phase)
        assertTrue(now.message!!, now.message!!.contains("Google Drive"))
        app.drive.files["Duet-1.0.103.apk.part2"] = second
        load()
        assertEquals(UpdatePhase.READY, now.phase)
        assertEquals("the first piece wasn't fetched again", 1, app.drive.asked.count { "part1" in it })
    }

    private fun refused(says: String, prepare: () -> Unit = {}) {
        app.drive.publish(103, apk)
        prepare()
        check()
        load()
        assertEquals(UpdatePhase.FAILED, now.phase)
        assertTrue(now.message!!, now.message!!.contains(says))
        assertFalse("nothing kept", File(app.cacheDir, "updates/103/update.apk").exists())
    }

    @Test fun refusesAnotherKey() = refused("wasn't signed") { up.read = { ApkFacts("com.keval.vids", 103, setOf("someone-else")) } }
    @Test fun refusesNoKey() = refused("wasn't signed") { up.read = { ApkFacts("com.keval.vids", 103, emptySet()) } }
    @Test fun refusesAnotherApp() = refused("different app") { up.read = { ApkFacts("com.other", 103, key) } }
    @Test fun refusesAnOlderApp() = refused("newer") { up.read = { ApkFacts("com.keval.vids", 90, key) } }
    @Test fun refusesWhatIsntAnApp() = refused("isn't an app") { up.read = { null } }
    @Test fun refusesADamagedPiece() = refused("damaged") { app.drive.files["Duet-1.0.103.apk.part3"] = ByteArray(200_000) }

    @Test fun newestAlready() {
        app.drive.publish(102, ByteArray(10))
        check(byHand = true)
        assertEquals(UpdatePhase.LATEST, now.phase)
        assertFalse(up.offer.value)
    }

    @Test fun aHalfUploadedVersionIsSkipped() {
        app.drive.publish(103, apk)
        app.drive.publish(104, apk)
        app.drive.files.remove("Duet-1.0.104.apk.part3")
        check()
        assertEquals(103, now.update!!.versionCode)
    }

    @Test fun notSharedOrOffline() {
        app.drive.shared = false
        check()
        assertEquals(UpdatePhase.IDLE, now.phase)
        assertTrue(now.message!!.startsWith("Couldn't check for updates."))
        app.drive.offline = true
        check(byHand = true)
        assertEquals("Couldn't check for updates. Check your internet connection.", now.message)
        assertNull(now.update)
    }

    @Test fun laterMeansLater() {
        app.drive.publish(103, apk)
        check()
        up.later()
        assertFalse(up.offer.value)
        val again = Updater(app, app.settings, okhttp3.OkHttpClient.Builder().addInterceptor(app.drive).build()).also { it.own = up.own; it.read = up.read }
        again.check()
        wait("check") { again.state.value.phase == UpdatePhase.AVAILABLE }
        assertFalse("not brought up again", again.offer.value)
    }

    @Test fun aFinishedDownloadIsStillThereNextTime() {
        app.drive.publish(103, apk)
        check(); load()
        val again = Updater(app, app.settings, okhttp3.OkHttpClient.Builder().addInterceptor(app.drive).build()).also { it.own = up.own; it.read = up.read }
        again.check()
        wait("check") { again.state.value.phase == UpdatePhase.READY }
        // Installed since: what's left over goes.
        val updated = Updater(app, app.settings, okhttp3.OkHttpClient.Builder().addInterceptor(app.drive).build()).also { it.own = { ApkFacts("com.keval.vids", 103, key) }; it.read = up.read }
        updated.check()
        wait("check") { updated.state.value.phase == UpdatePhase.LATEST }
        assertFalse(File(app.cacheDir, "updates/103").exists())
    }

    @Test fun explainsAndroidsSwitch() {
        app.drive.publish(103, apk)
        check(); load()
        val w = updateWords(now, "1.0.102", mayInstall = false)
        assertEquals("Open settings", w.button)
        assertTrue(w.line.contains("Install unknown apps"))
        assertEquals("Install", updateWords(now, "1.0.102", mayInstall = true).button)
    }

    /** With SIGNED_APK set: Android's own reader on a real release. */
    @Test fun readsARealRelease() {
        val file = System.getenv("SIGNED_APK")?.let(::File)?.takeIf { it.exists() } ?: return
        val f = Updater(app, app.settings, okhttp3.OkHttpClient()).read(file)!!
        assertEquals("com.keval.vids", f.packageName)
        assertTrue("version ${f.versionCode}", f.versionCode >= 101)
        assertEquals(setOf("bcaadc863ba78169731af72dd92224a715343a62400609a9667d3b51ea927d1f"), f.signers.ifEmpty { Updates.certificates(file) })
    }
}
