package com.keval.music.core.watch

import com.keval.music.core.vids.Video
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * What the watch app and the phone app say to each other over Google's own link between a watch
 * and its phone. Both apps have the same package and signing key, so nobody else can listen in.
 */
object WatchLink {
    /** The watch app is open and wants to hear what plays; sent again while it stays open. */
    const val HELLO = "/duet/hello"
    /** The watch app was closed: nothing more needs sending. */
    const val BYE = "/duet/bye"
    /** From the watch: something to do ([Ask]). */
    const val DO = "/duet/do"
    /** From the phone: what plays there ([PhoneNow]). */
    const val NOW = "/duet/now"
    /** From the watch: a list it wants opened ([ListAsk]); the answer comes back under [LIST]. */
    const val OPEN = "/duet/open"
    const val LIST = "/duet/list"
    /** Your lists, kept on both sides, so the watch has them without the phone ([WatchLists]). */
    const val LISTS = "/duet/lists"
    const val LISTS_ASSET = "lists"
    /** A music file of your own on its way to the watch: `/duet/file/<id>`, written and read by [FileStream]. */
    const val FILE = "/duet/file/"
    /** From the watch: a file has arrived whole, or not ([FileDone]). */
    const val FILE_DONE = "/duet/file-done"

    /** How the watch finds the phone that has Duet, and the other way round. */
    const val ON_PHONE = "duet_phone"
    const val ON_WATCH = "duet_watch"

    /** A message may be 100 KB at most; lists are cut to stay well under it. */
    const val MOST = 60
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    inline fun <reified T> pack(v: T): ByteArray = json.encodeToString(kotlinx.serialization.serializer<T>(), v).toByteArray()
    inline fun <reified T> read(b: ByteArray?): T? = b?.let { runCatching { json.decodeFromString(kotlinx.serialization.serializer<T>(), it.decodeToString()) }.getOrNull() }

    /** Only what a watch needs of a video: long web addresses of channels stay behind. */
    fun small(v: Video) = Video(v.id, v.title, v.channel, thumb = v.thumb, durationSec = v.durationSec, live = v.live, clip = "")
    fun small(l: List<Video>, most: Int = MOST) = l.take(most).map(::small)
}

/** What the phone plays right now. */
@Serializable
data class PhoneNow(
    val video: Video? = null,
    /** A song from the Music side rather than a video. */
    val song: Boolean = false,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val posMs: Long = 0,
    val durMs: Long = 0,
    val volume: Int = 0,
    val volumeMax: Int = 15,
    val liked: Boolean = false,
    val repeat: Boolean = false,
    val captions: Boolean = false,
    /** What the sleep timer is set to, as [Sleep] writes it, or blank. */
    val sleep: String = "",
    val next: List<Video> = emptyList(),
    /** What went wrong, in the phone's own words, or blank. */
    val problem: String = "",
    /** YouTube refuses this connection for a while. */
    val refused: Boolean = false,
    /** Android didn't let the phone start playing because Duet is closed there. */
    val closed: Boolean = false,
)

/** Something for the phone to do. [what] is one of the names below. */
@Serializable
data class Ask(
    val what: String,
    val video: Video? = null,
    val list: List<Video> = emptyList(),
    val title: String = "",
    val song: Boolean = false,
    val number: Long = 0,
    /** Where a stretch heard on the watch ended, in milliseconds ([HEARD]); it began at [number]. */
    val until: Long = 0,
) {
    companion object {
        const val PLAY = "play"
        const val PAUSE = "pause"
        const val NEXT = "next"
        const val PREVIOUS = "previous"
        /** Jump by [number] milliseconds. */
        const val SEEK_BY = "seekBy"
        /** Open [video] in [list], from [number] milliseconds. */
        const val OPEN = "open"
        const val LIKE = "like"
        /** One step louder (1) or quieter (-1). */
        const val VOLUME = "volume"
        const val SHUFFLE = "shuffle"
        const val REPEAT = "repeat"
        const val RADIO = "radio"
        /** Stop after [number] minutes; 0 when this one ends, -1 not at all. */
        const val SLEEP = "sleep"
        const val CAPTIONS = "captions"
        /** Like ([number] 1) or not (0), chosen on the watch while the phone may have been away. */
        const val LIKED = "liked"
        /** A stretch played on the watch, for your history. */
        const val HEARD = "heard"
    }
}

/** A list to open: a playlist by its address, or one of the names here. */
@Serializable
data class ListAsk(val id: String, val number: Int = 0) { companion object { const val SUBSCRIPTIONS = "subs" } }

@Serializable
data class ListAnswer(val number: Int, val videos: List<Video> = emptyList(), val problem: String = "")

@Serializable
data class NamedList(val id: String, val title: String, val thumb: String = "", val count: Long = -1)

/** Where you stopped in a video. */
@Serializable
data class Stopped(val video: Video, val posMs: Long)

/** Your lists as they are on the phone. */
@Serializable
data class WatchLists(
    val liked: List<Video> = emptyList(),
    val recent: List<Video> = emptyList(),
    val later: List<Video> = emptyList(),
    val stopped: List<Stopped> = emptyList(),
    val playlists: List<NamedList> = emptyList(),
    /** The ids of everything you liked, songs and videos. */
    val likes: List<String> = emptyList(),
    val at: Long = 0,
)

/** A music file on its way to the watch: [bytes] of sound, after [art] bytes of its cover. */
@Serializable
data class FileInfo(val id: String, val title: String, val by: String = "", val durationSec: Long = 0, val bytes: Long = 0, val art: Int = 0)

@Serializable
data class FileDone(val id: String, val ok: Boolean, val problem: String = "")

/** The sleep timer's choices, with the words both apps show. */
object Sleep {
    val MINUTES = listOf(15, 30, 45, 60)
    fun words(minutes: Int, song: Boolean): String = if (minutes == 0) (if (song) "End of song" else "End of video") else "$minutes minutes"
}

/** How a music file travels: the length of its names, the names, its cover, then the sound. */
object FileStream {
    fun write(info: FileInfo, art: ByteArray, sound: InputStream, out: OutputStream) {
        val head = WatchLink.pack(info.copy(art = art.size))
        DataOutputStream(out).apply { writeInt(head.size); write(head); write(art) }
        sound.copyTo(out, 64 * 1024)
        out.flush()
    }

    /** Reads one into [dir]; the sound file counts only once it's all there. */
    fun read(from: InputStream, dir: File): FileInfo {
        val d = DataInputStream(from)
        val n = d.readInt()
        if (n !in 1..64_000) throw IOException("Not a song")
        val info = WatchLink.read<FileInfo>(ByteArray(n).also(d::readFully)) ?: throw IOException("Not a song")
        if (info.art !in 0..2_000_000) throw IOException("Not a song")
        val art = ByteArray(info.art).also(d::readFully)
        dir.mkdirs()
        val part = File(dir, name(info.id) + ".part")
        try {
            val got = part.outputStream().use { d.copyTo(it, 64 * 1024) }
            if (got == 0L || info.bytes > 0 && got != info.bytes) throw IOException("The song didn't arrive whole")
            if (art.isNotEmpty()) File(dir, name(info.id) + ".jpg").writeBytes(art)
            if (!part.renameTo(File(dir, name(info.id)))) throw IOException("The song couldn't be kept")
        } finally { part.delete() }
        return info
    }

    /** A file name for [id] that can't lead anywhere else. */
    fun name(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifBlank { "song" }
}
