package com.keval.vids

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.vids.Skip
import com.keval.vids.player.WatchTime
import com.keval.vids.widget.PlayerWidget
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Private mode, sponsor parts and the home screen widget. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class PrivateAndWidgetTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val yt get() = app.youTube
    @After fun stop() { app.playerNow?.close() }

    private fun play(name: String, song: Boolean) {
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video(name), 0, song = song); p.play(true); p.at(40_000); time.end()
    }

    @Test fun privateModeLeavesNoTrace() {
        yt.tracking = true; app.signIn(); until("sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        app.library.watched(video("before")); app.library.savePosition(video("before").id, 5_000)
        app.settings.private.value = true
        val d = app.library.data.value
        app.library.watched(video("film")); app.library.addSearch("secret"); app.library.savePosition(video("before").id, 9_000)
        assertEquals("nothing is kept here", d, app.library.data.value)
        play("film", song = false)
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertEquals("nothing is told", 0, yt.pings.size + yt.mainSongPings.size); assertEquals(0, app.account.outbox.data.seen.size + app.account.music.outbox.data.seen.size)
        var note = ""; var done = false
        kotlin.concurrent.thread { note = app.feeds.search("secret").note; app.account.searchSuggestions("secret"); done = true }
        until("the search") { done }
        assertEquals("Private mode is on, so these results are general ones.", note); assertTrue(yt.searched.isEmpty())
        // Music goes on as always.
        app.library.played(video("tune")); app.library.addSearch("a song", song = true); assertEquals("tune_______", app.library.data.value.songs[0].id); assertEquals("a song", app.library.data.value.songSearches[0])
        play("tune", song = true); until("the song is told") { yt.mainSongPings.size == 2 }; yt.pings.clear()
        // Off again: everything counts as before.
        app.settings.private.value = false
        app.library.watched(video("after")); assertEquals("after______", app.library.data.value.history[0].video.id)
        play("after", song = false); until("told again") { yt.pings.size == 2 }
    }

    @Test fun switchedOnHalfwayTheRestIsntTold() {
        yt.tracking = true; app.signIn(); until("sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        val p = FakePlayer(); val time = WatchTime(p.player, app.account)
        time.begin(video("film"), 0); until("its start") { yt.pings.size == 1 }
        app.settings.private.value = true
        p.play(true); p.at(40_000); time.end()
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertEquals(1, yt.pings.size)
    }

    private fun open(parts: List<Skip>) {
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        app.player.sponsors = { _, _ -> parts }
        MainScope().launch { app.player.open(video("film")) }
        until("the video") { app.player.watch.value != null }
    }

    @Test fun sponsorPartsAreJumpedOverAndCanBeSeenAfterAll() {
        val ad = Skip(10_000, 40_000); val later = Skip(100_000, 130_000)
        open(listOf(ad, later)); val exo = app.player.exo
        until("the marks") { app.player.skips.value.size == 2 }
        exo.seekTo(9_000); app.player.passSponsor(); assertEquals("before it nothing happens", 9_000, exo.currentPosition)
        // Played into it: over it at once.
        app.player.enter(12_000); app.player.passSponsor()
        assertEquals(40_000, exo.currentPosition); assertEquals(ad, app.player.jumped.value)
        app.player.undoSkip(); assertEquals(10_000, exo.currentPosition); assertNull(app.player.jumped.value)
        app.player.passSponsor(); assertEquals("it stays now", 10_000, exo.currentPosition)
        // Going into one yourself plays it as well.
        exo.seekTo(110_000); app.player.passSponsor(); assertEquals(110_000, exo.currentPosition)
    }

    @Test fun noMarksForSongsOrWhenSwitchedOff() {
        app.settings.skipSponsors.value = false
        open(listOf(Skip(1_000, 9_000))); repeat(10) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue(app.player.skips.value.isEmpty())
        app.settings.skipSponsors.value = true
        MainScope().launch { app.player.openSong(video("tune")) }
        until("the song") { app.player.watch.value?.video?.id == "tune_______" }; repeat(10) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue(app.player.skips.value.isEmpty())
    }

    @Test fun theWidgetShowsWhatPlays() {
        val shadow = shadowOf(AppWidgetManager.getInstance(app))
        assertNull("the player isn't made for it", app.playerNow)
        val id = shadow.createWidget(PlayerWidget::class.java, R.layout.player_widget)
        fun view() = shadow.getViewFor(id)
        fun title() = view().findViewById<TextView>(R.id.widget_title).text.toString()
        until("nothing yet") { title() == "Duet" }; assertNull(app.playerNow)
        app.library.played(video("last", title = "Last song"))
        app.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setClass(app, PlayerWidget::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id)))
        until("the last song") { title() == "Last song" }
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        MainScope().launch { app.player.openSong(video("tune", title = "Kesariya", channel = "Arijit Singh - Topic")) }
        until("the song playing") { title() == "Kesariya" }
        assertEquals("Arijit Singh", view().findViewById<TextView>(R.id.widget_by).text.toString())
        assertFalse(view().findViewById<ImageView>(R.id.widget_next).visibility == android.view.View.GONE)
        assertTrue(app.player.exo.playWhenReady)
        app.settings.private.value = true
        MainScope().launch { app.player.close() }
        until("private mode is for videos: the last song stays") { title() == "Kesariya" }
    }

    /** Drawn as a home screen would, wide and narrow. */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "xxhdpi") fun itsPicture() {
        val cover = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).apply { drawColor(0xFFB5482E.toInt()); drawCircle(150f, 130f, 80f, android.graphics.Paint().apply { color = 0xFFF2C66D.toInt() }) } }
        val d = app.resources.displayMetrics.density
        val out = android.graphics.Bitmap.createBitmap((340 * d).toInt(), (300 * d).toInt(), android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(out); c.drawColor(0xFF7C93A8.toInt())
        listOf(Triple(PlayerWidget.Shown(video("a", title = "Gehra Hua (From \"Dhurandhar\")", channel = "Shashwat Sachdev, Arijit Singh"), true), cover, 320), Triple(PlayerWidget.Shown(video("a", title = "Kesariya", channel = "Arijit Singh"), false), cover, 210), Triple(PlayerWidget.Shown(null, false), null, 320)).forEachIndexed { i, (s, p, w) ->
            val v = PlayerWidget.views(app, s, p, narrow = w < 250).apply(app, android.widget.FrameLayout(app))
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec((w * d).toInt(), android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec((76 * d).toInt(), android.view.View.MeasureSpec.EXACTLY)); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            c.save(); c.translate(10 * d, (14 + i * 94) * d); v.draw(c); c.restore()
        }
        java.io.File("build/music-screens").mkdirs(); java.io.FileOutputStream("build/music-screens/widget.png").use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theRecordWidgetFollowsTheSong() {
        val shadow = shadowOf(AppWidgetManager.getInstance(app)); val R1 = com.keval.vids.widget.RecordWidget::class.java
        app.library.played(video("last", title = "Last song"))
        val id = shadow.createWidget(R1, R.layout.record_widget)
        fun text(i: Int) = shadow.getViewFor(id).findViewById<TextView>(i).text.toString()
        until("the last song") { text(R.id.record_title) == "Last song" }; assertNull("the player isn't made for it", app.playerNow)
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
        val a = video("tune", title = "Kesariya", channel = "Arijit Singh - Topic"); val b = video("tune2", title = "Tum Hi Ho", channel = "Arijit Singh")
        MainScope().launch { app.player.openSong(a, listOf(a, b)) }
        until("the song playing") { text(R.id.record_title) == "Kesariya" }; assertEquals("Arijit Singh", text(R.id.record_by)); until("its real length") { text(R.id.record_length) == "5:00" }; assertEquals("0:00", text(R.id.record_at))
        fun press(what: String) = app.sendBroadcast(Intent("com.keval.vids.widget.record.$what").setClass(app, R1))
        press("NEXT"); until("the next") { text(R.id.record_title) == "Tum Hi Ho" }; press("PREVIOUS"); until("and back") { text(R.id.record_title) == "Kesariya" }
        MainScope().launch { app.player.exo.pause() }; until("paused") { !app.player.exo.playWhenReady }; press("TOGGLE"); until("it goes on") { app.player.exo.playWhenReady }
    }

    /** As a home screen draws it: usual, wide and tall, small, and with nothing to play. */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "xxhdpi") fun theRecordsPicture() {
        val cover = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).apply { drawColor(0xFFB5482E.toInt()); drawCircle(150f, 130f, 80f, android.graphics.Paint().apply { color = 0xFFF2C66D.toInt() }); drawRect(0f, 200f, 300f, 300f, android.graphics.Paint().apply { color = 0xFF3A1F35.toInt() }) } }
        val d = app.resources.displayMetrics.density; val W = com.keval.vids.widget.RecordWidget
        val out = android.graphics.Bitmap.createBitmap((400 * d).toInt(), (760 * d).toInt(), android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(out); c.drawColor(0xFF7C93A8.toInt()); var y = 12
        val long = PlayerWidget.Shown(video("a", title = "Long Way From Home and Back Again", channel = "Anny and Cyril"), true); val p = com.keval.vids.widget.RecordWidget.Place(87_000, 208_000)
        for ((s, w, h) in listOf(Triple(long, 344, 166), Triple(long, 380, 210), Triple(long.copy(playing = false), 250, 112), Triple(PlayerWidget.Shown(null, false), 344, 166))) {
            val pic = W.draw(w, h, if (s.video == null) null else cover); assertTrue("every home screen takes it", pic.byteCount < 3_500_000)
            val v = W.views(app, s, p, pic, w, h).apply(app, android.widget.FrameLayout(app)); fun px(n: Int) = android.view.View.MeasureSpec.makeMeasureSpec((n * d).toInt(), android.view.View.MeasureSpec.EXACTLY)
            v.measure(px(w), px(h)); v.layout(0, 0, v.measuredWidth, v.measuredHeight); c.save(); c.translate(10 * d, y * d); v.draw(c); c.restore()
            val next = v.findViewById<android.view.View>(R.id.record_next); if (s.video != null) { assertTrue("nothing is cut off at $w x $h", next.height > 0 && (next.parent as android.view.View).bottom <= v.height); assertTrue("Next is whole at $w", next.width >= 44 * d.toInt()) }
            if (y == 12) { val one = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(one)); java.io.File("build/music-screens").mkdirs(); java.io.FileOutputStream("build/music-screens/record-preview.png").use { one.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            y += h + 14
        }
        java.io.FileOutputStream("build/music-screens/record-widget.png").use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun itsColourSuitsWhiteWords() {
        val b = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
        for (c in listOf(android.graphics.Color.WHITE, android.graphics.Color.YELLOW, android.graphics.Color.BLACK)) { b.eraseColor(c); assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(android.graphics.Color.WHITE, PlayerWidget.deep(b)) > 7.0) }
    }
}
