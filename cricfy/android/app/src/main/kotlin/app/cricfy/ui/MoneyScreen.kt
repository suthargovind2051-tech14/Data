package app.cricfy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.cricfy.R
import app.cricfy.core.*

/** Do I owe anyone, and who owes me? Amounts are never netted: each payment needs its own proof. */
@Composable fun MoneyScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val now = rememberNow()
    val owe = snap.matches.filter { it.myDue?.let { d -> d.outstanding > 0 && d.status != "confirmed" } == true }.sortedBy { it.startAt }
    val owed = snap.matches.filter { it.isHost && it.state == "settling" }.sortedBy { it.startAt }; val back = snap.matches.filter { (it.myDue?.outstanding ?: 0) < 0 }
    val old = snap.matches.filter { it.state == "settled" && it.bill != null }.sortedByDescending { it.startAt }
    Page(tr(R.string.tab_money), tab = true, refresh = { repo.refresh() }) {
        if (!snap.ready) { items(3) { Ghost(Modifier.fillMaxWidth().height(110.dp)) }; return@Page }
        if (owe.isEmpty() && owed.isEmpty() && back.isEmpty()) item("e") { Empty(Scene.Coins, tr(R.string.empty_money)) }
        if (owe.isNotEmpty()) { item("ot") { SectionTitle(tr(R.string.you_owe)) }; owe.forEachIndexed { i, m -> item(m.id) { val d = m.myDue!!
            Panel(Modifier.rise(i), onClick = { nav.go("pay/${m.id}") }) { Row(verticalAlignment = Alignment.CenterVertically) { Avatar(m.host); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(m.host.name, style = Type.strong); Text("${m.venue.name}, ${fmtDate(m.startAt)}", color = pal.ink2, style = Type.small) }; Text(rupees(d.outstanding), style = Type.title) }
                Spacer(Modifier.height(12.dp)); if (d.status == "submitted") ChipWait(tr(R.string.sent_waiting)) else { if (d.status == "rejected") { ChipOut(tr(R.string.not_matched)); Spacer(Modifier.height(10.dp)) }; Btn(tr(R.string.pay_amount, rupees(d.outstanding)), { nav.go("pay/${m.id}") }, Modifier.fillMaxWidth()) } } } } }
        if (back.isNotEmpty()) back.forEach { m -> item("b${m.id}") { Note(tr(R.string.name_owes_you, m.host.name, rupees(-m.myDue!!.outstanding), m.venue.name), Ic.cash, pal.yes, pal.yesSoft) } }
        if (owed.isNotEmpty()) { item("wt") { SectionTitle(tr(R.string.youre_owed)) }; owed.forEachIndexed { i, m -> item(m.id) { val got = collected(m); val all = toCollect(m); val check = m.dues.count { it.status == "submitted" }
            Panel(Modifier.rise(owe.size + i), onClick = { nav.go("review/${m.id}") }) { Text(m.venue.name, style = Type.strong); Text(fmtDate(m.startAt), color = pal.ink2, style = Type.small); Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(ButtonShape).background(pal.raised)) { Box(Modifier.fillMaxHeight().fillMaxWidth(if (all == 0) 1f else got.toFloat() / all).background(pal.yes)) }; Spacer(Modifier.height(8.dp)); Text(tr(R.string.received_of, rupees(got), rupees(all)), style = Type.small)
                if (check > 0) { Spacer(Modifier.height(10.dp)); ChipWait(trn(R.plurals.check_payments, check, check)) } } } } }
        old.groupBy { it.startAt.ist().run { java.time.YearMonth.of(year, month) } }.forEach { (month, l) -> item("m$month") { SectionTitle("${monthShort(month.atDay(1))} ${month.year}") }; l.forEach { m -> item(m.id) { MatchRow(m, now) } } }
    }
}
