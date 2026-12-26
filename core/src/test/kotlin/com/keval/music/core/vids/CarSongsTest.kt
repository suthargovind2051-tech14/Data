package com.keval.music.core.vids

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CarSongsTest {
    private fun s(id: String, title: String = id) = MusicItem.Song(Video(id.padEnd(11, '_'), title, "Singer"))
    private fun many(p: String, n: Int) = (0 until n).map { s("$p$it") }

    private inner class Src : SongSource {
        override val appName = "Duet"
        override var signedIn = true
        override var signInEnded = false
        override var played = emptyList<Video>()
        var down = false
        var noSong = false
        var reads = 0
        val searched = ArrayList<String>()
        val albums = MusicItem.Group("FEalbums", "New albums")
        private fun net() { reads++; if (down) throw java.io.IOException("offline") }
        override fun home(): Feed<MusicShelf> {
            net()
            return Feed(listOf(MusicShelf("Quick picks", many("q", 20), rows = true), MusicShelf("New albums", (0 until 15).map { MusicItem.Group("MPRE$it", "Album $it") }, more = albums)), next = {
                net(); Feed(listOf(MusicShelf("Later", (0 until 60).map { MusicItem.Group("VLl$it", "List $it") })))
            })
        }
        override fun explore() = Feed(listOf(MusicShelf("Moods", listOf(MusicItem.Group("FEmusic_moods", "Party", params = "P")))))
        override fun library() = listOf(MusicShelf("Playlists", listOf(MusicItem.Group("VLmine", "Road trip"))))
        val opened = ArrayList<MusicItem.Group>()
        override fun open(group: MusicItem.Group): Feed<MusicShelf> {
            net(); opened += group
            return when (group.id) {
                MusicCatalog.LIKED.id -> Feed(listOf(MusicShelf("", many("like", 130), rows = true)))
                else -> Feed(listOf(MusicShelf("", many(group.id.takeLast(4), 5), rows = true)))
            }
        }
        override fun search(query: String, filter: MusicFilter): List<MusicItem> {
            net(); searched += query
            fun x(id: String, title: String, made: MusicItem.Made, place: MusicItem.Place = MusicItem.Place.LIST) = MusicItem.Song(Video(id.padEnd(11, '_'), title, "Arijit Singh"), made = made, place = place)
            if (query.startsWith("gehra hua") || query == "own thing") {
                val song = x("song", "Gehra Hua (From \"Dhurandhar\")", MusicItem.Made.SONG)
                if (filter == MusicFilter.SONGS) return if (noSong || query == "own thing") listOf(x("other", "Something else", MusicItem.Made.SONG)) else listOf(x("karaoke", "Gehra Hua Karaoke", MusicItem.Made.SONG), song)
                return listOf(x("video", "Gehra Hua", if (query == "own thing") MusicItem.Made.UPLOAD else MusicItem.Made.VIDEO, MusicItem.Place.CARD), x("slow", "Gehra Hua (Slowed + Reverb)", MusicItem.Made.UPLOAD, MusicItem.Place.MORE))
            }
            return if (query == "asha") listOf(MusicItem.Group("UCasha", "Asha"), s("asha1"))
            else listOf(MusicItem.Group("MPREx", "An album"), s("hit1", query), s("hit2"), MusicItem.Group("UCx", "A singer"), MusicItem.Group("VLx", "A list"))
        }
    }
    private val src = Src()
    private var now = 0L
    private val car = CarSongs(src) { now }
    private fun titles(id: String) = car.children(id).map { it.title }

    @Test fun `home has YouTube Music's rows, a few of each and a way to all of it`() {
        assertEquals(listOf("Home", "Recent", "Library", "Explore"), car.root(4).map { it.title })
        val home = car.children(CarSongs.HOME)
        assertEquals(12, home.count { it.group == "Quick picks" })
        val albums = home.filter { it.group == "New albums" }
        assertEquals(13, albums.size)
        assertEquals("All of New albums", albums.last().title)
        car.children(albums.last().id)
        assertEquals("FEalbums", src.opened.last().id)
        assertTrue(home.all { it.id.startsWith(CarSongs.SONG) || it.video != null })
    }

    @Test fun `a list plays through, one song goes on into its radio`() {
        val liked = car.children(CarSongs.LIBRARY).first()
        assertEquals("Liked songs", liked.title)
        val rows = car.children(liked.id)
        val q = car.queue(rows[7].id)!!
        assertEquals(7, q.index); assertEquals(130, q.videos.size); assertTrue(q.song); assertEquals("Liked songs", q.title)
        val one = car.queue(car.children(CarSongs.HOME)[3].id)!!
        assertEquals(listOf("q3".padEnd(11, '_')), one.videos.map { it.id }); assertTrue(one.song)
        // Mood pages keep what opens them, also after a restart.
        val mood = car.children(CarSongs.EXPLORE).single()
        CarSongs(src) { now }.children(mood.id)
        assertEquals("FEmusic_moods|P", src.opened.last().let { it.id + "|" + it.params })
    }

    @Test fun `every part of a long list opens`() {
        val liked = car.children(CarSongs.LIBRARY).first().id
        val all = ArrayList<String>(); var id: String? = liked
        while (id != null) { val r = car.children(id); all += r.filter { it.video != null }.map { it.title }; id = r.lastOrNull()?.takeIf { it.title == "More" }?.id }
        assertEquals((0 until 130).map { "like$it" }, all)
    }

    @Test fun `search and voice are YouTube Music's`() {
        assertEquals(listOf("Songs", "Songs", "Artists", "Albums", "Playlists"), car.search("chai").map { it.group })
        assertEquals("hit1".padEnd(11, '_'), car.voice(CarAsk.Search("kesariya"))!!.videos.single().id)
        assertEquals(5, car.voice(CarAsk.Search("asha"))!!.videos.size)
        assertEquals("Road trip", car.voice(CarAsk.Playlist("road trip"))!!.title)
        assertEquals("Road trip", car.voice(CarAsk.Search("Road Trip"))!!.title)
        assertEquals("Liked songs", car.voice(CarAsk.Liked)!!.title)
        assertNull(car.voice(CarAsk.History))
        assertTrue(car.voice(CarAsk.Anything)!!.song)
        src.played = listOf(Video("last_______", "Last"))
        assertEquals("last_______", car.resume()!!.videos.single().id)
    }

    /** The song itself, not a video or somebody's version of it, unless that's what was asked for. */
    @Test fun `voice plays the real song`() {
        fun ask(q: String) = car.voice(CarAsk.Search(q))!!.videos.single().id.trimEnd('_')
        assertEquals("song", ask("gehra hua"))
        assertEquals("slow", ask("gehra hua slowed"))
        src.noSong = true; car.forget()
        assertEquals("video", ask("gehra hua"))
        assertEquals("video", ask("own thing"))
        assertEquals(listOf("More from YouTube"), car.search("gehra hua").map { it.group }.distinct())
    }

    @Test fun `it says why there's nothing`() {
        assertEquals(listOf("Songs you play show here"), titles(CarSongs.PLAYED))
        src.signedIn = false
        assertEquals("Sign in on your phone", titles(CarSongs.LIBRARY).first())
        src.signInEnded = true; car.forget()
        assertEquals("Your YouTube sign-in ended", titles(CarSongs.LIBRARY).first())
        src.down = true
        val again = car.children(CarSongs.HOME).single()
        assertEquals("Try again", again.title)
        src.down = false
        assertTrue(car.children(again.id).size > 10)
    }

    @Test fun `a dead line keeps what was there`() {
        val had = titles(CarSongs.HOME)
        val reads = src.reads
        assertEquals(had, titles(CarSongs.HOME)); assertEquals(reads, src.reads)
        now += 11 * 60_000; src.down = true
        assertEquals(had, titles(CarSongs.HOME))
        assertFalse(src.reads == reads)
    }
}
