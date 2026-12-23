package com.keval.music.core

import com.keval.music.core.ArtistCatalog.Kind
import com.keval.music.core.ArtistCatalog.Sort
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistCatalogTest {
    private fun song(id: String, title: String, year: Int, views: Long, secs: Long = 240, artist: String = "Aditya Gadhvi") =
        CatalogSong(Track(id.padEnd(11, 'x'), title, artist, secs), LocalDate.of(year, 6, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), views)

    private val all = listOf(
        song("a", "Khalasi | Aditya Gadhvi", 2023, 300_000_000),
        song("b", "Gotilo | Aditya Gadhvi", 2022, 50_000_000),
        song("c", "Khalasi Remix | Aditya Gadhvi", 2024, 2_000_000),
        song("d", "Mor Bani Thanghat Kare Live | Aditya Gadhvi", 2024, 9_000_000),
        song("e", "Aditya Gadhvi Non Stop Garba Jukebox", 2023, 5_000_000, secs = 3600),
        song("f", "Short clip Aditya Gadhvi", 2025, 10_000_000, secs = 30),
        song("g", "News about Aditya Gadhvi concert", 2026, 1_000, secs = 300, artist = "News 18"),
        song("h", "Radha Ne Kaan Kare Vaat | Aditya Gadhvi", 2025, 9_800_000),
        song("i", "Unrelated song", 2025, 99_000_000, artist = "Someone Else"),
    )

    @Test fun popularIsMostWatchedAndOnlyTheirs() {
        val list = ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.POPULAR, Kind.ALL, null).map { it.track.title }
        assertEquals("Khalasi | Aditya Gadhvi", list.first())
        // No shorts, no jukebox in "All", no other artists.
        assertEquals(false, list.any { "Short" in it || "Jukebox" in it || it == "Unrelated song" })
    }

    @Test fun sortAndYearCombine() {
        val popular2024 = ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.POPULAR, Kind.ALL, 2024).map { it.track.videoId.take(1) }
        assertEquals(listOf("d", "c"), popular2024)
        val latest = ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.LATEST, Kind.ALL, null).map { it.track.videoId.take(1) }
        assertEquals("h", latest.first())
        assertEquals(false, "g" in latest)
        val oldest = ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.OLDEST, Kind.ALL, null).map { it.track.videoId.take(1) }
        assertEquals("b", oldest.first())
    }

    @Test fun kinds() {
        assertEquals(listOf("c"), ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.POPULAR, Kind.REMIX, null).map { it.track.videoId.take(1) })
        assertEquals(listOf("d"), ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.POPULAR, Kind.LIVE, null).map { it.track.videoId.take(1) })
        assertEquals(listOf("e"), ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.POPULAR, Kind.JUKEBOX, null).map { it.track.videoId.take(1) })
        val originals = ArtistCatalog.apply(all, "Aditya Gadhvi", Sort.POPULAR, Kind.ORIGINAL, null).map { it.track.videoId.take(1) }
        assertEquals(false, "c" in originals || "d" in originals || "e" in originals)
    }

    @Test fun queryNamesKindAndYear() {
        assertEquals("Aditya Gadhvi remix 2024", ArtistCatalog.query("Aditya Gadhvi", Kind.REMIX, 2024))
        assertEquals("Aditya Gadhvi songs", ArtistCatalog.query("Aditya Gadhvi", Kind.ALL, null))
    }
}
