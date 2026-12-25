package app.cricfy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.LocalActivity
import app.cricfy.MainActivity
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.*
import app.cricfy.data.Due
import app.cricfy.data.Match
import app.cricfy.data.Proof
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/** Keeps this screen out of the recent-apps picture while it is open. */
@Composable fun HideFromRecents(strict: Boolean = false) { val a = LocalActivity.current as? MainActivity; DisposableEffect(a) { a?.hide(true, strict); onDispose { a?.hide(false, strict) } } }

@Composable fun Ring(done: Int, all: Int, modifier: Modifier = Modifier) {
    val t = if (all <= 0) 1f else (done.toFloat() / all).coerceIn(0f, 1f); val v by animateFloatAsState(t, tween(700, easing = FastOutSlowInEasing), label = "ring"); val p = pal; val l = tr(R.string.received_of, rupees(done), rupees(all))
    Box(modifier.size(200.dp).clearAndSetSemantics { contentDescription = l }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val w = 18.dp.toPx(); val o = Offset(w / 2, w / 2); val s = Size(size.width - w, size.height - w); drawArc(p.raised, 0f, 360f, false, o, s, style = Stroke(w)); if (v > 0) drawArc(p.yes, -90f, 360 * v, false, o, s, style = Stroke(w, cap = StrokeCap.Round)) }
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) { Rolling(rupees(done), Type.heading.copy(fontFamily = ArchivoWide)); Text(tr(R.string.of_amount, rupees(all)), color = p.ink2, style = Type.small, textAlign = TextAlign.Center) }
    }
}
fun collected(m: Match) = m.dues.sumOf { minOf(it.received, it.amount).coerceAtLeast(0) }
fun toCollect(m: Match) = m.dues.sumOf { it.amount }

@Composable fun ReviewScreen(id: String) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val stage = LocalStage.current; val snap by repo.snap.collectAsState(); val m = snap.match(id); val act = rememberAct(); val c = LocalContext.current; val offline by repo.offline.collectAsState()
    HideFromRecents(true)
    LaunchedEffect(id) { repo.openMatch(id); c.app.notifier.clearMatch(id) }
    if (m?.bill == null) { Page(tr(R.string.review_payments), nav::back) { item { if (snap.ready && m != null) Empty(Scene.Coins, tr(R.string.no_bill_yet), tr(R.string.back), onClick = nav::back) else GhostRows() } }; return }
    LaunchedEffect(m.state) { if (m.state == "settled" && m.dues.isNotEmpty() && m.endAt > Instant.now().minus(Duration.ofDays(30)) && repo.once("settled:$id")) stage.settled(null) }
    val now = rememberNow(Duration.ofSeconds(1)); val check = m.dues.filter { it.status == "submitted" }.sortedBy { it.openProof?.submittedAt }; val wait = m.dues.filter { it.needsPaying && it.outstanding > 0 }; val back = m.dues.filter { it.outstanding < 0 }; val done = m.dues.filter { it.status == "confirmed" && it.outstanding >= 0 }
    val undo = m.dues.mapNotNull { d -> d.proofs.lastOrNull { it.decision != null && it.undoUntil != null && it.undoUntil > now }?.let { d to it } }
    var rejecting by rememberSaveable { mutableStateOf<String?>(null) }; var paying by rememberSaveable { mutableStateOf<String?>(null) }; var all by rememberSaveable { mutableStateOf(false) }; var zoom by remember { mutableStateOf<String?>(null) }
    fun approve(d: Due, p: Proof) = act.run(p.id, done = { _: Match -> stage.paid(stage.spot("due:${d.id}")) }) { repo.approve(p.id) }
    val need = tr(R.string.needs_net)

    Page(tr(R.string.review_payments), nav::back, refresh = { repo.openMatch(id) }, actions = { IconBtn(Ic.edit, tr(R.string.edit_bill), { nav.go("bill/$id") }) }) {
        item("ring") { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Text("${m.venue.name}, ${fmtDate(m.startAt)}", color = pal.ink2, textAlign = TextAlign.Center); Spacer(Modifier.height(14.dp)); Ring(collected(m), toCollect(m)); if (m.state == "settled") { Spacer(Modifier.height(12.dp)); ChipIn(tr(R.string.everyone_paid)) } } }
        undo.forEach { (d, p) -> item("u${p.id}") { val left = Duration.between(now, p.undoUntil).seconds.coerceAtLeast(0).toInt() + 1
            Note(tr(if (p.decision == "approved") R.string.approved_line else R.string.rejected_line, d.name, rupees(p.amount)), if (p.decision == "approved") Ic.check else Ic.close, if (p.decision == "approved") pal.yes else pal.no, if (p.decision == "approved") pal.yesSoft else pal.noSoft) { Btn(tr(R.string.undo_n, left), { act.run("u${p.id}", done = { _: Match -> }) { repo.undo(p.id) } }, kind = Kind.Plain, icon = Ic.undo) } } }
        if (check.isNotEmpty()) {
            item("ct") { SectionTitle(tr(R.string.to_check), count = check.size, action = if (check.size > 1) ({ Btn(tr(R.string.approve_all), { all = true }, kind = Kind.Plain) }) else null) }
            item("cn") { Text(tr(R.string.check_first), color = pal.ink2, style = Type.small) }
            check.forEach { d -> val p = d.openProof; if (p != null) item(d.id) { ProofCard(d, p, act.busy == p.id, offline, { approve(d, p) }, { rejecting = p.id }) { zoom = it } } }
        }
        if (back.isNotEmpty()) { item("bt") { SectionTitle(tr(R.string.give_back)) }; back.forEach { d -> item(d.id) { Panel { Text(tr(R.string.return_to, rupees(-d.outstanding), d.name), style = Type.strong); Spacer(Modifier.height(10.dp)); Btn(tr(R.string.returned), { act.run(d.id, done = { _: Match -> }) { repo.markReturned(d.id, -d.outstanding) } }, kind = Kind.Soft, busy = act.busy == d.id) } } } }
        if (wait.isNotEmpty()) { item("wt") { SectionTitle(tr(R.string.waiting), count = wait.size) }; wait.forEach { d -> item(d.id) { WaitingCard(m, d, act, offline) { paying = d.id } } } }
        if (done.isNotEmpty()) { item("dt") { SectionTitle(tr(R.string.done), count = done.size) }; item("d") { Panel(pad = 8.dp) { done.forEach { d -> val who = m.people.firstOrNull { it.id == d.personId }; val by = d.proofs.lastOrNull { it.decision == "approved" }
            PersonRow(d.name, by?.let { tr(if (it.method == "cash") R.string.by_cash else if (it.hasImage) R.string.by_picture else R.string.by_upi, fmtDate(it.submittedAt)) }, { if (who != null) Avatar(who) else Avatar(d.name, null, null) }, Modifier.padding(horizontal = 6.dp).spot("due:${d.id}")) { Column(horizontalAlignment = Alignment.End) { Text(rupees(d.amount), style = Type.strong); ChipIn(tr(R.string.paid)) } } } } } }
        if (m.dues.isEmpty()) item("none") { Text(tr(R.string.nobody_owes), color = pal.ink2, textAlign = TextAlign.Center) }
        if (offline) item("off") { Text(need, color = pal.ink2, style = Type.small) }
    }
    rejecting?.let { p -> RejectSheet(act.busy != null, { rejecting = null }) { why -> act.run(done = { _: Match -> rejecting = null }) { repo.reject(p, why) } } }
    m.dues.firstOrNull { it.id == paying }?.let { d -> Sheet({ paying = null }, tr(R.string.mark_ask, d.name, rupees(d.outstanding))) {
        fun go(how: String) = act.run(how, done = { _: Match -> paying = null; stage.paid(stage.spot("due:${d.id}")) }) { repo.markPaid(d.id, how) }
        Text(tr(R.string.mark_text), color = pal.ink2); Btn(tr(R.string.cash), { go("cash") }, Modifier.fillMaxWidth(), icon = Ic.cash, busy = act.busy == "cash"); Btn("UPI", { go("upi") }, Modifier.fillMaxWidth(), Kind.Soft, Ic.upi, act.busy == "upi") } }
    if (all) Confirm(tr(R.string.approve_all_ask), null, tr(R.string.approve_all), tr(R.string.cancel), { all = false }, act.busy != null, danger = false, extra = { check.forEach { d -> Row { Text(d.name, Modifier.weight(1f)); Text(rupees(d.openProof?.amount ?: 0), style = Type.strong) } } }) {
        act.run(done = { _: Match? -> all = false; stage.paid(stage.spot("due:${check.first().id}")) }) { var last: Result<Match> = Result.failure(app.cricfy.data.Offline()); for (d in check) { last = repo.approve(d.openProof!!.id); if (last.isFailure) break }; last } }
    zoom?.let { Zoom(it) { zoom = null } }
}

/** Buttons do everything. Swiping right approves and left rejects, as an extra. */
@Composable private fun ProofCard(d: Due, p: Proof, busy: Boolean, offline: Boolean, onApprove: () -> Unit, onReject: () -> Unit, onZoom: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val x = remember { Animatable(0f) }; val d2 = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxWidth().clip(CardShape).background(if (x.value > 0) pal.yesSoft else if (x.value < 0) pal.noSoft else Color.Transparent)) {
        if (abs(x.value) > 8) Ico(if (x.value > 0) Ic.check else Ic.close, null, Modifier.align(if (x.value > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(24.dp), 32.dp, if (x.value > 0) pal.yes else pal.no)
        Panel(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.value.roundToInt(), 0) }.spot("due:${d.id}").draggable(rememberDraggableState { dx -> scope.launch { x.snapTo(x.value + dx) } }, Orientation.Horizontal, !busy && !offline, onDragStopped = { val far = with(d2) { 110.dp.toPx() }
            val v = x.value; scope.launch { x.animateTo(0f, calm) }; if (v > far) onApprove() else if (v < -far) onReject() })) {
            Row { ProofPicture(p, Modifier.size(88.dp, 120.dp), onZoom); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(d.name, style = Type.heading); Text(rupees(p.amount), style = Type.title); Text("${fmtDate(p.submittedAt)}, ${fmtTime(p.submittedAt)}", color = pal.ink2, style = Type.small); p.referenceNo?.takeIf { it.isNotEmpty() }?.let { Text(tr(R.string.ref_no, it), color = pal.ink2, style = Type.small) }
                    if (p.amount != d.outstanding) Text(tr(R.string.amount_changed, rupees(p.amount), rupees(d.outstanding)), color = pal.wait, style = Type.small) } }
            Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Btn(tr(R.string.reject), onReject, Modifier.weight(1f), Kind.OutSoft, enabled = !offline && !busy); Btn(tr(R.string.approve), onApprove, Modifier.weight(1f), Kind.In, busy = busy, enabled = !offline) }
        }
    }
}
/** The link lasts five minutes, so it is asked for when the picture is shown. */
@Composable fun ProofPicture(p: Proof, modifier: Modifier, onZoom: (String) -> Unit) {
    val repo = LocalRepo.current; var url by remember(p.id) { mutableStateOf<String?>(null) }; var bad by remember(p.id) { mutableStateOf(false) }; var tries by remember { mutableIntStateOf(0) }; val l = tr(R.string.see_picture)
    LaunchedEffect(p.id, tries) { if (p.hasImage) { bad = false; repo.proofImage(p.id).onSuccess { url = it }.onFailure { bad = true } } }
    Box(modifier.clip(ButtonShape).background(pal.raised), Alignment.Center) { val u = url
        when { !p.hasImage -> Ico(Ic.image, tr(R.string.picture_deleted), tint = pal.ink2); bad -> IconBtn(Ic.refresh, tr(R.string.try_again), { tries++ }); u == null -> Ghost(Modifier.fillMaxSize(), ButtonShape)
            else -> AsyncImage(u, l, Modifier.fillMaxSize().tap(ButtonShape, label = l) { onZoom(u) }, contentScale = ContentScale.Crop, onError = { bad = true }) } }
}
@Composable fun Zoom(url: String, onClose: () -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.Inherit)) {
    var s by remember { mutableFloatStateOf(1f) }; var o by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTransformGestures { _, pan, z, _ -> s = (s * z).coerceIn(1f, 6f); o = if (s == 1f) Offset.Zero else o + pan } }) {
        AsyncImage(url, tr(R.string.see_picture), Modifier.fillMaxSize().graphicsLayer { scaleX = s; scaleY = s; translationX = o.x; translationY = o.y }, contentScale = ContentScale.Fit)
        Row(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp), Arrangement.spacedBy(8.dp)) { IconBtn(Ic.search, tr(R.string.zoom), { s = if (s < 2f) 2.5f else 1f; o = Offset.Zero }, tint = Color.White, bg = Color(0x99000000)); IconBtn(Ic.close, tr(R.string.close), onClose, tint = Color.White, bg = Color(0x99000000)) }
    }
}
@Composable private fun RejectSheet(busy: Boolean, onClose: () -> Unit, onReject: (String) -> Unit) { var own by rememberSaveable { mutableStateOf("") }; var pick by rememberSaveable { mutableIntStateOf(0) }; val list = listOf(tr(R.string.why_1), tr(R.string.why_2), tr(R.string.why_3))
    Sheet(onClose, tr(R.string.reject_title)) { list.forEachIndexed { i, t -> Pick(t, pick == i, Modifier.fillMaxWidth()) { pick = i } }; Pick(tr(R.string.why_other), pick == 3, Modifier.fillMaxWidth()) { pick = 3 }; if (pick == 3) Input(tr(R.string.reason), own, { own = it.take(120) })
        Btn(tr(R.string.reject), { onReject(if (pick == 3) own.trim() else list[pick]) }, Modifier.fillMaxWidth(), Kind.Out, busy = busy, enabled = pick < 3 || own.isNotBlank()) } }

@Composable private fun WaitingCard(m: Match, d: Due, act: Act, offline: Boolean, onMark: () -> Unit) {
    val repo = LocalRepo.current; val c = LocalContext.current; val who = m.people.firstOrNull { it.id == d.personId }; val upi = m.bill?.hostUpiId; val me = repo.snap.collectAsState().value.me
    val text = tr(R.string.share_payment, d.name, rupees(d.outstanding), m.venue.name, fmtDate(m.startAt), upi.orEmpty())
    Panel(Modifier.spot("due:${d.id}")) {
        PersonRow(d.name, when { d.status == "rejected" -> tr(R.string.asked_again); d.paused -> tr(R.string.reminders_paused); who?.guest == true -> tr(R.string.guest); else -> tr(R.string.not_paid) }, { if (who != null) Avatar(who) else Avatar(d.name, null, null) }) { Text(rupees(d.outstanding), style = Type.heading) }
        if (d.parts.size > 1) Text(d.parts.joinToString(" + ") { "${it.name} ${rupees(it.amount)}" }, color = pal.ink2, style = Type.small)
        FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            Btn(tr(R.string.mark_paid), onMark, kind = Kind.Soft, icon = Ic.check, height = 48.dp, pad = 14.dp, enabled = !offline)
            if (upi != null) Btn(tr(R.string.share_details), { sharePayment(c, payPicture(c, upiLink(upi, me?.name.orEmpty(), d.outstanding, payNote(m.venue.name, m.startAt)), d.outstanding, me?.name.orEmpty(), upi), text) }, kind = Kind.Soft, icon = Ic.share, height = 48.dp, pad = 14.dp)
            if (who?.guest != true) Btn(tr(if (d.paused) R.string.resume else R.string.pause), { act.run("p${d.id}", done = { _: Match -> }) { repo.pause(d.id, !d.paused) } }, kind = Kind.Soft, icon = if (d.paused) Ic.bell else Ic.pause, busy = act.busy == "p${d.id}", height = 48.dp, pad = 14.dp, enabled = !offline)
        }
    }
}
