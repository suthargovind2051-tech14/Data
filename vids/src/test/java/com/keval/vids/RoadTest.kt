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
    private class Road : AutoCloseable {
        private val server = ServerSocket(0)
        val asked = CopyOnWriteArrayList<String>()
        /** Links that stopped working, by their number. */
        val dead = CopyOnWriteArrayList<Int>()
        val links = AtomicInteger()
        /** Bytes to send before the line breaks; negative for no trouble. */
        @Volatile var breakAfter = -1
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
            if (path.substringAfter("n=").toInt() in dead) { out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
            val from = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
            val all = 44 + data
            out.write("HTTP/1.1 ${if (from > 0) "206 Partial Content" else "200 OK"}\r\nContent-Length: ${all - from}\r\nContent-Range: bytes $from-${all - 1}/$all\r\nConnection: close\r\n\r\n".toByteArray())
            var at = from; var sent = 0
            while (at < all) {
                // Cut off, as by a lost signal, not neatly ended.
                if (breakAfter in 0..sent) { out.flush(); Thread.sleep(50); s.setSoLinger(true, 0); return }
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
        // The test's clock can run through the video faster than it's looked at, until less than this is left of it.
        exo.pause()
        runCatching { soon("minutes of it in hand") { exo.totalBufferedDuration > 240_000 } }.onFailure { error("only ${exo.totalBufferedDuration} loading ${exo.isLoading} at ${exo.currentPosition}") }
    }

    @Test fun aBrokenLineIsPickedUpWhereItBroke() {
        road.breakAfter = 200_000
        play("long1")
        soon("playing") { exo.playbackState == Player.STATE_READY }
        soon("several breaks") { road.asked.size >= 4 }
        road.breakAfter = -1
        soon("well ahead again") { exo.totalBufferedDuration > 200_000 }
        assertNull(app.player.error.value)
        assertEquals("the same link all along", 1, road.links.get())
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
