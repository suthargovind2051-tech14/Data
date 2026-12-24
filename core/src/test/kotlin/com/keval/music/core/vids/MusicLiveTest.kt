package com.keval.music.core.vids

import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/** Against the real YouTube Music, signed out: run with LIVE_TESTS=1. */
@EnabledIfEnvironmentVariable(named = "LIVE_TESTS", matches = "1")
class MusicLiveTest {
    private val m = MusicCatalog(OkHttpClient())
    private fun tell(what: String, p: MusicPage) {
        println("== $what: '${p.title}' by '${p.sub}' (${p.about}) art=${p.art.take(40)} next=${p.next != null} moods=${p.moods.map { it.title }}")
        p.shelves.forEach { s -> println("  [${s.title}] rows=${s.rows} ${s.items.size}: " + s.items.take(3).joinToString(" | ") { i -> (if (i is MusicItem.Group) i.kind.name else "SONG") + " " + i.title + " ~ " + i.sub + " ~ " + (i as? MusicItem.Song)?.video?.durationSec }) }
    }

    @Test fun everyPage() {
        val home = m.home().also { tell("home", it) }
        assertTrue(home.shelves.size >= 2 && home.moods.size > 5)
        home.next?.let { tell("home 2", m.more(it)) }
        tell("mood", m.home(home.moods.first { it.title == "Romance" }))
        val explore = m.explore().also { tell("explore", it) }
        assertTrue(explore.shelves.size >= 3)
        tell("charts", m.open(MusicItem.Group("FEmusic_charts", "Charts")))
        tell("category", m.open(explore.shelves.flatMap { it.items }.filterIsInstance<MusicItem.Group>().first { it.params.isNotBlank() }))
        val all = m.search("kal ho na ho").also { tell("search", it) }
        assertTrue(all.songs.any { it.title.contains("Kal Ho", true) })
        for (f in MusicFilter.entries.drop(1)) { val p = m.search("sonu nigam", f); tell(f.label, p); assertTrue(p.shelves.sumOf { it.items.size } > 5, f.label); if (f == MusicFilter.SONGS) tell("songs 2", m.searchMore(p.next!!)) }
        for (f in listOf(MusicFilter.ALBUMS, MusicFilter.ARTISTS, MusicFilter.PLAYLISTS)) {
            val g = m.search("sonu nigam", f).shelves.flatMap { it.items }.filterIsInstance<MusicItem.Group>().first()
            val p = m.open(g).also { tell("open " + g.kind, it) }
            assertTrue(p.songs.isNotEmpty() && p.title.isNotBlank(), g.toString())
        }
        val song = m.search("kal ho na ho", MusicFilter.SONGS).songs.first()
        val r = m.radio(song.id)
        println("radio of ${song.title}: " + r.take(8).map { it.title + " ~ " + it.channel })
        val rel = m.related(song.id)
        tell("related", MusicPage(rel)); println("== words: " + m.words(song.id)?.take(60))
        assertTrue(rel.isNotEmpty())
        assertTrue(r.size > 10 && r.first().id == song.id)
    }
}
