package com.keval.music.core

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeEngineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 11, 3, 23, 30, 0, 0, zone)
    private val nowMs = now.toInstant().toEpochMilli()
    private val day = 86_400_000L
    private fun t(id: String, title: String, artist: String, dur: Long = 240) = Track(id.padEnd(11, 'x').take(11), title, artist, dur)
    private fun listen(track: Track, daysAgo: Double, secs: Int = 235, src: String = "") = PlayEvent(track, nowMs - (daysAgo * day).toLong(), secs, src = src)

    private val romance = (1..6).map { t("r$it", "Ishq Wala Love $it", "Arijit Singh") }
    private val party = (1..6).map { t("p$it", "Bhangra Party $it", listOf("Diljit Dosanjh", "AP Dhillon", "Karan Aujla")[it % 3]) }

    // ---- Signals --------------------------------------------------------------------------------

    @Test fun gradesFollowTheTable() {
        val song = t("a", "Song", "Someone", 200)
        assertEquals(-1.0, TasteSignals.grade(PlayEvent(song, 0, 0, skipped = true)))
        assertEquals(0.0, TasteSignals.grade(PlayEvent(song, 0, 0, skipped = true, src = TasteSignals.JAM)))
        assertEquals(-0.3, TasteSignals.grade(PlayEvent(song, 0, 60, movedOn = true)))
        assertEquals(0.3, TasteSignals.grade(PlayEvent(song, 0, 60)))
        assertEquals(0.6, TasteSignals.grade(PlayEvent(song, 0, 120)))
        assertEquals(1.0, TasteSignals.grade(PlayEvent(song, 0, 195)))
        assertEquals(1.4, TasteSignals.grade(PlayEvent(song, 0, 195), replay = true))
        assertEquals(1.2, TasteSignals.grade(PlayEvent(song, 0, 120, src = "search")))
        assertEquals(0.3, TasteSignals.grade(PlayEvent(song, 0, 195, src = TasteSignals.JAM)), 1e-9)
        assertEquals(2.0, TasteSignals.actionWeight(TasteAction.LIKE))
        assertEquals(1.8, TasteSignals.actionWeight(TasteAction.DOWNLOAD))
    }

    @Test fun playingAgainTheSameDayCountsMore() {
        val song = t("a", "Song", "Someone", 200)
        val g = TasteSignals.graded(listOf(PlayEvent(song, nowMs - 3_600_000, 195), PlayEvent(song, nowMs, 195)))
        assertEquals(listOf(1.0, 1.4), g.map { it.second })
    }

    @Test fun notInterestedHidesForAWhile() {
        val song = romance[0]
        val hidden = mapOf(TasteSignals.songKey(song) to nowMs + day, TasteSignals.artistKey("AP Dhillon") to nowMs - 1)
        assertTrue(TasteSignals.isHidden(song, hidden, nowMs))
        assertFalse(TasteSignals.isHidden(party[0], hidden, nowMs)) // that one has run out
        assertTrue(TasteSignals.isHidden(party[1], mapOf(TasteSignals.featureKey("mood:party") to nowMs + day), nowMs))
    }

    @Test fun cornersAreNamedByWhatTheyAre() {
        val events = romance.flatMap { s -> (1..3).map { listen(s, it.toDouble()) } } + party.flatMap { s -> (1..2).map { listen(s, it.toDouble()) } }
        val corners = Corners.of(events, nowMs)
        val names = corners.map { it.name }
        assertEquals("Arijit Romance", names.first(), "$names")
        assertTrue("Punjabi Party" in names, "$names")
        assertTrue(corners.first().matches(t("x", "Dil Ka Ishq", "Jubin Nautiyal")))
    }

    // ---- Home -----------------------------------------------------------------------------------

    private fun input(events: List<PlayEvent>, related: Map<String, List<Track>> = emptyMap(), hidden: Map<String, Long> = emptyMap(), liked: List<Track> = emptyList(), pins: List<DialItem> = emptyList()) =
        HomeInput(events = events, now = now, related = related, hidden = hidden, liked = liked, pins = pins, charts = (1..10).map { t("c$it", "Chart song $it", "Chart Singer $it") })

    @Test fun speedDialIsTwoRowsOfThree() {
        val events = (romance + party).flatMap { s -> (1..4).map { listen(s, it * 0.7) } }
        val pin = DialItem(DialItem.PLAYLIST, "road", "Road trip")
        val dial = HomeEngine.build(input(events, liked = listOf(romance[0]), pins = listOf(pin))).speedDial
        assertEquals(6, dial.size)
        assertEquals("road", dial[0].id)
        assertTrue(dial[0].pinned)
        assertEquals(DialItem.LIKED, dial[1].kind)
        assertTrue(dial.count { it.kind == DialItem.SONG } <= 3)
        assertTrue(dial.count { it.kind == DialItem.ARTIST } <= 2)
        assertEquals(dial.size, dial.map { it.key }.distinct().size)
    }

    @Test fun newListenersStillGetAFullHome() {
        val model = HomeEngine.build(input(emptyList()))
        assertEquals(6, model.speedDial.size) // charts fill in
        assertTrue(model.shelves.any { it.id == "charts" })
    }

    @Test fun hiddenSongsNeverShowAndFreshFindsAreNew() {
        val events = romance.flatMap { s -> (1..3).map { listen(s, it.toDouble()) } }
        val newSongs = (1..30).map { t("n$it", "Pyaar Ka Gaana $it", "Singer $it") }
        val related = romance.associate { it.videoId to newSongs.shuffled(java.util.Random(it.videoId.hashCode().toLong())) }
        val hidden = mapOf(TasteSignals.songKey(newSongs[0]) to nowMs + 10 * day)
        val model = HomeEngine.build(input(events, related, hidden))
        val all = model.shelves.flatMap { it.tracks } + model.shelves.flatMap { s -> s.mixes.flatMap { it.tracks } }
        assertFalse(newSongs[0] in all)
        val fresh = model.shelves.first { it.id == "fresh" }.tracks
        assertTrue(fresh.none { it in romance })
        assertTrue(fresh.size >= 8)
        // Mixes: one per corner, half known and half new.
        val mix = model.shelves.first { it.id == "mixes" }.mixes.first()
        assertTrue(mix.tracks.any { it in romance } && mix.tracks.any { it in newSongs }, "${mix.tracks.map { it.title }}")
    }

    @Test fun mixesStayTheSameAllDay() {
        val events = romance.flatMap { s -> (1..3).map { listen(s, it.toDouble()) } }
        val related = romance.associate { it.videoId to (1..20).map { i -> t("n$i", "Dil Song $i", "Singer $i") } }
        val first = HomeEngine.build(input(events, related))
        val again = HomeEngine.build(input(events + listen(romance[0], 0.01), related).copy(cache = first.cache))
        assertEquals(first.cache.mixes, again.cache.mixes)
    }

    @Test fun forgottenFavouritesSayWhen() {
        val old = t("o1", "Purana Gaana", "Kishore Kumar")
        val old2 = t("o2", "Aur Ek Gaana", "Kishore Kumar")
        val old3 = t("o3", "Teesra Gaana", "Lata Mangeshkar")
        val events = listOf(old, old2, old3).flatMap { s -> (0..3).map { listen(s, 70.0 + it) } } + romance.map { listen(it, 1.0) }
        val shelf = HomeEngine.build(input(events)).shelves.first { it.id == "forgotten" }
        assertTrue(shelf.caption.startsWith("YOU LOVED THESE IN "), shelf.caption)
        assertEquals("Kishore Kumar · 4 plays", shelf.notes[old.videoId])
    }

    @Test fun blendKeepsTheShareOfNewSongs() {
        val known = (1..20).map { t("k$it", "Known $it", "K Singer $it") }
        val new = (1..20).map { t("n$it", "New $it", "N Singer $it") }
        val out = HomeEngine.blend(known, new, 0.5, 20, emptyList(), 0.0)
        assertEquals(20, out.size)
        assertEquals(10, out.count { it in new })
        // Spread through the list, not all at the end.
        assertTrue(out.take(6).any { it in new } && out.take(6).any { it in known })
    }

    @Test fun noSongOnTwoShelves() {
        val a = (1..6).map { t("a$it", "Song A$it", "S$it") }
        val shelves = listOf(
            HomeShelf("one", HomeShelf.Kind.CAROUSEL, "One", "", a),
            HomeShelf("two", HomeShelf.Kind.CAROUSEL, "Two", "", a.take(3) + (1..5).map { t("b$it", "Song B$it", "T$it") }),
            HomeShelf("three", HomeShelf.Kind.CAROUSEL, "Three", "", a.take(5)),
        )
        val out = HomeEngine.dedupe(shelves)
        assertEquals(listOf("one", "two"), out.map { it.id })
        assertTrue(out[1].tracks.none { it in a })
    }

    // ---- Shelf order ----------------------------------------------------------------------------

    @Test fun shelvesYouPlayFromMoveUp() {
        val ids = listOf("quick", "mixes", "fresh", "moment", "charts")
        var stats = ShelfStats()
        assertEquals(ids, ShelfBandit.order(ids, stats, "night"))
        repeat(12) {
            stats = ShelfBandit.shown(stats, "night", ids)
            stats = ShelfBandit.played(stats, "night", "charts")
        }
        val night = ShelfBandit.order(ids, stats, "night")
        assertEquals("charts", night.first(), "$night")
        // A morning with no history of its own leans a little on nights: charts move up there too.
        assertTrue(ShelfBandit.order(ids, stats, "morning").indexOf("charts") < 4)
        assertEquals("night", ShelfBandit.bucket(23))
        assertEquals("morning", ShelfBandit.bucket(7))
    }
}
