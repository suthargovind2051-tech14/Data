package app.cricfy.ui

import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.cricfy.MainActivity
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.*
import app.cricfy.data.Match
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** The amount, the QR, the UPI ID, and three ways to use them, because no single one works in every UPI app. */
@Composable fun PayScreen(id: String, withProof: Boolean) {
    val repo = LocalRepo.current; val nav = LocalNav.current; val stage = LocalStage.current; val door = LocalDoor.current; val snap by repo.snap.collectAsState(); val m = snap.match(id); val c = LocalContext.current; val scope = rememberCoroutineScope(); val offline by repo.offline.collectAsState()
    HideFromRecents()
    LaunchedEffect(id) { repo.openMatch(id); c.app.notifier.clearMatch(id) }
    var pic by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) pic = it }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    LaunchedEffect(Unit) { door.picture.value?.let { pic = it; door.picture.value = null } }
    var asked by rememberSaveable { mutableStateOf(false) }; LaunchedEffect(Unit) { if (withProof && !asked) { asked = true; choose() } }
    val d = m?.myDue; val b = m?.bill; val upi = b?.hostUpiId
    if (m == null || b == null || upi == null) { Page(tr(R.string.pay), nav::back) { item { if (m == null || !snap.ready) GhostRows() else Empty(Scene.Coins, tr(R.string.nothing_to_pay), tr(R.string.open_match)) { nav.swap("match/$id") } } }; return }
    pic?.let { u -> if (d != null && d.outstanding > 0 && d.status != "confirmed") { SendProof(m, u, { pic = null }, ::choose); return } }

    val owes = d != null && d.needsPaying && d.outstanding > 0; val amount = if (owes) d.outstanding else null
    val link = upiLink(upi, m.host.name, amount, payNote(m.venue.name, m.startAt)); val a = LocalActivity.current as? MainActivity
    LifecycleResumeEffect(Unit) { a?.bright(true); onPauseOrDispose { a?.bright(false) } }
    // Back from a UPI app? Then ask how it went.
    var left by rememberSaveable { mutableStateOf(false) }; var awayAt by rememberSaveable { mutableLongStateOf(0L) }; var ask by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(left) { if (left && awayAt > 0 && SystemClock.elapsedRealtime() - awayAt > 4000) { ask = true; left = false }; awayAt = 0; onPauseOrDispose { awayAt = SystemClock.elapsedRealtime() } }
    val copied = if (amount != null) tr(R.string.copied_pay, rupees(amount)) else tr(R.string.copied); val savedText = tr(R.string.qr_saved); val failText = tr(R.string.qr_not_saved); val upiFail = tr(R.string.upi_failed); val canOpen = remember { hasUpiApp(c) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { u -> if (u != null) { runCatching { c.contentResolver.openOutputStream(u)!!.use { png(payPicture(c, link, amount, m.host.name, upi), it) } }.onSuccess { repo.say(savedText); left = true }.onFailure { repo.say(failText) } } }
    val name = "CricFy ${m.venue.name.filter { it.isLetterOrDigit() || it == ' ' }} ${fmtDate(m.startAt)}"

    Page(tr(R.string.pay), nav::back, gap = 14.dp, refresh = { repo.openMatch(id) }, bottom = if (d != null && d.outstanding > 0 && d.status != "confirmed") ({
        if (offline) Text(tr(R.string.needs_net), color = pal.ink2, style = Type.small)
        Btn(tr(if (d.status == "submitted") R.string.replace_picture else if (d.status == "rejected") R.string.send_again else R.string.ive_paid_add), ::choose, Modifier.fillMaxWidth(), if (d.status == "submitted") Kind.Soft else Kind.Primary, Ic.image, enabled = !offline)
    }) else null) {
        item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(m.host, 52.dp, Modifier.spot("host")); Spacer(Modifier.height(8.dp))
            if (amount != null) Rolling(rupees(amount), Type.amount) else if (d != null) Text(rupees(d.amount), style = Type.amount)
            Text(tr(R.string.pay_to, m.host.name, m.venue.name, fmtDate(m.startAt).replace(' ', '\u00A0')), textAlign = TextAlign.Center)
            if (d != null && d.parts.size > 1) Text(shareLine(m), Modifier.padding(top = 4.dp), color = pal.ink2, style = Type.small, textAlign = TextAlign.Center)
        } }
        if (d != null) when {
            d.status == "submitted" -> item { Note(tr(R.string.sent_waiting), Ic.clock) }
            d.status == "rejected" -> item { val why = d.proofs.lastOrNull { it.decision == "rejected" }?.reason; Note(tr(R.string.rejected_text) + (why?.takeIf { it.isNotEmpty() }?.let { " “$it”." } ?: ""), Ic.close, pal.no, pal.noSoft) }
            d.outstanding < 0 -> item { Note(tr(R.string.host_owes_you, rupees(-d.outstanding)), Ic.cash, pal.yes, pal.yesSoft) }
            d.status == "confirmed" -> item { Note(tr(R.string.all_paid), Ic.check, pal.yes, pal.yesSoft) }
            d.confirmed > 0 -> item { Note(tr(R.string.more_to_pay, rupees(d.outstanding)), Ic.cash) }
        }
        b.upiChangedAt?.takeIf { it > Instant.now().minus(Duration.ofDays(7)) }?.let { t -> item { Note(tr(R.string.upi_changed_notice, m.host.name, fmtDate(t))) } }
        item { Panel { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            QrCode(link, if (amount != null) tr(R.string.qr_pay, rupees(amount), m.host.name) else tr(R.string.qr_of, m.host.name)); Spacer(Modifier.height(14.dp))
            Text(tr(R.string.upi_id), color = pal.ink2, style = Type.small); SelectionContainer { Text(upi, style = Type.heading, textAlign = TextAlign.Center) }; Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(tr(R.string.copy_upi), { copyText(c, upi); repo.say(copied); left = true }, Modifier.fillMaxWidth(), Kind.Soft, Ic.copy)
                Btn(tr(R.string.save_qr), { if (Build.VERSION.SDK_INT < 29) file.launch("$name.png") else scope.launch { val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { saveToGallery(c, payPicture(c, link, amount, m.host.name, upi), name) }; repo.say(if (ok) savedText else failText); left = ok } }, Modifier.fillMaxWidth(), Kind.Soft, Ic.save)
                if (canOpen) { Btn(tr(R.string.open_upi), { if (openLink(c, android.content.Intent.createChooser(upiIntent(link), null))) left = true else repo.say(upiFail) }, Modifier.fillMaxWidth(), Kind.Soft, Ic.upi); Text(tr(R.string.open_upi_note), color = pal.ink2, style = Type.small) }
                if ((amount ?: 0) > Decisions.QR_GALLERY_LIMIT) Text(tr(R.string.over_2000), color = pal.wait, style = Type.small)
            } } } }
        val sent = d?.proofs?.filter { it.hasImage || it.referenceNo != null || it.decision != "approved" }.orEmpty()
        if (sent.isNotEmpty()) { item { SectionTitle(tr(R.string.what_you_sent)) }; sent.reversed().forEach { p -> item(p.id) { var zoom by remember { mutableStateOf<String?>(null) }; Panel(pad = 12.dp) { Row(verticalAlignment = Alignment.CenterVertically) { ProofPicture(p, Modifier.size(56.dp, 72.dp)) { zoom = it }; Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(rupees(p.amount), style = Type.strong); Text("${fmtDate(p.submittedAt)}, ${fmtTime(p.submittedAt)}", color = pal.ink2, style = Type.small); p.reason?.let { Text(it, color = pal.no, style = Type.small) } }
            when (p.decision) { "approved" -> ChipIn(tr(R.string.approved)); "rejected" -> ChipOut(tr(R.string.not_matched)); "replaced" -> Chip(tr(R.string.replaced)); else -> ChipWait(tr(R.string.state_sent)) } } }; zoom?.let { Zoom(it) { zoom = null } } } } }
    }
    if (ask && owes) Sheet({ ask = false }, tr(R.string.did_it_go)) { Btn(tr(R.string.yes_add), { ask = false; choose() }, Modifier.fillMaxWidth(), icon = Ic.image); Btn(tr(R.string.not_yet), { ask = false }, Modifier.fillMaxWidth(), Kind.Soft) }
}

@Composable private fun SendProof(m: Match, uri: Uri, onBack: () -> Unit, onOther: () -> Unit) {
    val repo = LocalRepo.current; val stage = LocalStage.current; val c = LocalContext.current; val act = rememberAct(); val say = announce(); val d = m.myDue!!; val offline by repo.offline.collectAsState(); val done = tr(R.string.payment_sent)
    val got by produceState<Result<Pair<android.graphics.Bitmap, ByteArray>>?>(null, uri) { value = null; value = shrink(c, uri)?.let { Result.success(it) } ?: Result.failure(Exception()) }
    var ref by rememberSaveable { mutableStateOf("") }; val pic = got?.getOrNull()
    BackHandler { onBack() }; HideFromRecents(true)
    Page(tr(R.string.send_proof), onBack, gap = 14.dp, bottom = {
        Btn(tr(R.string.send_to_host), { val p = pic!!; val from = stage.spots["shot"]; act.run(done = { _: Match -> stage.plane(p.first.asImageBitmap(), from, null); say(done); repo.say(done); onBack() }) { repo.sendProof(d.id, p.second, ref.trim()) } }, Modifier.fillMaxWidth(), busy = act.busy != null, enabled = pic != null && !offline)
        if (offline) Text(tr(R.string.needs_net), color = pal.ink2, style = Type.small) }) {
        item { Text(tr(R.string.proof_for, rupees(d.outstanding), m.host.name), style = Type.heading, modifier = Modifier.fillMaxWidth()) }
        item { when { got == null -> Ghost(Modifier.fillMaxWidth().height(320.dp)); pic == null -> ErrorBox(tr(R.string.bad_picture), onOther); else -> Image(pic.first.asImageBitmap(), tr(R.string.your_picture), Modifier.heightIn(max = 420.dp).clip(CardShape).spot("shot"), contentScale = ContentScale.Fit) } }
        item { Btn(tr(R.string.other_picture), onOther, kind = Kind.Plain, icon = Ic.image) }
        item { Input(tr(R.string.ref_optional), ref, { ref = it.filter { x -> x.isLetterOrDigit() }.take(35) }, hint = tr(R.string.ref_hint), keyboard = KeyboardType.Ascii, ime = ImeAction.Done) }
        item { Text(tr(R.string.proof_seen_by), color = pal.ink2, style = Type.small) }
    }
}

/** A picture shared from a UPI app. With one payment open it goes straight there. */
@Composable fun SharedPictureScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val open = snap.matches.filter { it.myDue?.let { d -> d.outstanding > 0 && d.status != "confirmed" } == true }.sortedBy { it.startAt }
    LaunchedEffect(snap.ready, open.size) { if (snap.ready) open.singleOrNull()?.let { nav.swap("pay/${it.id}") } }
    Page(tr(R.string.which_payment), nav::back) {
        if (!snap.ready || open.size == 1) item { GhostRows() } else if (open.isEmpty()) item { Empty(Scene.Coins, tr(R.string.no_open_payments), tr(R.string.ok), onClick = nav::back) }
        else open.forEach { m -> item(m.id) { Panel(onClick = { nav.swap("pay/${m.id}") }) { PersonRow(m.venue.name, "${fmtDate(m.startAt)} · ${m.host.name}", { Avatar(m.host) }) { Text(rupees(m.myDue!!.outstanding), style = Type.heading) } } } }
    }
}
