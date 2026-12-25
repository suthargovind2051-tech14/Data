package app.cricfy.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.cricfy.BuildConfig
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.*
import app.cricfy.data.Match
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant

// ---------- parts used on several screens ----------

/** "in 2 days", then "in 3 h 20 min", and in the last hour the seconds roll. */
@Composable fun Countdown(m: Match, style: TextStyle = Type.heading) {
    val left0 = Duration.between(Instant.now(), m.startAt); val near = left0 < Duration.ofMinutes(61) && !left0.isNegative
    val now = rememberNow(if (near) Duration.ofSeconds(1) else Duration.ofSeconds(15)); val left = Duration.between(now, m.startAt)
    when {
        left.isNegative -> Unit
        left < Duration.ofHours(1) -> Rolling("%d:%02d".format(left.toMinutes(), left.seconds % 60), style.copy(fontFamily = ArchivoWide), color = pal.accent)
        left < Duration.ofHours(24) -> Text(tr(R.string.in_h_min, left.toHours().toInt(), (left.toMinutes() % 60).toInt()), color = pal.accent, style = style)
        else -> { val d = java.time.temporal.ChronoUnit.DAYS.between(now.ist().toLocalDate(), m.startAt.ist().toLocalDate()).toInt(); Text(trn(R.plurals.in_days, d, d), color = pal.accent, style = style) }
    }
}

@Composable fun StateChip(m: Match, now: Instant) = when (m.stateAt(now)) {
    "open" -> when (m.myVote) { "in" -> ChipIn(tr(R.string.youre_in_chip)); "out" -> ChipOut(tr(R.string.youre_out_chip)); else -> ChipWait(tr(R.string.not_voted)) }
    "live" -> Chip(tr(R.string.state_live), Ic.ball, pal.accent, pal.raised)
    "awaiting_bill" -> ChipWait(tr(if (m.isHost) R.string.state_add_cost else R.string.state_wait_cost))
    "settling" -> m.myDue.let { d -> when { d == null -> if (m.isHost) ChipWait(tr(R.string.state_collecting)) else Chip(tr(R.string.state_over)); d.status == "submitted" -> ChipWait(tr(R.string.state_sent)); d.needsPaying && d.outstanding > 0 -> ChipWait(tr(R.string.pay_amount, rupees(d.outstanding))); else -> ChipIn(tr(R.string.paid)) } }
    "settled" -> if (m.wasCancelled) Chip(tr(R.string.state_cancelled), Ic.close) else ChipIn(tr(R.string.state_settled))
    else -> Chip(tr(R.string.state_cancelled), Ic.close)
}

@Composable fun CountsLine(m: Match, modifier: Modifier = Modifier) = FlowRow(modifier, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
    ChipIn(tr(R.string.n_in, m.going.size)); ChipOut(tr(R.string.n_out, m.out.size)); ChipWait(tr(R.string.n_waiting, m.waiting.size))
}

/** IN and OUT. One tap is enough, and the answer shows at once. */
@Composable fun VoteButtons(m: Match, modifier: Modifier = Modifier) {
    val repo = LocalRepo.current; val stage = LocalStage.current; val say = announce(); val now = rememberNow()
    var ask by remember { mutableStateOf(false) }
    // Online, a vote takes a moment to arrive. Only an offline one is worth a word.
    val offline by repo.offline.collectAsState(); val stuck = m.voteWaiting && offline
    val inText = tr(R.string.say_in); val outText = tr(R.string.say_out); val sel = tr(R.string.selected)
    val act = rememberAct()
    fun cast(v: String) {
        val firstVote = m.myVote == "pending"
        if (v == "in") stage.ballIn(stage.spot("in:${m.id}"), stage.spots["field:${m.id}"]?.center) else stage.stumps(stage.spot("out:${m.id}"))
        say(if (v == "in") inText else outText)
        act.run(quiet = true, done = { _: Boolean -> if (firstVote) stage.askNotifications = true }) { repo.vote(m.id, v) }
    }
    val left = Duration.between(now, m.startAt)
    val p = pal
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            for (v in listOf("in", "out")) {
                val on = m.myVote == v; val yes = v == "in"
                val bg = if (on) (if (yes) p.yes else p.no) else (if (yes) p.yesSoft else p.noSoft); val fg = if (on) (if (yes) p.onYes else p.onNo) else (if (yes) p.yes else p.no)
                Row(Modifier.weight(1f).spot("$v:${m.id}").heightIn(min = 64.dp).tap(ButtonShape, left > Duration.ZERO) { if (on) Unit else if (!yes && m.myVote == "in" && left < Duration.ofHours(Decisions.LATE_OUT_HOURS)) ask = true else cast(v) }
                    .background(bg).then(if (on) Modifier else Modifier.border(1.5.dp, fg.copy(alpha = .35f), ButtonShape)).semantics { if (on) stateDescription = sel }.padding(horizontal = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
                    Ico(if (on && stuck) Ic.clock else if (yes) Ic.check else Ic.close, null, tint = fg); Spacer(Modifier.width(8.dp)); Text(tr(if (yes) R.string.vote_in else R.string.vote_out), color = fg, style = Type.heading)
                }
            }
        }
        if (stuck) Text(tr(R.string.vote_waiting), Modifier.padding(top = 8.dp), color = p.ink2, style = Type.small)
    }
    if (ask) Confirm(tr(R.string.late_title), tr(R.string.late_text, duration(left)), tr(R.string.late_yes), tr(R.string.late_no), { ask = false }) { ask = false; cast("out") }
}
@Composable fun duration(d: Duration): String = d.toMinutes().coerceAtLeast(0).let { if (it >= 60) tr(R.string.h_min, (it / 60).toInt(), (it % 60).toInt()) else tr(R.string.min, it.toInt()) }

@Composable fun aboutEach(m: Match): String? { val t = m.estimate ?: return null; val n = m.going.size; return if (n == 0) null else tr(R.string.about_each, rupees((t + n - 1) / n), n) }

// ---------- home ----------

@Composable fun HomeScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val now = rememberNow(); val c = LocalContext.current
    val me = snap.me; val health by repo.health.collectAsState()
    val asked = LocalPrefs.current.askedNotifications
    var remindersOff by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { remindersOff = !c.app.notifier.allowed(); onPauseOrDispose { } }
    val all = snap.matches; val act = rememberAct()
    val ahead = all.filter { it.stateAt(now) in listOf("open", "live") }.sortedBy { it.startAt }
    val next = ahead.firstOrNull { it.myVote != "out" || it.isHost } ?: ahead.firstOrNull()
    val owe = all.filter { it.myDue?.let { d -> d.needsPaying && d.outstanding > 0 } == true }.sortedBy { it.startAt }
    val needs = all.filter { m -> m.id != next?.id && when (m.stateAt(now)) { "open" -> m.myVote == "pending"; "awaiting_bill" -> m.isHost; "settling" -> m.isHost && m.dues.any { it.status == "submitted" }; else -> false } }.sortedBy { it.startAt }
    val coming = ahead.filter { it.id != next?.id && it !in needs }
    val past = all.filter { it.id != next?.id && it !in needs && it !in coming }.sortedByDescending { it.startAt }
    Page(tr(R.string.app_name), tab = true, refresh = { repo.refresh() }, actions = {
        Box { IconBtn(Ic.bell, if (snap.unread > 0) trn(R.plurals.unread, snap.unread, snap.unread) else tr(R.string.activity), { nav.go("activity") }); if (snap.unread > 0) Badge(snap.unread, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 4.dp)) }
        if (me != null) { val l = tr(R.string.profile); Box(Modifier.size(48.dp).tap(androidx.compose.foundation.shape.CircleShape) { nav.go("profile") }.semantics { contentDescription = l }, Alignment.Center) { Avatar(me, 36.dp) } }
    }) {
        health?.let { h -> if ((h.latestBuild ?: 0) > BuildConfig.VERSION_CODE) item("new") { Note(tr(R.string.new_version), Ic.save, pal.primary, pal.raised) { h.downloadUrl?.let { u -> Btn(tr(R.string.get_it), { openWeb(c, u) }, kind = Kind.Plain) } } } }
        if (!snap.ready) { item { Ghost(Modifier.fillMaxWidth().height(340.dp)) }; item { GhostRows(3) }; return@Page }
        if (remindersOff && asked) item("off") { Note(tr(R.string.reminders_off), Ic.bell) { Btn(tr(R.string.turn_on), { nav.go("reminders") }, kind = Kind.Plain) } }
        if (me?.askAge == true) item("age") { Note(tr(R.string.still_age, me.age), Ic.calendar, pal.primary, pal.raised) { Btn(tr(R.string.yes), { act.run(done = { _: app.cricfy.data.Me -> }) { repo.editMe { put("age", me.age) } } }, kind = Kind.Plain); Btn(tr(R.string.change), { nav.go("profileEdit") }, kind = Kind.Plain) } }
        if (owe.isNotEmpty()) item("owe") { val one = owe.singleOrNull(); val total = owe.sumOf { it.myDue!!.outstanding }
            Panel(Modifier.rise(0), onClick = { nav.go(if (one != null) "pay/${one.id}" else "money") }) { Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (one != null) tr(R.string.you_owe_for, rupees(total), one.venue.name) else trn(R.plurals.you_owe_matches, owe.size, rupees(total), owe.size), Modifier.weight(1f), style = Type.strong); Spacer(Modifier.width(12.dp))
                Btn(tr(if (one != null) R.string.pay else R.string.see_all), { nav.go(if (one != null) "pay/${one.id}" else "money") }, height = 48.dp) } } }
        if (all.isEmpty()) item("empty") { val friends = snap.friends.friends.isNotEmpty(); Empty(Scene.Turf, tr(R.string.empty_matches), tr(if (friends) R.string.plan_a_match else R.string.add_friends)) { if (friends) nav.go("plan") else nav.tab("friends") }; if (!friends) Btn(tr(R.string.plan_anyway), { nav.go("plan") }, Modifier.fillMaxWidth(), Kind.Plain) }
        if (next != null) item("next") { NextCard(next, now, Modifier.rise(1)) }
        if (needs.isNotEmpty()) { item("n") { SectionTitle(tr(R.string.needs_you), count = needs.size) }; needs.forEachIndexed { i, m -> item(m.id) { MatchRow(m, now, Modifier.rise(2 + i)) } } }
        if (coming.isNotEmpty()) { item("c") { SectionTitle(tr(R.string.coming_up)) }; coming.forEachIndexed { i, m -> item(m.id) { MatchRow(m, now, Modifier.rise(2 + i)) } } }
        if (past.isNotEmpty()) { item("p") { SectionTitle(tr(R.string.past)) }; past.forEachIndexed { i, m -> item(m.id) { MatchRow(m, now, Modifier.rise(3 + i)) } } }
    }
}

@Composable private fun NextCard(m: Match, now: Instant, modifier: Modifier) {
    val nav = LocalNav.current; val open = m.stateAt(now) == "open"; val near = open && Duration.between(now, m.startAt) < Duration.ofHours(1)
    val glow = if (near && !LocalStill.current) rememberInfiniteTransition(label = "glow").animateFloat(.25f, .8f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "a").value else if (near) .8f else 0f
    Panel(modifier.grow("match:${m.id}").then(if (near) Modifier.border(2.dp, pal.accent.copy(alpha = glow), CardShape) else Modifier), pad = 12.dp, onClick = { nav.go("match/${m.id}") }) {
        FieldView(m, compact = true); Spacer(Modifier.height(14.dp))
        Column(Modifier.padding(horizontal = 4.dp)) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(4.dp)) { if (open) Countdown(m) else StateChip(m, now); if (m.isHost) Chip(tr(R.string.you_host)) }
            Text(m.venue.name, style = Type.title); Text("${fmtDate(m.startAt)}, ${fmtRange(m.startAt, m.endAt)}", color = pal.ink2); Spacer(Modifier.height(10.dp))
            CountsLine(m); aboutEach(m)?.let { Text(it, Modifier.padding(top = 8.dp), color = pal.ink2, style = Type.small) }
            Spacer(Modifier.height(14.dp))
            if (open) VoteButtons(m) else if (m.isHost) Btn(tr(R.string.end_and_split), { nav.go("match/${m.id}") }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable fun MatchRow(m: Match, now: Instant, modifier: Modifier = Modifier) {
    val nav = LocalNav.current; val s = m.stateAt(now); val dim = s == "cancelled"
    Panel(modifier.grow("match:${m.id}").then(if (dim) Modifier.graphicsLayer { alpha = .72f } else Modifier), onClick = { nav.go("match/${m.id}") }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.widthIn(min = 48.dp).background(pal.raised, ButtonShape).padding(horizontal = 8.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { val d = m.startAt.ist().toLocalDate(); Text(dayShort(d), color = pal.ink2, style = Type.small); Text("${d.dayOfMonth}", style = Type.heading); Text(monthShort(d), color = pal.ink2, style = Type.small) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(m.venue.name, style = Type.strong); Text(fmtRange(m.startAt, m.endAt), color = pal.ink2, style = Type.small); Spacer(Modifier.height(4.dp)); StateChip(m, now) }
        }
        if (s == "open" && m.myVote == "pending") { Spacer(Modifier.height(12.dp)); VoteButtons(m) }
        if (s == "awaiting_bill" && m.isHost) { Spacer(Modifier.height(12.dp)); Btn(tr(R.string.add_the_cost), { nav.go("bill/${m.id}") }, Modifier.fillMaxWidth()) }
        val check = m.dues.count { it.status == "submitted" }
        if (s == "settling" && m.isHost && check > 0) { Spacer(Modifier.height(12.dp)); Btn(trn(R.plurals.check_payments, check, check), { nav.go("review/${m.id}") }, Modifier.fillMaxWidth()) }
    }
}
