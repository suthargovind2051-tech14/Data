package app.cricfy.ui

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.*
import app.cricfy.data.ApiError
import app.cricfy.data.Match
import app.cricfy.data.MatchPerson
import app.cricfy.data.Repo
import java.time.Duration
import java.time.Instant

@Composable fun MatchScreen(id: String) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val stage = LocalStage.current; val snap by repo.snap.collectAsState(); val now = rememberNow(); val c = LocalContext.current
    val m = snap.match(id); val act = rememberAct(); var failed by remember { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    val gone = tr(R.string.match_gone)
    LaunchedEffect(id, tries) { failed = null; repo.openMatch(id).onFailure { if ((it as? ApiError)?.status == 404) { repo.say(gone); nav.home() } else failed = it } }
    // Removed while this screen was open.
    var had by remember { mutableStateOf(false) }; if (m != null) had = true
    LaunchedEffect(m == null) { if (m == null && had) { repo.say(gone); nav.home() } }
    LaunchedEffect(Unit) { c.app.notifier.clearMatch(id) }
    LaunchedEffect(m?.state) { if (m != null && m.state == "settled" && !m.wasCancelled && m.endAt > Instant.now().minus(Duration.ofDays(30)) && (m.isHost || m.myDue != null) && m.dues.isNotEmpty() && repo.once("settled:$id")) stage.settled(stage.spots["field:$id"]) }
    if (m == null) { Page(null, nav::back) { if (failed != null) item { ErrorBox(repo.explain(failed!!), { tries++ }) } else { item { Ghost(Modifier.fillMaxWidth().height(220.dp)) }; item { GhostRows() } } }; return }

    val s = m.stateAt(now); val beforeStart = s == "open"; val canGuests = m.isHost && s in listOf("open", "live", "awaiting_bill")
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }; var person by rememberSaveable { mutableStateOf<String?>(null) }
    val dirs = m.venue.mapUrl; val back = owedBack(m)
    Page(null, nav::back, refresh = { repo.openMatch(id); repo.refresh() }, actions = {
        if (dirs != null) IconBtn(Ic.directions, tr(R.string.directions), { openWeb(c, dirs) })
        if (s == "open" || s == "live") IconBtn(Ic.calendar, tr(R.string.add_to_calendar), { openLink(c, calendar(m)) })
        val text = tr(R.string.share_match, m.venue.name, fmtDate(m.startAt), fmtRange(m.startAt, m.endAt)) + (dirs?.let { "\n$it" } ?: ""); IconBtn(Ic.share, tr(R.string.share), { shareText(c, text) })
        if (m.isHost && s in listOf("open", "live", "awaiting_bill")) IconBtn(Ic.more, tr(R.string.more), { sheet = "menu" })
    }, bottom = bottom(m, s, nav, act) { sheet = it }) {
        item("head") { Panel(Modifier.grow("match:$id"), pad = 12.dp) {
            FieldView(m); Spacer(Modifier.height(14.dp))
            Column(Modifier.padding(horizontal = 4.dp)) {
                FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(6.dp)) { if (beforeStart) Countdown(m) else StateChip(m, now); if (beforeStart && m.isHost) Chip(tr(R.string.you_host)) }
                Text(m.venue.name, style = Type.title); Text("${fmtDate(m.startAt)}, ${fmtRange(m.startAt, m.endAt)}")
                if (m.endAt.ist().toLocalDate() != m.startAt.ist().toLocalDate()) Text(tr(R.string.ends_day, dayLong(m.endAt.ist().toLocalDate()), fmtTime(m.endAt)), color = pal.ink2, style = Type.small)
                Text(if (m.isHost) tr(R.string.you_host_this) else tr(R.string.hosted_by, m.host.name), color = pal.ink2, style = Type.small)
                if (!m.note.isNullOrEmpty()) Text(m.note, Modifier.padding(top = 10.dp)); if (!m.venue.notes.isNullOrEmpty()) Text(tr(R.string.venue_notes, m.venue.notes), Modifier.padding(top = 6.dp), color = pal.ink2, style = Type.small)
                Spacer(Modifier.height(12.dp)); if (beforeStart || s == "live") CountsLine(m); Spacer(Modifier.height(4.dp))
            } } }
        if (m.wasCancelled || s == "cancelled") item("cancel") { Note(m.cancelReason?.takeIf { it.isNotBlank() }?.let { tr(R.string.cancelled_because, it) } ?: tr(R.string.cancelled_text), Ic.close, pal.no, pal.noSoft) }
        if (s == "awaiting_bill" && !m.isHost) item("wait") { Note(tr(R.string.waiting_cost), Ic.clock) }
        back?.let { back -> item("back") { Note(back, Ic.cash, pal.yes, pal.yesSoft) } }
        item("cost") { CostPanel(m, nav) }

        val open = m.bill == null
        if (open) {
            val players = m.people.filter { !it.guest }; val guests = m.people.filter { it.guest }; val inP = players.filter { it.isIn }.sortedBy { it.votedAt }; val wait = players.filter { it.vote == "pending" }; val out = players.filter { it.vote == "out" }
            people("in", R.string.list_in, inP, m) { person = it }
            if (wait.isNotEmpty()) { item("wt") { SectionTitle(tr(R.string.list_waiting), count = wait.size, action = if (m.isHost && beforeStart) ({
                val at = m.nudgeAfter; val ready = at == null || at <= now
                if (ready) Btn(tr(R.string.nudge), { act.run("nudge", done = { _: Match -> repo.say(c.getString(R.string.nudged)) }) { repo.nudge(id) } }, kind = Kind.Soft, icon = Ic.nudge, busy = act.busy == "nudge", height = 48.dp) else Text(tr(R.string.nudged_until, fmtTime(at!!)), color = pal.ink2, style = Type.small)
            }) else null) }; rows(wait, m) { person = it } }
            people("out", R.string.list_out, out, m) { person = it }
            if (guests.isNotEmpty() || canGuests) { item("gt") { SectionTitle(tr(R.string.guests), count = guests.size.takeIf { it > 0 }, action = if (canGuests) ({ Btn(tr(R.string.add_guest), { sheet = "guest" }, kind = Kind.Soft, icon = Ic.plus, height = 48.dp) }) else null) }; rows(guests, m) { person = it } }
        } else {
            item("st") { SectionTitle(tr(R.string.who_paid)) }
            item("sp") { Panel { m.people.filter { it.share != null }.forEachIndexed { i, p -> if (i > 0) Line(); val payer = p.payerPersonId?.let { q -> m.people.firstOrNull { it.id == q }?.name }
                PersonRow(nameOf(p, m), listOfNotNull(if (p.guest) tr(R.string.guest) else null, payer?.let { tr(R.string.pays_through, it) }).joinToString(" · ").ifEmpty { null }, { Avatar(p) }) { Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(rupees(p.share!!), style = Type.strong)
                    if (p.host) Text(tr(R.string.covered), color = pal.ink2, style = Type.small) else if (p.paid == true) ChipIn(tr(R.string.paid)) else ChipWait(tr(R.string.not_paid)) } } } } }
        }
        if (m.history.isNotEmpty()) { item("ht") { SectionTitle(tr(R.string.history)) }; item("h") { Panel { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { m.history.sortedByDescending { it.at }.forEach { h -> Column { Text(h.text); Text("${fmtDate(h.at)}, ${fmtTime(h.at)}", color = pal.ink2, style = Type.small) } } } } } }
    }

    when (sheet) {
        "menu" -> Sheet({ sheet = null }, m.venue.name) {
            if (beforeStart) { LinkRow(Ic.edit, tr(R.string.edit_match)) { sheet = null; nav.go("edit/$id") }; LinkRow(Ic.friends, tr(R.string.invite_more)) { sheet = "invite" } }
            LinkRow(Ic.plus, tr(R.string.add_guest)) { sheet = "guest" }; LinkRow(Ic.trash, tr(R.string.cancel_match), color = pal.no) { sheet = "cancel" }
        }
        "cancel" -> { var why by rememberSaveable { mutableStateOf("") }; val done = tr(R.string.match_cancelled)
            Confirm(tr(R.string.cancel_ask, dayLong(m.startAt.ist().toLocalDate()), m.venue.name), tr(R.string.cancel_text), tr(R.string.cancel_match), tr(R.string.keep_it), { sheet = null }, act.busy != null, extra = { Input(tr(R.string.reason_optional), why, { why = it.take(200) }, single = false) }) {
                act.run(done = { _: Match -> sheet = null; repo.say(done) }) { repo.cancel(id, why.trim().ifEmpty { null }) } } }
        "end" -> Confirm(tr(R.string.end_ask), tr(R.string.end_text), tr(R.string.end_and_split), tr(R.string.keep_playing), { sheet = null }, act.busy != null, danger = false) { act.run(done = { _: Match -> sheet = null; nav.go("bill/$id") }) { repo.endEarly(id) } }
        "guest" -> GuestSheet(null, payers(m), act.busy != null, { sheet = null }) { g -> act.run(done = { _: Match -> sheet = null }) { repo.addGuest(id, g) } }
        "invite" -> InviteSheet(m, act, { sheet = null })
    }
    m.people.firstOrNull { it.id == person }?.let { p -> PersonSheet(m, p, beforeStart, canGuests, act) { person = null } }
}

private fun calendar(m: Match) = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, m.startAt.toEpochMilli()).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, m.endAt.toEpochMilli())
    .putExtra(CalendarContract.Events.TITLE, "Box cricket: ${m.venue.name}").putExtra(CalendarContract.Events.EVENT_LOCATION, m.venue.mapUrl ?: m.venue.name).putExtra(CalendarContract.Events.DESCRIPTION, m.note.orEmpty())

@Composable private fun bottom(m: Match, s: String, nav: Nav, act: Act, open: (String) -> Unit): (@Composable ColumnScope.() -> Unit)? = when {
    s == "open" -> ({ VoteButtons(m) })
    s == "live" && m.isHost -> ({ Btn(tr(R.string.end_and_split), { open("end") }, Modifier.fillMaxWidth()) })
    s == "awaiting_bill" && m.isHost -> ({ Btn(tr(R.string.add_the_cost), { nav.go("bill/${m.id}") }, Modifier.fillMaxWidth()) })
    s == "settling" && m.isHost -> ({ Btn(tr(R.string.review_payments), { nav.go("review/${m.id}") }, Modifier.fillMaxWidth()) })
    s == "settling" && m.myDue?.let { it.needsPaying && it.outstanding > 0 } == true -> ({ Btn(tr(R.string.pay_amount, rupees(m.myDue!!.outstanding)), { nav.go("pay/${m.id}") }, Modifier.fillMaxWidth()) })
    s == "cancelled" && m.isHost && m.bill == null && m.going.isNotEmpty() -> ({ Btn(tr(R.string.split_charge), { nav.go("bill/${m.id}") }, Modifier.fillMaxWidth(), Kind.Soft) })
    else -> null
}

/** "Amit" and "Amit (2)" when two guests share a name. */
fun nameOf(p: MatchPerson, m: Match): String { val same = m.people.filter { it.name == p.name && it.guest }.sortedBy { it.addedAt }; val i = same.indexOfFirst { it.id == p.id }; return if (i > 0) "${p.name} (${i + 1})" else p.name }

private fun androidx.compose.foundation.lazy.LazyListScope.people(key: String, title: Int, list: List<MatchPerson>, m: Match, open: (String) -> Unit) { if (list.isEmpty()) return; item("t$key") { SectionTitle(tr(title), count = list.size) }; rows(list, m, open) }
private fun androidx.compose.foundation.lazy.LazyListScope.rows(list: List<MatchPerson>, m: Match, open: (String) -> Unit) = list.forEach { p -> item(p.id) {
    val payer = p.payerPersonId?.let { q -> m.people.firstOrNull { it.id == q }?.name }
    val sub = if (p.guest) listOfNotNull(tr(R.string.guest), payer?.let { tr(R.string.pays_through, it) }).joinToString(" · ") else listOfNotNull(p.username?.let { "@$it" }, if (p.host) tr(R.string.host) else null, if (p.id == m.myPersonId) tr(R.string.you) else null).joinToString(" · ")
    Panel(pad = 8.dp, onClick = { open(p.id) }) { PersonRow(nameOf(p, m), sub, { Avatar(p) }, Modifier.padding(horizontal = 6.dp)) { if (p.guest || p.isIn) Ico(Ic.check, tr(R.string.vote_in), tint = pal.yes) else if (p.vote == "out") Ico(Ic.close, tr(R.string.vote_out), tint = pal.no) else Ico(Ic.clock, tr(R.string.not_voted), tint = pal.wait) } }
} }

@Composable private fun CostPanel(m: Match, nav: Nav) = Panel {
    val b = m.bill
    if (b == null) {
        val e = m.estimate; Text(tr(R.string.cost), style = Type.heading)
        if (e != null) { Text(tr(R.string.estimate_line, hours(minutesBetween(m.startAt, m.endAt)), rupees(m.estRate!!), rupees(e))); aboutEach(m)?.let { Text(it, color = pal.ink2, style = Type.small) }; if (m.state != "cancelled") Text(tr(R.string.estimate_only), color = pal.ink2, style = Type.small) }
        else Text(tr(R.string.no_price, dayLong(m.startAt.ist().toLocalDate())), color = pal.ink2)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(tr(R.string.total), Modifier.weight(1f), style = Type.heading); Text(rupees(b.total), style = Type.title) }
        Text(b.ratePerHour?.let { tr(R.string.estimate_line, hours(minutesBetween(b.startAt, b.endAt)), rupees(it), rupees(b.boxTotal)) } ?: tr(R.string.by_hand), color = pal.ink2, style = Type.small)
        b.extras.forEach { Text("${it.label} ${rupees(it.amount)}", color = pal.ink2, style = Type.small) }
        val mine = m.people.firstOrNull { it.id == m.myPersonId }
        if (mine?.share != null) { Spacer(Modifier.height(8.dp)); Text(if (m.isHost) tr(R.string.your_share_covered, rupees(mine.share)) else shareLine(m), style = Type.strong) }
        if (m.inSplit && !m.isHost) { Spacer(Modifier.height(8.dp)); Btn(tr(R.string.payment_details), { nav.go("pay/${m.id}") }, kind = Kind.Soft, icon = Ic.qr) }
        if (m.isHost && m.state != "settling") { Spacer(Modifier.height(8.dp)); Btn(tr(R.string.review_payments), { nav.go("review/${m.id}") }, kind = Kind.Soft) }
    }
}
/** "Your share ₹450 + Amit ₹450 = ₹900" */
@Composable fun shareLine(m: Match): String { val d = m.myDue ?: return ""; val own = d.parts.filter { it.own }; val rest = d.parts.filter { !it.own }
    return if (rest.isEmpty()) tr(R.string.your_share, rupees(d.amount)) else (own.map { tr(R.string.your_share, rupees(it.amount)) } + rest.map { "${it.name} ${rupees(it.amount)}" }).joinToString(" + ") + " = ${rupees(d.amount)}" }
@Composable private fun owedBack(m: Match): String? = m.myDue?.takeIf { it.outstanding < 0 }?.let { tr(R.string.host_owes_you, rupees(-it.outstanding)) }
/** "3 hours", "1 hour", "2½ hours" */
@Composable fun hours(min: Int): String = if (min % 60 == 0) trn(R.plurals.hours, min / 60, min / 60) else if (min % 60 == 30) tr(R.string.half_hours, if (min >= 60) "${min / 60}½" else "½") else tr(R.string.h_min, min / 60, min % 60)

// ---------- sheets ----------

fun payers(m: Match): List<Pair<String, String>> = m.people.filter { !it.guest && !it.host && it.userId != null }.map { it.userId!! to it.name }

/** Name, number, and who pays for the guest. */
@Composable fun GuestSheet(edit: Triple<String, String, String?>?, payers: List<Pair<String, String>>, busy: Boolean, onClose: () -> Unit, onSave: (Repo.NewGuest) -> Unit) {
    var name by rememberSaveable { mutableStateOf(edit?.first.orEmpty()) }; var phone by rememberSaveable { mutableStateOf(edit?.second.orEmpty()) }; var payer by rememberSaveable { mutableStateOf(edit?.third) }; var tried by remember { mutableStateOf(false) }
    val okName = name.trim().length in 1..40; val okPhone = phone.isEmpty() || cleanPhone(phone) != null
    Sheet(onClose, tr(if (edit == null) R.string.add_guest else R.string.edit_guest)) {
        Input(tr(R.string.name), name, { name = it.take(40) }, error = if (tried && !okName) tr(R.string.bad_guest) else null)
        PhoneInput(tr(R.string.phone_optional), phone, { phone = it }, if (tried && !okPhone) tr(R.string.bad_phone) else null, ImeAction.Done, hint = tr(R.string.guest_phone_hint))
        if (payers.isNotEmpty()) {
            Text(tr(R.string.pays_for_guest), style = Type.strong)
            Pick(tr(R.string.host_collects), payer == null, Modifier.fillMaxWidth()) { payer = null }; Text(tr(R.string.host_collects_text), color = pal.ink2, style = Type.small)
            payers.forEach { (id, n) -> Pick(tr(R.string.player_pays, n), payer == id, Modifier.fillMaxWidth()) { payer = id } }
        }
        Btn(tr(if (edit == null) R.string.add_guest else R.string.save), { tried = true; if (okName && okPhone) onSave(Repo.NewGuest(name.trim(), cleanPhone(phone), payer)) }, Modifier.fillMaxWidth(), busy = busy)
    }
}

@Composable private fun InviteSheet(m: Match, act: Act, onClose: () -> Unit) {
    val repo = LocalRepo.current; val snap by repo.snap.collectAsState(); val stage = LocalStage.current; val c = LocalContext.current; val here = m.people.mapNotNull { it.userId }.toSet(); val list = snap.friends.friends.filter { it.id !in here }
    var on by remember { mutableStateOf(setOf<String>()) }
    Sheet(onClose, tr(R.string.invite_more)) {
        if (list.isEmpty()) Text(tr(R.string.all_invited), color = pal.ink2)
        list.forEach { f -> PersonRow(f.name, f.username?.let { "@$it" }, { Avatar(f) }, onClick = { on = if (f.id in on) on - f.id else on + f.id }) { Tick(f.id in on) } }
        if (list.isNotEmpty()) Btn(trn(R.plurals.invite_n, on.size, on.size), { act.run(done = { _: Match -> onClose(); stage.invites(null, emptyList()); repo.say(c.getString(R.string.invited)) }) { repo.invite(m.id, on.toList()) } }, Modifier.fillMaxWidth(), busy = act.busy != null, enabled = on.isNotEmpty())
    }
}

@Composable private fun PersonSheet(m: Match, p: MatchPerson, beforeStart: Boolean, canGuests: Boolean, act: Act, onClose: () -> Unit) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val c = LocalContext.current; var ask by remember { mutableStateOf(false) }; var edit by remember { mutableStateOf(false) }
    val done = { _: Match -> onClose() }
    when {
        edit -> GuestSheet(Triple(p.name, p.phone?.removePrefix("+91").orEmpty(), p.payerPersonId?.let { q -> m.people.firstOrNull { it.id == q }?.userId }), payers(m), act.busy != null, onClose) { g -> act.run(done = done) { repo.editGuest(m.id, p.id, g) } }
        ask -> Confirm(tr(R.string.remove_ask, p.name), if (p.guest) null else tr(R.string.remove_text), tr(R.string.remove), tr(R.string.keep_them), onClose, act.busy != null) { act.run(done = done) { if (p.guest) repo.removeGuest(m.id, p.id) else repo.removePlayer(m.id, p.id) } }
        else -> Sheet(onClose) {
            Row(verticalAlignment = Alignment.CenterVertically) { Avatar(p, 64.dp); Spacer(Modifier.width(16.dp)); Column { Text(nameOf(p, m), style = Type.heading); Text(if (p.guest) tr(R.string.guest) else "@${p.username}", color = pal.ink2) } }
            p.phone?.let { n -> LinkRow(Ic.phone, tr(R.string.call), showPhone(n)) { openLink(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n"))) } }
            if (!p.guest && p.id != m.myPersonId && p.userId != null) LinkRow(Ic.friends, tr(R.string.see_profile)) { onClose(); nav.go("friend/${p.userId}") }
            if (p.guest && canGuests) LinkRow(Ic.edit, tr(R.string.edit_guest)) { edit = true }
            if ((p.guest && canGuests) || (m.isHost && beforeStart && !p.guest && !p.host)) LinkRow(Ic.trash, tr(R.string.remove), color = pal.no) { ask = true }
        }
    }
}
