package com.keval.music.core

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaylistImportTest {
    @Test fun findsSpotifyPlaylistAndAlbumLinks() {
        assertEquals(SpotifyLinks.Ref("playlist", "37i9dQZF1DXcBWIGoYBM5M"), SpotifyLinks.find("Listen https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc"))
        assertEquals(SpotifyLinks.Ref("album", "4aawyAB9vmqN3uQ7FjRGTy"), SpotifyLinks.find("https://open.spotify.com/intl-en/album/4aawyAB9vmqN3uQ7FjRGTy"))
        assertEquals(SpotifyLinks.Ref("playlist", "37i9dQZF1DX0XUfTFmNBRM"), SpotifyLinks.find("spotify:playlist:37i9dQZF1DX0XUfTFmNBRM"))
        assertNull(SpotifyLinks.find("https://open.spotify.com/track/2sFepQNyl1WjpROruP8bJ0"))
    }

    @Test fun findsSeveralLinksSongsShortLinksAndPrivatePages() {
        val text = """
            Mine: https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc
            and https://open.spotify.com/intl-de/album/4aawyAB9vmqN3uQ7FjRGTy
            again https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M
        """
        assertEquals(
            listOf(SpotifyLinks.Ref("playlist", "37i9dQZF1DXcBWIGoYBM5M"), SpotifyLinks.Ref("album", "4aawyAB9vmqN3uQ7FjRGTy")),
            SpotifyLinks.findAll(text),
        )
        assertEquals("sp:playlist:37i9dQZF1DXcBWIGoYBM5M", SpotifyLinks.findAll(text).first().key)
        assertEquals(SpotifyLinks.Ref("track", "2sFepQNyl1WjpROruP8bJ0"), SpotifyLinks.song("https://open.spotify.com/track/2sFepQNyl1WjpROruP8bJ0?si=x"))
        assertEquals(listOf("https://spotify.link/AbCd123"), SpotifyLinks.shortLinks("Check this out https://spotify.link/AbCd123"))
        assertTrue(SpotifyLinks.isProfile("https://open.spotify.com/user/31abcxyz?si=1"))
        assertTrue(SpotifyLinks.isLiked("https://open.spotify.com/collection/tracks"))
        assertTrue(SpotifyLinks.mentions("https://spotify.link/AbCd123"))
        assertTrue(!SpotifyLinks.mentions("https://example.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
    }

    @Test fun findsYouTubePlaylistsChannelsAndPrivateLists() {
        val text = "https://music.youtube.com/playlist?list=PLabcdefghijk12345&si=zz and https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLzzzzzzzzzzzz9999"
        assertEquals(listOf("PLabcdefghijk12345", "PLzzzzzzzzzzzz9999"), YouTubeLinks.playlistIds(text))
        // Shared from a song playing in a playlist: that's the song, not the playlist.
        assertEquals(listOf("PLabcdefghijk12345"), YouTubeLinks.playlistIds(text, withSongs = false))
        assertTrue(YouTubeLinks.isPrivateList("https://music.youtube.com/playlist?list=LM"))
        assertTrue(!YouTubeLinks.isPrivateList("https://music.youtube.com/playlist?list=PLabcdefghijk12345"))
        assertEquals("https://www.youtube.com/@kevalmusic", YouTubeLinks.channel("@kevalmusic"))
        assertEquals("https://www.youtube.com/@kevalmusic", YouTubeLinks.channel("https://m.youtube.com/@kevalmusic/playlists"))
        assertEquals("https://www.youtube.com/channel/UC1234567890abcdefghij", YouTubeLinks.channel("https://music.youtube.com/channel/UC1234567890abcdefghij"))
        assertNull(YouTubeLinks.channel("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeLinks.channel("hello @ there"))
    }

    @Test fun readsTheEmbedPageOwnerCoverAndSongPages() {
        val html = """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"type":"playlist","name":"Top Hits","subtitle":"Spotify",
            "coverArt":{"sources":[{"url":"https://i.scdn.co/image/small"},{"url":"https://i.scdn.co/image/big"}]},
            "trackList":[{"title":"Housewife","subtitle":"Tate McRae","duration":208810}]}}}}}}</script></html>"""
        val list = SpotifyLinks.parseEmbed(html)!!
        assertEquals("Spotify", list.owner)
        assertEquals("https://i.scdn.co/image/big", list.art)
        assertEquals(listOf(OutsideSong("Housewife", "Tate McRae", 208)), list.songs)
        val song = """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"type":"track","name":"Kesariya","subtitle":"Arijit Singh","duration":268000}}}}}}</script></html>"""
        assertEquals(listOf(OutsideSong("Kesariya", "Arijit Singh", 268)), SpotifyLinks.parseEmbed(song)!!.songs)
    }

    @Test fun followsAShortLinkToThePlaylist() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", "/playlist/37i9dQZF1DXcBWIGoYBM5M?si=1"))
        server.enqueue(MockResponse().setBody("<html>open.spotify.com page</html>"))
        server.start()
        try {
            // The landing address is checked first; the page body after that.
            val landed = SpotifyLinks.resolveShort(server.url("/AbCd123").toString())
            assertNull(landed) // a mock host isn't open.spotify.com
            server.enqueue(MockResponse().setBody("""<meta content="https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M">"""))
            assertEquals(SpotifyLinks.Ref("playlist", "37i9dQZF1DXcBWIGoYBM5M"), SpotifyLinks.resolveShort(server.url("/x").toString()))
        } finally {
            server.shutdown()
        }
    }

    @Test fun readsTheEmbedPage() {
        val html = """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"name":"Bollywood Butter","trackList":[
            {"title":"Kesariya","subtitle":"Arijit Singh,${' '}Pritam","duration":268000},
            {"title":"","subtitle":"x"},
            {"title":"Heeriye","subtitle":"Jasleen Royal","duration":194000}]}}}}}}</script></html>"""
        val list = SpotifyLinks.parseEmbed(html)!!
        assertEquals("Bollywood Butter", list.name)
        assertEquals(listOf(OutsideSong("Kesariya", "Arijit Singh, Pritam", 268), OutsideSong("Heeriye", "Jasleen Royal", 194)), list.songs)
        assertNull(SpotifyLinks.parseEmbed("<html>nothing</html>"))
    }

    @Test fun matchesTheRealSongNotACover() {
        val song = OutsideSong("Kesariya", "Arijit Singh, Pritam", 268)
        val results = listOf(
            Track("cover000001", "Kesariya (Cover)", "Some Singer", 260),
            Track("lyric000001", "Tum Kya Mile", "Arijit Singh", 270),
            Track("real0000001", "Kesariya", "Arijit Singh", 268),
        )
        assertEquals("real0000001", SongMatch.best(song, results)?.videoId)
        assertNull(SongMatch.best(song, emptyList()))
        assertEquals("Kesariya Arijit Singh", SongMatch.query(song))
    }

    @Test fun readsMyYouTubePlaylistsWithLikesFirst() {
        val server = MockWebServer()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                if (request.getHeader("Authorization") != "Bearer tok") return MockResponse().setResponseCode(401)
                val p = request.path.orEmpty()
                return MockResponse().setBody(
                    when {
                        p.startsWith("/channels") -> """{"items":[{"contentDetails":{"relatedPlaylists":{"likes":"LL"}}}]}"""
                        p.startsWith("/playlistItems") && p.contains("part=id") -> """{"items":[],"pageInfo":{"totalResults":42}}"""
                        p.startsWith("/playlists") -> """{"items":[{"id":"PL1","snippet":{"title":"Road trip &amp; chill"},"contentDetails":{"itemCount":3}}]}"""
                        p.startsWith("/playlistItems") && !p.contains("pageToken") -> """{"items":[{"contentDetails":{"videoId":"aaaaaaaaaaa"}}],"nextPageToken":"n2"}"""
                        p.startsWith("/playlistItems") -> """{"items":[{"contentDetails":{"videoId":"bbbbbbbbbbb"}},{"contentDetails":{"videoId":"deleted0000"}}]}"""
                        p.startsWith("/videos") -> """{"items":[
                            {"id":"aaaaaaaaaaa","snippet":{"title":"Arijit Singh - Kesariya","channelTitle":"Sony Music India"},"contentDetails":{"duration":"PT4M28S"}},
                            {"id":"bbbbbbbbbbb","snippet":{"title":"Heeriye","channelTitle":"Jasleen Royal"},"contentDetails":{"duration":"PT3M14S"}}]}"""
                        else -> "{}"
                    },
                )
            }
        }
        server.start()
        val api = YouTubeAccountApi(apiBase = server.url("/").toString())
        val lists = api.myPlaylists("tok")
        assertEquals(listOf("LL", "PL1"), lists.map { it.id })
        assertEquals(42, lists.first().count)
        assertEquals("Road trip & chill", lists[1].title)
        val songs = api.songs("tok", "PL1")
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), songs.map { it.videoId })
        assertEquals(268, songs.first().durationSec)
        val e = assertFailsWith<YouTubeAccountApi.AccessException> { api.songs("expired", "PL1") }
        assertTrue(e.message!!.contains("expired"))
        server.shutdown()
    }
}
