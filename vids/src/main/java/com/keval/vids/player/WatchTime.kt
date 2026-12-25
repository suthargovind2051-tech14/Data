package com.keval.vids.player

import androidx.media3.common.Player
import com.keval.music.core.vids.Video
import com.keval.vids.data.YtAccount

/**
 * Tells YouTube which parts of a video you really watched, the way its own player does: a note
 * when it starts, then the stretches you saw. YouTube's suggestions learn from this, so a video
 * left after five seconds must not count like one watched to the end.
 */
class WatchTime(private val player: Player, private val account: YtAccount) : Player.Listener {
    /** Whom to tell which part was watched. */
    private var viewing: ((Double, Double) -> Unit)? = null
    /** Where the stretch being watched began, or -1 while nothing plays. */
    private var from = -1L
    private var step = FIRST_MS

    init { player.addListener(this) }

    /** [v] opens, from [atMs]. A [song] is only ever told to the music channel, a video only to the main one. */
    fun begin(v: Video, atMs: Long, song: Boolean = false) {
        end()
        viewing = if (song) account.music.viewing(v, atMs / 1000.0)?.let { it::part } else account.viewing(v, atMs / 1000.0)?.let { it::part }
        step = FIRST_MS
        if (player.isPlaying) from = player.currentPosition
    }

    /** You left the video. */
    fun end() {
        tell(player.currentPosition)
        viewing = null
        from = -1
    }

    /** Called every few seconds while playing. */
    fun tick() {
        val now = player.currentPosition
        if (from < 0 || now - from < step) return
        tell(now)
        from = now
        step = STEP_MS
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val now = player.currentPosition
        if (isPlaying) { if (from < 0) from = now } else { tell(now); from = -1 }
    }

    /** You jumped: the part before it ends where you left, and the next begins where you landed. */
    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        if (from < 0) return
        tell(old.positionMs)
        from = new.positionMs
    }

    private fun tell(to: Long) {
        val v = viewing ?: return
        if (from in 0..to - LEAST_MS) v(from / 1000.0, to / 1000.0)
    }

    private companion object {
        const val FIRST_MS = 10_000L
        const val STEP_MS = 30_000L
        const val LEAST_MS = 250L
    }
}
