package com.keval.music.core

import com.keval.music.core.vids.Video
import com.keval.music.core.watch.*
import kotlin.test.*

class WatchLinkTest {
    private fun v(n: Int) = Video("id%09d".format(n), "A rather long song title that goes on for a while, number $n (Official Music Video)", "A singer & another singer", "https://www.youtube.com/channel/UCxxxxxxxxxxxxxxxxxxxxxx", "https://yt3.ggpht.com/" + "a".repeat(120), "https://lh3.googleusercontent.com/" + "b".repeat(140) + "=w544-h544", 240)

    @Test fun everythingComesBackAsItWas() {
        val now = PhoneNow(v(1), song = true, playing = true, posMs = 61_000, durMs = 240_000, volume = 7, liked = true, sleep = "30 minutes", next = listOf(v(2)))
        assertEquals(now, WatchLink.read<PhoneNow>(WatchLink.pack(now)))
        val ask = Ask(Ask.OPEN, v(3), listOf(v(3), v(4)), "Liked songs", song = true, number = 5_000)
        assertEquals(ask, WatchLink.read<Ask>(WatchLink.pack(ask)))
    }

    @Test fun aFullListFitsInAMessage() {
        val l = WatchLink.small((1..500).map(::v))
        assertEquals(WatchLink.MOST, l.size)
        assertTrue(WatchLink.pack(ListAnswer(1, l)).size < 90_000)
        assertTrue(WatchLink.pack(Ask(Ask.OPEN, l[0], l)).size < 90_000)
    }

    @Test fun rubbishAndNewerFieldsDoNoHarm() {
        assertNull(WatchLink.read<Ask>("no json".toByteArray())); assertNull(WatchLink.read<Ask>(null))
        assertEquals(Ask("pause"), WatchLink.read<Ask>("""{"what":"pause","later":"unknown"}""".toByteArray()))
    }

    @Test fun aSongTravelsWholeOrNotAtAll() {
        val dir = kotlin.io.path.createTempDirectory("songs").toFile()
        val sound = ByteArray(300_000) { (it * 7).toByte() }
        val out = java.io.ByteArrayOutputStream()
        FileStream.write(FileInfo("local:41", "My song", "Me", 200, sound.size.toLong()), byteArrayOf(1, 2, 3), sound.inputStream(), out)
        val sent = out.toByteArray()
        assertEquals("My song", FileStream.read(sent.inputStream(), dir).title)
        assertContentEquals(sound, java.io.File(dir, "local41").readBytes())
        assertContentEquals(byteArrayOf(1, 2, 3), java.io.File(dir, "local41.jpg").readBytes())
        dir.listFiles()!!.forEach { it.delete() }
        assertFails { FileStream.read(sent.copyOf(sent.size - 10).inputStream(), dir) }
        assertFails { FileStream.read("hello, no song".toByteArray().inputStream(), dir) }
        assertTrue(dir.listFiles()!!.none { it.name == "local41" || it.name.endsWith(".part") })
        assertEquals("etcpasswd", FileStream.name("../../etc/passwd"))
    }
}
