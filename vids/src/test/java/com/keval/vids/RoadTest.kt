package com.keval.vids

import android.content.ComponentName
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Real loading over a connection that breaks, refuses and comes back, the way it does on the road. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeApp::class)
class RoadTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeApp>()
    private val exo get() = app.player.exo
    private lateinit var road: Road

    /** Ten minutes of silence, as YouTube's servers would send it. */
    internal class Road : AutoCloseable {
        private val server = ServerSocket(0)
        val asked = CopyOnWriteArrayList<String>()
        /** Links that stopped working, by their number. */
        val dead = CopyOnWriteArrayList<Int>()
        val links = AtomicInteger()
        /** Bytes to send before the line breaks; negative for no trouble. */
        @Volatile var breakAfter = -1
        /** Bytes to send before the line goes quiet without breaking; negative for no trouble. */
        @Volatile var quietAfter = -1
        private val seconds = 600
        private val data = 8_000 * 2 * seconds
        private val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(data).array()
        fun link(id: String) = "http://127.0.0.1:${server.localPort}/$id?n=${links.incrementAndGet()}"

        init { thread(isDaemon = true) { while (true) { val s = runCatching { server.accept() }.getOrNull() ?: return@thread; thread(isDaemon = true) { runCatching { answer(s) }; runCatching { s.close() } } } } }

        private fun answer(s: Socket) {
            val lines = generateSequence { s.getInputStream().let { i -> val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0) return@let null; if (c == 10) break; if (c != 13) b.append(c.toChar()) }; b.toString() } }.takeWhile { it.isNotEmpty() }.toList()
            val path = lines[0].split(' ')[1]
            asked += path
            val out = s.getOutputStream()
            if (path.startsWith("/words")) { val b = "WEBVTT\n\n00:00:01.000 --> 00:01:30.000\nhello there\n".toByteArray(); out.write(((if ("bad" in path) "HTTP/1.1 429 Too Many Requests" else "HTTP/1.1 200 OK") + "\r\nContent-Type: text/vtt\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n").toByteArray()); out.write(b); out.flush(); return }
            if (path.substringAfter("n=").toInt() in dead) { out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
            val from = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
            val all = 44 + data
            out.write("HTTP/1.1 ${if (from > 0) "206 Partial Content" else "200 OK"}\r\nContent-Length: ${all - from}\r\nContent-Range: bytes $from-${all - 1}/$all\r\nConnection: close\r\n\r\n".toByteArray())
            var at = from; var sent = 0
            while (at < all) {
                // Cut off, as by a lost signal, not neatly ended.
                if (breakAfter in 0..sent) { out.flush(); Thread.sleep(50); s.setSoLinger(true, 0); return }
                if (quietAfter in 0..sent) { out.flush(); while (quietAfter >= 0) Thread.sleep(20); s.setSoLinger(true, 0); return }
                val piece = if (at < 44) head.copyOfRange(at, 44) else ByteArray(minOf(8_192, all - at))
                out.write(piece); at += piece.size; sent += piece.size
            }
            out.flush()
        }
        override fun close() { server.close() }
    }

    @Before fun ready() {
        road = Road()
        app.videos.sound = { road.link(it) }
        shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
    }
    @After fun stop() { app.player.close(); road.close(); app.videos.sound = null }

    private fun later(seconds: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(seconds))
    /** Like [until], with the clock running on. */
    private fun soon(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!check()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what: state ${exo.playbackState}, error ${app.player.error.value}, asked ${road.asked}"); shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60)); Thread.sleep(15) }
    }
    private fun play(id: String) = app.player.open(video(id))

    @Test fun onlySoundLoadsFarAhead() {
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        // The test's clock can run through the whole video before it's looked at, so it's counted from the start again.
        exo.pause(); exo.seekTo(0)
        runCatching { soon("minutes of it in hand") { exo.totalBufferedDuration > 240_000 } }.onFailure { error("only ${exo.totalBufferedDuration} loading ${exo.isLoading} at ${exo.currentPosition}") }
    }

    /** Captions show, and when YouTube doesn't send them the video plays all the same. */
    @Test fun captionsNeverStopTheVideo() {
        play("long1"); soon("playing") { exo.playbackState == Player.STATE_READY }; exo.pause(); exo.seekTo(5_000)
        app.player.fetchWords = { u -> (java.net.URL(u).openConnection() as java.net.HttpURLConnection).let { c -> if (c.responseCode != 200) error("${c.responseCode}"); c.inputStream.readBytes().decodeToString() } }
        val said = java.util.Collections.synchronizedList(ArrayList<String>())
        exo.addListener(object : Player.Listener { override fun onCues(c: androidx.media3.common.text.CueGroup) { c.cues.forEach { said += it.text.toString() } } })
        app.player.setCaption(com.keval.music.core.vids.Caption("English", "en", road.link("words"), "text/vtt", false))
        soon("the words, error ${exo.playerError}") { exo.playerError?.let { throw AssertionError("it stopped", it) }; "hello there" in said }
        app.player.setCaption(com.keval.music.core.vids.Caption("English", "en", road.link("wordsbad"), "text/vtt", false))
        soon("it asks") { road.asked.any { "wordsbad" in it } }; repeat(30) { later(1); Thread.sleep(10) }
        assertNull(exo.playerError); assertNull(app.player.error.value); assertEquals(Player.STATE_READY, exo.playbackState)
    }

    @Test fun aBrokenLineIsPickedUpWhereItBroke() {
        road.breakAfter = 200_000
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        // The test's clock could play it to the end meanwhile.
        exo.pause()
        soon("several breaks") { road.asked.size >= 4 }
        road.breakAfter = -1
        soon("well ahead again") { exo.totalBufferedDuration > 200_000 }
        assertNull(app.player.error.value)
        assertEquals("the same link all along", 1, road.links.get())
    }

    /** YouTube turns down the first links it gives for a video: it goes on asking, says it's loading, and shows no error. */
    @Test fun linksTurnedDownFromTheStart() {
        (1..4).forEach { road.dead += it }
        play("long1")
        soon("the first is turned down") { road.asked.isNotEmpty() }
        soon("it plays") {
            assertNull(app.player.error.value)
            assertTrue("never just standing there", app.player.loading.value || exo.playbackState == Player.STATE_BUFFERING || exo.playbackState == Player.STATE_READY || app.player.watch.value == null || exo.playerError != null || road.links.get() < 5)
            exo.playbackState == Player.STATE_READY
        }
        assertEquals(5, road.links.get())
        assertEquals(false, app.player.loading.value)
    }

    /** Another video picked while new links are on their way stays the one that plays. */
    @Test fun newLinksNeverBringBackTheVideoBefore() {
        (1..3).forEach { road.dead += it }
        play("long1")
        soon("new links are asked for") { road.links.get() >= 2 }
        play("other")
        soon("it plays") { exo.playbackState == Player.STATE_READY }
        repeat(100) { later(1); Thread.sleep(5) }
        assertEquals("other______", app.player.video.value!!.id)
        assertEquals("other______", app.player.watch.value!!.video.id)
    }

    private fun mixing(sec: Int, title: String = "", thumbs: Boolean = false, second: Boolean = true) {
        app.settings.musicMix.value = sec
        fun s(id: String) = video(id).copy(thumb = "https://lh3.googleusercontent.com/${if (thumbs) "same" else id}=w544-h544")
        val list = listOf(s("one"), s("two"))
        app.player.openSong(list[0], if (second) list else null, title)
        soon("playing") { exo.playbackState == Player.STATE_READY && exo.isPlaying }
        soon("the next one's details") { !second || app.player.details.ready("two________").also { if (!it) app.player.details.ahead("two________") } }
    }

    /** This machine's sound runs faster than time, so the fade itself is tested in MixerTest; here: the next song always comes, at full volume. */
    @Test fun withMixingOnTheNextSongAlwaysPlays() {
        mixing(8); exo.seekTo(570_000)
        soon("the next song") { app.player.video.value!!.id == "two________" }
        soon("at full volume") { exo.volume == 1f && app.player.watch.value?.video?.id == "two________" }
        app.player.openSong(video("other"))
        soon("somebody's pick") { app.player.watch.value?.video?.id == "other______" }
        repeat(20) { later(1); Thread.sleep(5) }
        assertEquals(1f, exo.volume); assertNull(app.player.error.value)
    }

    /** Off, within an album, or with nothing after it: songs end as they always did. */
    @Test fun noMixWhereItDoesntBelong() {
        mixing(0); exo.seekTo(592_000); soon("the next") { app.player.video.value!!.id == "two________" }; assertEquals(0, app.player.mixes)
        mixing(8, title = "An album", thumbs = true); exo.seekTo(592_000); soon("the next") { app.player.video.value!!.id == "two________" }; assertEquals(0, app.player.mixes)
        app.settings.musicMix.value = 8; app.player.showPicture(true); assertEquals(0, app.player.mixes)
    }

    /** YouTube's links are made for the phone's address, which changes between masts: more than once on a long video. */
    @Test fun linksThatStopWorkingAreReplacedEveryTime() {
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        repeat(4) { n ->
            road.dead += road.links.get()
            val links = road.links.get()
            // Somewhere that isn't loaded yet.
            exo.seekTo(200_000L - n * 1_000); road.breakAfter = 0; exo.stop(); exo.prepare(); road.breakAfter = -1
            soon("a new link, time ${n + 1}") { road.links.get() > links && exo.playbackState == Player.STATE_READY && app.player.error.value == null }
            assertTrue("from where it was: ${exo.currentPosition}", exo.currentPosition >= 190_000)
            // It plays well for a while in between.
            app.player.playedWell()
        }
    }

    /** The line goes quiet and never fails: after a jump there was nobody left to notice, and the circle turned for good. */
    @Test fun aLineThatGoesQuietIsLeftForAnother() {
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        road.quietAfter = 0
        exo.seekTo(448_000); exo.stop(); exo.prepare()
        soon("nothing comes") { exo.playbackState == Player.STATE_BUFFERING }
        val before = road.asked.size
        soon("asked again") { road.asked.size > before + 1 }
        road.quietAfter = -1
        soon("it goes on") { exo.playbackState == Player.STATE_READY }
        assertTrue("from where it was: ${exo.currentPosition}", exo.currentPosition >= 448_000)
        assertTrue(exo.playWhenReady)
        assertNull(app.player.error.value)
    }

    @Test fun whatComesInSlowlyIsLeftAlone() {
        val s = com.keval.vids.player.Stuck()
        var t = 0L
        repeat(60) { t += 500; assertFalse(s.check(t, true, t / 4)) }
        var helped = 0
        repeat(80) { t += 500; if (s.check(t, true, 9_000)) helped++ }
        assertEquals("sooner at first, then with longer pauses", 3, helped)
        s.well()
        assertFalse(s.check(t, false, 9_000))
    }

    @Test fun longFilesAreAskedForInPieces() {
        val all = ByteArray(95) { it.toByte() }
        val asked = ArrayList<Pair<Long, Long>>()
        val up = object : androidx.media3.datasource.BaseDataSource(true) {
            var at = 0; var end = 0
            override fun open(s: androidx.media3.datasource.DataSpec): Long { asked += s.position to s.length; at = s.position.toInt(); end = at + s.length.toInt(); return s.length }
            override fun read(b: ByteArray, o: Int, n: Int): Int { if (at >= end) return C.RESULT_END_OF_INPUT; val k = minOf(n, end - at, 7); all.copyInto(b, o, at, at + k); at += k; return k }
            override fun getUri() = null
            override fun close() {}
        }
        val ds = com.keval.vids.player.InPieces(up, 30)
        assertEquals(90, ds.open(androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://x/y"), 5, 90)))
        val got = ArrayList<Byte>(); val b = ByteArray(16)
        while (true) { val n = ds.read(b, 0, 16); if (n < 0) break; got += b.take(n) }
        assertEquals(all.drop(5), got)
        assertEquals(listOf(5L to 30L, 35L to 30L, 65L to 30L), asked)
    }

    @Test fun aCallOnlyInterrupts() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        val sound = audio.lastAudioFocusRequest.listener ?: error("no focus asked for")
        // A ring and a call: the sound stops and comes back by itself.
        sound.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); later(1)
        assertEquals(Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS, exo.playbackSuppressionReason)
        sound.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN); later(1)
        assertEquals(Player.PLAYBACK_SUPPRESSION_REASON_NONE, exo.playbackSuppressionReason)
        assertTrue(exo.playWhenReady)
        // A navigation voice: it only gets quieter for a moment.
        sound.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK); later(1)
        assertTrue(exo.playWhenReady && exo.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE)
        sound.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN); later(1)
        // Some calling apps take the sound for good.
        val am = app.getSystemService(AudioManager::class.java)
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        sound.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS); later(30)
        assertFalse(exo.playWhenReady)
        am.mode = AudioManager.MODE_NORMAL; later(3)
        assertTrue("on it goes after the call", exo.playWhenReady)
        // Another music app is another matter: that's your choice.
        (audio.lastAudioFocusRequest.listener ?: sound).onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS); later(30)
        assertFalse(exo.playWhenReady)
    }

    @Test fun pausedBeforeACallStaysPaused() {
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        exo.pause()
        val am = app.getSystemService(AudioManager::class.java)
        am.mode = AudioManager.MODE_IN_CALL; later(5); am.mode = AudioManager.MODE_NORMAL; later(5)
        assertFalse(exo.playWhenReady)
    }
}
