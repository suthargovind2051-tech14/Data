package com.keval.music.core.vids

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MonthsTest {
    private val file = File.createTempFile("months", ".json").also { it.delete() }
    private var key = "2026-12"
    private fun v(id: String, by: String = "Arijit Singh") = Video(id, "Title $id", by)

    @Test fun halfAMinuteCountsOnce() {
        val m = Months(file) { key }
        repeat(5) { m.heard(v("a"), 5_000) }; assertEquals(0, m.all[0].times); assertTrue(m.all[0].top.isEmpty())
        repeat(20) { m.heard(v("a"), 5_000) }; assertEquals(1, m.all[0].times); assertEquals(2, m.all[0].minutes)
        repeat(6) { m.heard(v("b", "Atif Aslam, Arijit Singh"), 5_000) }; repeat(6) { m.heard(v("a"), 5_000) }
        assertEquals(listOf("a" to 2, "b" to 1), m.all[0].top.map { it.video.id to it.times })
        assertEquals(listOf("Arijit Singh", "Atif Aslam"), m.all[0].singers.map { it.first })
        m.heard(v("a"), 5_000, again = true); repeat(5) { m.heard(v("a"), 5_000) }; assertEquals(3, m.all[0].top[0].times, "the same song again")
        m.settle(); assertEquals(m.all[0].top, Months(file) { key }.all[0].top)
        key = "2027-01"; repeat(6) { m.heard(v("c"), 5_000) }
        assertEquals(listOf("2027-01", "2026-12"), m.all.map { it.key })
        m.clear(); m.settle(); assertTrue(Months(file) { key }.all.isEmpty())
    }

    @Test fun manySongsAndABrokenFile() {
        file.writeText("{oops"); val m = Months(file) { key }; assertTrue(m.all.isEmpty())
        repeat(700) { m.heard(v("s$it"), 1_000L + it) }
        assertTrue(m.all[0].songs.size in 400..500); assertTrue(m.all[0].songs.any { it.video.id == "s699" })
        repeat(20) { n -> key = "20%02d-01".format(n + 10); m.heard(v("a"), 40_000) }; assertEquals(21, m.all.size, "the whole of last year stays for its recap")
    }

    @Test fun soundShapes() {
        assertEquals(6f, SoundShape.at(SoundShape.BASS.five(), 40)); assertEquals(1f, SoundShape.at(SoundShape.BASS.five(), 20_000)); assertEquals(4f, SoundShape.at(SoundShape.BASS.five(), 230))
        assertTrue(SoundShape.at(SoundShape.BASS.five(), 120) in 4f..6f)
        assertEquals(listOf(1.5f, -12f, 12f, 0f, 0f), SoundShape.read("1.5,-40,99,0,0")); assertEquals(listOf(0f, 0f, 0f, 0f, 0f), SoundShape.read("nonsense"))
        assertEquals("1.5,0.0,0.0,0.0,-2.0", SoundShape.write(listOf(1.5f, 0f, 0f, 0f, -2f)))
    }
}
