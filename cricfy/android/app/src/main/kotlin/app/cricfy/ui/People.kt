package app.cricfy.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.cricfy.R
import app.cricfy.core.showPhone
import app.cricfy.data.Person
import app.cricfy.data.Repo
import kotlinx.coroutines.delay
import kotlin.math.hypot

@Composable fun FriendsScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val c = LocalContext.current; val f = snap.friends
    var q by rememberSaveable { mutableStateOf("") }; var found by remember { mutableStateOf<List<Person>?>(null) }; var failed by remember { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(q, tries) { found = null; failed = null; if (q.trim().length < 2) return@LaunchedEffect; delay(350); repo.search(q.trim()).onSuccess { found = it }.onFailure { failed = it } }
    // Cards whose Accept was tapped stay until their moment is over, then fold into the list.
    val met = remember { mutableStateListOf<Person>() }; val asks = f.received.filter { r -> met.none { it.id == r.id } }
    val searching = q.trim().length >= 2
    Page(tr(R.string.tab_friends), tab = true, refresh = { repo.refresh() }, actions = { IconBtn(Ic.share, tr(R.string.invite_link), { invite(c, repo) }) }) {
        item("q") { Input(tr(R.string.find_people), q, { q = it.take(40) }, placeholder = tr(R.string.find_hint), keyboard = KeyboardType.Ascii, ime = ImeAction.Search, trailing = { if (q.isEmpty()) Ico(Ic.search, null, Modifier.padding(12.dp), tint = pal.ink2) else IconBtn(Ic.close, tr(R.string.clear), { q = "" }, tint = pal.ink2) }) }
        if (searching) {
            val l = found
            when { failed != null -> item { ErrorBox(repo.explain(failed!!), { tries++ }) }; l == null -> item { GhostRows(3) }
                l.isEmpty() -> item { Empty(Scene.Friends, tr(R.string.nobody_found, q.trim()), tr(R.string.invite_link)) { invite(c, repo) } }
                else -> l.forEach { p -> item(p.id) { Panel(pad = 10.dp) { PersonRow(p.name, "@${p.username}", { Avatar(p) }, Modifier.padding(horizontal = 4.dp), { nav.go("friend/${p.id}") }) { FriendButton(p, stateOf(p, snap)) } } } } }
            return@Page
        }
        if (!snap.ready) { item { GhostRows() }; return@Page }
        if (met.isNotEmpty() || asks.isNotEmpty()) {
            item("rt") { SectionTitle(tr(R.string.requests), count = asks.size.takeIf { it > 0 }) }
            (met + asks).forEach { p -> item("r${p.id}") { RequestCard(p, Modifier.animateItem(), { met += p }) { met.removeAll { it.id == p.id } } } }
        }
        if (f.friends.isNotEmpty()) { item("ft") { SectionTitle(tr(R.string.friends), count = f.friends.size) }; f.friends.filter { x -> met.none { it.id == x.id } }.forEachIndexed { i, p -> item(p.id) { Panel(Modifier.animateItem().rise(i), pad = 10.dp, onClick = { nav.go("friend/${p.id}") }) { PersonRow(p.name, "@${p.username}", { Avatar(p) }, Modifier.padding(horizontal = 4.dp)) { Ico(Ic.next, null, size = 20.dp, tint = pal.ink2) } } } } }
        if (f.sent.isNotEmpty()) { item("st") { SectionTitle(tr(R.string.sent)) }; f.sent.forEach { p -> item("s${p.id}") { Panel(pad = 10.dp) { PersonRow(p.name, "@${p.username}", { Avatar(p) }, Modifier.padding(horizontal = 4.dp)) { FriendButton(p, "requested") } } } } }
        if (f.friends.isEmpty() && asks.isEmpty() && met.isEmpty()) item("e") { Empty(Scene.Friends, tr(R.string.empty_friends), tr(R.string.invite_link)) { invite(c, repo) } }
    }
}
private fun stateOf(p: Person, s: app.cricfy.data.Snap) = when { s.friends.friends.any { it.id == p.id } -> "friends"; s.friends.sent.any { it.id == p.id } -> "requested"; s.friends.received.any { it.id == p.id } -> "asked_you"; p.friend == "friends" || p.friend == "asked_you" -> p.friend; else -> "none" }
fun invite(c: Context, repo: Repo) { val u = repo.snap.value.me?.username ?: return; shareText(c, c.getString(R.string.invite_text, u) + (repo.health.value?.downloadUrl?.let { " $it" } ?: "")) }

/** The answer shows at once and goes to the server behind it. */
@Composable fun FriendButton(p: Person, state: String) {
    val repo = LocalRepo.current; val stage = LocalStage.current; val snap by repo.snap.collectAsState(); var shown by remember(p.id) { mutableStateOf<String?>(null) }; val act = rememberAct()
    LaunchedEffect(state) { shown = null }
    fun become(s: String, call: suspend () -> Result<String>) { shown = s; act.run(done = { r: String -> shown = r; if (r == "friends" && state != "friends") snap.me?.let { me -> stage.newFriend(me, p) } }) { call().onFailure { shown = null } } }
    when (shown ?: state) {
        "friends" -> ChipIn(tr(R.string.friends_tick)); "you" -> Unit
        "requested" -> Btn(tr(R.string.requested), { become("none") { repo.unfriend(p.id) } }, kind = Kind.Soft, height = 48.dp, pad = 14.dp)
        "asked_you" -> Btn(tr(R.string.accept), { become("friends") { repo.answer(p.id, true) } }, kind = Kind.In, height = 48.dp, pad = 14.dp)
        else -> Btn(tr(R.string.add_friend), { become("requested") { repo.ask(p.id) } }, height = 48.dp, pad = 14.dp)
    }
}

/** Section 7.2: the button itself turns into "Friends ✓", the avatars meet, and the card folds away after 1.5 seconds. */
@Composable private fun RequestCard(p: Person, modifier: Modifier, onMet: () -> Unit, onDone: () -> Unit) {
    val repo = LocalRepo.current; val snap by repo.snap.collectAsState(); val f = feel; val act = rememberAct(); val still = LocalStill.current
    var yes by remember { mutableStateOf(false) }; val t = remember { Animatable(0f) }; val fill = remember { Animatable(0f) }; var touch by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(yes) { if (yes) { repo.once("met:${p.id}"); if (!still) { t.animateTo(1f, tween(1100, easing = LinearEasing)) }; delay(1500); onDone() } else { t.snapTo(0f); fill.snapTo(0f) } }
    LaunchedEffect(yes) { if (yes) { fill.animateTo(1f, tween(300)) } }
    LaunchedEffect(yes) { if (yes) { if (!still) delay(420); f.rising(); f.play(Feel.Sound.Friends) } }
    Panel(modifier) {
        if (yes) { snap.me?.let { me -> Box(Modifier.fillMaxWidth(), Alignment.Center) { MeetingAvatars({ Avatar(me, 52.dp) }, { Avatar(p, 52.dp) }, t.value) } }; Text(tr(R.string.you_and_friends, p.name), Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, style = Type.heading, textAlign = TextAlign.Center) }
        else Row(verticalAlignment = Alignment.CenterVertically) { Avatar(p, 52.dp); Spacer(Modifier.width(14.dp)); Column { Text(tr(R.string.wants_friend, p.name), style = Type.strong); Text("@${p.username}", color = pal.ink2, style = Type.small) } }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            val green = pal.yes; val base = pal.primary
            Row(Modifier.weight(1f).heightIn(min = 52.dp).pointerInput(Unit) { awaitEachGesture { touch = awaitFirstDown(false).position } }.tap(ButtonShape, !yes) {
                yes = true; onMet(); act.run(done = { _: String -> }) { repo.answer(p.id, true).onFailure { yes = false; onDone() } }
            }.background(base).drawBehind { if (fill.value > 0) drawCircle(green, fill.value * hypot(size.width, size.height), if (touch == Offset.Unspecified) center else touch) }.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
                val fg = if (yes) pal.onYes else pal.onPrimary; if (yes) { Ico(Ic.check, null, size = 20.dp, tint = fg); Spacer(Modifier.width(8.dp)) }; Text(tr(if (yes) R.string.friends else R.string.accept), color = fg, style = Type.button)
            }
            if (!yes) Btn(tr(R.string.decline), { act.run(done = { _: String -> }) { repo.answer(p.id, false) } }, Modifier.weight(1f), Kind.Soft, busy = act.busy != null)
        }
    }
}

@Composable fun FriendScreen(id: String) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val c = LocalContext.current; val act = rememberAct()
    var p by remember { mutableStateOf(snap.friends.friends.firstOrNull { it.id == id }) }; var failed by remember { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }; var ask by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id, tries, snap.friends) { repo.user(id).onSuccess { p = it; failed = null }.onFailure { if (p == null) failed = it } }
    val x = p; val removed = tr(R.string.removed); val blocked = tr(R.string.blocked_done)
    Page(null, nav::back, gap = 16.dp) {
        if (x == null) { item { if (failed != null) ErrorBox(repo.explain(failed!!), { tries++ }) else GhostRows() }; return@Page }
        val st = stateOf(x, snap)
        item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Avatar(x, 104.dp); Spacer(Modifier.height(14.dp)); Text(x.name, style = Type.title, textAlign = TextAlign.Center); Text("@${x.username}", color = pal.ink2); Spacer(Modifier.height(14.dp)); if (x.friend != "you") FriendButton(x, st) } }
        item { Panel { Row(verticalAlignment = Alignment.CenterVertically) { Text(tr(R.string.played_together), Modifier.weight(1f)); Text("${x.playedTogether}", style = Type.title) }; x.phone?.let { n -> Line(); LinkRow(Ic.phone, tr(R.string.call), showPhone(n)) { openLink(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n"))) } } } }
        if (x.friend != "you") item { Panel(pad = 8.dp) { Column(Modifier.padding(horizontal = 8.dp)) { if (st == "friends") LinkRow(Ic.trash, tr(R.string.remove_friend), color = pal.no) { ask = "remove" }; LinkRow(Ic.lock, tr(R.string.block), color = pal.no) { ask = "block" } } } }
    }
    if (ask != null && x != null) Confirm(tr(if (ask == "remove") R.string.remove_friend_ask else R.string.block_ask, x.name), tr(if (ask == "remove") R.string.remove_friend_text else R.string.block_text), tr(if (ask == "remove") R.string.remove_friend else R.string.block), tr(R.string.cancel), { ask = null }, act.busy != null) {
        if (ask == "remove") act.run(done = { _: String -> ask = null; repo.say(removed); nav.back() }) { repo.unfriend(id) } else act.run(done = { _: Unit -> ask = null; repo.say(blocked); nav.back() }) { repo.block(id, true) } }
}

@Composable fun BlockedScreen() { val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val act = rememberAct()
    Page(tr(R.string.blocked_people), nav::back) { if (snap.friends.blocked.isEmpty()) item { Empty(Scene.Friends, tr(R.string.empty_blocked)) }
        snap.friends.blocked.forEach { p -> item(p.id) { Panel(pad = 10.dp) { PersonRow(p.name, "@${p.username}", { Avatar(p) }) { Btn(tr(R.string.unblock), { act.run(p.id, done = { _: Unit -> }) { repo.block(p.id, false) } }, kind = Kind.Soft, busy = act.busy == p.id, height = 48.dp) } } } } } }
