package com.keval.vids.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.Watch

/**
 * The music files on this device. A song's id is [MARK] and Android's own number, so it can never
 * be taken for something on YouTube: nothing about these songs is asked there or told there.
 */
object LocalSongs {
    const val MARK = "local:"
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(c: Context) = c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Songs of half a minute and more, newest first; no ringtones or voice notes. */
    fun all(c: Context): List<Video> {
        val out = ArrayList<Video>()
        val cols = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION)
        c.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { q ->
            while (q.moveToNext()) {
                val by = q.getString(2).orEmpty().takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty()
                out += song(q.getLong(0), q.getString(1).orEmpty().ifBlank { "Song" }, by, q.getLong(3), q.getLong(4))
            }
        }
        return out
    }

    internal fun song(id: Long, title: String, by: String, album: Long, ms: Long) = Video(
        "$MARK$id", title, by, thumb = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), album).toString(), durationSec = ms / 1000,
    )

    /** What the player needs: the file itself. The names come from the list it was picked in. */
    fun watch(id: String): Watch {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.removePrefix(MARK).toLong()).toString()
        return Watch(Video(id, ""), "", -1, -1, emptyList(), emptyList(), emptyList(), uri, "", 0, "", emptyList(), 0)
    }
}

/** A file on this device rather than something on YouTube. */
val Video.local: Boolean get() = id.startsWith(LocalSongs.MARK)
