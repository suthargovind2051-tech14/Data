package app.cricfy.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.cricfy.R
import app.cricfy.core.*
import app.cricfy.data.Venue

private fun today() = java.time.Instant.now().ist().toLocalDate().dayOfWeek.value - 1

@Composable fun VenuesScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); var q by rememberSaveable { mutableStateOf("") }
    val list = snap.venues.filter { it.name.contains(q.trim(), true) }
    Page(tr(R.string.tab_venues), tab = true, refresh = { repo.refresh() }, actions = { if (snap.venues.isNotEmpty()) Btn(tr(R.string.add_venue), { nav.go("venueEdit") }, kind = Kind.Plain, icon = Ic.plus) }) {
        if (!snap.ready) { items(3) { Ghost(Modifier.fillMaxWidth().height(96.dp)) }; return@Page }
        if (snap.venues.isEmpty()) { item { Empty(Scene.Venue, tr(R.string.empty_venues), tr(R.string.add_venue)) { nav.go("venueEdit") } }; return@Page }
        if (snap.venues.size > 6) item { Input(tr(R.string.search_venues), q, { q = it }, trailing = { Ico(Ic.search, null, Modifier.padding(12.dp), tint = pal.ink2) }) }
        if (list.isEmpty()) item { Text(tr(R.string.nothing_found, q), color = pal.ink2) }
        list.forEachIndexed { i, v -> item(v.id) { VenueCard(v, Modifier.rise(i)) } }
    }
}
@Composable private fun VenueCard(v: Venue, modifier: Modifier) { val nav = LocalNav.current; val c = LocalContext.current; val r = v.rates.getOrNull(today())
    Panel(modifier.grow("venue:${v.id}"), onClick = { nav.go("venue/${v.id}") }) { Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(ButtonShape).background(pal.turf), Alignment.Center) { Ico(Ic.venue, null, tint = androidx.compose.ui.graphics.Color.White) }; Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(v.name, style = Type.strong); Text(if (r != null) tr(R.string.today_price, rupees(r)) else tr(R.string.price_unknown), color = pal.ink2, style = Type.small); if (!v.mine) Text(tr(R.string.added_by, v.ownerName), color = pal.ink2, style = Type.small) }
        v.mapUrl?.let { u -> IconBtn(Ic.directions, tr(R.string.map_of, v.name), { openWeb(c, u) }, tint = pal.primary, bg = pal.raised) } } } }

@Composable fun VenueScreen(id: String) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val c = LocalContext.current; val act = rememberAct(); val v = snap.venues.firstOrNull { it.id == id }; val now = rememberNow(); var ask by remember { mutableStateOf(false) }
    if (v == null) { Page(null, nav::back) { item { if (snap.ready) Empty(Scene.Venue, tr(R.string.venue_gone), tr(R.string.back), onClick = nav::back) else GhostRows() } }; return }
    val past = snap.matches.filter { it.venue.id == id && it.stateAt(now) !in listOf("open", "live") }.sortedByDescending { it.startAt }.take(20); val copied = tr(R.string.venue_copied); val hidden = tr(R.string.venue_deleted)
    Page(v.name, nav::back, actions = { if (v.mine) { IconBtn(Ic.edit, tr(R.string.edit), { nav.go("venueEdit?id=$id") }); IconBtn(Ic.trash, tr(R.string.delete), { ask = true }) } }, bottom = {
        if (!v.mine) Btn(tr(R.string.copy_venue), { act.run(done = { _: Venue -> repo.say(copied); nav.back() }) { repo.saveVenue(null, v.name, v.mapUrl, v.phone, v.notes, v.rates) } }, Modifier.fillMaxWidth(), Kind.Soft, Ic.copy, act.busy != null); Btn(tr(R.string.plan_here), { nav.go("plan?venue=$id") }, Modifier.fillMaxWidth()) }) {
        item { Panel(Modifier.grow("venue:$id")) { Text(tr(R.string.price_title), style = Type.heading); Spacer(Modifier.height(14.dp)); PriceBars(v.rates); if (!v.mine) Text(tr(R.string.added_by, v.ownerName), Modifier.padding(top = 10.dp), color = pal.ink2, style = Type.small) } }
        if (v.mapUrl != null || v.phone != null) item { Panel(pad = 8.dp) { Column(Modifier.padding(horizontal = 8.dp)) { v.mapUrl?.let { u -> LinkRow(Ic.directions, tr(R.string.open_map)) { openWeb(c, u) } }; v.phone?.let { n -> LinkRow(Ic.phone, tr(R.string.call_venue), showPhone(n)) { openLink(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n"))) } } } } }
        if (!v.notes.isNullOrEmpty()) item { Panel { Text(tr(R.string.notes), style = Type.heading); Text(v.notes) } }
        if (past.isNotEmpty()) { item { SectionTitle(tr(R.string.past_here)) }; past.forEach { m -> item(m.id) { MatchRow(m, now) } } }
    }
    if (ask) Confirm(tr(R.string.delete_venue_ask, v.name), tr(R.string.delete_venue_text), tr(R.string.delete), tr(R.string.keep_it), { ask = false }, act.busy != null) { act.run(done = { _: Unit -> ask = false; repo.say(hidden); nav.back() }) { repo.hideVenue(id) } }
}

/** 1500 is "1.5k", so that seven fit side by side. */
private fun shortPrice(r: Int) = if (r < 1000) "$r" else (if (r % 1000 == 0) "${r / 1000}" else String.format(java.util.Locale.US, "%.1f", r / 1000.0)) + "k"

/** Seven small bars, with today marked. */
@Composable private fun PriceBars(rates: List<Int?>) = androidx.compose.ui.platform.LocalDensity.current.let { d -> CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(1.1f))) { Bars(rates) } }
@Composable private fun Bars(rates: List<Int?>) { val max = rates.maxOf { it ?: 0 }.coerceAtLeast(1); val t = today(); val unknown = tr(R.string.price_unknown)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.Bottom) { rates.forEachIndexed { i, r -> val on = i == t; val label = "${dayNamesLong()[i]}: ${r?.let(::rupees) ?: unknown}"
        Column(Modifier.weight(1f).semantics(true) { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(r?.let(::shortPrice) ?: "–", color = if (on) pal.primary else pal.ink2, style = Type.small, maxLines = 1, softWrap = false); Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height((8 + 72 * (r ?: 0) / max).dp).clip(ButtonShape).background(if (on) pal.primary else pal.raised)); Spacer(Modifier.height(6.dp))
            Text(dayNames()[i], color = if (on) pal.primary else pal.ink2, style = if (on) Type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else Type.small, maxLines = 1, softWrap = false, textAlign = TextAlign.Center) } } } }

@Composable fun VenueEditScreen(id: String?, first: Boolean = false) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val old = remember { snap.venues.firstOrNull { it.id == id } }; val act = rememberAct(); var tried by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }; var map by rememberSaveable { mutableStateOf(old?.mapUrl.orEmpty()) }; var phone by rememberSaveable { mutableStateOf(old?.phone?.removePrefix("+91").orEmpty()) }; var notes by rememberSaveable { mutableStateOf(old?.notes.orEmpty()) }
    var rates by rememberSaveable { mutableStateOf(ArrayList(old?.rates?.map { it?.toString().orEmpty() } ?: List(7) { "" })) }; var mode by rememberSaveable { mutableStateOf("") }; var a by rememberSaveable { mutableStateOf("") }; var b by rememberSaveable { mutableStateOf("") }
    val okName = name.trim().length in 2..60; val okMap = map.isBlank() || isMapLink(map); val okPhone = phone.isEmpty() || cleanPhone(phone) != null; val okRates = rates.all { it.isEmpty() || (it.toIntOrNull() ?: -1) in 0..50000 }
    fun price(s: String) = s.filter(Char::isDigit).take(5)
    fun fill(wk: String, we: String) { rates = ArrayList(List(5) { wk } + List(2) { we }) }
    fun save() { tried = true; if (okName && okMap && okPhone && okRates) act.run(quiet = true, done = { _: Venue -> if (!first) nav.back() }) { repo.saveVenue(id, name.trim(), map.trim().ifEmpty { null }, cleanPhone(phone), notes.trim().ifEmpty { null }, rates.map { it.toIntOrNull() }) } }
    Page(tr(if (id != null) R.string.edit_venue else R.string.new_venue), nav::back, gap = 16.dp, bottom = { Btn(tr(R.string.save_venue), ::save, Modifier.fillMaxWidth(), busy = act.busy != null) }) {
        if (first) item { Text(tr(R.string.first_venue), color = pal.ink2) }
        item { Input(tr(R.string.venue_name), name, { name = it.take(60); act.clear() }, error = act.fieldError("name") ?: if (tried && !okName) tr(R.string.bad_venue_name) else null, placeholder = "Green Galaxy") }
        item { Input(tr(R.string.map_link), map, { map = it.trim(); act.clear() }, error = act.fieldError("map_url") ?: if ((tried || map.length > 12) && !okMap) tr(R.string.bad_map) else null, hint = tr(R.string.map_hint), placeholder = "https://maps.app.goo.gl/…", keyboard = KeyboardType.Uri) }
        item { SectionTitle(tr(R.string.price_title)) }
        item { Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Pick(tr(R.string.same_price), mode == "same", Modifier.fillMaxWidth()) { mode = if (mode == "same") "" else "same" }
            if (mode == "same") Input(tr(R.string.every_day), a, { a = price(it); fill(a, a) }, prefix = "₹", keyboard = KeyboardType.Number)
            Pick(tr(R.string.week_price), mode == "week", Modifier.fillMaxWidth()) { mode = if (mode == "week") "" else "week" }
            if (mode == "week") { Input(tr(R.string.weekdays), a, { a = price(it); fill(a, b) }, prefix = "₹", keyboard = KeyboardType.Number); Input(tr(R.string.weekend), b, { b = price(it); fill(a, b) }, prefix = "₹", keyboard = KeyboardType.Number) } } }
        item { Panel { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { dayNamesLong().forEachIndexed { i, d -> Input(d, rates[i], { v -> rates = ArrayList(rates).also { it[i] = price(v) } }, prefix = "₹", placeholder = tr(R.string.not_known), keyboard = KeyboardType.Number, error = if ((rates[i].toIntOrNull() ?: 0) > 50000) tr(R.string.bad_price) else null) } } } }
        item { Input(tr(R.string.notes), notes, { notes = it.take(200) }, hint = tr(R.string.notes_hint), single = false) }
        item { PhoneInput(tr(R.string.venue_phone), phone, { phone = it; act.clear() }, act.fieldError("phone") ?: if (tried && !okPhone) tr(R.string.bad_phone) else null, androidx.compose.ui.text.input.ImeAction.Done) }
        act.error?.let { e -> if ((e as? app.cricfy.data.ApiError)?.field == null) item { Note(repo.explain(e), fg = pal.no, bg = pal.noSoft) } }
    }
}
