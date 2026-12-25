package com.keval.vids.car

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.LruCache
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.keval.music.core.vids.CarIcon
import com.keval.music.core.vids.CarNode
import com.keval.music.core.vids.CarSongs
import com.keval.music.core.vids.CarTree
import com.keval.music.core.vids.Video
import com.keval.vids.BuildConfig
import com.keval.vids.R

/** The app's videos and folders as the media items cars, watches and the system understand. */
object CarItems {
    /** Videos handed out lately, to know them again when they're picked. */
    private val known = LruCache<String, Video>(2_000)

    fun of(context: Context, n: CarNode): MediaItem {
        val v = n.video
        if (v != null) return video(v, n.id, n.subtitle, n.group, n.progress)
        val extras = Bundle()
        if (n.group.isNotBlank()) extras.putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, n.group)
        // Pages you look through show large pictures. Lists you read, like History or a playlist, stay lists.
        if (n.id == CarSongs.HOME || n.id == CarSongs.EXPLORE || n.id == CarSongs.LIBRARY || n.id == CarTree.HOME || n.id == CarTree.SUBS || n.id == CarTree.CHANNELS || n.id.startsWith(CarTree.TOPIC) || n.id.startsWith(CarTree.CHANNEL)) {
            extras.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
            if (n.id != CarTree.SUBS) extras.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        }
        val meta = MediaMetadata.Builder()
            .setTitle(n.title)
            .setSubtitle(n.subtitle.ifBlank { null })
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            .setExtras(extras)
        when {
            n.art.isNotBlank() -> meta.setArtworkUri(art(n.art))
            n.icon != null -> meta.setArtworkUri(resource(context, icon(n.icon!!)))
        }
        return MediaItem.Builder().setMediaId(n.id).setMediaMetadata(meta.build()).build()
    }

    /** The row for a video; also what's shown while it plays (the same id marks it as playing in its list). */
    fun video(v: Video, id: String, subtitle: String = "", group: String = "", progress: Double? = null): MediaItem {
        known.put(v.id, v)
        val extras = Bundle()
        if (group.isNotBlank()) extras.putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group)
        if (progress != null) {
            val done = progress > 0.95
            extras.putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, if (done) MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED else MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED)
            extras.putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, progress)
        }
        val meta = MediaMetadata.Builder()
            .setTitle(v.title.ifBlank { BuildConfig.APP_NAME })
            .setArtist(v.channel)
            .setSubtitle(subtitle.ifBlank { v.channel })
            .setArtworkUri(art(v.image))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(if (id.startsWith("v|" + CarSongs.SONG)) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
            .setExtras(extras)
        if (v.durationSec > 0) meta.setDurationMs(v.durationSec * 1000)
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(meta.build()).build()
    }

    /** The video behind an item that comes back from a car, a watch or the system. */
    fun video(item: MediaItem): Video? {
        val id = CarTree.parseVideo(item.mediaId)?.second ?: item.mediaId.takeIf { it.matches(ID) } ?: return null
        return known.get(id) ?: Video(id, item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty())
    }

    /** A picture's address for the car, which only takes ones served from the phone itself. */
    fun art(url: String): Uri = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(ArtProvider.AUTHORITY)
        .appendPath(Base64.encodeToString(url.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)).build()

    private fun resource(context: Context, id: Int): Uri = Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName).appendPath(context.resources.getResourceTypeName(id)).appendPath(context.resources.getResourceEntryName(id)).build()

    private fun icon(i: CarIcon): Int = when (i) {
        CarIcon.HOME -> R.drawable.ic_car_home
        CarIcon.SUBSCRIPTIONS -> R.drawable.ic_car_subscriptions
        CarIcon.LIBRARY -> R.drawable.ic_car_library
        CarIcon.EXPLORE -> R.drawable.ic_car_explore
        CarIcon.HISTORY -> R.drawable.ic_car_history
        CarIcon.LIKED -> R.drawable.ic_car_liked
        CarIcon.LATER -> R.drawable.ic_car_later
        CarIcon.PLAYLIST -> R.drawable.ic_car_playlist
        CarIcon.MORE -> R.drawable.ic_car_more
        CarIcon.INFO -> R.drawable.ic_car_info
    }

    private val ID = Regex("[A-Za-z0-9_-]{11}")
}
