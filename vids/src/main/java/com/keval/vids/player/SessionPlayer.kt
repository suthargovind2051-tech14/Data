package com.keval.vids.player

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.keval.music.core.vids.CarSongs
import com.keval.music.core.vids.CarTree
import com.keval.music.core.vids.UpNext
import com.keval.music.core.vids.Video
import com.keval.vids.car.CarItems
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The app's player as everything outside the app's own screens sees it: the notification, the
 * lock screen, Bluetooth buttons and the car. It shows the whole list (what came before and
 * what's next) around the one video the real player holds, says it's loading while a video's
 * details arrive, and passes errors on in words.
 */
class SessionPlayer(private val vids: VidsPlayer) : ForwardingSimpleBasePlayer(Settled(vids.exo)) {
    /** Right after an error the real player can still say it's loading, which a stopped player may not. */
    private class Settled(p: Player) : ForwardingPlayer(p) {
        override fun isLoading() = super.isLoading() && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED
    }

    private val scope = MainScope()
    private val done: ListenableFuture<*> = Futures.immediateVoidFuture()
    private var made: Pair<UpNext, List<MediaItem>>? = null

    init {
        scope.launch {
            combine(vids.upNext, vids.loading, combine(vids.error, vids.finding) { _, _ -> }, vids.watch, vids.waiting) { _, _, _, _, _ -> }.collect { invalidateState() }
        }
    }

    private fun items(up: UpNext): List<MediaItem> {
        made?.takeIf { it.first === up }?.let { return it.second }
        return up.items.map { CarItems.video(it, CarTree.videoId(if (up.song && !up.from.startsWith(CarSongs.SONG)) CarSongs.SONG else up.from, it.id)) }.also { made = up to it }
    }

    override fun getState(): State {
        val s = super.getState()
        val b = s.buildUpon()
        val error = vids.error.value?.takeIf { it != "retry" }
        val up = vids.upNext.value
        val commands = s.availableCommands.buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP, Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_METADATA,
            )
            .remove(Player.COMMAND_SET_SHUFFLE_MODE)
        val items = items(up)
        val index = up.index
        val looking = vids.finding.value
        if (looking != null && (items.isEmpty() || index < 0)) {
            // The car hears at once that the request landed; without this it may give up on a slow connection.
            val row = MediaItem.Builder().setMediaId("looking").setMediaMetadata(MediaMetadata.Builder().setTitle(looking).setIsPlayable(true).setIsBrowsable(false).build()).build()
            return b.setAvailableCommands(commands.build()).setPlaylist(listOf(MediaItemData.Builder("looking").setMediaItem(row).setMediaMetadata(row.mediaMetadata).setIsPlaceholder(true).build()))
                .setCurrentMediaItemIndex(0).setContentPositionMs(0).setPlayerError(null).setPlaybackState(Player.STATE_BUFFERING).setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).build()
        }
        if (items.isEmpty() || index < 0) {
            b.setAvailableCommands(commands.build())
            if (error != null) b.setPlaybackState(Player.STATE_IDLE).setIsLoading(false).setPlayerError(failure(error))
            return b.build()
        }
        val current = up.items[index]
        val ready = !player.currentTimeline.isEmpty
        b.setAvailableCommands(
            commands.addAll(
                Player.COMMAND_SEEK_TO_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            ).build(),
        )
        b.setPlaylist(items.mapIndexed { i, item -> entry(item, up.items[i], i == index && ready) }).setCurrentMediaItemIndex(index)
        when {
            // Waiting for a signal counts as busy too: Android would close a stopped app halfway a long tunnel.
            vids.waiting.value -> b.setPlayerError(null).setPlaybackState(Player.STATE_BUFFERING)
            error != null -> b.setPlaybackState(Player.STATE_IDLE).setIsLoading(false).setPlayerError(failure(error))
            // Between two videos, or getting fresh links: still busy, not stopped or broken.
            vids.loading.value || s.playerError != null -> b.setPlayerError(null).setPlaybackState(Player.STATE_BUFFERING)
        }
        if (!ready) b.setContentPositionMs(0)
        if (current.live) b.setPlaybackParameters(PlaybackParameters.DEFAULT)
        return b.build()
    }

    private fun entry(item: MediaItem, v: Video, playing: Boolean): MediaItemData {
        val d = MediaItemData.Builder(v.id).setMediaItem(item).setMediaMetadata(item.mediaMetadata)
        if (playing) {
            val length = player.duration
            return d.setTracks(player.currentTracks)
                .setIsSeekable(player.isCurrentMediaItemSeekable)
                .setIsDynamic(player.isCurrentMediaItemDynamic)
                .setLiveConfiguration(if (player.isCurrentMediaItemLive) item.liveConfiguration else null)
                .setDurationUs(if (length == C.TIME_UNSET) C.TIME_UNSET else Util.msToUs(length))
                .build()
        }
        return d.setIsSeekable(!v.live).setIsPlaceholder(true).setDurationUs(if (v.durationSec > 0) v.durationSec * 1_000_000 else C.TIME_UNSET).build()
    }

    private fun failure(message: String) = PlaybackException(message, null, PlaybackException.ERROR_CODE_REMOTE_ERROR)

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val picked = mediaItems.mapNotNull { m -> CarItems.video(m)?.let { m to it } }
        if (picked.isEmpty()) return done
        val videos = picked.map { it.second }
        val at = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, videos.lastIndex)
        val from = CarTree.parseVideo(picked[at].first.mediaId)?.first.orEmpty()
        if (from.startsWith(CarSongs.SONG)) { vids.pickSong(videos[at], if (videos.size > 1) videos else null, from, startPositionMs.takeIf { it != C.TIME_UNSET && it > 0 }); return done }
        vids.pick(videos[at], startPositionMs.takeIf { it != C.TIME_UNSET && it > 0 }, if (videos.size > 1) videos else emptyList(), from)
        return done
    }

    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        vids.enqueue(mediaItems.mapNotNull(CarItems::video))
        return done
    }

    // The list is the app's: it can be stepped through and added to, not rearranged from outside.
    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> = done
    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> = done
    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>): ListenableFuture<*> = done

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val up = vids.upNext.value
        val v = up.items.getOrNull(mediaItemIndex)
        when {
            // "Next" at the end of what's known: whatever follows, if anything does.
            v == null -> if (seekCommand == Player.COMMAND_SEEK_TO_NEXT || seekCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) vids.next()
            mediaItemIndex == up.index + 1 && seekCommand != Player.COMMAND_SEEK_TO_MEDIA_ITEM -> vids.follow(v)
            mediaItemIndex != up.index -> vids.open(v, positionMs.takeIf { it != C.TIME_UNSET && it > 0 })
            vids.error.value != null -> vids.retry()
            positionMs == C.TIME_UNSET -> player.seekToDefaultPosition()
            else -> player.seekTo(positionMs)
        }
        return done
    }

    override fun handlePrepare(): ListenableFuture<*> {
        when {
            vids.error.value != null -> vids.retry()
            vids.loading.value || player.mediaItemCount == 0 -> Unit
            else -> player.prepare()
        }
        return done
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        vids.setLoop(repeatMode != Player.REPEAT_MODE_OFF)
        return done
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        vids.setSpeed(playbackParameters.speed)
        return done
    }

    /** The app keeps its one player for as long as it runs. */
    override fun handleRelease(): ListenableFuture<*> = done

    init { check(Looper.myLooper() == vids.exo.applicationLooper) }
}
