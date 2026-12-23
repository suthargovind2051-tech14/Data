package com.keval.music.core

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeTrendingMusicLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import org.schabi.newpipe.extractor.downloader.Request as NpRequest

/** The audio stream picked for a song. [url] stops working at [expiresAtMs]. */
data class AudioSource(
    val videoId: String,
    val url: String,
    val mimeType: String,
    val codec: String,
    val bitrateKbps: Int,
    val expiresAtMs: Long,
) {
    /** "Opus · 160 kbps", shown on the player. */
    val label: String get() = "${codecName(codec, mimeType)} · $bitrateKbps kbps"

    companion object {
        fun codecName(codec: String, mimeType: String): String = when {
            codec.contains("opus", true) -> "Opus"
            codec.contains("mp4a", true) || mimeType.contains("mp4") -> "AAC"
            mimeType.contains("mpeg") -> "MP3"
            else -> codec.substringBefore('.').ifBlank { "Audio" }.uppercase()
        }
    }
}

/**
 * One picture quality of a song's video. Video-only streams ([muxed] false) play together with
 * the song's audio stream; a muxed one already has sound (low quality, a last resort).
 */
data class VideoSource(
    val height: Int,
    val fps: Int,
    val url: String,
    val mimeType: String,
    val codec: String,
    val muxed: Boolean,
    val expiresAtMs: Long,
) {
    /** "1080p", "720p60". */
    val label: String get() = "${height}p" + if (fps > 30) "$fps" else ""
}

/**
 * What Video mode plays for a song: [videoId] (the song itself, or its official music video when
 * the song is a YouTube Music "art track" whose video is only its cover), and its qualities.
 * [still] means no music video was found, so the picture is just the artwork.
 */
data class VideoPick(
    val videoId: String,
    val streams: List<VideoSource>,
    val still: Boolean,
    /** The video is the same edit as the song (same length), so the song's own album sound can play under it. */
    val sameEdit: Boolean = false,
)

/** A video found while looking for a song's music video: who really uploaded it, and how far to trust it. */
data class VideoHit(
    val track: Track,
    /** The uploader's channel (not a name read from the title). */
    val channel: String,
    /** YouTube shows a verified badge on the channel. */
    val verified: Boolean = false,
    /** From YouTube Music's own music video catalogue. */
    val catalogue: Boolean = false,
)

class YouTubeMusicException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** A YouTube playlist before it's imported: its name, who made it, its cover and how many songs. */
data class PlaylistSummary(val id: String, val title: String, val owner: String, val art: String, val count: Long)

/** A chapter of a song or long video ("0:00 Intro, 1:12 Verse 1…"), from the video's description. */
@kotlinx.serialization.Serializable
data class Chapter(val startSec: Int, val title: String)

/**
 * The whole YouTube / YouTube Music catalog without an API key, through NewPipeExtractor (the
 * library behind NewPipe). Search, suggestions, India's trending chart, related songs and the
 * best-quality audio-only stream of any song. Blocking calls; run them off the main thread.
 */
class YouTubeMusic(
    http: OkHttpClient = YouTubeApi.defaultClient(),
    country: String = "IN",
    language: String = "en",
    private val log: (String) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        init(http, country, language)
    }

    private val streams = ConcurrentHashMap<String, AudioSource>()

    /** Highest audio bitrate to pick, in kbps (0 = the best there is). Set by the app (audio quality). */
    @Volatile var audioCapKbps: () -> Int = { 0 }

    /** Audio quality changed: forget the picked streams so the next lookups pick again. */
    fun clearStreams() { streams.clear() }
    private val related = ConcurrentHashMap<String, List<Track>>()
    private val details = ConcurrentHashMap<String, Track>()
    private val artists = ConcurrentHashMap<String, Artist>()
    private val chapters = ConcurrentHashMap<String, List<Chapter>>()
    private val videos = ConcurrentHashMap<String, List<VideoSource>>()
    /** Background lookups (finding a song's music video while its page loads). */
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(3) { r -> Thread(r, "yt-video").apply { isDaemon = true } }
    /** Song id -> its music video's id ("" = it has none). */
    private val musicVideos = ConcurrentHashMap<String, String>()
    /** Songs whose music video is the same edit (same length): the album sound plays under it. */
    private val sameEdits = ConcurrentHashMap<String, Boolean>()

    /**
     * Results of one search, a page at a time, for as long as YouTube has more (no 30-song cap).
     * Each page only adds songs not already shown (other uploads of the same song are skipped).
     */
    inner class Pager internal constructor(private val query: String, private val filter: String) {
        private var extractor: org.schabi.newpipe.extractor.search.SearchExtractor? = null
        private var next: org.schabi.newpipe.extractor.Page? = null
        private val shown = mutableListOf<Track>()
        @Volatile var hasMore: Boolean = true
            private set

        /** The next page of new songs (empty when there are no more). */
        @Synchronized fun next(): List<Track> {
            if (!hasMore) return emptyList()
            val items = wrap("Search failed") {
                val ex = extractor
                if (ex == null) {
                    val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(filter), "")
                    val e = ServiceList.YouTube.getSearchExtractor(handler)
                    e.fetchPage()
                    extractor = e
                    val page = e.initialPage
                    next = if (page.hasNextPage()) page.nextPage else null
                    page.items
                } else {
                    val page = ex.getPage(next ?: return@wrap emptyList())
                    next = if (page.hasNextPage()) page.nextPage else null
                    page.items
                }
            }
            hasMore = next != null
            val fresh = (shown + toTracks(items, songs = filter == YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)).distinctSongs().drop(shown.size)
            shown += fresh
            log("pager \"$query\" +${fresh.size} (total ${shown.size}, more=$hasMore)")
            return fresh
        }
    }

    /**
     * YouTube (not YouTube Music) results for [query], page by page, with each upload's date and
     * view count, so an artist's songs can be sorted by newest, oldest or most watched.
     */
    inner class CatalogPager internal constructor(private val query: String) {
        private var extractor: org.schabi.newpipe.extractor.search.SearchExtractor? = null
        private var next: org.schabi.newpipe.extractor.Page? = null
        private val seen = HashSet<String>()
        @Volatile var hasMore: Boolean = true
            private set

        @Synchronized fun next(): List<CatalogSong> {
            if (!hasMore) return emptyList()
            val items = wrap("Search failed") {
                val ex = extractor
                if (ex == null) {
                    val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
                    val e = ServiceList.YouTube.getSearchExtractor(handler)
                    e.fetchPage()
                    extractor = e
                    val page = e.initialPage
                    next = if (page.hasNextPage()) page.nextPage else null
                    page.items
                } else {
                    val page = ex.getPage(next ?: return@wrap emptyList())
                    next = if (page.hasNextPage()) page.nextPage else null
                    page.items
                }
            }
            hasMore = next != null
            val out = items.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
                val t = toTracks(listOf(item), songs = false).firstOrNull() ?: return@mapNotNull null
                if (!seen.add(t.videoId)) return@mapNotNull null
                val at = runCatching { item.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull() ?: 0L
                CatalogSong(t, at, item.viewCount.coerceAtLeast(0))
            }
            log("catalog \"$query\" +${out.size} (more=$hasMore)")
            return out
        }
    }

    /** An artist's uploads with dates and views (for the artist page's filters). */
    fun catalogPager(query: String): CatalogPager = CatalogPager(query)

    /** All songs for [query], page by page. */
    fun songPager(query: String): Pager = Pager(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)

    /** All music videos for [query], page by page. */
    fun videoPager(query: String): Pager = Pager(query, YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS)

    /**
     * Singers similar to [artist]: from the songs YouTube plays next to two of their top songs,
     * then popular singers in the same language.
     */
    fun relatedArtists(artist: String, limit: Int = 8): List<String> {
        val top = runCatching { search(artist).filter { it.artist.contains(artist, ignoreCase = true) || it.title.contains(artist, ignoreCase = true) } }
            .getOrDefault(emptyList()).take(2)
        val next = top.flatMap { runCatching { related(it.videoId) }.getOrDefault(emptyList()) }
        val language = PersonalCatalog.languageOf(artist)?.let { PersonalCatalog.artistsFor(listOf(it)) }.orEmpty()
        return RelatedArtists.rank(artist, next, language, limit = limit).also { log("related artists for $artist -> $it") }
    }

    /** Chapters of a song (cached when its stream was looked up), or null when not looked up yet. */
    fun chapters(videoId: String): List<Chapter>? = chapters[videoId]

    /** Chapters of a song or video, looking it up if that hasn't happened yet (empty: it has none). */
    fun loadChapters(videoId: String): List<Chapter> {
        chapters[videoId]?.let { return it }
        return wrap("Couldn't load chapters") {
            val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            extractor.fetchPage()
            saveChapters(videoId, extractor)
            chapters[videoId].orEmpty()
        }
    }

    /** Length of each looked-up video (seconds), to tell whether a song and its video line up. */
    private val lengths = ConcurrentHashMap<String, Long>()

    /**
     * Chapters for a song played as audio. YouTube Music's audio version ("art track") has none,
     * but its music video often does (jukeboxes, non-stop mixes): those are used when the video
     * is the same length as the song, so every chapter lands at the right moment. Only for long
     * songs (over 8 minutes), where chapters matter; others just use their own.
     */
    fun songChapters(song: Track): List<Chapter> {
        val own = loadChapters(song.videoId)
        if (own.size >= 2 || song.durationSec < 8 * 60) return own
        val video = runCatching { musicVideo(song.videoId, song.title, song.artist) }.getOrNull() ?: return own
        if (video.videoId == song.videoId || video.still) return own
        val theirs = loadChapters(video.videoId)
        val len = lengths[video.videoId] ?: return own
        val tolerance = maxOf(5L, song.durationSec / 50)
        return if (theirs.size >= 2 && kotlin.math.abs(len - song.durationSec) <= tolerance) theirs else own
    }

    private fun saveChapters(videoId: String, extractor: org.schabi.newpipe.extractor.stream.StreamExtractor) {
        runCatching { lengths[videoId] = extractor.length }
        runCatching {
            chapters[videoId] = extractor.streamSegments.orEmpty()
                .map { Chapter(it.startTimeSeconds, TrackText.decodeHtml(it.title).trim()) }
                .filter { it.startSec >= 0 }.sortedBy { it.startSec }.distinctBy { it.startSec }
        }
    }

    /**
     * An artist's newest uploads first: their music videos and songs sorted by upload date
     * (YouTube only gives approximate dates for some, which is enough to order them).
     */
    fun latest(artist: String, limit: Int = 60): List<Track> = wrap("Couldn't load the latest songs") {
        val found = mutableListOf<CatalogSong>()
        for (q in listOf("$artist new song", "$artist songs")) {
            val p = catalogPager(q)
            repeat(2) { if (p.hasMore) found += runCatching { p.next() }.getOrDefault(emptyList()) }
        }
        ArtistCatalog.apply(found.distinctBy { it.track.videoId }, artist, ArtistCatalog.Sort.LATEST, ArtistCatalog.Kind.ALL, null)
            .map { it.track }.take(limit)
    }

    /** Songs from YouTube Music (falls back to music videos when there are no song matches). */
    fun search(query: String, limit: Int = 40): List<Track> {
        if (query.isBlank()) return emptyList()
        val songs = searchFilter(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
        if (songs.size >= 5) return songs.distinctSongs().take(limit)
        val videos = runCatching { searchFilter(query, YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS) }.getOrDefault(emptyList())
        return (songs + videos).distinctSongs().take(limit)
    }

    /** Music videos only: better for "official song" style searches and moods. */
    fun searchVideos(query: String, limit: Int = 40): List<Track> =
        searchFilter(query, YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS).take(limit)

    private fun searchFilter(query: String, filter: String): List<Track> = wrap("Search failed") {
        val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(ServiceList.YouTube, handler)
        log("search[$filter] \"$query\" -> ${info.relatedItems.size}")
        toTracks(info.relatedItems, songs = filter == YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
    }

    /** Videos for [query] with their real uploader channel and verified badge (for finding a music video). */
    private fun videoHits(query: String, filter: String): List<VideoHit> = wrap("Search failed") {
        val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(ServiceList.YouTube, handler)
        log("search[$filter] \"$query\" -> ${info.relatedItems.size}")
        info.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
            val id = VIDEO_ID.find(item.url)?.groupValues?.get(1) ?: YouTubeLinks.videoId(item.url) ?: return@mapNotNull null
            val channel = item.uploaderName.orEmpty()
            VideoHit(
                Track(id, item.name.trim(), channel, item.duration.coerceAtLeast(0)), channel,
                verified = runCatching { item.isUploaderVerified }.getOrDefault(false),
                catalogue = filter == YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS,
            )
        }.distinctBy { it.track.videoId }
    }

    /** Artists on YouTube Music matching [query], with their photos. */
    fun searchArtists(query: String, limit: Int = 12): List<Artist> = if (query.isBlank()) emptyList() else wrap("Artist search failed") {
        val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS), "")
        val info = SearchInfo.getInfo(ServiceList.YouTube, handler)
        log("artists \"$query\" -> ${info.relatedItems.size}")
        toArtists(info.relatedItems).take(limit)
    }

    /** The best match for one artist's name (cached), or null when YouTube Music doesn't know them. */
    fun artist(name: String): Artist? {
        val key = name.trim().lowercase()
        if (key.isEmpty()) return null
        artists[key]?.let { return it }
        val best = pickArtist(name, searchArtists(name, limit = 8)) ?: return null
        artists[key] = best
        return best
    }

    fun suggestions(query: String): List<String> = if (query.isBlank()) emptyList() else wrap("Suggestions failed") {
        ServiceList.YouTube.suggestionExtractor.suggestionList(query).take(8)
    }

    /** YouTube Charts' trending music videos for the configured country (India by default). */
    fun trendingChart(): List<Track> = wrap("Couldn't load the charts") {
        val extractor = ServiceList.YouTube.kioskList.getExtractorById(YoutubeTrendingMusicLinkHandlerFactory.KIOSK_ID, null)
        extractor.fetchPage()
        toTracks(extractor.initialPage.items, songs = false)
    }

    /** Songs of a YouTube / YouTube Music playlist (or album), no key needed. */
    fun playlist(playlistId: String, limit: Int = 300): Pair<String, List<Track>> =
        playlistWithInfo(playlistId, limit).let { (info, tracks) -> info.title to tracks }

    /** A playlist's name, owner and cover with its songs (public and unlisted playlists). */
    fun playlistWithInfo(playlistId: String, limit: Int = 300): Pair<PlaylistSummary, List<Track>> = wrap("Couldn't open that playlist") {
        val extractor = ServiceList.YouTube.getPlaylistExtractor("https://www.youtube.com/playlist?list=$playlistId")
        extractor.fetchPage()
        val out = mutableListOf<Track>()
        var page = extractor.initialPage
        out += toTracks(page.items, songs = false)
        while (out.size < limit && page.hasNextPage()) {
            page = extractor.getPage(page.nextPage)
            out += toTracks(page.items, songs = false)
        }
        val tracks = out.distinctBy { it.videoId }.take(limit)
        val info = PlaylistSummary(
            id = playlistId,
            title = extractor.name.orEmpty().ifBlank { "YouTube playlist" },
            owner = runCatching { TrackText.cleanChannel(extractor.uploaderName.orEmpty()) }.getOrDefault(""),
            art = runCatching { extractor.thumbnails.maxByOrNull { it.height }?.url }.getOrNull().orEmpty()
                .ifBlank { tracks.firstOrNull()?.artworkUrl.orEmpty() },
            count = runCatching { extractor.streamCount }.getOrDefault(-1L).takeIf { it >= 0 } ?: tracks.size.toLong(),
        )
        info to tracks
    }

    /**
     * The public playlists of a YouTube channel (yours is youtube.com/@yourname): YouTube Music
     * playlists set to Public show up here. Returns the channel's name and its playlists.
     */
    fun channelPlaylists(channelUrl: String, limit: Int = 60): Pair<String, List<PlaylistSummary>> = wrap("Couldn't open that channel") {
        val info = org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
        val tab = info.tabs.firstOrNull { org.schabi.newpipe.extractor.channel.tabs.ChannelTabs.PLAYLISTS in it.contentFilters }
            ?: return@wrap info.name to emptyList()
        val out = ArrayList<PlaylistSummary>()
        fun take(items: List<*>) {
            items.filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>().forEach { p ->
                val id = YouTubeLinks.parse(p.url)?.playlistId ?: return@forEach
                out += PlaylistSummary(
                    id, p.name.orEmpty().ifBlank { "Playlist" }, TrackText.cleanChannel(p.uploaderName.orEmpty()).ifBlank { info.name },
                    p.thumbnails.maxByOrNull { it.height }?.url.orEmpty(), p.streamCount,
                )
            }
        }
        val first = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getInfo(ServiceList.YouTube, tab)
        take(first.relatedItems)
        var next = if (first.hasNextPage()) first.nextPage else null
        while (out.size < limit && next != null) {
            val page = org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo.getMoreItems(ServiceList.YouTube, tab, next)
            take(page.items)
            next = if (page.hasNextPage()) page.nextPage else null
        }
        info.name to out.distinctBy { it.id }.take(limit)
    }

    /** Title, artist, length and artwork of one song (cached). */
    fun details(videoId: String): Track {
        details[videoId]?.let { return it }
        resolve(videoId)
        return details[videoId] ?: Track(videoId, "YouTube song")
    }

    /** "Up next" songs YouTube suggests after [videoId] (cached from the stream lookup). */
    fun related(videoId: String): List<Track> {
        related[videoId]?.let { return it }
        resolve(videoId)
        return related[videoId].orEmpty()
    }

    /** Highest-bitrate audio stream for a song. Cached until shortly before the link expires. */
    fun stream(videoId: String): AudioSource {
        cachedStream(videoId)?.let { return it }
        return resolve(videoId)
    }

    /** A cached stream that is still good for a while, or null. */
    fun cachedStream(videoId: String): AudioSource? =
        streams[videoId]?.takeIf { it.expiresAtMs - clock() > EXPIRY_MARGIN_MS }

    /** Forgets a stream link (e.g. after the server refused it). */
    fun invalidate(videoId: String) {
        streams.remove(videoId); videos.remove(videoId)
        musicVideos[videoId]?.takeIf { it.isNotEmpty() }?.let { streams.remove(it); videos.remove(it) }
    }

    /**
     * The picture qualities of a song's video, best first (one per height). Looked up on its own
     * page fetch so audio-only playback never waits for it; cached until the links expire.
     */
    fun videoStreams(videoId: String): List<VideoSource> {
        videos[videoId]?.takeIf { l -> l.isNotEmpty() && l.minOf { it.expiresAtMs } - clock() > EXPIRY_MARGIN_MS }?.let { return it }
        return wrap("Couldn't load this video") {
            val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            extractor.fetchPage()
            streamsFrom(videoId, extractor)
        }
    }

    /**
     * The video to show for a song. Songs from YouTube Music are usually "art tracks" (uploaded by
     * "<Artist> - Topic", auto-generated): their video is only the cover. For those, the song's
     * official music video is looked up (same song, same singer, similar length) and played instead.
     */
    fun musicVideo(videoId: String, title: String?, artist: String?): VideoPick = wrap("Couldn't load this video") {
        musicVideos[videoId]?.let { known ->
            val id = known.ifEmpty { videoId }
            return@wrap VideoPick(id, videoStreams(id), still = known.isEmpty(), sameEdit = known == videoId || sameEdits[videoId] == true)
        }
        // Look for the music video while the song's own page loads (both take a moment), so an
        // art track doesn't wait for one and then the other.
        fun searches(name: String, by: String) = listOf(
            java.util.concurrent.CompletableFuture.supplyAsync({
                runCatching { videoHits("$name $by", YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS) }.getOrDefault(emptyList())
            }, pool),
            java.util.concurrent.CompletableFuture.supplyAsync({
                runCatching { videoHits("$name $by official video", YoutubeSearchQueryHandlerFactory.VIDEOS) }.getOrDefault(emptyList())
            }, pool),
        )
        val early = if (!title.isNullOrBlank() && !artist.isNullOrBlank()) searches(title, artist) else null
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        extractor.fetchPage()
        val description = runCatching { extractor.description?.content }.getOrNull().orEmpty()
        if (!isArtTrack(extractor.uploaderName.orEmpty(), description)) {
            musicVideos[videoId] = videoId
            return@wrap VideoPick(videoId, streamsFrom(videoId, extractor), still = false, sameEdit = true)
        }
        val name = title?.takeIf { it.isNotBlank() } ?: extractor.name.orEmpty()
        val by = artist?.takeIf { it.isNotBlank() } ?: extractor.uploaderName.orEmpty().removeSuffix(" - Topic")
        val song = Track(videoId, name, by, extractor.length)
        val found = (early ?: searches(name, by)).flatMap { f -> runCatching { f.get(20, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList()) }
        val hit = pickMusicVideo(song, found)
        val match = hit?.track
        log("music video for $videoId (${song.title}) -> ${match?.videoId ?: "none"} ${match?.title.orEmpty()} by ${hit?.channel.orEmpty()}")
        if (match == null) {
            // No official video: show the song's cover rather than someone else's upload.
            musicVideos[videoId] = ""
            VideoPick(videoId, streamsFrom(videoId, extractor), still = true)
        } else {
            val same = song.durationSec > 0 && match.durationSec > 0 && kotlin.math.abs(match.durationSec - song.durationSec) <= 1
            musicVideos[videoId] = match.videoId
            sameEdits[videoId] = same
            VideoPick(match.videoId, videoStreams(match.videoId), still = false, sameEdit = same)
        }
    }

    private fun streamsFrom(videoId: String, extractor: org.schabi.newpipe.extractor.stream.StreamExtractor): List<VideoSource> {
        saveChapters(videoId, extractor)
        return run {
            val now = clock()
            val list = pickVideos(
                runCatching { extractor.videoOnlyStreams }.getOrDefault(emptyList()),
                runCatching { extractor.videoStreams }.getOrDefault(emptyList()),
                now,
            )
            // The audio link from the same lookup is fresh too.
            runCatching { pickBest(extractor.audioStreams, audioCapKbps()) }.getOrNull()?.let { best ->
                if (cachedStream(videoId) == null) streams[videoId] = AudioSource(
                    videoId, best.content, best.format?.mimeType.orEmpty(), best.codec.orEmpty(),
                    (if (best.averageBitrate > 0) best.averageBitrate else best.bitrate / 1000).coerceAtLeast(0),
                    expiryOf(best.content, now),
                )
            }
            log("video $videoId -> ${list.joinToString { it.label + "/" + it.codec.substringBefore('.') }}")
            videos[videoId] = list
            list
        }
    }

    private fun resolve(videoId: String): AudioSource = wrap("Couldn't load this song") {
        val started = clock()
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        extractor.fetchPage()
        val best = pickBest(extractor.audioStreams, audioCapKbps())
            ?: throw YouTubeMusicException("This song has no playable audio.")
        val source = AudioSource(
            videoId = videoId,
            url = best.content,
            mimeType = best.format?.mimeType.orEmpty(),
            codec = best.codec.orEmpty(),
            bitrateKbps = (if (best.averageBitrate > 0) best.averageBitrate else best.bitrate / 1000).coerceAtLeast(0),
            expiresAtMs = expiryOf(best.content, clock()),
        )
        streams[videoId] = source
        runCatching {
            val (title, artist) = TrackText.split(extractor.name, extractor.uploaderName)
            details[videoId] = Track(
                videoId = videoId,
                title = title,
                artist = artist,
                durationSec = extractor.length,
                art = extractor.thumbnails.maxByOrNull { it.height }?.url.orEmpty(),
            )
        }
        runCatching { related[videoId] = toTracks(extractor.relatedItems?.items.orEmpty(), songs = false) }
        saveChapters(videoId, extractor)
        log("stream $videoId -> ${source.label} in ${clock() - started} ms")
        source
    }

    private inline fun <T> wrap(what: String, block: () -> T): T = try {
        block()
    } catch (e: YouTubeMusicException) {
        throw e
    } catch (e: ReCaptchaException) {
        throw YouTubeMusicException("YouTube is asking for a captcha. Try again in a while.", e)
    } catch (e: Throwable) {
        // Errors too (a class missing on an old Android): never let the library take the app down.
        if (e is InterruptedException) throw e
        log("$what: $e")
        throw YouTubeMusicException("$what (${e.message ?: e.javaClass.simpleName})", e)
    }

    companion object {
        /** Re-resolve links this long before they expire. */
        const val EXPIRY_MARGIN_MS = 10 * 60_000L

        @Volatile private var initialized: String? = null

        /** NewPipe keeps one global downloader and region. */
        @Synchronized
        fun init(http: OkHttpClient, country: String, language: String) {
            val key = "$language-$country"
            if (initialized == key) return
            NewPipe.init(OkHttpDownloader(http), Localization(language, country), ContentCountry(country))
            initialized = key
        }

        /** Original-language, directly playable streams; the highest bitrate wins. */
        fun pickBest(streams: List<AudioStream>, capKbps: Int = 0): AudioStream? {
            fun kbps(s: AudioStream) = if (s.averageBitrate > 0) s.averageBitrate else s.bitrate / 1000
            val playable = streams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl && !it.content.isNullOrBlank() }
                .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
                .ifEmpty { streams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl } }
            val order = compareBy<AudioStream>({ kbps(it) }, { if (it.codec.orEmpty().contains("opus")) 1 else 0 })
            // With a cap (Normal / Data saver): the best at or under it, else the smallest there is.
            if (capKbps > 0) return playable.filter { kbps(it) in 1..capKbps }.maxWithOrNull(order) ?: playable.minWithOrNull(order)
            return playable.maxWithOrNull(order)
        }

        /**
         * One stream per picture height, best first. H.264 (avc1) where there is one, since every
         * phone decodes it in hardware; VP9 for heights H.264 doesn't come in (1440p, 4K). AV1 only
         * when nothing else exists. Muxed (picture + sound) streams are added for heights missing.
         */
        fun pickVideos(videoOnly: List<VideoStream>, muxed: List<VideoStream>, now: Long): List<VideoSource> {
            // Height and frame rate, from the stream or else its "1080p60" label.
            fun height(v: VideoStream) = v.height.takeIf { it > 0 } ?: v.resolution.orEmpty().substringBefore('p').toIntOrNull() ?: 0
            fun fps(v: VideoStream) = v.fps.takeIf { it > 0 } ?: v.resolution.orEmpty().substringAfter('p', "").toIntOrNull() ?: 30
            fun playable(v: VideoStream) = v.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && v.isUrl && !v.content.isNullOrBlank() && height(v) > 0
            fun rank(v: VideoStream): Int {
                val c = v.codec.orEmpty().lowercase()
                return when {
                    c.startsWith("avc") -> 3
                    c.startsWith("vp9") || c.startsWith("vp09") -> 2
                    c.startsWith("av01") -> 0
                    else -> 1
                }
            }
            fun source(v: VideoStream, isMuxed: Boolean) = VideoSource(
                height = height(v), fps = fps(v), url = v.content, mimeType = v.format?.mimeType.orEmpty(),
                codec = v.codec.orEmpty(), muxed = isMuxed, expiresAtMs = expiryOf(v.content, now),
            )
            val only = videoOnly.filter(::playable).groupBy(::height).mapNotNull { (_, l) ->
                l.maxWithOrNull(compareBy<VideoStream>({ rank(it) }, { fps(it) }, { it.bitrate }))
            }.map { source(it, false) }
            val heights = only.map { it.height }.toSet()
            val withSound = muxed.filter(::playable).filter { height(it) !in heights }
                .groupBy(::height).mapNotNull { (_, l) -> l.maxByOrNull { rank(it) } }.map { source(it, true) }
            return (only + withSound).sortedWith(compareByDescending<VideoSource> { it.height }.thenByDescending { it.fps })
        }

        /** An auto-generated "art track" (its video is just the cover): uploaded by "<Artist> - Topic". */
        fun isArtTrack(uploader: String, description: String): Boolean =
            uploader.endsWith(" - Topic") || description.contains("Auto-generated by YouTube") ||
                description.trimStart().startsWith("Provided to YouTube by")

        private val NOT_THE_VIDEO = listOf(
            "lyric", "slowed", "reverb", "lofi", "lo-fi", "lo fi", "8d", "16d", "cover", "reaction", "remix", "karaoke", "instrumental",
            "status", "shorts", "teaser", "vocal", "acapella", "sped up", "nightcore", "bass boost", "ringtone", "mashup", "edit",
            "piano", "guitar", "flute", "tutorial", "female version", "male version", "unplugged", "jukebox", "audio", "reprise",
            "rendition", "fan made", "fanmade", "tribute", "live", "concert", "performance", "dance", "choreography", "recreated",
            "remake", "version", "whatsapp", "aesthetic",
        )
        /** Channels that upload the official videos of Indian film and pop songs (matched at the start of the channel name). */
        private val LABELS = listOf(
            "t-series", "tseries", "sony music", "zee music", "saregama", "yrf", "tips", "speed records", "white hill", "desi music factory",
            "times music", "eros now", "venus", "shemaroo", "aditya music", "lahari", "think music", "sun music", "red ribbon",
            "coke studio", "universal music", "warner music", "geet mp3", "jjust music", "panorama music", "amara muzik",
            "desi melodies", "humble music", "jass records", "saga music", "amar audio", "rehaan records", "mass appeal",
            "azadi records", "def jam", "studio saraswati", "rdc gujarati", "jhankar music", "ekta sound", "soor mandir",
            "zee music company", "sony music india", "believe", "kalamkaar", "dreamy entertainment", "vip records", "ishtar",
        )

        private fun n(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

        /** [word] at the start of a word in [text] ("lyric" finds "Lyrics" and "Lyrical", "live" doesn't find "alive"). */
        private fun hasWord(text: String, word: String) =
            Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(word)).containsMatchIn(text)

        /**
         * The official music video for [song] among search [found], or null. It has to be the same
         * song (title), name the singer, be about as long (a little intro or outro is fine), and
         * not be a lyric video, cover, remix, live or another version (unless the song is one).
         * And it has to come from someone who can upload the official video: the singer's own
         * channel, a music label, or a verified channel (YouTube Music's catalogue counts too).
         * Anyone else's upload is never picked, even with the right title.
         */
        fun pickMusicVideo(song: Track, found: List<VideoHit>): VideoHit? {
            val key = TrackText.songKey(song.title).ifBlank { song.title.lowercase() }
            if (key.length < 2) return null
            val singer = Habits.primaryArtist(song.artist)?.let(::n).orEmpty()
            val singers = song.artist.split(",", "&", " x ", " X ", " feat", " ft.", " ft ").map { n(it) }.filter { it.length >= 3 }.ifEmpty { listOf(singer) }.filter { it.isNotEmpty() }
            val songText = song.title.lowercase()
            return found.withIndex().mapNotNull { (i, h) ->
                val c = h.track
                if (c.videoId == song.videoId) return@mapNotNull null
                val ck = TrackText.songKey(c.title).ifBlank { c.title.lowercase() }
                val sameSong = ck == key || n(ck).contains(n(key)) || (n(ck).length >= 4 && n(key).contains(n(ck))) ||
                    (n(key).length >= 4 && n(c.title).contains(n(key)))
                if (!sameSong) return@mapNotNull null
                val title = c.title.lowercase()
                val text = title + " " + h.channel.lowercase()
                if (singer.isNotEmpty() && !n(text).contains(singer)) return@mapNotNull null
                // Whole words in the video's own title ("live" isn't "alive"; a label called "... Audio" is fine).
                if (NOT_THE_VIDEO.any { hasWord(title, it) && !hasWord(songText, it) }) return@mapNotNull null
                if (song.durationSec > 0 && c.durationSec > 0 && c.durationSec !in (song.durationSec - 20)..(song.durationSec + 150)) return@mapNotNull null
                // Who uploaded it: the singer, a label, or a channel YouTube verified.
                val ch = n(h.channel)
                val singerChannel = singers.any { s -> ch == s || ch == s + "official" || ch == "official" + s || ch == s + "vevo" || ch == s + "music" || ch == s + "tv" }
                val label = ch.endsWith("vevo") || LABELS.any { ch.startsWith(n(it)) }
                val trusted = singerChannel || label || (h.verified && (h.catalogue || "official" in title))
                if (!trusted) return@mapNotNull null
                val closeLength = song.durationSec > 0 && c.durationSec > 0 && kotlin.math.abs(c.durationSec - song.durationSec) <= 5
                val score = (if (h.catalogue) 3.0 else 0.0) + (if (label) 3.0 else 0.0) + (if (singerChannel) 3.0 else 0.0) +
                    (if (h.verified) 2.0 else 0.0) + (if ("official" in title) 2.0 else 0.0) + (if ("video" in title) 1.0 else 0.0) +
                    (if (ck == key) 2.0 else 0.0) + (if (closeLength) 1.5 else 0.0) - i * 0.15
                h to score
            }.maxByOrNull { it.second }?.first
        }

        /** The quality to play: the best at or below [maxHeight] (the lowest if all are above). */
        fun pickVideo(list: List<VideoSource>, maxHeight: Int): VideoSource? =
            list.filter { it.height <= maxHeight }.maxByOrNull { it.height * 1000 + (if (it.muxed) 0 else 500) + it.fps }
                ?: list.minByOrNull { it.height }

        /** googlevideo links carry `expire=<epoch seconds>`; otherwise assume a few hours. */
        fun expiryOf(url: String, now: Long): Long =
            Regex("[?&]expire=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000)
                ?: (now + 5 * 3600_000L)

        private val VIDEO_ID = Regex("[?&]v=([A-Za-z0-9_-]{11})")

        private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

        /**
         * The real artist for [name]: among results with the same name (ignoring dots and spaces,
         * so "A.R. Rahman" = "A. R. Rahman") the one with the most fans; otherwise only a clearly
         * big channel. Fan uploads and remix channels with a similar name are skipped.
         */
        fun pickArtist(name: String, found: List<Artist>): Artist? {
            val n = norm(name)
            return found.filter { norm(it.name) == n }.maxByOrNull { it.subscribers }
                ?: found.filter { norm(it.name).contains(n) || n.contains(norm(it.name)) }.maxByOrNull { it.subscribers }?.takeIf { it.subscribers >= 100_000 }
        }

        /** Search results worth showing: drops tiny look-alike channels when a real artist is there. */
        fun relevantArtists(query: String, found: List<Artist>): List<Artist> {
            val q = norm(query)
            val words = query.lowercase().split(' ').filter { it.length >= 3 }
            val matching = found.filter { a -> val n = norm(a.name); n.isNotEmpty() && (q.contains(n) || n.contains(q) || words.any { a.name.lowercase().contains(it) }) }
            val top = matching.maxOfOrNull { it.subscribers } ?: return emptyList()
            return matching.filter { it.subscribers < 0 || it.subscribers >= 10_000 || top < 10_000 }
        }

        fun toArtists(items: List<*>): List<Artist> = items
            .filterIsInstance<ChannelInfoItem>()
            .filter { it.name.isNotBlank() }
            .map { Artist(it.name.trim(), it.url, it.thumbnails.maxByOrNull { img -> img.height }?.url.orEmpty(), it.subscriberCount) }
            .distinctBy { it.url }

        fun toTracks(items: List<*>, songs: Boolean): List<Track> = items
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { item ->
                val id = VIDEO_ID.find(item.url)?.groupValues?.get(1) ?: YouTubeLinks.videoId(item.url) ?: return@mapNotNull null
                val channel = item.uploaderName.orEmpty()
                val (title, artist) = if (songs) item.name.trim() to TrackText.cleanChannel(channel) else TrackText.split(item.name, channel)
                Track(
                    videoId = id,
                    title = title.ifBlank { item.name },
                    artist = artist,
                    durationSec = item.duration.coerceAtLeast(0),
                    // Song results come with square album art; keep video thumbnails derived from the id.
                    art = if (songs) item.thumbnails.maxByOrNull { it.height }?.url.orEmpty() else "",
                )
            }
            .distinctBy { it.videoId }
    }
}

/** NewPipe's HTTP calls, on our OkHttp client. */
private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: NpRequest): Response {
        val builder = Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .header("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
            return Response(resp.code, resp.message, resp.headers.toMultimap(), resp.body?.string(), resp.request.url.toString())
        }
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    }
}
