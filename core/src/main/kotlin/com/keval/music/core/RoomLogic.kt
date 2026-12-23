package com.keval.music.core

import kotlin.math.abs
import kotlin.random.Random

/** Shared rules for listening rooms ("Jams"). The host's app enforces them for the whole room. */
object RoomLogic {
    /** No 0/O or 1/I/L, so codes are easy to read out loud. */
    const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val CODE_LENGTH = 8

    fun newCode(random: Random = Random.Default): String =
        (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    /** "K7Q2MXP4" → "K7Q2-MXP4" for display. */
    fun pretty(code: String) = if (code.length == CODE_LENGTH) code.take(4) + "-" + code.drop(4) else code

    fun normalizeCode(input: String): String? {
        // A room web link: https://vibe-music-web.netlify.app/r/ABCD2345
        Regex("/r/([A-Za-z0-9-]{8,9})(?:[/?#]|$)").find(input.trim())?.let { m ->
            return normalizeCode(m.groupValues[1])
        }
        val code = input.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")
        val fromLink = Regex("ROOM([A-Z0-9]{$CODE_LENGTH})$").find(code)?.groupValues?.get(1)
        val candidate = fromLink ?: code
        return candidate.takeIf { it.length == CODE_LENGTH && it.all { c -> c in ALPHABET } }
    }

    /** Where room web links live (the web player in web/, hosted on Netlify). */
    const val WEB_HOST = "vibe-music-web.netlify.app"

    /**
     * The room's invite link. Opens the room in any browser (iPhone too, no app needed), and
     * straight in Vibe Music on an Android phone that has it.
     */
    fun inviteLink(code: String, secret: String = "") = "https://$WEB_HOST/r/$code" + if (secret.isNotEmpty()) "#k=$secret" else ""

    /** The room secret an invite link carries (invite-only rooms), or "". */
    fun secretFromLink(input: String): String = Regex("[#?&]k=([A-Za-z0-9]{4,64})").find(input)?.groupValues?.get(1).orEmpty()

    /** A link to someone's profile: opens Vibe Music and adds them as a friend. */
    fun profileLink(username: String) = "https://$WEB_HOST/u/$username"

    /** The username in a profile link (web or vibemusic://add/NAME), or null. */
    fun usernameFromLink(input: String): String? =
        Regex("(?:/u/|vibemusic://add/)([A-Za-z0-9._]{3,30})").find(input.trim())?.groupValues?.get(1)?.lowercase()

    enum class RequestCheck { OK, NOW_PLAYING, ALREADY_QUEUED, ALREADY_REQUESTED, NOT_A_MEMBER }

    /** Every song can be in the room only once: playing, queued, or requested. */
    fun checkRequest(
        videoId: String,
        nowPlayingId: String?,
        queuedIds: Collection<String>,
        requestedIds: Collection<String>,
        isMember: Boolean = true,
    ): RequestCheck = when {
        !isMember -> RequestCheck.NOT_A_MEMBER
        videoId == nowPlayingId -> RequestCheck.NOW_PLAYING
        videoId in queuedIds -> RequestCheck.ALREADY_QUEUED
        videoId in requestedIds -> RequestCheck.ALREADY_REQUESTED
        else -> RequestCheck.OK
    }

    fun describe(check: RequestCheck): String = when (check) {
        RequestCheck.OK -> "Requested! The host will pick it up."
        RequestCheck.NOW_PLAYING -> "That song is playing right now."
        RequestCheck.ALREADY_QUEUED -> "That song is already in the queue."
        RequestCheck.ALREADY_REQUESTED -> "Someone already requested that song."
        RequestCheck.NOT_A_MEMBER -> "Join the room first."
    }
}

/** What the host is playing, as stored in the room. Times are server milliseconds. */
data class RoomPlayback(
    val videoId: String?,
    val positionMs: Long,
    val playing: Boolean,
    val updatedAtMs: Long,
)

object PlaybackSync {
    /** How far apart (ms) a listener can drift from the host before we seek. */
    const val DRIFT_TOLERANCE_MS = 2_500L

    /** Where the host's player should be now, given the last state it published. */
    fun expectedPositionMs(state: RoomPlayback, serverNowMs: Long, durationMs: Long = 0): Long {
        val elapsed = if (state.playing) (serverNowMs - state.updatedAtMs).coerceAtLeast(0) else 0
        val pos = state.positionMs + elapsed
        return if (durationMs > 0) pos.coerceAtMost(durationMs) else pos
    }

    fun needsSeek(localMs: Long, expectedMs: Long, toleranceMs: Long = DRIFT_TOLERANCE_MS): Boolean =
        abs(localMs - expectedMs) > toleranceMs
}

/** Orders queue entries; new songs go to the end, "play next" goes to the front. */
object QueueOrder {
    fun appendAfter(existing: Collection<Double>): Double = (existing.maxOrNull() ?: 0.0) + 1.0
    fun prependBefore(existing: Collection<Double>): Double = (existing.minOrNull() ?: 1.0) - 1.0

    /** Fresh shuffled order values for the given keys. */
    fun <K> shuffled(keys: List<K>, random: Random = Random.Default): Map<K, Double> =
        keys.shuffled(random).mapIndexed { i, k -> k to (i + 1).toDouble() }.toMap()
}
