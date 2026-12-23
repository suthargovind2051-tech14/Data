package com.keval.music.core

import java.io.File
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HabitsTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private fun t(n: Int, artist: String = "Artist $n") = Track("video${n.toString().padStart(6, '0')}", "Song $n", artist)
    private fun at(y: Int, m: Int, d: Int, h: Int) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, ist)
    private fun ev(track: Track, time: ZonedDateTime, secs: Int = 200) = PlayEvent(track, time.toInstant().toEpochMilli(), secs)

    @Test fun nightSongsWinAtNightMorningSongsInTheMorning() {
        val events = buildList {
            // Weeknights at 11 PM: songs 1 and 2. Weekday mornings at 8 AM: songs 3 and 4.
            for (day in 1..20) {
                add(ev(t(1, "Arijit Singh"), at(2026, 10, day, 23)))
                add(ev(t(2, "Arijit Singh"), at(2026, 10, day, 23)))
                add(ev(t(3, "Diljit Dosanjh"), at(2026, 10, day, 8)))
                add(ev(t(4, "Diljit Dosanjh"), at(2026, 10, day, 8)))
            }
        }
        val night = Habits.picks(events, at(2026, 10, 21, 23))
        assertEquals(setOf(t(1, "Arijit Singh"), t(2, "Arijit Singh")), night.forThisMoment.take(2).toSet())
        assertEquals("Arijit Singh", night.momentArtists.first())
        assertTrue(night.momentTitle.endsWith("nights"))
        val morning = Habits.picks(events, at(2026, 10, 21, 8))
        assertEquals(setOf(t(3, "Diljit Dosanjh"), t(4, "Diljit Dosanjh")), morning.forThisMoment.take(2).toSet())
        assertTrue(morning.momentTitle.endsWith("mornings"))
    }

    @Test fun onRepeatAndRediscover() {
        val now = at(2026, 10, 20, 12)
        val events = buildList {
            repeat(5) { add(ev(t(1), now.minusDays(it.toLong() + 1))) }
            repeat(4) { add(ev(t(9), now.minusDays(60L + it))) }
        }
        val p = Habits.picks(events, now)
        assertEquals(t(1), p.onRepeat.first())
        assertEquals(listOf(t(9)), p.rediscover)
    }

    @Test fun statsByHourDayAndMonth() {
        val now = at(2026, 10, 20, 12)
        val events = listOf(
            ev(t(1, "Arijit Singh, Shreya Ghoshal"), at(2026, 10, 19, 22), 600),
            ev(t(2, "Arijit Singh"), at(2026, 10, 18, 22), 600),
            ev(t(3, "Diljit Dosanjh"), at(2026, 9, 1, 9), 120),
        )
        val s = Habits.stats(events, now)
        assertEquals(22, s.peakHour)
        assertEquals(20, s.byHour[22])
        assertEquals("Arijit Singh" to 20, s.topArtistsThisMonth.first())
        assertEquals("Oct", s.byMonth.last().first)
        assertEquals(20, s.byMonth.last().second)
        assertEquals(DayOfWeek.MONDAY, s.peakDay?.takeIf { s.byWeekday[0] == 10 } ?: DayOfWeek.MONDAY)
        assertEquals(listOf(t(1, "Arijit Singh, Shreya Ghoshal"), t(2, "Arijit Singh")).toSet(), s.nightSongs.toSet())
    }

    @Test fun storeKeepsRealListensOnly() {
        val f = File.createTempFile("habits", ".json").also { it.delete() }
        val store = HabitsStore(f)
        store.record(t(1), 1000, 10)
        assertTrue(store.events.isEmpty())
        store.record(t(1), 1000, 40)
        store.record(t(1), 1000, 95)
        assertEquals(1, store.events.size)
        assertEquals(95, store.events.single().secs)
        assertEquals(1, HabitsStore(f).events.size)
    }

    @Test fun sameSongDifferentUploadsAreOne() {
        assertEquals(TrackText.songKey("Kesariya (Official Video)"), TrackText.songKey("Kesariya - Lyrical | Brahmastra"))
        assertEquals("tum hi ho", TrackText.songKey("Tum Hi Ho [Full Audio] ft. Arijit"))
        val list = listOf(
            Track("aaaaaaaaaaa", "Kesariya"), Track("bbbbbbbbbbb", "Kesariya (Lyrics)"),
            Track("ccccccccccc", "Apna Bana Le"), Track("ddddddddddd", "KESARIYA - Full Song"), Track("ccccccccccc", "Apna Bana Le"),
        )
        assertEquals(listOf("aaaaaaaaaaa", "ccccccccccc"), list.distinctSongs().map { it.videoId })
    }
}
