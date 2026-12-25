package app.cricfy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.cricfy.BuildConfig
import app.cricfy.R
import app.cricfy.core.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything before the app itself: welcome, sign-up, recovery code, log-in, forgotten password. */
@Composable fun StartFlow() {
    var at by rememberSaveable { mutableStateOf("welcome") }; var next by rememberSaveable { mutableStateOf("signup") }; var code by rememberSaveable { mutableStateOf<String?>(null) }
    val repo = LocalRepo.current; val server by repo.server.collectAsState()
    BackHandler(at != "welcome" && at != "code") { at = when (at) { "forgot" -> "login"; "privacy" -> "signup"; else -> "welcome" } }
    fun open(to: String) { if (server == null) { next = to; at = "server" } else at = to }
    // Sign-up stays alive behind the privacy page, so nothing typed is lost.
    val sign = rememberSaveable(saver = SignUp.saver) { SignUp() }
    AnimatedContent(at, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "start") { where ->
        when (where) {
            "welcome" -> Welcome({ open("signup") }, { open("login") }, if (BuildConfig.SERVER_URL.isEmpty() && server != null) ({ next = "welcome"; at = "server" }) else null)
            "server" -> ServerScreen({ at = "welcome" }) { at = next }
            "signup" -> SignUpScreen(sign, { at = "welcome" }, { at = "privacy" }) { code = it; at = "code" }
            "privacy" -> PrivacyScreen { at = "signup" }
            "login" -> LoginScreen({ at = "welcome" }) { at = "forgot" }
            "forgot" -> ForgotScreen({ at = "login" }) { code = it; at = "code" }
            "code" -> CodeScreen(code.orEmpty())
        }
    }
}

/** The ball drops, bounces twice and settles inside the corners, which draw themselves. */
@Composable private fun WelcomeMark(modifier: Modifier) {
    val still = LocalStill.current; val c = pal.primary
    val y = remember { Animatable(if (still) 0f else -3.2f) }; val draw = remember { Animatable(if (still) 1f else 0f) }; val f = feel
    LaunchedEffect(Unit) { if (still) return@LaunchedEffect
        launch { delay(250); draw.animateTo(1f, tween(700)) }
        y.animateTo(0f, tween(380, easing = { it * it })); f.light(); y.animateTo(-.9f, tween(200, easing = { 1 - (1 - it) * (1 - it) })); y.animateTo(0f, tween(200, easing = { it * it })); f.light(); y.animateTo(-.3f, tween(120, easing = { 1 - (1 - it) * (1 - it) })); y.animateTo(0f, tween(120, easing = { it * it }))
    }
    val corners = remember { listOf("M0 10V5a5 5 0 0 1 5-5h5", "M34 0h5a5 5 0 0 1 5 5v5", "M44 34v5a5 5 0 0 1-5 5h-5", "M10 44H5a5 5 0 0 1-5-5v-5").map { addPathNodes(it).toPath() } }
    Canvas(modifier.semantics { contentDescription = "CricFy" }) {
        val u = size.width / 56; val o = Offset(6 * u, 6 * u)
        corners.forEach { full ->
            val scaled = Path().apply { addPath(full); transform(androidx.compose.ui.graphics.Matrix().apply { scale(u, u) }); translate(o) }
            val m = PathMeasure().apply { setPath(scaled, false) }; val cut = Path().also { m.getSegment(0f, m.length * draw.value, it, true) }
            if (draw.value > 0) drawPath(cut, c, style = Stroke(4.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawBall(center + Offset(0f, y.value * 26 * u), 13.5f * u, 32f + y.value * 90)
    }
}

@Composable private fun Welcome(onSign: () -> Unit, onLogin: () -> Unit, onServer: (() -> Unit)?) = Column(
    Modifier.fillMaxSize().background(pal.bg).verticalScroll(rememberScrollState()).safeDrawingPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Spacer(Modifier.weight(1f).heightIn(min = 40.dp)); WelcomeMark(Modifier.size(168.dp)); Spacer(Modifier.height(36.dp))
    Text("CricFy", Modifier.semantics { heading() }, style = Type.amount); Spacer(Modifier.height(8.dp))
    Text(tr(R.string.tagline), color = pal.ink2, style = Type.heading.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), textAlign = TextAlign.Center)
    Spacer(Modifier.weight(1f).heightIn(min = 40.dp))
    Column(Modifier.widthIn(max = 480.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Btn(tr(R.string.create_account), onSign, Modifier.fillMaxWidth()); Btn(tr(R.string.log_in), onLogin, Modifier.fillMaxWidth(), Kind.Soft)
        if (onServer != null) Btn(tr(R.string.change_server), onServer, kind = Kind.Plain)
    }
}

@Composable private fun ServerScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val repo = LocalRepo.current; val act = rememberAct(); var url by rememberSaveable { mutableStateOf(repo.server.value?.removeSuffix("/v1/").orEmpty()) }
    fun go() = act.run(quiet = true, done = { _: Unit -> onDone() }) { repo.setServer(url) }
    Page(tr(R.string.server_title), onBack, bottom = { Btn(tr(R.string.connect), ::go, Modifier.fillMaxWidth(), busy = act.busy != null, enabled = url.isNotBlank()) }, gap = 16.dp) {
        item { Text(tr(R.string.server_text), color = pal.ink2) }
        item { Input(tr(R.string.server_label), url, { url = it; act.clear() }, error = act.error?.let(repo::explain), placeholder = "https://…", keyboard = KeyboardType.Uri, ime = ImeAction.Done, onDone = ::go) }
    }
}

@Stable class SignUp {
    var step by mutableIntStateOf(0); var name by mutableStateOf(""); var username by mutableStateOf(""); var age by mutableStateOf(""); var phone by mutableStateOf(""); var upi by mutableStateOf(""); var password by mutableStateOf("")
    companion object { val saver = androidx.compose.runtime.saveable.listSaver<SignUp, Any>({ listOf(it.step, it.name, it.username, it.age, it.phone, it.upi) }, { l -> SignUp().apply { step = l[0] as Int; name = l[1] as String; username = l[2] as String; age = l[3] as String; phone = l[4] as String; upi = l[5] as String } }) }
}

@Composable private fun SignUpScreen(s: SignUp, onBack: () -> Unit, onPrivacy: () -> Unit, onDone: (String) -> Unit) {
    val repo = LocalRepo.current; val act = rememberAct()
    var tried by remember(s.step) { mutableStateOf(false) }
    // Checked live, 400 ms after typing stops.
    var taken by remember { mutableStateOf<String?>(null) }; var free by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s.username) { taken = null; free = null; val u = cleanUsername(s.username) ?: return@LaunchedEffect; delay(400); repo.usernameFree(u).onSuccess { if (it.free) free = u else taken = it.message } }
    val nameErr = if (tried && cleanName(s.name) == null) tr(R.string.bad_name) else null
    val userErr = act.fieldError("username") ?: taken ?: if (tried && cleanUsername(s.username) == null) tr(R.string.bad_username) else null
    val ageErr = act.fieldError("age") ?: if (tried && cleanAge(s.age) == null) tr(R.string.bad_age) else null
    val phoneErr = act.fieldError("phone") ?: if (tried && cleanPhone(s.phone) == null) tr(R.string.bad_phone) else null
    val upiErr = act.fieldError("upi_id") ?: if (tried && cleanUpi(s.upi) == null) tr(R.string.bad_upi) else null
    val passErr = act.fieldError("password") ?: if (tried && s.password.length !in 8..72) tr(R.string.bad_password) else null
    val ok = when (s.step) { 0 -> cleanName(s.name) != null && cleanUsername(s.username) != null && taken == null; 1 -> cleanAge(s.age) != null && cleanPhone(s.phone) != null; else -> cleanUpi(s.upi) != null && s.password.length in 8..72 }
    fun next() {
        tried = true; if (!ok) return
        if (s.step < 2) s.step++ else act.run(quiet = true, done = { r: app.cricfy.data.SignedIn -> s.password = ""; onDone(r.recoveryCode.orEmpty()) }) { repo.signup(cleanName(s.name)!!, cleanUsername(s.username)!!, cleanAge(s.age)!!, cleanPhone(s.phone)!!, cleanUpi(s.upi)!!, s.password) }
    }
    // A refused field may be on an earlier step: go back to it.
    LaunchedEffect(act.error) { when ((act.error as? app.cricfy.data.ApiError)?.field) { "name", "username" -> s.step = 0; "age", "phone" -> s.step = 1 } }
    fun back() { if (s.step > 0) s.step-- else onBack() }
    BackHandler { back() }
    Page(tr(R.string.create_account), ::back, bottom = { Btn(tr(if (s.step < 2) R.string.next else R.string.create_account), ::next, Modifier.fillMaxWidth(), busy = act.busy != null) }, gap = 18.dp) {
        item { Steps(s.step) }
        when (s.step) {
            0 -> { item { Input(tr(R.string.name), s.name, { s.name = it.take(60) }, error = nameErr, options = KeyboardOptions(capitalization = KeyboardCapitalization.Words)) }
                item { Input(tr(R.string.username), s.username, { s.username = it.lowercase().filterNot(Char::isWhitespace).take(24); act.clear() }, error = userErr, hint = if (free != null) tr(R.string.username_free, free!!) else tr(R.string.username_hint), prefix = "@", keyboard = KeyboardType.Ascii, ime = ImeAction.Done, onDone = ::next, trailing = if (free != null && userErr == null) ({ Ico(Ic.check, null, Modifier.padding(12.dp), tint = pal.yes) }) else null) } }
            1 -> { item { Input(tr(R.string.age), s.age, { s.age = it.filter(Char::isDigit).take(3); act.clear() }, error = ageErr, keyboard = KeyboardType.Number) }
                item { PhoneInput(tr(R.string.phone), s.phone, { s.phone = it; act.clear() }, phoneErr, ImeAction.Done, ::next) } }
            else -> { item { Input(tr(R.string.upi_id), s.upi, { s.upi = it.filterNot(Char::isWhitespace); act.clear() }, error = upiErr, hint = tr(R.string.upi_hint), placeholder = "name@bank", keyboard = KeyboardType.Email) }
                cleanUpi(s.upi)?.let { u -> item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { QrCode(upiLink(u, cleanName(s.name).orEmpty(), null, null), tr(R.string.your_qr)); Text(tr(R.string.your_qr_text), Modifier.padding(top = 8.dp), color = pal.ink2, style = Type.small) } } }
                item { PasswordInput(tr(R.string.password), s.password, { s.password = it; act.clear() }, passErr, ::next) }
                item { Btn(tr(R.string.privacy_title), onPrivacy, kind = Kind.Plain, icon = Ic.shield) } }
        }
        act.error?.let { e -> if ((e as? app.cricfy.data.ApiError)?.field == null) item { Note(repo.explain(e), fg = pal.no, bg = pal.noSoft) } }
    }
}

@Composable private fun Steps(step: Int) { val l = tr(R.string.step_of, step + 1, 3)
    Column(Modifier.fillMaxWidth()) { Row(Modifier.fillMaxWidth().semantics { contentDescription = l }, Arrangement.spacedBy(8.dp)) { repeat(3) { i -> val w by animateFloatAsState(if (i <= step) 1f else 0f, tween(250), label = "step"); Box(Modifier.weight(1f).height(6.dp).clip(ButtonShape).background(pal.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(w).background(pal.primary)) } } }
        Spacer(Modifier.height(16.dp)); Text(tr(listOf(R.string.step_1, R.string.step_2, R.string.step_3)[step]), Modifier.semantics { heading() }, style = Type.title) }
}
@Composable fun PhoneInput(label: String, value: String, onChange: (String) -> Unit, error: String?, ime: ImeAction = ImeAction.Next, onDone: (() -> Unit)? = null, hint: String? = null) =
    Input(label, value, { onChange(phoneDigits(it)) }, error = error, hint = hint, prefix = "+91", keyboard = KeyboardType.Phone, ime = ime, onDone = onDone)
@Composable fun PasswordInput(label: String, value: String, onChange: (String) -> Unit, error: String?, onDone: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    Input(label, value, { onChange(it.take(72)) }, error = error, hint = null, keyboard = KeyboardType.Password, ime = ImeAction.Done, visual = if (show) VisualTransformation.None else PasswordVisualTransformation(), onDone = onDone,
        trailing = { IconBtn(if (show) Ic.eyeOff else Ic.eye, tr(if (show) R.string.hide_password else R.string.show_password), { show = !show }, tint = pal.ink2) })
}

@Composable private fun CodeScreen(code: String) {
    val repo = LocalRepo.current; val c = LocalContext.current; var copied by remember { mutableStateOf(false) }; val scope = rememberCoroutineScope()
    BackHandler { }
    Page(tr(R.string.code_title), bottom = { Btn(tr(R.string.saved_it), { repo.scope.launch { repo.enter() } }, Modifier.fillMaxWidth()) }, gap = 16.dp) {
        item { Text(tr(R.string.code_text)) }
        item { Panel(pad = 24.dp) { SelectionContainer { Text(code, Modifier.fillMaxWidth(), style = Type.title, textAlign = TextAlign.Center) }; Spacer(Modifier.height(16.dp))
            Btn(tr(if (copied) R.string.copied else R.string.copy), { copyText(c, code); copied = true; scope.launch { delay(2500); copied = false } }, Modifier.fillMaxWidth(), Kind.Soft, if (copied) Ic.check else Ic.copy) } }
        item { Text(tr(R.string.code_once), color = pal.ink2, style = Type.small) }
    }
}

@Composable private fun LoginScreen(onBack: () -> Unit, onForgot: () -> Unit) {
    val repo = LocalRepo.current; val act = rememberAct(); var user by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    fun go() { if (user.isNotBlank() && pass.isNotEmpty()) act.run(quiet = true, done = { _: app.cricfy.data.SignedIn -> }) { repo.login(user.trim().lowercase(), pass) } }
    Page(tr(R.string.log_in), onBack, bottom = { Btn(tr(R.string.log_in), ::go, Modifier.fillMaxWidth(), busy = act.busy != null, enabled = user.isNotBlank() && pass.isNotEmpty()) }, gap = 18.dp) {
        item { Input(tr(R.string.username), user, { user = it.filterNot(Char::isWhitespace); act.clear() }, prefix = "@", keyboard = KeyboardType.Ascii) }
        item { PasswordInput(tr(R.string.password), pass, { pass = it; act.clear() }, null, ::go) }
        act.error?.let { item { Note(repo.explain(it), fg = pal.no, bg = pal.noSoft) } }
        item { Btn(tr(R.string.forgot), onForgot, kind = Kind.Plain) }
    }
}

@Composable private fun ForgotScreen(onBack: () -> Unit, onDone: (String) -> Unit) {
    val repo = LocalRepo.current; val act = rememberAct(); var user by rememberSaveable { mutableStateOf("") }; var code by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var tried by remember { mutableStateOf(false) }
    fun go() { tried = true; if (user.isNotBlank() && code.isNotBlank() && pass.length in 8..72) act.run(quiet = true, done = { r: app.cricfy.data.SignedIn -> onDone(r.recoveryCode.orEmpty()) }) { repo.recover(user.trim().lowercase(), code.trim(), pass) } }
    Page(tr(R.string.forgot_title), onBack, bottom = { Btn(tr(R.string.set_password), ::go, Modifier.fillMaxWidth(), busy = act.busy != null, enabled = user.isNotBlank() && code.isNotBlank()) }, gap = 18.dp) {
        item { Text(tr(R.string.forgot_text), color = pal.ink2) }
        item { Input(tr(R.string.username), user, { user = it.filterNot(Char::isWhitespace); act.clear() }, prefix = "@", keyboard = KeyboardType.Ascii) }
        item { Input(tr(R.string.recovery_code), code, { code = it.uppercase().take(20); act.clear() }, placeholder = "XXXX-XXXX-XXXX", keyboard = KeyboardType.Ascii, options = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)) }
        item { PasswordInput(tr(R.string.new_password), pass, { pass = it; act.clear() }, act.fieldError("password") ?: if (tried && pass.length < 8) tr(R.string.bad_password) else null, ::go) }
        act.error?.let { e -> if ((e as? app.cricfy.data.ApiError)?.field != "password") item { Note(repo.explain(e), fg = pal.no, bg = pal.noSoft) } }
    }
}

@Composable fun PrivacyScreen(onBack: () -> Unit) = Page(tr(R.string.privacy_title), onBack, gap = 20.dp) {
    val parts = listOf(R.string.privacy_1 to R.string.privacy_1t, R.string.privacy_2 to R.string.privacy_2t, R.string.privacy_3 to R.string.privacy_3t, R.string.privacy_4 to R.string.privacy_4t, R.string.privacy_5 to R.string.privacy_5t, R.string.privacy_6 to R.string.privacy_6t)
    parts.forEach { (h, t) -> item { Column(Modifier.fillMaxWidth()) { Text(tr(h), Modifier.semantics { heading() }, style = Type.heading); Spacer(Modifier.height(4.dp)); Text(tr(t), color = pal.ink2) } } }
}
