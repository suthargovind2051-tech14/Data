package app.cricfy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.*
import app.cricfy.data.Extra
import app.cricfy.data.Match
import app.cricfy.data.MatchPerson
import app.cricfy.data.Repo
import kotlinx.coroutines.delay
import java.time.Instant

/** The order that decides who pays the odd rupee: host, players by when they said IN, people added on the bill by name, guests. */
fun payOrder(m: Match, played: Set<String>): List<MatchPerson> {
    val l = m.people.filter { it.id in played }; val players = l.filter { !it.guest && !it.host }
    return l.filter { it.host } + players.filter { it.isIn }.sortedWith(compareBy({ it.votedAt ?: Instant.MAX }, { it.id })) + players.filter { !it.isIn }.sortedWith(compareBy({ it.name }, { it.id })) + l.filter { it.guest }.sortedWith(compareBy({ it.addedAt }, { it.id }))
}

private class BillForm(played: Set<String>, start: Int, end: Int, rate: String) {
    var played by mutableStateOf(played); var start by mutableIntStateOf(start); var end by mutableIntStateOf(end); var rate by mutableStateOf(rate)
    var byHand by mutableStateOf(false); var total by mutableStateOf(""); var extras by mutableStateOf(listOf<Pair<String, String>>()); var adjust by mutableStateOf(false); var fixed by mutableStateOf(mapOf<String, String>())
    companion object { val saver = listSaver<BillForm, Any?>({ f -> listOf(ArrayList(f.played), f.start, f.end, f.rate, f.byHand, f.total, ArrayList(f.extras.flatMap { listOf(it.first, it.second) }), f.adjust, HashMap(f.fixed)) }, { l ->
        @Suppress("UNCHECKED_CAST") BillForm((l[0] as List<String>).toSet(), l[1] as Int, l[2] as Int, l[3] as String).apply { byHand = l[4] as Boolean; total = l[5] as String; extras = (l[6] as List<String>).chunked(2).map { it[0] to it[1] }; adjust = l[7] as Boolean; fixed = l[8] as Map<String, String> } }) }
}
private fun minuteOf(t: Instant) = t.ist().run { hour * 60 + minute }

/** Who played, what it cost, what each person pays. */
@Composable fun BillScreen(id: String) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val stage = LocalStage.current; val snap by repo.snap.collectAsState(); val m = snap.match(id); val act = rememberAct(); val c = LocalContext.current; val offline by repo.offline.collectAsState(); val now = rememberNow()
    LaunchedEffect(id) { if (m == null) repo.openMatch(id); c.app.notifier.clearMatch(id) }
    if (m == null) { Page(tr(R.string.add_the_cost), nav::back) { item { GhostRows() } }; return }
    val tooEarly = m.bill == null && m.stateAt(now) in listOf("open", "live")
    if (tooEarly || !m.isHost) { Page(tr(R.string.add_the_cost), nav::back) { item { Empty(Scene.Coins, tr(R.string.bill_early), tr(R.string.back), onClick = nav::back) } }; return }
    val f = rememberSaveable(saver = BillForm.saver) {
        val b = m.bill
        if (b == null) BillForm(m.going.map { it.id }.toSet(), minuteOf(m.startAt), minuteOf(m.endAt), m.estRate?.toString().orEmpty())
        else BillForm(m.people.filter { it.share != null }.map { it.id }.toSet(), minuteOf(b.startAt), minuteOf(b.endAt), b.ratePerHour?.toString().orEmpty()).apply {
            byHand = b.ratePerHour == null; total = b.boxTotal.toString(); extras = b.extras.map { it.label to it.amount.toString() }; fixed = m.people.filter { it.adjusted && it.share != null }.associate { it.id to it.share.toString() }; adjust = fixed.isNotEmpty() }
    }
    val (start, end) = matchTimes(m.startAt.ist().toLocalDate(), f.start, f.end); val mins = minutesBetween(start, end); val rate = f.rate.toIntOrNull()
    val box = if (f.byHand) f.total.toIntOrNull() ?: 0 else rate?.let { boxTotal(it, mins) } ?: 0
    val extras = f.extras.mapNotNull { (l, a) -> a.toIntOrNull()?.takeIf { it > 0 }?.let { Extra(l.trim(), it) } }; val badExtra = extras.any { it.label.isEmpty() }
    val total = box + extras.sumOf { it.amount }; val order = payOrder(m, f.played); val fixed = if (f.adjust) order.map { f.fixed[it.id]?.toIntOrNull() } else order.map { null }
    val split = split(total, fixed); val shares = order.mapIndexed { i, p -> p.id to split.shares[i] }.toMap()
    val asked = order.count { !it.host && !(it.guest) }; val free = order.filterIndexed { i, _ -> fixed[i] == null }.mapNotNull { shares[it.id] }
    val why = when { offline -> tr(R.string.needs_net); f.played.isEmpty() -> tr(R.string.nobody_played); total < 1 -> tr(R.string.no_total); total > 1_000_000 -> tr(R.string.big_total); badExtra -> tr(R.string.name_extra)
        split.problem > 0 -> tr(R.string.to_assign, rupees(split.problem)); split.problem < 0 -> tr(R.string.too_much, rupees(-split.problem)); else -> null }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }; var posted by remember { mutableStateOf(false) }
    LaunchedEffect(posted) { if (posted) { if (!stage.still) delay(1300); nav.swap(if (m.dues.isEmpty()) "match/$id" else "review/$id") } }
    val said = tr(R.string.bill_posted); val each = if (free.isEmpty()) null else free.min() to free.max()

    fun post() = act.run(done = { r: Match -> sheet = null; stage.coins(stage.spot("total"), payOrder(r, f.played).filter { !it.host }.take(8).mapNotNull { stage.spot("bill:${it.id}") }); posted = true; repo.say(said) }) {
        repo.postBill(m, Repo.BillInput(start, end, if (f.byHand) null else rate, if (f.byHand) box else null, extras, order.map { it.id }, if (f.adjust) order.mapIndexedNotNull { i, p -> fixed[i]?.let { p.id to it } }.toMap() else emptyMap()))
    }
    Page(tr(if (m.bill == null) R.string.add_the_cost else R.string.edit_bill), nav::back, gap = 14.dp, bottom = {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) {
            if (why != null && total > 0 && f.played.isNotEmpty() && !offline) Text(why, color = pal.no, style = Type.strong) else if (each != null && total > 0) Row(verticalAlignment = Alignment.Bottom) { Rolling(rupees(if (posted) 0 else each.second), Type.title, Modifier.spot("total")); Spacer(Modifier.width(6.dp)); Text(tr(R.string.each), Modifier.padding(bottom = 4.dp), color = pal.ink2) }
            if (each != null && each.first != each.second) Text(tr(R.string.some_pay, rupees(each.first)), color = pal.ink2, style = Type.small)
        }
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) { order.filter { !it.host }.take(5).forEach { Avatar(it, 32.dp, Modifier.spot("bill:${it.id}")) } } }
        if (why != null && (total <= 0 || f.played.isEmpty() || offline)) Text(why, color = pal.ink2, style = Type.small)
        Btn(tr(if (m.bill == null) R.string.post_bill else R.string.update_bill), { sheet = "post" }, Modifier.fillMaxWidth(), busy = act.busy != null, enabled = why == null && !posted)
    }) {
        item { Panel { Row(verticalAlignment = Alignment.CenterVertically) { Text(tr(R.string.who_played), Modifier.weight(1f), style = Type.heading); if (m.bill == null) Btn(tr(R.string.add_guest), { sheet = "guest" }, kind = Kind.Plain, icon = Ic.plus) }
            m.people.sortedWith(compareBy({ !it.host }, { it.guest }, { it.vote != "in" }, { it.name })).forEach { p -> val on = p.id in f.played; val sel = tr(R.string.selected)
                PersonRow(nameOf(p, m), when { p.host -> tr(R.string.you); p.guest -> tr(R.string.guest); p.vote == "out" -> tr(R.string.said_out); p.vote == "pending" -> tr(R.string.not_voted); else -> null }, { Avatar(p) }, Modifier.semantics { stateDescription = if (on) sel else "" }, { f.played = if (on) f.played - p.id else f.played + p.id }) { Tick(on) } } } }
        item { Panel { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(R.string.what_cost), style = Type.heading)
            if (!f.byHand) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { TimeBox(tr(R.string.starts), f.start, Modifier.weight(1f)) { sheet = "start" }; TimeBox(tr(R.string.ends), f.end, Modifier.weight(1f)) { sheet = "end" } }
                Input(tr(R.string.price_hour), f.rate, { f.rate = it.filter(Char::isDigit).take(6) }, prefix = "₹", keyboard = KeyboardType.Number)
                Text(if (rate != null) tr(R.string.estimate_line, hours(mins), rupees(rate), rupees(box)) else tr(R.string.type_price), style = Type.strong)
            } else { Input(tr(R.string.total_box), f.total, { f.total = it.filter(Char::isDigit).take(7) }, prefix = "₹", keyboard = KeyboardType.Number); Text(tr(R.string.by_hand), color = pal.ink2, style = Type.small) }
            Btn(tr(if (f.byHand) R.string.use_hours else R.string.type_total), { f.byHand = !f.byHand; if (f.byHand && f.total.isEmpty() && box > 0) f.total = "$box" }, kind = Kind.Plain)
            f.extras.forEachIndexed { i, (l, a) -> Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Input(tr(R.string.extra_what), l, { v -> f.extras = f.extras.toMutableList().also { it[i] = v.take(40) to a } }, Modifier.weight(1.3f), placeholder = tr(R.string.extra_example)); Input("₹", a, { v -> f.extras = f.extras.toMutableList().also { it[i] = l to v.filter(Char::isDigit).take(6) } }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                IconBtn(Ic.close, tr(R.string.remove_name, l), { f.extras = f.extras.filterIndexed { j, _ -> j != i } }, tint = pal.ink2) } }
            if (f.extras.size < 10) Btn(tr(R.string.add_extra), { f.extras = f.extras + ("" to "") }, kind = Kind.Plain, icon = Ic.plus)
        } } }
        item { Panel { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.each_pays), style = Type.heading)
            if (each != null) Row(verticalAlignment = Alignment.Bottom) { Rolling(rupees(each.second), Type.amount); Spacer(Modifier.width(8.dp)); Text(tr(R.string.each), Modifier.padding(bottom = 8.dp), color = pal.ink2, style = Type.heading) }
            Text(tr(R.string.total_is, rupees(total)), color = pal.ink2)
            order.firstOrNull { it.host }?.let { Text(tr(R.string.your_share_covered, rupees(shares[it.id] ?: 0))) }
            SwitchRow(tr(R.string.adjust), tr(R.string.adjust_text), f.adjust) { f.adjust = it }
            if (f.adjust) order.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Avatar(p, 40.dp); Input(nameOf(p, m), f.fixed[p.id].orEmpty(), { v -> val t = v.filter(Char::isDigit).take(7); f.fixed = if (t.isEmpty()) f.fixed - p.id else f.fixed + (p.id to t) }, Modifier.weight(1f), prefix = "₹", placeholder = "${shares[p.id] ?: 0}", keyboard = KeyboardType.Number) } }
        } } }
    }
    when (sheet) {
        "start" -> TimeSheet(tr(R.string.starts), f.start, { sheet = null }, 15) { f.start = it; sheet = null }
        "end" -> TimeSheet(tr(R.string.ends), f.end, { sheet = null }, 15) { f.end = it; sheet = null }
        "guest" -> { val before = m.people.map { it.id }.toSet(); GuestSheet(null, payers(m), act.busy != null, { sheet = null }) { g -> act.run(done = { r: Match -> f.played = f.played + r.people.map { it.id }.filter { it !in before }; sheet = null }) { repo.addGuest(id, g) } } }
        "post" -> Sheet({ sheet = null }, tr(if (m.bill == null) R.string.post_ask else R.string.update_ask)) {
            Text(if (each != null && each.first == each.second && fixed.all { it == null }) trn(R.plurals.will_ask, asked, asked, rupees(each.first)) else trn(R.plurals.will_ask_shares, asked, asked), color = pal.ink2)
            order.forEach { p -> Row { Text(nameOf(p, m), Modifier.weight(1f)); Text(rupees(shares[p.id] ?: 0), style = Type.strong) } }
            Line(); Row { Text(tr(R.string.total), Modifier.weight(1f), style = Type.heading); Text(rupees(total), style = Type.heading) }
            Btn(tr(if (m.bill == null) R.string.post_bill else R.string.update_bill), ::post, Modifier.fillMaxWidth(), busy = act.busy != null); Btn(tr(R.string.cancel), { sheet = null }, Modifier.fillMaxWidth(), Kind.Soft) }
    }
}
