package app.cricfy.ui

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.cricfy.BuildConfig
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.*
import app.cricfy.data.ApiError
import app.cricfy.data.Event
import app.cricfy.data.Me
import app.cricfy.data.OpenMatch
import app.cricfy.data.Ok
import app.cricfy.notify.Notifier
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put

// ---------- activity ----------

@Composable fun ActivityScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val c = LocalContext.current; var list by remember { mutableStateOf<List<Event>?>(null) }; var failed by remember { mutableStateOf<Throwable?>(null) }; var end by remember { mutableStateOf(false) }; val act = rememberAct()
    suspend fun load() { failed = null; repo.events().onSuccess { list = it; end = it.size < 50; repo.markRead() }.onFailure { failed = it } }
    LaunchedEffect(Unit) { load() }
    Page(tr(R.string.activity), nav::back, refresh = { load() }) {
        val l = list
        when { failed != null && l == null -> item { ErrorBox(repo.explain(failed!!), { act.run(done = { _: Unit -> }) { load(); Result.success(Unit) } }) }; l == null -> item { GhostRows(6) }; l.isEmpty() -> item { Empty(Scene.Bell, tr(R.string.empty_activity)) }
            else -> { l.forEachIndexed { i, e -> item(e.id) { Panel(Modifier.rise(i), pad = 14.dp, onClick = { nav.go(c.app.notifier.target(e.type, e.matchId)) }) { Row { val (ic, fg, bg) = look(e.type)
                Box(Modifier.size(40.dp).clip(CircleShape).background(bg), Alignment.Center) { Ico(ic, null, size = 20.dp, tint = fg) }; Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(e.text("title"), style = Type.strong); Text(e.text("body"), color = pal.ink2, style = Type.small); Text("${fmtDate(e.createdAt)}, ${fmtTime(e.createdAt)}", color = pal.ink2, style = Type.small) }; if (e.readAt == null) Box(Modifier.padding(6.dp).size(10.dp).clip(CircleShape).background(pal.accent)) } } } }
                if (!end) item("more") { Btn(tr(R.string.show_more), { act.run(done = { x: List<Event> -> list = l + x; end = x.isEmpty() }) { repo.events(l.last().id) } }, kind = Kind.Soft, busy = act.busy != null) } } }
    }
}
@Composable private fun look(t: String) = when { t.startsWith("friend") -> Triple(Ic.friends, pal.primary, pal.raised); t in listOf("proof_approved", "settled") -> Triple(Ic.check, pal.yes, pal.yesSoft); t in listOf("match_cancelled", "match_removed", "late_out", "proof_rejected") -> Triple(Ic.close, pal.no, pal.noSoft)
    t.startsWith("bill") || t == "pay_reminder" || t == "proof_sent" || t == "upi_changed" || t == "add_cost" -> Triple(Ic.money, pal.wait, pal.waitSoft); else -> Triple(Ic.ball, pal.primary, pal.raised) }

// ---------- profile and settings ----------

@Composable fun ProfileScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val snap by repo.snap.collectAsState(); val me = snap.me; val prefs = LocalPrefs.current; val scope = rememberCoroutineScope(); val act = rememberAct(); val switch = LocalThemeSwitch.current; val stage = LocalStage.current; val dark = pal.dark; val c = LocalContext.current; val server by repo.server.collectAsState()
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    Page(tr(R.string.profile), nav::back, actions = { SunMoon(dark, Modifier.spot("theme")) { switch(if (dark) "light" else "dark", stage.spot("theme")) } }) {
        if (me == null) { item { GhostRows() }; return@Page }
        item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Avatar(me, 96.dp); Spacer(Modifier.height(12.dp)); Text(me.name, style = Type.title, textAlign = TextAlign.Center); Text("@${me.username}", color = pal.ink2); Text(trn(R.plurals.matches_played, me.matchesPlayed, me.matchesPlayed), color = pal.ink2, style = Type.small) } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Btn(tr(R.string.edit_profile), { nav.go("profileEdit") }, kind = Kind.Soft, icon = Ic.edit); Btn(tr(R.string.my_qr), { nav.go("myqr") }, kind = Kind.Soft, icon = Ic.qr) } }
        item { Panel { Text(tr(R.string.appearance), style = Type.heading); Spacer(Modifier.height(10.dp)); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for ((k, t) in listOf("light" to R.string.light, "dark" to R.string.dark, "system" to R.string.as_phone)) Pick(tr(t), prefs.theme == k, Modifier.spot("theme:$k")) { if (prefs.theme != k) switch(k, stage.spot("theme:$k")) } } } }
        item { Panel { SwitchRow(tr(R.string.sounds), null, prefs.sound) { v -> scope.launch { repo.settings.sound(v) } }; Line(); SwitchRow(tr(R.string.vibration), null, prefs.vibration) { v -> scope.launch { repo.settings.vibration(v) } } } }
        item { Panel { Text(tr(R.string.notifications), style = Type.heading); LinkRow(Ic.bell, tr(R.string.check_reminders), tr(R.string.check_reminders_text)) { nav.go("reminders") }; Line(); SwitchRow(tr(R.string.quiet_hours), tr(R.string.quiet_text), me.quietHours) { v -> act.run(done = { _: Me -> }) { repo.editMe { put("quiet_hours", v) } } } } }
        item { Panel { LinkRow(Ic.shield, tr(R.string.privacy_title)) { nav.go("privacy") }; Line(); LinkRow(Ic.lock, tr(R.string.blocked_people)) { nav.go("blocked") }; Line(); LinkRow(Ic.share, tr(R.string.invite_link)) { invite(c, repo) } } }
        item { Panel { LinkRow(Ic.out, tr(R.string.log_out)) { sheet = "out" }; Line(); LinkRow(Ic.trash, tr(R.string.delete_account), color = pal.no) { sheet = "delete" } } }
        item { Text(tr(R.string.version, BuildConfig.VERSION_NAME) + (server?.let { "\n" + it.removeSuffix("/v1/") } ?: ""), color = pal.ink2, style = Type.small, textAlign = TextAlign.Center) }
    }
    when (sheet) {
        "out" -> Sheet({ sheet = null }, tr(R.string.log_out)) { Text(tr(R.string.log_out_text), color = pal.ink2); Btn(tr(R.string.log_out_here), { act.run("a", done = { _: Unit -> c.app.notifier.clearAll() }) { repo.logout(false) } }, Modifier.fillMaxWidth(), busy = act.busy == "a"); Btn(tr(R.string.log_out_all), { act.run("b", done = { _: Unit -> c.app.notifier.clearAll() }) { repo.logout(true) } }, Modifier.fillMaxWidth(), Kind.Soft, busy = act.busy == "b") }
        "delete" -> { var pass by remember { mutableStateOf("") }; val open = (act.error as? ApiError)?.takeIf { it.code == "open_money" }?.matches
            Sheet({ sheet = null; act.clear() }, tr(R.string.delete_account)) {
                if (open == null) { Text(tr(R.string.delete_text), color = pal.ink2); PasswordInput(tr(R.string.password), pass, { pass = it; act.clear() }, act.error?.let(repo::explain)) { }; Btn(tr(R.string.delete_account), { act.run(quiet = true, done = { _: Unit -> c.app.notifier.clearAll() }) { repo.deleteAccount(pass, false) } }, Modifier.fillMaxWidth(), Kind.Out, busy = act.busy != null, enabled = pass.isNotEmpty()); Btn(tr(R.string.keep_account), { sheet = null }, Modifier.fillMaxWidth(), Kind.Soft) }
                else { Note(tr(R.string.settle_first)); open.forEach { o: OpenMatch -> LinkRow(Ic.money, o.venue, fmtDate(o.startAt)) { sheet = null; act.clear(); nav.go(if (o.hosting) "review/${o.id}" else "pay/${o.id}") } }; Btn(tr(R.string.settle_now), { sheet = null; act.clear(); nav.tab("money") }, Modifier.fillMaxWidth()); Btn(tr(R.string.delete_anyway), { act.run(quiet = true, done = { _: Unit -> c.app.notifier.clearAll() }) { repo.deleteAccount(pass, true) } }, Modifier.fillMaxWidth(), Kind.OutSoft, busy = act.busy != null) } } }
    }
}

/** The sun sets and the moon rises. */
@Composable private fun SunMoon(dark: Boolean, modifier: Modifier, onClick: () -> Unit) { val t by androidx.compose.animation.core.animateFloatAsState(if (dark) 1f else 0f, androidx.compose.animation.core.tween(500), label = "sky"); val l = tr(if (dark) R.string.use_light else R.string.use_dark)
    Box(modifier.size(48.dp).tap(CircleShape, onClick = onClick).semantics { contentDescription = l }, Alignment.Center) { Ico(Ic.sun, null, Modifier.graphicsLayer { translationY = t * 30.dp.toPx(); alpha = 1 - t }, tint = pal.accent); Ico(Ic.moon, null, Modifier.graphicsLayer { translationY = (1 - t) * -30.dp.toPx(); alpha = t }, tint = pal.primary) } }

@Composable fun ProfileEditScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val me0 = repo.snap.collectAsState().value.me; if (me0 == null) { nav.back(); return }; val c = LocalContext.current; val act = rememberAct(); val scope = rememberCoroutineScope(); val saved = tr(R.string.saved); val badPic = tr(R.string.bad_picture)
    var name by rememberSaveable { mutableStateOf(me0.name) }; var age by rememberSaveable { mutableStateOf("${me0.age}") }; var phone by rememberSaveable { mutableStateOf(me0.phone.removePrefix("+91")) }; var upi by rememberSaveable { mutableStateOf(me0.upiId) }; var pass by remember { mutableStateOf("") }; var tried by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { val p = shrink(c, u, 512, true); if (p == null) repo.say(badPic) else act.run("pic", done = { _: Me -> }) { repo.setAvatar(p.second) } } }
    val newUpi = cleanUpi(upi) != null && cleanUpi(upi) != me0.upiId; val ok = cleanName(name) != null && cleanAge(age) != null && cleanPhone(phone) != null && cleanUpi(upi) != null
    fun send(apply: Boolean) = act.run("save", quiet = true, done = { _: Me -> repo.say(saved); nav.back() }) { repo.editMe { put("name", cleanName(name)); put("age", cleanAge(age)); put("phone", cleanPhone(phone)); if (newUpi) { put("upi_id", cleanUpi(upi)); put("password", pass); put("apply_to_open_bills", apply) } } }
    Page(tr(R.string.edit_profile), nav::back, gap = 16.dp, bottom = { Btn(tr(R.string.save), { tried = true; if (ok && (!newUpi || pass.isNotEmpty())) { if (newUpi && me0.peopleOwing > 0) ask = true else send(false) } }, Modifier.fillMaxWidth(), busy = act.busy == "save") }) {
        item { Column(horizontalAlignment = Alignment.CenterHorizontally) { Avatar(me0, 96.dp); Spacer(Modifier.height(8.dp)); FlowRow(horizontalArrangement = Arrangement.Center) { Btn(tr(R.string.change_photo), { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, kind = Kind.Plain, busy = act.busy == "pic"); if (me0.avatar != null) Btn(tr(R.string.remove_photo), { act.run("pic", done = { _: Me -> }) { repo.setAvatar(null) } }, kind = Kind.Plain) } } }
        item { Input(tr(R.string.name), name, { name = it.take(60); act.clear() }, error = act.fieldError("name") ?: if (tried && cleanName(name) == null) tr(R.string.bad_name) else null) }
        item { Input(tr(R.string.age), age, { age = it.filter(Char::isDigit).take(3); act.clear() }, error = act.fieldError("age") ?: if (tried && cleanAge(age) == null) tr(R.string.bad_age) else null, keyboard = KeyboardType.Number) }
        item { PhoneInput(tr(R.string.phone), phone, { phone = it; act.clear() }, act.fieldError("phone") ?: if (tried && cleanPhone(phone) == null) tr(R.string.bad_phone) else null) }
        item { Input(tr(R.string.upi_id), upi, { upi = it.filterNot(Char::isWhitespace); act.clear() }, error = act.fieldError("upi_id") ?: if (tried && cleanUpi(upi) == null) tr(R.string.bad_upi) else null, hint = tr(R.string.upi_hint), keyboard = KeyboardType.Email, ime = ImeAction.Done) }
        if (newUpi) item { PasswordInput(tr(R.string.password_for_upi), pass, { pass = it; act.clear() }, act.fieldError("password") ?: if (tried && pass.isEmpty()) tr(R.string.type_password) else null) { } }
        item { Text(tr(R.string.username_fixed, me0.username), color = pal.ink2, style = Type.small) }
        act.error?.let { e -> if ((e as? ApiError)?.field == null) item { Note(repo.explain(e), fg = pal.no, bg = pal.noSoft) } }
    }
    if (ask) Sheet({ ask = false }, trn(R.plurals.upi_apply_ask, me0.peopleOwing, me0.peopleOwing)) { Text(tr(R.string.upi_apply_text), color = pal.ink2); Btn(tr(R.string.upi_apply_yes), { ask = false; send(true) }, Modifier.fillMaxWidth()); Btn(tr(R.string.upi_apply_no), { ask = false; send(false) }, Modifier.fillMaxWidth(), Kind.Soft) }
}

@Composable fun MyQrScreen() { val repo = LocalRepo.current; val nav = LocalNav.current; val me = repo.snap.collectAsState().value.me ?: return; val c = LocalContext.current; val copied = tr(R.string.copied)
    HideFromRecents()
    Page(tr(R.string.my_qr), nav::back, gap = 16.dp) { item { Panel { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { val link = upiLink(me.upiId, me.name, null, null); QrCode(link, tr(R.string.your_qr)); Spacer(Modifier.height(14.dp)); Text(me.name, style = Type.heading); SelectionContainer { Text(me.upiId, color = pal.ink2, textAlign = TextAlign.Center) }; Spacer(Modifier.height(14.dp))
        Btn(tr(R.string.copy_upi), { copyText(c, me.upiId); repo.say(copied) }, Modifier.fillMaxWidth(), Kind.Soft, Ic.copy); Spacer(Modifier.height(10.dp)); Btn(tr(R.string.share), { sharePayment(c, payPicture(c, link, null, me.name, me.upiId), "${me.name}\n${me.upiId}") }, Modifier.fillMaxWidth(), Kind.Soft, Ic.share) } } }
        item { Text(tr(R.string.my_qr_text), color = pal.ink2, textAlign = TextAlign.Center) } } }

// ---------- "Check my reminders" ----------

@Composable fun RemindersScreen() {
    val repo = LocalRepo.current; val nav = LocalNav.current; val c = LocalContext.current; val n = c.app.notifier; val scope = rememberCoroutineScope(); val act = rememberAct(); var look by remember { mutableIntStateOf(0) }; val health by repo.health.collectAsState(); var push by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    LaunchedEffect(look) { c.app.connectPush(); push = repo.settings.pushOn() }
    fun app(action: String, extra: (Intent) -> Unit = {}) = openLink(c, Intent(action).apply(extra))
    fun page() { app(Settings.ACTION_APP_NOTIFICATION_SETTINGS) { it.putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> look++; if (!ok) page() }
    val ok = remember(look) { listOf(n.allowed(), n.channelOn(Notifier.Channel.Matches) && n.channelOn(Notifier.Channel.Payments), c.app.alarms.allowed(), freeOfBattery(c)) }; val sent = tr(R.string.test_sent); val brand = autostart()
    Page(tr(R.string.check_reminders), nav::back, bottom = { Btn(tr(R.string.send_test), { act.run(done = { _: Ok -> repo.say(sent); if (!push) scope.launch { kotlinx.coroutines.delay(1500); app.cricfy.notify.SyncWorker.news(c) } }) { if (!push && repo.settings.lastEvent() == null) app.cricfy.notify.SyncWorker.news(c); repo.testNotification() } }, Modifier.fillMaxWidth(), icon = Ic.bell, busy = act.busy != null, enabled = ok[0]) }) {
        item { Text(tr(R.string.reminders_intro), color = pal.ink2) }
        item { Panel { Check(ok[0], tr(R.string.c_allowed), tr(R.string.c_allowed_no), tr(R.string.turn_on)) { scope.launch { repo.settings.askedNotifications() }; if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else page() }; Line()
            Check(ok[1], tr(R.string.c_channels), tr(R.string.c_channels_no), tr(R.string.open_settings)) { page() }; Line()
            Check(ok[2], tr(R.string.c_alarms), tr(R.string.c_alarms_no), tr(R.string.open_settings)) { if (Build.VERSION.SDK_INT >= 31) app(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) { it.data = Uri.parse("package:${c.packageName}") } }; Line()
            Check(ok[3], tr(R.string.c_battery), tr(R.string.c_battery_no), tr(R.string.open_settings)) { app(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }; Line()
            Check(push, tr(R.string.c_push), tr(if (health?.pushReady == false) R.string.c_push_server else R.string.c_push_no), null) { } } }
        if (brand != null) item { Panel { Text(tr(R.string.autostart_title, Build.MANUFACTURER.replaceFirstChar(Char::uppercase)), style = Type.heading); Spacer(Modifier.height(4.dp)); Text(tr(brand), color = pal.ink2); Spacer(Modifier.height(10.dp)); Btn(tr(R.string.open_app_settings), { app(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) { it.data = Uri.parse("package:${c.packageName}") } }, kind = Kind.Soft) } }
        item { Text(tr(R.string.test_text), color = pal.ink2, style = Type.small) }
    }
}
@Composable private fun Check(ok: Boolean, good: String, bad: String, button: String?, onFix: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(if (ok) pal.yesSoft else pal.waitSoft), Alignment.Center) { Ico(if (ok) Ic.check else Ic.warn, null, size = 18.dp, tint = if (ok) pal.yes else pal.wait) }; Spacer(Modifier.width(12.dp)); val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f; val fix = @Composable { if (!ok && button != null) Btn(button, onFix, kind = Kind.Plain) }
    Column(Modifier.weight(1f)) { Text(if (ok) good else bad); if (large) fix() }; if (!large) fix() }
private fun freeOfBattery(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName) && !(Build.VERSION.SDK_INT >= 28 && c.getSystemService(ActivityManager::class.java).isBackgroundRestricted)
private fun autostart(): Int? = when (Build.MANUFACTURER.lowercase()) { "xiaomi", "redmi", "poco" -> R.string.auto_xiaomi; "oppo", "realme" -> R.string.auto_oppo; "vivo", "iqoo" -> R.string.auto_vivo; "oneplus" -> R.string.auto_oneplus; "samsung" -> R.string.auto_samsung; else -> null }
