package app.cricfy.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject
import java.time.Instant

object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = java.time.OffsetDateTime.parse(decoder.decodeString()).toInstant()
}
typealias Time = @Serializable(InstantSerializer::class) Instant

@Serializable data class Person(val id: String, val name: String, val username: String? = null, val avatar: String? = null, val phone: String? = null, val friend: String? = null, @SerialName("played_together") val playedTogether: Int = 0)

@Serializable data class Me(
    val id: String, val name: String, val username: String, val avatar: String? = null, val age: Int, val phone: String, @SerialName("upi_id") val upiId: String,
    @SerialName("quiet_hours") val quietHours: Boolean = true, @SerialName("ask_age") val askAge: Boolean = false,
    @SerialName("matches_played") val matchesPlayed: Int = 0, @SerialName("people_owing") val peopleOwing: Int = 0,
)

@Serializable data class Friends(val friends: List<Person> = emptyList(), val received: List<Person> = emptyList(), val sent: List<Person> = emptyList(), val blocked: List<Person> = emptyList())

@Serializable data class Venue(
    val id: String, val name: String, @SerialName("map_url") val mapUrl: String? = null, val phone: String? = null, val notes: String? = null,
    val mine: Boolean = true, @SerialName("owner_name") val ownerName: String = "", val rates: List<Int?> = List(7) { null },
)
@Serializable data class VenueRef(val id: String? = null, val name: String, @SerialName("map_url") val mapUrl: String? = null, val notes: String? = null, val phone: String? = null)

@Serializable data class MatchPerson(
    val id: String, @SerialName("user_id") val userId: String? = null, val name: String, val username: String? = null, val avatar: String? = null, val guest: Boolean = false, val host: Boolean = false,
    val vote: String, @SerialName("voted_at") val votedAt: Time? = null, @SerialName("added_at") val addedAt: Time, @SerialName("payer_person_id") val payerPersonId: String? = null, val phone: String? = null,
    val share: Int? = null, val adjusted: Boolean = false, val paid: Boolean? = null,
) { val isIn get() = vote == "in" }

@Serializable data class Extra(val label: String, val amount: Int)
@Serializable data class Bill(
    @SerialName("start_at") val startAt: Time, @SerialName("end_at") val endAt: Time, @SerialName("rate_per_hour") val ratePerHour: Int? = null, @SerialName("box_total") val boxTotal: Int,
    val extras: List<Extra> = emptyList(), val total: Int, @SerialName("host_upi_id") val hostUpiId: String? = null, @SerialName("upi_changed_at") val upiChangedAt: Time? = null,
)
@Serializable data class SharePart(val name: String, val own: Boolean, val amount: Int)
@Serializable data class Proof(
    val id: String, val method: String, val amount: Int, @SerialName("has_image") val hasImage: Boolean, @SerialName("reference_no") val referenceNo: String? = null, @SerialName("submitted_at") val submittedAt: Time,
    val decision: String? = null, val reason: String? = null, @SerialName("undo_until") val undoUntil: Time? = null,
)
@Serializable data class Due(
    val id: String, @SerialName("match_id") val matchId: String, @SerialName("person_id") val personId: String, val name: String, val amount: Int, val outstanding: Int,
    @SerialName("confirmed_amount") val confirmed: Int, @SerialName("returned_amount") val returned: Int, val status: String, @SerialName("reminders_paused") val paused: Boolean = false,
    val parts: List<SharePart> = emptyList(), val proofs: List<Proof> = emptyList(),
) {
    val needsPaying get() = status == "due" || status == "rejected"
    val openProof get() = proofs.lastOrNull { it.decision == null }
    val received get() = confirmed - returned
}
@Serializable data class History(val at: Time, val text: String)

@Serializable data class Match(
    val id: String, val version: Int, val state: String, @SerialName("was_cancelled") val wasCancelled: Boolean = false, @SerialName("cancel_reason") val cancelReason: String? = null,
    val host: Person, @SerialName("is_host") val isHost: Boolean, @SerialName("my_person_id") val myPersonId: String, @SerialName("my_vote") val myVote: String, @SerialName("in_split") val inSplit: Boolean = false,
    val venue: VenueRef, @SerialName("est_rate") val estRate: Int? = null, @SerialName("start_at") val startAt: Time, @SerialName("end_at") val endAt: Time, @SerialName("ended_early_at") val endedEarlyAt: Time? = null,
    val note: String? = null, @SerialName("time_version") val timeVersion: Int = 1, @SerialName("nudge_after") val nudgeAfter: Time? = null,
    val people: List<MatchPerson>, val bill: Bill? = null, val dues: List<Due> = emptyList(), val history: List<History> = emptyList(),
    /** Set on the phone: this vote hasn't reached the server yet. */
    val voteWaiting: Boolean = false,
) {
    val going get() = people.filter { it.isIn }
    val waiting get() = people.filter { it.vote == "pending" }
    val out get() = people.filter { it.vote == "out" }
    val myDue get() = if (isHost) null else dues.firstOrNull { it.personId == myPersonId }
    val estimate get() = estRate?.let { app.cricfy.core.boxTotal(it, app.cricfy.core.minutesBetween(startAt, endAt)) }

    /** `live` and `awaiting_bill` follow from the clock, so saved data stays right as time passes. */
    fun stateAt(now: Instant) = when {
        state != "open" && state != "live" && state != "awaiting_bill" -> state
        now < startAt -> "open"
        now < endAt && endedEarlyAt == null -> "live"
        else -> "awaiting_bill"
    }
}

@Serializable data class Event(val id: String, val type: String, @SerialName("match_id") val matchId: String? = null, @SerialName("actor_id") val actorId: String? = null, val data: JsonObject, @SerialName("created_at") val createdAt: Time, @SerialName("read_at") val readAt: Time? = null) {
    fun text(k: String): String = (data[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
}

@Serializable data class FirebaseConfig(val apiKey: String, val appId: String, val projectId: String, val senderId: String)
@Serializable data class Health(val ok: Boolean, val app: String = "", val firebase: FirebaseConfig? = null, @SerialName("push_ready") val pushReady: Boolean = false, @SerialName("latest_build") val latestBuild: Int? = null, @SerialName("download_url") val downloadUrl: String? = null)
@Serializable data class SignedIn(val token: String, @SerialName("recovery_code") val recoveryCode: String? = null, val me: Me)
@Serializable data class NameCheck(val free: Boolean, val message: String? = null)
@Serializable data class FriendAnswer(val friend: String)
@Serializable data class Users(val users: List<Person>)
@Serializable data class Events(val events: List<Event>)
@Serializable data class Link(val url: String)
@Serializable data class Ok(val ok: Boolean = true, @SerialName("push_ready") val pushReady: Boolean = false)
@Serializable data class Sync(val cursor: String, val time: Time, val me: Me? = null, val friends: Friends? = null, val venues: List<Venue>? = null, val matches: List<Match>? = null, val unread: Int? = null)
@Serializable data class OpenMatch(val id: String, @SerialName("venue_name") val venue: String, @SerialName("start_at") val startAt: Time, val hosting: Boolean)

@Serializable data class ErrorBody(val code: String, val message: String, val field: String? = null)
@Serializable data class ErrorEnvelope(val error: ErrorBody, val match: Match? = null, val matches: List<OpenMatch> = emptyList())
