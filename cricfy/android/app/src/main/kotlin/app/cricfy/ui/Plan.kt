@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.cricfy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.cricfy.R
import app.cricfy.core.*
import app.cricfy.data.Match
import app.cricfy.data.Repo
import app.cricfy.data.Venue
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private class Plan(venue: String?, day: LocalDate, start: Int, end: Int, note: String) {
    var venue by mutableStateOf(venue); var day by mutableStateOf(day); var start by mutableIntStateOf(start); var end by mutableIntStateOf(end); var note by mutableStateOf(note)
    /** Friends taken off the list. Everyone else is asked. */
    var off by mutableStateOf(setOf<String>()); var guests by mutableStateOf(listOf<Repo.NewGuest>()); var known by mutableStateOf<Set<String>?>(null)
    companion object { val saver = listSaver<Plan, Any?>({ p -> listOf(p.venue, p.day.toEpochDay(), p.start, p.end, p.note, ArrayList(p.off), ArrayList(p.guests.flatMap { listOf(it.name, it.phone, it.payerUserId) }), p.known?.let { ArrayList(it) }) }, { l ->
        @Suppress("UNCHECKED_CAST") Plan(l[0] as String?, LocalDate.ofEpochDay(l[1] as Long), l[2] as Int, l[3] as Int, l[4] as String).apply { off = (l[5] as List<String>).toSet(); guests = (l[6] as List<String?>).chunked(3).map { Repo.NewGuest(it[0]!!, it[1], it[2]) }; known = (l[7] as List<String>?)?.toSet() } }) }
}

/** A new match, or a change to one. One screen, top to bottom. */
@Composable fun PlanScreen(editId: String?, venueId: String?) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val stage = LocalStage.current; val snap by repo.snap.collectAsState(); val c = LocalContext.current; val prefs = LocalPrefs.current; val scope = rememberCoroutineScope()
    val old = editId?.let(snap::match); val now = rememberNow(); val today = now.ist().toLocalDate()
    if (editId != null && old == null) { Page(tr(R.string.edit_match), nav::back) { item { GhostRows() } }; return }
    if (snap.venues.isEmpty() && old == null) { if (snap.ready) VenueEditScreen(null, first = true) else Page(tr(R.string.plan_a_match), nav::back) { item { GhostRows() } }; return }
    val p = rememberSaveable(saver = Plan.saver) {
        if (old != null) Plan(old.venue.id, old.startAt.ist().toLocalDate(), old.startAt.ist().run { hour * 60 + minute }, old.endAt.ist().run { hour * 60 + minute }, old.note.orEmpty())
        else Plan(venueId ?: snap.matches.filter { it.isHost && !it.wasCancelled && it.state != "cancelled" }.maxByOrNull { it.startAt }?.venue?.id?.takeIf { v -> snap.venues.any { it.id == v } } ?: snap.venues.first().id, if (now.ist().hour * 60 + now.ist().minute + 15 > 19 * 60) today.plusDays(1) else today, 19 * 60, 22 * 60, "")
    }
    // A venue that was just added is picked.
    LaunchedEffect(snap.venues.map { it.id }) { val ids = snap.venues.map { it.id }.toSet(); p.known?.let { k -> (ids - k).firstOrNull()?.let { p.venue = it } }; p.known = ids }

    val (start, end) = matchTimes(p.day, p.start, p.end); val mins = minutesBetween(start, end); val venue = snap.venues.firstOrNull { it.id == p.venue }
    val rate = venue?.rates?.getOrNull(p.day.dayOfWeek.value - 1) ?: old?.takeIf { it.venue.id == p.venue && it.startAt.ist().dayOfWeek == p.day.dayOfWeek }?.estRate
    val moved = old == null || start != old.startAt || end != old.endAt
    val problem = when { mins > 720 -> tr(R.string.too_long); moved && start < now.plusSeconds(15 * 60) -> tr(R.string.too_soon); else -> null }
    val clash = snap.matches.firstOrNull { it.id != editId && it.isHost && it.stateAt(now) in listOf("open", "live") && it.startAt < end && it.endAt > start }
    val friends = snap.friends.friends; val picked = friends.filter { it.id !in p.off }; val act = rememberAct(); var sheet by rememberSaveable { mutableStateOf<String?>(null) }; var guestAt by rememberSaveable { mutableIntStateOf(-1) }
    val saved = tr(R.string.saved)

    fun save() {
        val note = p.note.trim().ifEmpty { null }
        if (old != null) act.run(done = { _: Match -> repo.say(saved); nav.back() }) { repo.edit(old, p.venue?.takeIf { it != old.venue.id }, start, end, note) }
        else act.run(done = { m: Match -> stage.invites(stage.spot("plan"), picked.mapIndexed { i, f -> stage.spot("pick:${f.id}") ?: (stage.spot("plan")!! + androidx.compose.ui.geometry.Offset((i % 5 - 2) * 150f, -700f)) }); scope.launch { repo.settings.bookHint() }; stage.askNotifications = true; nav.swap("match/${m.id}") }) { repo.plan(p.venue!!, start, end, note, picked.map { it.id }, p.guests) }
    }
    Page(tr(if (old != null) R.string.edit_match else R.string.plan_a_match), nav::back, gap = 10.dp, bottom = {
        val weekday = dayLong(p.day)
        Text(if (rate != null) tr(R.string.estimate_line, hours(mins), rupees(rate), rupees(boxTotal(rate, mins))) else tr(R.string.no_price, weekday), style = Type.strong)
        if (old != null && moved) { val n = old.people.count { !it.guest && !it.host }; if (n > 0) Text(trn(R.plurals.vote_again, n, n), color = pal.wait, style = Type.small) }
        Btn(if (old != null) tr(R.string.save) else if (picked.isEmpty()) tr(R.string.create_match) else trn(R.plurals.ask_friends, picked.size, picked.size), ::save, Modifier.fillMaxWidth().spot("plan"), busy = act.busy != null, enabled = problem == null && p.venue != null)
        if (old == null && !prefs.bookHintSeen) Text(tr(R.string.book_hint), color = pal.ink2, style = Type.small)
    }) {
        item { SectionTitle(tr(R.string.venue)) }
        item { LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (old != null && snap.venues.none { it.id == old.venue.id }) item { VenuePick(old.venue.name, null, p.venue == old.venue.id) { p.venue = old.venue.id } }
            items(snap.venues, { it.id }) { v -> VenuePick(v.name, v.rates.getOrNull(p.day.dayOfWeek.value - 1), v.id == p.venue) { p.venue = v.id } }
            item { Row(Modifier.heightIn(min = 72.dp).tap(ButtonShape) { nav.go("venueEdit") }.background(pal.raised).padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Ico(Ic.plus, null, tint = pal.primary); Spacer(Modifier.width(8.dp)); Text(tr(R.string.new_venue), color = pal.primary, style = Type.button) } }
        } }
        item { SectionTitle(tr(R.string.date), action = { IconBtn(Ic.calendar, tr(R.string.calendar), { sheet = "date" }, tint = pal.primary) }) }
        item { val days = remember(today) { (0L..13L).map(today::plusDays) }; val list = if (p.day in days) days else listOf(p.day) + days
            LazyRow(state = rememberLazyListState(maxOf(0, list.indexOf(p.day) - 1)), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(list) { d -> DayPick(d, d == p.day, d == today) { p.day = d } } } }
        item { SectionTitle(tr(R.string.time)) }
        item { Duo(first = { TimeBox(tr(R.string.starts), p.start, it) { sheet = "start" } }) { TimeBox(tr(R.string.ends), p.end, it) { sheet = "end" } } }
        if (p.end <= p.start && problem == null) item { Text(tr(R.string.ends_day, dayLong(end.ist().toLocalDate()), fmtTime(end)), color = pal.accent, style = Type.strong, modifier = Modifier.fillMaxWidth()) }
        if (problem != null) item { Note(problem, fg = pal.no, bg = pal.noSoft) }
        if (clash != null) item { Note(tr(R.string.clash, clash.venue.name, fmtRange(clash.startAt, clash.endAt))) }
        if (old == null) {
            item { SectionTitle(tr(R.string.players), count = picked.size.takeIf { friends.isNotEmpty() }, action = if (friends.isNotEmpty()) ({ Btn(tr(if (p.off.isEmpty()) R.string.select_none else R.string.select_all), { p.off = if (p.off.isEmpty()) friends.map { it.id }.toSet() else emptySet() }, kind = Kind.Plain) }) else null) }
            if (friends.isEmpty()) item { Note(tr(R.string.no_friends_plan), Ic.friends, pal.primary, pal.raised) { Btn(tr(R.string.add_friends), { nav.tab("friends") }, kind = Kind.Plain) } }
            else item { Panel(pad = 8.dp) { friends.forEach { f -> val on = f.id !in p.off; val sel = tr(R.string.selected); PersonRow(f.name, f.username?.let { "@$it" }, { Avatar(f, modifier = Modifier.spot("pick:${f.id}")) }, Modifier.padding(horizontal = 6.dp).semantics { stateDescription = if (on) sel else "" }, { p.off = if (on) p.off + f.id else p.off - f.id }) { Tick(on) } } } }
            item { SectionTitle(tr(R.string.guests), count = p.guests.size.takeIf { it > 0 }, action = { Btn(tr(R.string.add_guest), { guestAt = -1; sheet = "guest" }, kind = Kind.Plain, icon = Ic.plus) }) }
            if (p.guests.isNotEmpty()) item { Panel(pad = 8.dp) { p.guests.forEachIndexed { i, g -> PersonRow(g.name, tr(R.string.guest), { Avatar(g.name, null, null, guest = true) }, Modifier.padding(horizontal = 6.dp), { guestAt = i; sheet = "guest" }) { IconBtn(Ic.close, tr(R.string.remove_name, g.name), { p.guests = p.guests.filterIndexed { j, _ -> j != i } }, tint = pal.ink2) } } } }
        }
        item { Spacer(Modifier.height(6.dp)); Input(tr(R.string.note), p.note, { p.note = it.take(200) }, hint = tr(R.string.count_of, p.note.length, 200), single = false) }
    }
    when (sheet) {
        "date" -> DateDialog(p.day, today, { sheet = null }) { p.day = it; sheet = null }
        "start" -> TimeSheet(tr(R.string.starts), p.start, { sheet = null }) { val len = (p.end - p.start + 1440 - 1) % 1440 + 1; p.start = it; p.end = (it + len) % 1440; sheet = null }
        "end" -> TimeSheet(tr(R.string.ends), p.end, { sheet = null }) { p.end = it; sheet = null }
        "guest" -> { val g = p.guests.getOrNull(guestAt); GuestSheet(g?.let { Triple(it.name, it.phone?.removePrefix("+91").orEmpty(), it.payerUserId) }, picked.map { it.id to it.name }, false, { sheet = null }) { n -> p.guests = if (g == null) p.guests + n else p.guests.mapIndexed { i, x -> if (i == guestAt) n else x }; sheet = null } }
    }
}

@Composable private fun VenuePick(name: String, rate: Int?, on: Boolean, onClick: () -> Unit) { val sel = tr(R.string.selected)
    Column(Modifier.widthIn(min = 130.dp, max = 220.dp).heightIn(min = 72.dp).tap(ButtonShape, role = Role.RadioButton, onClick = onClick).background(if (on) pal.primary else pal.raised).padding(14.dp).semantics { if (on) stateDescription = sel }) {
        Row(verticalAlignment = Alignment.CenterVertically) { if (on) { Ico(Ic.check, null, size = 18.dp, tint = pal.onPrimary); Spacer(Modifier.width(6.dp)) }; Text(name, color = if (on) pal.onPrimary else pal.ink, style = Type.button, maxLines = 2) }
        Text(if (rate != null) tr(R.string.per_hour, rupees(rate)) else tr(R.string.price_unknown), color = if (on) pal.onPrimary else pal.ink2, style = Type.small)
    } }
@Composable private fun DayPick(d: LocalDate, on: Boolean, today: Boolean, onClick: () -> Unit) { val fg = if (on) pal.onPrimary else pal.ink; val sel = tr(R.string.selected); val l = fmtDate(d)
    Column(Modifier.widthIn(min = 64.dp).tap(ButtonShape, role = Role.RadioButton, onClick = onClick).background(if (on) pal.primary else pal.raised).padding(horizontal = 10.dp, vertical = 10.dp).semantics(true) { contentDescription = l; if (on) stateDescription = sel }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (today) tr(R.string.today) else dayShort(d), color = fg, style = Type.small); Text("${d.dayOfMonth}", color = fg, style = Type.heading); Text(monthShort(d), color = fg, style = Type.small) } }
@Composable fun TimeBox(label: String, minute: Int, modifier: Modifier, onClick: () -> Unit) = Column(modifier.tap(ButtonShape, onClick = onClick).background(pal.raised).padding(horizontal = 14.dp, vertical = 12.dp)) { Text(label, color = pal.ink2, style = Type.small); Text(clock(minute), style = Type.heading.copy(fontFamily = ArchivoWide), maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), Type.heading.fontSize)) }
fun clock(m: Int): String { val h = m / 60 % 24; return "${if (h % 12 == 0) 12 else h % 12}:${(m % 60).toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}" }

@Composable fun TimeSheet(title: String, now: Int, onClose: () -> Unit, step: Int = 30, onPick: (Int) -> Unit) = Sheet(onClose, title) {
    for ((name, from) in listOf(R.string.evening to 17 * 60, R.string.morning to 5 * 60, R.string.afternoon to 12 * 60, R.string.night to 21 * 60)) {
        val to = when (from) { 17 * 60 -> 21 * 60; 5 * 60 -> 12 * 60; 12 * 60 -> 17 * 60; else -> 29 * 60 }
        Text(tr(name), color = pal.ink2, style = Type.small)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (t in from until to step step) Pick(clock(t % 1440), t % 1440 == now) { onPick(t % 1440) } }
    }
}

@Composable private fun DateDialog(day: LocalDate, today: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    val last = today.plusYears(1)
    val s = rememberDatePickerState(day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), yearRange = today.year..last.year, selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = Instant.ofEpochMilli(utcTimeMillis).atOffset(ZoneOffset.UTC).toLocalDate().let { it in today..last }
        override fun isSelectableYear(year: Int) = year in today.year..last.year
    })
    val colors = DatePickerDefaults.colors(containerColor = pal.surface)
    DatePickerDialog(onClose, { Btn(tr(R.string.done), { s.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()) } ?: onClose() }, kind = Kind.Plain) }, dismissButton = { Btn(tr(R.string.close), onClose, kind = Kind.Plain) }, colors = colors) { DatePicker(s, colors = colors) }
}
