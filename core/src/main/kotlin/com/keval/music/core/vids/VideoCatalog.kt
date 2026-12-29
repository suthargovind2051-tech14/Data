package com.keval.music.core.vids

import com.keval.music.core.TrackText
import com.keval.music.core.VideoSource
import com.keval.music.core.YouTubeLinks
import com.keval.music.core.YouTubeMusic
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

data class Chapter(val title: String, val startSec: Int)
data class Caption(val language: String, val tag: String, val url: String, val mime: String, val auto: Boolean)
data class Comment(
    /** YouTube's id for the comment (to reply to it). */
    val id: String,
    val author: String,
    val avatar: String,
    val text: String,
    val likes: Int,
    val time: String,
    val replies: Int,
    val pinned: Boolean,
    val hearted: Boolean,
)

/** Everything the watch page needs. */
data class Watch(
    val video: Video,
    val description: String,
    val likes: Long,
    val subscribers: Long,
    val chapters: List<Chapter>,
    val related: List<Video>,
    /**
     * Every picture stream: each size in every frame rate and codec YouTube has (H.264, VP9,
     * AV1, HDR), biggest first; the player picks what the device decodes best. Sound comes
     * separately unless [VideoSource.muxed].
     */
    val sources: List<VideoSource>,
    val audioUrl: String,
    val audioMime: String,
    val audioKbps: Int,
    /** Live streams play from this (adaptive) instead. */
    val hls: String,
    val captions: List<Caption>,
    val ageLimit: Int,
    /** The same sound in smaller sizes, for songs: about 130 kbps, and about 70. */
    val audioNormal: String = "",
    val audioLow: String = "",
    /** Small pictures of what's where, when YouTube has them. */
    val glances: Glances? = null,
)

/** What a video's page says beside the video. */
data class About(val likes: Long, val subscribers: Long, val avatar: String, val verified: Boolean, val uploaded: String, val uploadedAt: Long, val chapters: List<Chapter>, val related: List<Video>)

internal fun Watch.with(a: About) = copy(
    video = video.copy(channelAvatar = a.avatar, verified = a.verified, uploaded = a.uploaded, uploadedAt = a.uploadedAt),
    likes = a.likes, subscribers = a.subscribers, chapters = a.chapters, related = a.related.filter { it.id != video.id },
)

/** The signs a play's own number is made of. */
private const val CPN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

/** Reads YouTube's short answer about a video. */
internal object Links {
    private val json = kotlinx.serialization.json.Json
    private fun kotlinx.serialization.json.JsonObject.s(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
    private fun kotlinx.serialization.json.JsonObject.o(k: String) = this[k] as? kotlinx.serialization.json.JsonObject
    private fun kotlinx.serialization.json.JsonObject.l(k: String) = (this[k] as? kotlinx.serialization.json.JsonArray).orEmpty().filterIsInstance<kotlinx.serialization.json.JsonObject>()

    private val KINDS = mapOf("251" to 160L, "140" to 128L, "250" to 70L, "249" to 50L, "139" to 48L, "600" to 35L, "599" to 30L)

    fun read(id: String, text: String, now: Long): Watch? {
        val all = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: return null
        val r = all.o("playerResponse") ?: all
        if (r.o("playabilityStatus")?.s("status") != "OK") return null
        val said = r.o("videoDetails")
        if (said?.s("videoId").let { it != null && it != id }) return null
        val data = r.o("streamingData") ?: return null
        val until = now + (data.s("expiresInSeconds")?.toLongOrNull() ?: 21_000) * 1000
        val files = data.l("adaptiveFormats").filter { !it.s("url").isNullOrBlank() }
        fun codec(f: kotlinx.serialization.json.JsonObject) = f.s("mimeType").orEmpty().substringAfter("codecs=\"", "").substringBefore('"')
        val pictures = files.filter { it.s("mimeType").orEmpty().startsWith("video/") }.mapNotNull { f ->
            VideoSource(f.s("height")?.toIntOrNull() ?: return@mapNotNull null, f.s("fps")?.toIntOrNull() ?: 30, f.s("url")!!, f.s("mimeType")!!.substringBefore(';'), codec(f), false, until)
        }.sortedByDescending { it.height }
        if (pictures.isEmpty()) return null
        // Dubbed tracks stand beside the original one, and versions with the loud parts turned down beside each.
        val sounds = files.filter { it.s("mimeType").orEmpty().startsWith("audio/") }
            .let { l -> l.filter { it.o("audioTrack")?.s("audioIsDefault") != "false" }.ifEmpty { l } }
            .let { l -> l.filter { it.s("isDrc") != "true" }.ifEmpty { l } }
        // What each kind stands for, as YouTube names them; how much one song really takes says little about how good it is.
        fun kbps(f: kotlinx.serialization.json.JsonObject) = KINDS[f.s("itag")] ?: ((f.s("bitrate")?.toLongOrNull() ?: 0) / 1000)
        fun upTo(most: Long) = (sounds.filter { kbps(it) in 1..most }.maxByOrNull(::kbps) ?: sounds.minByOrNull(::kbps))?.s("url").orEmpty()
        val sound = sounds.maxByOrNull(::kbps)
        val live = said?.s("isLive") == "true"
        val words = r.o("captions")?.o("playerCaptionsTracklistRenderer")?.l("captionTracks").orEmpty().mapNotNull { c ->
            val url = c.s("baseUrl") ?: return@mapNotNull null
            Caption(c.o("name")?.let(com.keval.music.core.yt.YtParse::text).orEmpty(), c.s("languageCode").orEmpty(), url.replace(Regex("&fmt=[^&]*"), "") + "&fmt=vtt", "text/vtt", c.s("kind") == "asr")
        }
        val hls = if (live) data.s("hlsManifestUrl").orEmpty() else ""
        val by = said?.s("channelId").orEmpty()
        val pictured = said?.o("thumbnail")?.l("thumbnails").orEmpty().mapNotNull { t -> t.s("url")?.let { it to (t.s("width")?.toIntOrNull() ?: 0) } }
        return Watch(
            Video(
                id, said?.s("title").orEmpty(), said?.s("author").orEmpty(), if (by.isBlank()) "" else "https://www.youtube.com/channel/$by",
                thumb = (pictured.filter { it.second >= 720 }.minByOrNull { it.second } ?: pictured.maxByOrNull { it.second })?.first.orEmpty(),
                durationSec = if (live) 0 else said?.s("lengthSeconds")?.toLongOrNull() ?: 0, views = said?.s("viewCount")?.toLongOrNull() ?: -1, live = live,
            ),
            said?.s("shortDescription").orEmpty().trim(), -1, -1, emptyList(), emptyList(), if (hls.isBlank()) pictures else emptyList(),
            if (hls.isBlank()) sound?.s("url").orEmpty() else "", sound?.s("mimeType").orEmpty().substringBefore(';'), sound?.let(::kbps)?.toInt() ?: 0, hls, words, 0,
            audioNormal = if (hls.isBlank()) upTo(135) else "", audioLow = if (hls.isBlank()) upTo(75) else "",
            glances = r.o("storyboards")?.o("playerStoryboardSpecRenderer")?.s("spec")?.let { Glances.pick(sheets(it)) },
        )
    }

    /** The small pictures of what's where: "address|width#height#count#across#down#every ms#name#sign|...". */
    internal fun sheets(spec: String): List<Glances> {
        val parts = spec.split('|')
        return parts.drop(1).mapIndexedNotNull { level, p ->
            val v = p.split('#'); if (v.size < 8) return@mapIndexedNotNull null
            val n = v.take(6).map { it.toIntOrNull() ?: return@mapIndexedNotNull null }
            if (n[2] <= 0 || n[3] <= 0 || n[4] <= 0) return@mapIndexedNotNull null
            val base = parts[0].replace("\$L", "$level").replace("\$N", v[6]) + "&sigh=" + v[7]
            val many = (n[2] + n[3] * n[4] - 1) / (n[3] * n[4])
            Glances(if ("\$M" in base) (0 until many).map { base.replace("\$M", "$it") } else listOf(base), n[0], n[1], n[3], n[4], n[2], n[5])
        }
    }
}

data class ChannelPage(val channel: Channel, val banner: String, val description: String, val tabs: List<String>) {
    internal var handlers: Map<String, ListLinkHandler> = emptyMap()
}

open class VidsException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** YouTube gives this connection no videos for a while ("Sign in to confirm you're not a bot"): asking on only makes it longer. */
class RefusedException(cause: Throwable? = null) : VidsException(WORDS, cause) {
    companion object {
        const val WORDS = "YouTube isn't giving videos to this connection right now, because of too many requests. It usually passes by itself. Try again later, or on another connection."
        private val SAID = Regex("(?i)not a bot|blocked anonymous|captcha")
        fun means(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(6).any { it is RefusedException || it is ReCaptchaException || SAID.containsMatchIn(it.message.orEmpty()) }
        fun means(answer: String): Boolean = SAID.containsMatchIn(answer.take(4_000))
    }
}

/** The tab names a channel can have, in the order they show. */
object ChannelTab {
    const val VIDEOS = "Videos"
    const val SHORTS = "Shorts"
    const val LIVE = "Live"
    const val PLAYLISTS = "Playlists"
    val ORDER = listOf(VIDEOS, SHORTS, LIVE, PLAYLISTS)
}

enum class SearchFilter(val label: String, internal val filter: String?) {
    ALL("All", YoutubeSearchQueryHandlerFactory.ALL),
    VIDEOS("Videos", YoutubeSearchQueryHandlerFactory.VIDEOS),
    CHANNELS("Channels", YoutubeSearchQueryHandlerFactory.CHANNELS),
    PLAYLISTS("Playlists", YoutubeSearchQueryHandlerFactory.PLAYLISTS),
}

/**
 * YouTube's public catalogue for the Vids app, without an account or API key: trending lists,
 * search, the watch page with every quality, comments and channels. All calls block; run them
 * off the main thread.
 */
open class VideoCatalog(
    http: OkHttpClient, private val country: String = "IN", private val language: String = "en",
    /** The pages around the videos; shared with the app, so one is never asked for twice. */
    private val pages: Extras = Extras(http, country, language),
) {
    init {
        YouTubeMusic.init(http, country, language)
    }

    /** The lists YouTube offers ("live", "trending_music", ...). */
    fun kiosks(): Set<String> = runCatching { ServiceList.YouTube.kioskList.availableKiosks }.getOrDefault(emptySet())

    /** A trending list by id, or the default one. */
    open fun kiosk(id: String? = null): Feed<Video> = wrap("Couldn't load this list") {
        val list = ServiceList.YouTube.kioskList
        val ex = if (id == null) list.getDefaultKioskExtractor() else list.getExtractorById(id, null)
        pages(ex) { (it as? StreamInfoItem)?.let(::video) }
    }

    open fun search(query: String, filter: SearchFilter = SearchFilter.ALL): Feed<Hit> = wrap("Couldn't search") {
        val ex = ServiceList.YouTube.getSearchExtractor(query, listOfNotNull(filter.filter), "")
        pages(ex, ::hit)
    }

    open fun suggestions(query: String): List<String> =
        if (query.isBlank()) emptyList()
        else runCatching { ServiceList.YouTube.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList()).take(10)

    /**
     * Everything about a video, in three requests: two for the video, and its page. YouTube refuses
     * a connection that asks for too much, so [longWay] with its seven is only for what this can't
     * open (a premiere, a stream that just ended), and never when YouTube refused.
     */
    open fun watch(id: String): Watch {
        val page = java.util.concurrent.CompletableFuture.supplyAsync { about(id) }
        val w = try { player(id) } catch (e: RefusedException) { throw e } catch (e: java.io.IOException) { throw VidsException("Couldn't open this video. ${VidsText.reason(e)}", e) } ?: return longWay(id)
        // The video doesn't wait long for what's written under it.
        val a = runCatching { page.get(PAGE_MS, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull() ?: return w
        return w.with(a)
    }

    /** What's on the page of a video, or null. Asks nothing of the player, so it can't be refused for that. */
    private fun about(id: String): About? = runCatching { pages.about(id) }.getOrNull()

    /** What YouTube suggests to anyone after a video. */
    open fun related(id: String): List<Video> = about(id)?.related.orEmpty()

    /** The player's own answer about a video: two requests. Null when it has nothing to play. */
    private fun player(id: String): Watch? {
        val said = try {
            com.grack.nanojson.JsonWriter.string(org.schabi.newpipe.extractor.services.youtube.YoutubeStreamHelper.getVisionOsPlayerResponse(
                org.schabi.newpipe.extractor.localization.ContentCountry(country), org.schabi.newpipe.extractor.localization.Localization(language, country), id, (1..16).map { CPN.random() }.joinToString("")))
        } catch (e: Throwable) {
            if (e is InterruptedException) throw e
            if (RefusedException.means(e)) throw RefusedException(e)
            if (e is java.io.IOException) throw e
            return null
        }
        return runCatching { Links.read(id, said, System.currentTimeMillis()) }.getOrNull().also { if (it == null && RefusedException.means(said)) throw RefusedException() }
    }

    private fun longWay(id: String): Watch = wrap("Couldn't open this video") {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        val live = info.streamType == StreamType.LIVE_STREAM
        val now = System.currentTimeMillis()
        val sources = allSources(
            runCatching { info.videoOnlyStreams }.getOrDefault(emptyList()),
            runCatching { info.videoStreams }.getOrDefault(emptyList()),
            now,
        )
        val audio = runCatching { YouTubeMusic.pickBest(info.audioStreams) }.getOrNull()
        val hls = if (live) info.hlsUrl.orEmpty() else ""
        if (sources.isEmpty() && hls.isBlank()) throw VidsException("This video can't be played here.")
        val at = runCatching { info.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull() ?: 0
        val video = Video(
            id = id,
            uploaded = VidsText.uploaded(info.textualUploadDate.orEmpty(), at),
            title = TrackText.decodeHtml(info.name.orEmpty()),
            channel = info.uploaderName.orEmpty(),
            channelUrl = info.uploaderUrl.orEmpty(),
            channelAvatar = best(info.uploaderAvatars, 88),
            thumb = best(info.thumbnails, 720),
            durationSec = info.duration.coerceAtLeast(0),
            views = info.viewCount,
            uploadedAt = runCatching { info.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull() ?: 0,
            live = live,
            verified = runCatching { info.isUploaderVerified }.getOrDefault(false),
        )
        Watch(
            video = video,
            description = text(info.description),
            likes = info.likeCount,
            subscribers = info.uploaderSubscriberCount,
            chapters = info.streamSegments.orEmpty().map { Chapter(it.title.orEmpty(), it.startTimeSeconds) },
            related = info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>().mapNotNull(::video).filter { it.id != id }.distinctBy { it.id },
            sources = sources,
            audioUrl = audio?.content.orEmpty(),
            audioMime = audio?.format?.mimeType.orEmpty(),
            audioKbps = audio?.let { if (it.averageBitrate > 0) it.averageBitrate else it.bitrate / 1000 } ?: 0,
            hls = hls,
            captions = info.subtitles.orEmpty().filter { it.isUrl && !it.content.isNullOrBlank() }.map {
                Caption(it.displayLanguageName.orEmpty(), it.languageTag.orEmpty(), it.content, it.format?.mimeType.orEmpty(), it.isAutoGenerated)
            },
            ageLimit = info.ageLimit,
            audioNormal = runCatching { YouTubeMusic.pickBest(info.audioStreams, 135) }.getOrNull()?.content.orEmpty(),
            audioLow = runCatching { YouTubeMusic.pickBest(info.audioStreams, 75) }.getOrNull()?.content.orEmpty(),
            glances = runCatching { Glances.pick(info.previewFrames.map { f -> Glances(f.urls, f.frameWidth, f.frameHeight, f.framesPerPageX, f.framesPerPageY, f.totalCount, f.durationPerFrame) }) }.getOrNull(),
        )
    }

    /** Only what a preview needs, in two requests. Fails when YouTube gives none this way. */
    open fun links(id: String): Watch = wrap("Couldn't load this preview") { player(id) ?: throw VidsException("YouTube gave no quick links for this video.") }

    open fun comments(id: String): Feed<Comment> = wrap("Couldn't load comments") {
        val url = "https://www.youtube.com/watch?v=$id"
        val info = CommentsInfo.getInfo(ServiceList.YouTube, url)
        val total = runCatching { info.commentsCount }.getOrDefault(-1)
        fun page(items: List<CommentsInfoItem>, next: Page?): Feed<Comment> = Feed(
            items.map(::comment),
            if (Page.isValid(next)) { { wrap("Couldn't load comments") { CommentsInfo.getMoreItems(ServiceList.YouTube, info, next).let { page(it.items, it.nextPage) } } } } else null,
            total,
        )
        page(info.relatedItems.orEmpty(), info.nextPage)
    }

    open fun channel(url: String): ChannelPage = wrap("Couldn't open this channel") {
        val info = ChannelInfo.getInfo(ServiceList.YouTube, url)
        val handlers = LinkedHashMap<String, ListLinkHandler>()
        for (tab in info.tabs.orEmpty()) {
            val name = when (tab.contentFilters.firstOrNull()) {
                ChannelTabs.VIDEOS -> ChannelTab.VIDEOS
                ChannelTabs.SHORTS -> ChannelTab.SHORTS
                ChannelTabs.LIVESTREAMS -> ChannelTab.LIVE
                ChannelTabs.PLAYLISTS -> ChannelTab.PLAYLISTS
                else -> null
            } ?: continue
            handlers[name] = tab
        }
        ChannelPage(
            channel = Channel(info.url ?: url, info.name.orEmpty(), best(info.avatars, 176), info.subscriberCount, runCatching { info.isVerified }.getOrDefault(false)),
            banner = best(info.banners, 1080),
            description = info.description.orEmpty().trim(),
            tabs = ChannelTab.ORDER.filter { it in handlers },
        ).also { it.handlers = handlers }
    }

    open fun channelTab(page: ChannelPage, tab: String): Feed<Hit> = wrap("Couldn't load this tab") {
        val handler = page.handlers[tab] ?: return@wrap Feed(emptyList())
        val ex = ServiceList.YouTube.getChannelTabExtractor(handler)
        pages(ex) { item -> hit(item)?.let { if (it is Hit.V) Hit.V(fillChannel(it.video, page.channel)) else it } }
    }

    open fun playlist(url: String): Feed<Video> = wrap("Couldn't open this playlist") {
        val ex = ServiceList.YouTube.getPlaylistExtractor(url)
        pages(ex) { (it as? StreamInfoItem)?.let(::video) }
    }

    /** A channel's newest uploads (for Subscriptions). */
    open fun latest(channel: Channel): List<Video> = runCatching {
        val page = channel(channel.url)
        (channelTab(page, ChannelTab.VIDEOS).items.filterIsInstance<Hit.V>().map { it.video })
    }.getOrDefault(emptyList())

    // ---- mapping --------------------------------------------------------------------------------

    private fun fillChannel(v: Video, c: Channel) = v.copy(
        channel = v.channel.ifBlank { c.name },
        channelUrl = v.channelUrl.ifBlank { c.url },
        channelAvatar = v.channelAvatar.ifBlank { c.avatar },
    )

    private fun <T> pages(ex: ListExtractor<*>, map: (InfoItem) -> T?): Feed<T> {
        ex.fetchPage()
        return page(ex, ex.initialPage, map)
    }

    private fun <T> page(ex: ListExtractor<*>, p: ListExtractor.InfoItemsPage<*>, map: (InfoItem) -> T?): Feed<T> {
        val next = p.nextPage
        val items = p.items.orEmpty().filterIsInstance<InfoItem>().mapNotNull { runCatching { map(it) }.getOrNull() }
        return Feed(items, if (Page.isValid(next)) { { wrap("Couldn't load more") { page(ex, ex.getPage(next), map) } } } else null)
    }

    private fun hit(item: InfoItem): Hit? = when (item) {
        is StreamInfoItem -> video(item)?.let { Hit.V(it) }
        is ChannelInfoItem -> Hit.C(
            Channel(item.url, item.name.orEmpty(), best(item.thumbnails, 176), item.subscriberCount, item.isVerified, item.streamCount),
        )
        is PlaylistInfoItem -> Hit.P(PlaylistItem(item.url, item.name.orEmpty(), best(item.thumbnails, 480), item.streamCount, item.uploaderName.orEmpty()))
        else -> null
    }

    private fun comment(c: CommentsInfoItem) = Comment(
        id = c.commentId.orEmpty(),
        author = c.uploaderName.orEmpty().removePrefix("@").let { if (it.isBlank()) "" else "@$it" },
        avatar = best(c.uploaderAvatars, 88),
        text = text(c.commentText),
        likes = c.likeCount.coerceAtLeast(0),
        time = c.textualUploadDate.orEmpty(),
        replies = c.replyCount.coerceAtLeast(0),
        pinned = c.isPinned,
        hearted = c.isHeartedByUploader,
    )

    private inline fun <T> wrap(what: String, block: () -> T): T = try {
        block()
    } catch (e: VidsException) {
        throw e
    } catch (e: Throwable) {
        if (e is InterruptedException) throw e
        if (RefusedException.means(e)) throw RefusedException(e)
        throw VidsException("$what. ${VidsText.reason(e)}", e)
    }

    companion object {
        private const val PAGE_MS = 2_500L

        fun video(i: StreamInfoItem): Video? {
            val id = YouTubeLinks.videoId(i.url) ?: ID.find(i.url)?.groupValues?.get(1) ?: return null
            return Video(
                id = id,
                title = TrackText.decodeHtml(i.name.orEmpty()),
                channel = i.uploaderName.orEmpty(),
                channelUrl = i.uploaderUrl.orEmpty(),
                channelAvatar = best(i.uploaderAvatars.orEmpty(), 88),
                thumb = best(i.thumbnails.orEmpty(), 720),
                durationSec = i.duration.coerceAtLeast(0),
                views = i.viewCount,
                uploaded = i.textualUploadDate.orEmpty(),
                uploadedAt = runCatching { i.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull() ?: 0,
                live = i.streamType == StreamType.LIVE_STREAM,
                short = i.isShortFormContent || i.url.contains("/shorts/"),
                verified = i.isUploaderVerified,
            )
        }

        private val ID = Regex("(?:v=|/shorts/|youtu\\.be/|/live/)([A-Za-z0-9_-]{11})")
        private val EXPIRE = Regex("[?&]expire=(\\d+)")

        /**
         * All playable picture streams. Picture-only streams (every size up to 4K and 8K, at 60
         * fps where the video has it, in H.264, VP9 and AV1, HDR too) plus the few with sound
         * built in, for sizes that have nothing else.
         */
        fun allSources(videoOnly: List<org.schabi.newpipe.extractor.stream.VideoStream>, muxed: List<org.schabi.newpipe.extractor.stream.VideoStream>, now: Long): List<VideoSource> {
            fun height(v: org.schabi.newpipe.extractor.stream.VideoStream) = v.height.takeIf { it > 0 } ?: v.resolution.orEmpty().substringBefore('p').toIntOrNull() ?: 0
            fun fps(v: org.schabi.newpipe.extractor.stream.VideoStream) = v.fps.takeIf { it > 0 } ?: v.resolution.orEmpty().substringAfter('p', "").takeWhile { it.isDigit() }.toIntOrNull() ?: 30
            fun playable(v: org.schabi.newpipe.extractor.stream.VideoStream) =
                v.deliveryMethod == org.schabi.newpipe.extractor.stream.DeliveryMethod.PROGRESSIVE_HTTP && v.isUrl && !v.content.isNullOrBlank() && height(v) > 0
            fun source(v: org.schabi.newpipe.extractor.stream.VideoStream, isMuxed: Boolean) = VideoSource(
                height = height(v), fps = fps(v), url = v.content, mimeType = v.format?.mimeType.orEmpty(), codec = v.codec.orEmpty(),
                muxed = isMuxed, expiresAtMs = EXPIRE.find(v.content)?.groupValues?.get(1)?.toLongOrNull()?.times(1000) ?: (now + 5 * 3_600_000L),
            )
            val only = videoOnly.filter(::playable).map { source(it, false) }
            val heights = only.map { it.height }.toSet()
            val withSound = muxed.filter(::playable).filter { height(it) !in heights }.map { source(it, true) }
            return (only + withSound).distinctBy { it.url }
                .sortedWith(compareByDescending<VideoSource> { it.height }.thenByDescending { it.fps })
        }

        /** The smallest image at least [width] wide, else the biggest there is. */
        fun best(images: List<Image>, width: Int): String {
            if (images.isEmpty()) return ""
            val known = images.filter { it.width > 0 }
            if (known.isEmpty()) return images.last().url
            return (known.filter { it.width >= width }.minByOrNull { it.width } ?: known.maxBy { it.width }).url
        }

        fun text(d: Description?): String {
            val raw = d?.content.orEmpty()
            return if (d?.type == Description.HTML) VidsText.htmlToText(raw) else raw.trim()
        }
    }
}
