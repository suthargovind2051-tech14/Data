package app.cricfy.data

import android.content.Context
import app.cricfy.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant

data class Snap(
    val me: Me? = null, val friends: Friends = Friends(), val venues: List<Venue> = emptyList(), val matches: List<Match> = emptyList(), val unread: Int = 0,
    /** False until there is something to show, saved or fresh. */
    val ready: Boolean = false, val updatedAt: Instant? = null,
) { fun match(id: String?) = matches.firstOrNull { it.id == id } }

sealed interface Session { data object Loading : Session; data object Out : Session; data class In(val token: String) : Session }

/** The one place that knows the app's data. Screens read `snap` and call the functions. */
class Repo(private val c: Context, val settings: Settings, private val dao: SavedDao, val scope: CoroutineScope, private val bakedServer: String, private val allowPlainHttp: Boolean) {
    private val _snap = MutableStateFlow(Snap()); val snap: StateFlow<Snap> = _snap.asStateFlow()
    private val _session = MutableStateFlow<Session>(Session.Loading); val session: StateFlow<Session> = _session.asStateFlow()
    private val _offline = MutableStateFlow(false); val offline: StateFlow<Boolean> = _offline.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8); val messages: SharedFlow<String> = _messages.asSharedFlow()
    private val _health = MutableStateFlow<Health?>(null); val health: StateFlow<Health?> = _health.asStateFlow()
    private val _server = MutableStateFlow<String?>(null); val server: StateFlow<String?> = _server.asStateFlow()

    val net = Net({ (session.value as? Session.In)?.token }, c::getString)
    private var api: Api? = null
    private var cursor: String? = null
    private var votes = listOf<WaitingVote>()
    private val syncing = Mutex()
    private val saving = Mutex()
    private val starting = Mutex()
    private var started = false

    /** Called after every change, so reminders on the phone always fit the latest matches. */
    var onChange: suspend (Snap) -> Unit = {}
    var onLogin: suspend () -> Unit = {}
    var onWaitingVote: () -> Unit = {}

    // ---------- start, log in, log out ----------

    suspend fun start() = starting.withLock {
        if (started) return@withLock
        val base = serverBase(bakedServer.ifEmpty { settings.prefs.first().server }, allowPlainHttp)
        if (base != null) use(base)
        val token = settings.token()
        val saved = dao.all().associate { it.key to it }
        votes = dao.votes()
        if (token != null && saved["me"] != null) {
            fun <T> read(k: String, d: (String) -> T): T? = saved[k]?.let { runCatching { d(it.json) }.getOrNull() }
            _snap.value = Snap(
                read("me") { json.decodeFromString<Me>(it) }, read("friends") { json.decodeFromString<Friends>(it) } ?: Friends(), read("venues") { json.decodeFromString<List<Venue>>(it) }.orEmpty(),
                withVotes(read("matches") { json.decodeFromString<List<Match>>(it) }.orEmpty()), saved["unread"]?.json?.toIntOrNull() ?: 0, true, saved["me"]?.at?.let(Instant::ofEpochMilli),
            )
            // Without every part there is nothing to compare with, so ask for everything.
            cursor = saved["cursor"]?.json?.takeIf { listOf("me", "friends", "venues", "matches").all { k -> read(k) { t -> json.parseToJsonElement(t) } != null } }
        }
        _session.value = if (token == null) Session.Out else Session.In(token)
        started = true
    }

    private fun use(base: String) { _server.value = base; net.use(base); api = net.api(base) }
    /** For tests: another address, to see what happens when the server can't be reached. */
    @androidx.annotation.VisibleForTesting internal fun testServer(base: String) = use(base)
    private fun api(): Api = api ?: throw ApiError(0, "no_server", c.getString(R.string.error_no_server))

    /** Checks that a CricFy server really answers there, then keeps the address. */
    suspend fun setServer(typed: String): Result<Unit> = attempt {
        val base = serverBase(typed, allowPlainHttp) ?: throw ApiError(0, "bad_address", c.getString(R.string.server_bad))
        val h = runCatching { net.api(base).health() }.getOrElse { throw if (it is Offline) it else ApiError(0, "bad_address", c.getString(R.string.server_bad)) }
        if (!h.ok) throw ApiError(0, "bad_address", c.getString(R.string.server_bad))
        settings.server(base); use(base); _health.value = h
    }
    suspend fun checkHealth(): Health? = attempt { api().health().also { _health.value = it } }.getOrNull()

    private suspend fun signedIn(s: SignedIn, enter: Boolean = true): SignedIn {
        wipe()
        settings.token(s.token)
        _snap.value = Snap(me = s.me)
        pendingToken = s.token
        if (enter) enter()
        return s
    }
    private var pendingToken: String? = null
    /** After sign-up the recovery code is shown first, and only then does the app open. */
    suspend fun enter() {
        val t = pendingToken ?: settings.token() ?: return
        pendingToken = null
        _session.value = Session.In(t)
        onLogin()
        scope.launch { refresh() }
    }

    suspend fun signup(name: String, username: String, age: Int, phone: String, upi: String, password: String) = attempt {
        signedIn(api().signup(buildJsonObject { put("name", name); put("username", username); put("age", age); put("phone", phone); put("upi_id", upi); put("password", password); put("device_name", android.os.Build.MODEL) }), enter = false)
    }
    suspend fun login(username: String, password: String) = attempt { signedIn(api().login(buildJsonObject { put("username", username); put("password", password); put("device_name", android.os.Build.MODEL) })) }
    suspend fun recover(username: String, code: String, password: String) = attempt {
        signedIn(api().recover(buildJsonObject { put("username", username); put("recovery_code", code); put("password", password); put("device_name", android.os.Build.MODEL) }), enter = false)
    }
    suspend fun usernameFree(name: String) = attempt { api().username(name) }
    suspend fun logout(everywhere: Boolean) = attempt {
        val r = runCatching { api().logout(buildJsonObject { put("all", everywhere) }) }
        if (everywhere) r.getOrThrow() // must reach the server; this phone alone can always log out
        signOut()
    }
    suspend fun deleteAccount(password: String, anyway: Boolean) = attempt { api().deleteMe(buildJsonObject { put("password", password); put("anyway", anyway) }); signOut() }

    private suspend fun signOut() { settings.token(null); wipe(); _session.value = Session.Out; onChange(Snap()) }
    private suspend fun wipe() {
        dao.clearSaved(); dao.clearVotes(); dao.clearSeen(); settings.lastEvent(null)
        cursor = null; votes = emptyList(); _snap.value = Snap()
    }

    /** Runs a call, notes whether the phone is online, and logs out when the server says so. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block()).also { _offline.value = false }
    } catch (e: ApiError) {
        if (e.status != 0) _offline.value = false
        if (e.status == 401 && e.code == "signed_out" && session.value is Session.In) { signOut(); _messages.tryEmit(e.message) }
        Result.failure(e)
    } catch (e: Offline) { _offline.value = true; Result.failure(e) }

    fun say(text: String) { _messages.tryEmit(text) }
    fun explain(e: Throwable): String = (e as? ApiError)?.message ?: c.getString(if (phoneOnline()) R.string.error_no_answer else R.string.error_offline)
    /** The phone has working internet, so if nothing answers, it's the server and not the phone. */
    fun phoneOnline(): Boolean {
        val m = c.getSystemService(android.net.ConnectivityManager::class.java)
        return m.getNetworkCapabilities(m.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    // ---------- keeping fresh ----------

    suspend fun refresh(): Result<Unit> = syncing.withLock {
        attempt {
            sendVotes()
            val s = api().sync(cursor)
            _snap.update { o ->
                Snap(s.me ?: o.me, s.friends ?: o.friends, s.venues ?: o.venues, s.matches?.let(::withVotes) ?: o.matches, s.unread ?: o.unread, true, Instant.now())
            }
            cursor = s.cursor
            save()
        }
    }
    private suspend fun save() = saving.withLock {
        val s = _snap.value; val now = System.currentTimeMillis()
        val me = s.me ?: return@withLock
        dao.save(
            Saved("me", json.encodeToString(me), s.updatedAt?.toEpochMilli() ?: now), Saved("friends", json.encodeToString(s.friends), now), Saved("venues", json.encodeToString(s.venues), now),
            Saved("matches", json.encodeToString(s.matches), now), Saved("unread", s.unread.toString(), now), Saved("cursor", cursor.orEmpty(), now),
        )
        onChange(s)
    }
    private fun withVotes(l: List<Match>) = l.map { m ->
        val v = votes.firstOrNull { it.matchId == m.id && it.timeVersion == m.timeVersion } ?: return@map m
        m.copy(myVote = v.vote, voteWaiting = true, people = m.people.map { if (it.id == m.myPersonId) it.copy(vote = v.vote, votedAt = Instant.ofEpochMilli(v.at)) else it })
    }
    private suspend fun keep(m: Match): Match {
        val shown = withVotes(listOf(m)).first()
        _snap.update { s -> s.copy(matches = if (s.match(m.id) == null) s.matches + shown else s.matches.map { if (it.id == m.id) shown else it }) }
        save()
        return shown
    }
    private suspend fun onMatch(block: suspend (Api) -> Match): Result<Match> = attempt {
        try { keep(block(api())) } catch (e: ApiError) { e.match?.let { keep(it) }; throw e }
    }
    suspend fun openMatch(id: String): Result<Match> = attempt {
        try { keep(api().match(id)) } catch (e: ApiError) {
            if (e.status == 404) { _snap.update { s -> s.copy(matches = s.matches.filterNot { it.id == id }) }; save() }
            throw e
        }
    }

    // ---------- people ----------

    suspend fun search(q: String) = attempt { api().search(q).users }
    suspend fun user(id: String) = attempt { api().user(id) }
    private suspend fun friendCall(block: suspend (Api) -> FriendAnswer) = attempt { block(api()).friend.also { scope.launch { refresh() } } }
    suspend fun ask(id: String) = friendCall { it.ask(buildJsonObject { put("user_id", id) }) }
    suspend fun answer(id: String, yes: Boolean) = friendCall { it.answer(id, if (yes) "accept" else "decline") }
    suspend fun unfriend(id: String) = friendCall { it.unfriend(id) }
    suspend fun block(id: String, on: Boolean) = attempt { if (on) api().block(id) else api().unblock(id); refresh(); Unit }
    suspend fun editMe(b: JsonObjectBuilder.() -> Unit) = attempt { api().editMe(buildJsonObject(b)).also { m -> _snap.update { it.copy(me = m) }; save() } }
    suspend fun setAvatar(jpeg: ByteArray?) = attempt { (if (jpeg == null) api().removeAvatar() else api().avatar(part(jpeg))).also { m -> _snap.update { it.copy(me = m) }; save() } }

    // ---------- venues ----------

    private fun venueBody(name: String, map: String?, phone: String?, notes: String?, rates: List<Int?>) = buildJsonObject {
        put("name", name); put("map_url", map); put("phone", phone); put("notes", notes); putJsonArray("rates") { rates.forEach { add(it?.let(::JsonPrimitive) ?: JsonNull) } }
    }
    suspend fun saveVenue(id: String?, name: String, map: String?, phone: String?, notes: String?, rates: List<Int?>) = attempt {
        val b = venueBody(name, map, phone, notes, rates)
        val v = if (id == null) api().addVenue(b) else api().editVenue(id, b)
        _snap.update { s -> s.copy(venues = if (s.venues.any { it.id == v.id }) s.venues.map { if (it.id == v.id) v else it } else listOf(v) + s.venues) }
        save(); v
    }
    suspend fun hideVenue(id: String) = attempt { api().hideVenue(id); _snap.update { s -> s.copy(venues = s.venues.filterNot { it.id == id }) }; save() }

    // ---------- matches ----------

    data class NewGuest(val name: String, val phone: String?, val payerUserId: String?)
    private fun guestBody(g: NewGuest) = buildJsonObject { put("name", g.name); put("phone", g.phone); put("payer_user_id", g.payerUserId) }
    suspend fun plan(venue: String, start: Instant, end: Instant, note: String?, players: List<String>, guests: List<NewGuest>) = onMatch {
        it.plan(buildJsonObject {
            put("venue_id", venue); put("start_at", start.toString()); put("end_at", end.toString()); put("note", note)
            putJsonArray("player_ids") { players.forEach { p -> add(JsonPrimitive(p)) } }; putJsonArray("guests") { guests.forEach { g -> add(guestBody(g)) } }
        })
    }
    suspend fun edit(m: Match, venue: String?, start: Instant, end: Instant, note: String?) = onMatch {
        it.editMatch(m.id, buildJsonObject {
            put("version", m.version); if (venue != null) put("venue_id", venue)
            put("start_at", start.toString()); put("end_at", end.toString()); put("note", note)
        })
    }
    private val none = JsonObject(emptyMap())
    suspend fun cancel(id: String, reason: String?) = onMatch { it.act(id, "cancel", buildJsonObject { put("reason", reason) }) }
    suspend fun endEarly(id: String) = onMatch { it.act(id, "end", none) }
    suspend fun nudge(id: String) = onMatch { it.act(id, "nudge", none) }
    suspend fun invite(id: String, users: List<String>) = onMatch { it.act(id, "players", buildJsonObject { putJsonArray("player_ids") { users.forEach { u -> add(JsonPrimitive(u)) } } }) }
    suspend fun removePlayer(id: String, person: String) = onMatch { it.removePlayer(id, person) }
    suspend fun addGuest(id: String, g: NewGuest) = onMatch { it.act(id, "guests", guestBody(g)) }
    suspend fun editGuest(id: String, person: String, g: NewGuest) = onMatch { it.editGuest(id, person, guestBody(g)) }
    suspend fun removeGuest(id: String, person: String) = onMatch { it.removeGuest(id, person) }

    /**
     * Shows the vote at once, then sends it. Without a connection it stays waiting and goes later.
     * If the server says no, the vote goes back to what it was and the reason is shown.
     */
    suspend fun vote(matchId: String, vote: String, timeVersion: Int? = null): Result<Boolean> {
        val v = WaitingVote(matchId, vote, timeVersion ?: _snap.value.match(matchId)?.timeVersion ?: 1, System.currentTimeMillis())
        dao.addVote(v)
        votes = votes.filterNot { it.matchId == matchId } + v
        _snap.update { it.copy(matches = withVotes(it.matches)) }
        return try { send(v); Result.success(true) } catch (e: Offline) {
            _offline.value = true; onWaitingVote(); Result.success(false)
        } catch (e: ApiError) { say(e.message); Result.failure(e) }
    }
    private suspend fun send(v: WaitingVote) {
        try {
            val m = api().vote(v.matchId, buildJsonObject { put("vote", v.vote); put("time_version", v.timeVersion) })
            drop(v); keep(m); _offline.value = false
        } catch (e: ApiError) {
            if (e.status >= 500 || e.status == 0) throw Offline() // not an answer about the vote
            drop(v)
            attempt { keep(api().match(v.matchId)) }
            throw e
        }
    }
    private suspend fun drop(v: WaitingVote) {
        dao.dropVote(v.matchId, v.at)
        votes = votes.filterNot { it.matchId == v.matchId && it.at == v.at }
    }
    /** True when nothing is waiting any more. */
    suspend fun sendVotes(): Boolean {
        for (v in votes.toList()) try { send(v) } catch (e: ApiError) { say(c.getString(R.string.vote_refused, e.message)) } catch (e: Offline) { return false }
        return true
    }
    val hasWaitingVotes get() = votes.isNotEmpty()

    // ---------- money ----------

    data class BillInput(val start: Instant, val end: Instant, val rate: Int?, val total: Int?, val extras: List<Extra>, val played: List<String>, val adjusted: Map<String, Int>)
    suspend fun postBill(m: Match, b: BillInput) = onMatch {
        it.bill(m.id, buildJsonObject {
            put("version", m.version); put("start_at", b.start.toString()); put("end_at", b.end.toString()); put("rate_per_hour", b.rate); put("box_total", b.total)
            putJsonArray("extras") { b.extras.forEach { e -> add(buildJsonObject { put("label", e.label); put("amount", e.amount) }) } }
            putJsonArray("played_person_ids") { b.played.forEach { p -> add(JsonPrimitive(p)) } }
            put("adjusted", buildJsonArray { b.adjusted.forEach { (p, a) -> add(buildJsonObject { put("person_id", p); put("amount", a) }) } })
        })
    }
    private fun part(jpeg: ByteArray) = MultipartBody.Part.createFormData("image", "picture.jpg", jpeg.toRequestBody("image/jpeg".toMediaType()))
    suspend fun sendProof(due: String, jpeg: ByteArray, ref: String) = onMatch { it.proof(due, part(jpeg), ref.toRequestBody("text/plain".toMediaType())) }
    suspend fun proofImage(id: String) = attempt { api().proofImage(id).url.let(::full) }
    suspend fun approve(proof: String) = onMatch { it.decide(proof, "approve", none) }
    suspend fun reject(proof: String, reason: String) = onMatch { it.decide(proof, "reject", buildJsonObject { put("reason", reason) }) }
    suspend fun undo(proof: String) = onMatch { it.decide(proof, "undo", none) }
    suspend fun markPaid(due: String, method: String) = onMatch { it.markPaid(due, buildJsonObject { put("method", method) }) }
    suspend fun markReturned(due: String, amount: Int) = onMatch { it.markReturned(due, buildJsonObject { put("amount", amount) }) }
    suspend fun pause(due: String, on: Boolean) = onMatch { it.editDue(due, buildJsonObject { put("reminders_paused", on) }) }

    // ---------- activity ----------

    suspend fun events(before: String? = null) = attempt { api().events(before = before).events }
    suspend fun eventsAfter(id: String?) = attempt { api().events(after = id).events }
    suspend fun markRead() = attempt { api().read(none); _snap.update { it.copy(unread = 0) }; save() }
    suspend fun testNotification() = attempt { api().test(none) }
    val signedIn get() = session.value is Session.In
    suspend fun pushToken(t: String?) = attempt { api().pushToken(buildJsonObject { put("token", t) }) }

    /** True the first time only. For reminders and celebrations. */
    suspend fun once(key: String): Boolean = dao.see(Seen(key, System.currentTimeMillis())) != -1L
    suspend fun wasSeen(key: String): Boolean = dao.seen(key) > 0
    suspend fun tidy() = dao.forget(System.currentTimeMillis() - 90L * 86_400_000)

    /** Pictures come as "/v1/…". */
    fun full(path: String): String = (server.value?.removeSuffix("/v1/") ?: "") + path
}
