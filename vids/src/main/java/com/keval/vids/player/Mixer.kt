package com.keval.vids.player

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * One song fades into the next. The app has one player, which everything outside follows; the last
 * seconds of a song are handed to a second one, so the first can already open what's next and come
 * up under it. When the next one is slow to load, the old one simply goes on meanwhile.
 */
class Mixer(private val main: ExoPlayer, private val scope: CoroutineScope, private val make: () -> ExoPlayer) {
    /** The song playing ([id]), its sound again, and how to go on to the next. */
    class Plan(val id: String, val source: () -> MediaSource, val go: () -> Unit)

    private var tail: ExoPlayer? = null
    private var of = ""
    private var job: Job? = null
    /** The next song is being opened by the mix itself, not by somebody. */
    var going = false
        private set
    /** How many times two songs were mixed (for tests). */
    internal var mixed = 0

    /** Asked twice a second. [plan] is null when what plays shouldn't be mixed; [ms] is how long to. */
    fun watch(plan: Plan?, ms: Long) {
        if (job?.isActive == true) return
        if (plan == null || ms <= 0) { drop(); return }
        if (of != plan.id) drop()
        val length = main.duration
        if (length < SHORTEST_MS || !main.isPlaying) return
        val long = minOf(ms, length / 4)
        val left = length - main.currentPosition - long
        when {
            left in 0..LOOK_MS && tail == null && of != plan.id -> {
                of = plan.id
                tail = runCatching { make().apply { volume = 0f; playWhenReady = false; setMediaSource(plan.source(), length - long); prepare() } }.getOrNull()
            }
            // Jumped away from the end again.
            left > LOOK_MS -> drop()
        }
        val t = tail ?: return
        if (left <= STEP_MS && t.playbackState == Player.STATE_READY && t.bufferedPosition - t.currentPosition > minOf(long / 2, 3_000L)) job = scope.launch { cross(t, plan, left.coerceAtLeast(0), long) }
    }

    private suspend fun cross(t: ExoPlayer, plan: Plan, wait: Long, long: Long) {
        try {
            delay(wait)
            if (!main.isPlaying) return
            if (kotlin.math.abs(t.currentPosition - main.currentPosition) > 150) t.seekTo(main.currentPosition + 60)
            t.play()
            if (!until(1_500) { t.isPlaying }) return
            // Both at the same place: from one to the other without a click.
            for (i in 1..5) { val p = i / 5f; t.volume = p; main.volume = 1f - p; delay(20) }
            main.volume = 0f
            going = true
            try { plan.go() } finally { going = false }
            mixed++
            // The old song carries the time until the new one sounds.
            until(long + 2_000) { main.isPlaying || !main.playWhenReady || t.playbackState == Player.STATE_ENDED }
            val over = minOf(long, (t.duration - t.currentPosition).coerceAtLeast(400L))
            val steps = (over / 40).toInt().coerceAtLeast(1)
            for (i in 1..steps) {
                if (!main.playWhenReady) break
                val p = i / steps.toFloat() * (PI / 2).toFloat()
                main.volume = sin(p); t.volume = cos(p)
                delay(40)
            }
        } finally {
            main.volume = 1f
            if (tail === t) tail = null
            t.release()
        }
    }

    private suspend fun until(ms: Long, done: () -> Boolean): Boolean {
        var left = ms
        while (!done()) { if (left <= 0) return false; delay(30); left -= 30 }
        return true
    }

    /** Something else was picked, or it stops: no old song under it. */
    fun stop() { job?.cancel(); job = null; drop(); main.volume = 1f }

    private fun drop() { tail?.release(); tail = null; of = "" }

    private companion object {
        const val SHORTEST_MS = 40_000L
        /** How long before the mix the end of the song is fetched. */
        const val LOOK_MS = 15_000L
        const val STEP_MS = 600L
    }
}
