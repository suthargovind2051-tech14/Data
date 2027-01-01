package com.keval.vids.wear

import com.keval.music.core.vids.Video
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.FileInfo
import com.keval.music.core.watch.FileStream
import com.keval.music.core.watch.Stopped
import com.keval.music.core.watch.WatchLink
import com.keval.music.core.watch.WatchLists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class Kept(
    val lists: WatchLists = WatchLists(),
    /** Your own music files that were copied here, newest first. */
    val files: List<FileInfo> = emptyList(),
    /** Playlists opened before, so they open without the phone. */
    val opened: Map<String, List<Video>> = emptyMap(),
    /** Likes and what was played here, for the phone to hear once it's near. */
    val owed: List<Ask> = emptyList(),
    /** The song played last on this watch, its list and where it was. */
    val last: LastSong? = null,
    /** The same for videos: each side goes on with its own. */
    val film: LastSong? = null,
    /** The letters words are shown in: 0 Hindi, 1 English. */
    val letters: Int = 0,
)

@Serializable
data class LastSong(val video: Video, val list: List<Video> = emptyList(), val title: String = "", val posMs: Long = 0, val durMs: Long = 0)

/** Everything the watch keeps, on the watch only: the lists the phone sent and your own songs. */
class Store(private val dir: File) {
    private val file = File(dir, "kept.json")
    val songs = File(dir, "songs")
    private val _data = MutableStateFlow(WatchLink.read<Kept>(runCatching { file.readBytes() }.getOrNull()) ?: Kept())
    val data: StateFlow<Kept> = _data.asStateFlow()
    private val scope = CoroutineScope(Dispatchers.IO)
    private var pending: Job? = null

    @Synchronized
    private fun change(f: (Kept) -> Kept) {
        _data.update(f)
        if (pending?.isActive == true) return
        pending = scope.launch { delay(800); save() }
    }

    @Synchronized
    fun save() {
        pending = null
        val tmp = File(dir, "kept.tmp")
        runCatching { tmp.writeBytes(WatchLink.pack(_data.value)); tmp.renameTo(file) }
    }

    fun letters(n: Int) = change { it.copy(letters = n) }

    /** The phone's lists, with what was done here that the phone hasn't heard yet on top. */
    fun lists(l: WatchLists) = change { k ->
        val new = k.owed.fold(l) { a, o ->
            val v = o.video
            if (v == null) a else if (o.what == Ask.LIKED) like(a, v, o.number == 1L, o.song) else if (o.song) a.copy(recent = listOf(v) + a.recent.filter { it.id != v.id }) else a
        }
        // Something else was played on the phone since: that's the last one now.
        val first = new.recent.firstOrNull()?.id
        k.copy(lists = new, last = k.last?.takeIf { first == null || first == k.lists.recent.firstOrNull()?.id || first == it.video.id },
            film = k.film?.takeIf { f -> new.stopped.firstOrNull()?.video?.id.let { s -> s == null || s == k.lists.stopped.firstOrNull()?.video?.id || s == f.video.id } })
    }

    private fun like(l: WatchLists, v: Video, on: Boolean, song: Boolean) = l.copy(
        likes = (if (on) listOf(v.id) else emptyList()) + l.likes.filter { it != v.id },
        liked = (if (on && song) listOf(v) else emptyList()) + l.liked.filter { it.id != v.id },
    )

    fun likes(id: String) = id in _data.value.lists.likes
    fun like(v: Video, on: Boolean, song: Boolean) = change { it.copy(lists = like(it.lists, v, on, song)) }

    /** [v] started here. */
    fun played(v: Video, song: Boolean) = change { k ->
        if (song) k.copy(lists = k.lists.copy(recent = (listOf(v) + k.lists.recent.filter { it.id != v.id }).take(MOST))) else k
    }

    fun last(l: LastSong) = change { it.copy(last = l) }
    fun film(l: LastSong) = change { it.copy(film = l) }

    /** You stopped a video at [ms]; near its end it's finished. */
    fun stopped(v: Video, ms: Long, durMs: Long) = change { k ->
        val rest = k.lists.stopped.filter { it.video.id != v.id }
        k.copy(lists = k.lists.copy(stopped = (if (ms < 10_000 || durMs > 0 && ms > durMs * 95 / 100) rest else listOf(Stopped(v, ms)) + rest).take(MOST)))
    }
    fun place(id: String): Long = _data.value.lists.stopped.firstOrNull { it.video.id == id }?.posMs ?: 0

    fun opened(id: String, l: List<Video>) = change { k -> k.copy(opened = (listOf(id to l) + k.opened.toList().filter { it.first != id }).take(20).toMap()) }

    fun owe(a: Ask) = change { k ->
        val rest = if (a.what == Ask.LIKED) k.owed.filter { !(it.what == Ask.LIKED && it.video?.id == a.video?.id) } else k.owed
        k.copy(owed = (rest + a).takeLast(300))
    }
    fun paid(a: Ask) = change { k -> k.copy(owed = k.owed.toMutableList().also { it.remove(a) }) }

    // Your own songs.
    fun arrived(i: FileInfo) = change { k -> k.copy(files = listOf(i) + k.files.filter { it.id != i.id }) }
    fun remove(id: String) {
        File(songs, FileStream.name(id)).delete(); File(songs, FileStream.name(id) + ".jpg").delete()
        change { k -> k.copy(files = k.files.filter { it.id != id }, last = k.last?.takeIf { it.video.id != id }) }
    }
    fun has(id: String) = _data.value.files.any { it.id == id }
    fun own(): List<Video> = _data.value.files.map(::own)
    private fun own(i: FileInfo) = Video(i.id, i.title, i.by, thumb = File(songs, FileStream.name(i.id) + ".jpg").let { if (it.exists()) "file://" + it.path else NO_ART }, durationSec = i.durationSec)
    fun sound(id: String) = File(songs, FileStream.name(id))

    companion object { const val MOST = 200; const val NO_ART = "none:" }
}

/** A file rather than something on YouTube: here, or still only on the phone. */
val Video.own: Boolean get() = id.startsWith("local:")
