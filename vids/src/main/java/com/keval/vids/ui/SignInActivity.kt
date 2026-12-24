package com.keval.vids.ui

import android.accounts.Account
import android.accounts.AccountManager
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.keval.music.core.yt.GoogleSignIn
import com.keval.music.core.yt.YtWebException
import com.keval.vids.data.SignInReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.annotation.SuppressLint
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.keval.music.core.yt.YtAuth
import com.keval.music.core.vids.Screens
import com.keval.vids.R
import com.keval.vids.VidsApp
import com.keval.vids.screenFacts

/** What the sign-in is doing, and so what the screen shows. */
private sealed interface Step {
    /** Pick an account that's on the device, or type an email. */
    data object Choose : Step
    data class Working(val text: String) : Step
    /** Google's own page, with a line above it when there's something to say. */
    data class Page(val note: String = "") : Step
    data class Failed(val title: String, val text: String, val again: () -> Unit) : Step
}

/**
 * Sign in to YouTube inside the app. You pick a Google account that's already on the device, and
 * Android asks Google to sign it in; where Google wants to hear it from you, its own page opens
 * with your email filled in. Once YouTube has finished signing you in, the app asks it who you are,
 * keeps the session (locked, on this device) and closes. The app may put
 * the email you picked into Google's box; it never reads anything you type there.
 */
class SignInActivity : ComponentActivity() {
    private val account get() = VidsApp.app.account
    private val step = mutableStateOf<Step>(Step.Choose)
    private val loading = mutableStateOf(true)
    /** With a remote there's no finger to tap with, so the arrows move a pointer over the page. */
    private val remote by lazy { Screens.isTv(VidsApp.app.settings.layout.value, screenFacts(this)) }
    private val pointer = mutableStateOf<Offset?>(null)
    private val web = mutableStateOf<WebView?>(null)
    private val report by lazy { SignInReport(this) }
    /** Android keeps Google accounts on this device (some TV boxes and car screens come without). */
    private val hasGoogle by lazy { runCatching { AccountManager.get(this).authenticatorTypes.any { it.type == GOOGLE } }.getOrDefault(false) }
    private var email: String? = null
    /** The page came from Android's sign-in for the picked account, not from Google's sign-in form. */
    private var fromDevice = false
    /** Follows the page from Google to YouTube; one at a time. */
    private var following: Job? = null
    /** The ways from Google to YouTube still to try, and how many times the person started over. */
    private val ways = ArrayDeque<GoogleSignIn.Route>()
    private var attempt = 0
    /** Where the page is now. */
    private var here = ""
    /** The page can't go on from where it is (a link out of the sign-in was left out). */
    private var stuck = false
    /** Android couldn't reach one of the addresses Google and YouTube need for passing the sign-in on. */
    private var blocked = false
    /** The remote's Back during the sign-in: stop, go on, or see the details. */
    private val asking = mutableStateOf(false)

    private val picked = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        val type = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE)
        if (r.resultCode == RESULT_OK && name != null && type == GOOGLE) signInWith(Account(name, type)) else report.add("Account list closed without a pick")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        account.signingIn(true)
        report.add("Layout: ${if (remote) "TV" else "touch"}. Google accounts on this device: ${if (hasGoogle) "can be picked" else "not available"}")
        // Without Google on the device there's nothing to pick from: straight to Google's page.
        if (!hasGoogle) typeIt()
        onBackPressedDispatcher.addCallback(this) {
            when {
                remote && (step.value is Step.Page || step.value is Step.Working) -> asking.value = !asking.value
                step.value is Step.Page && hasGoogle -> restart()
                else -> finish()
            }
        }
        setContent {
            if (remote) VidsTheme(dark = true) { TvScreen() } else VidsTheme(isSystemInDarkTheme()) { TouchScreen() }
        }
    }

    override fun onDestroy() {
        following?.cancel()
        account.signingIn(false)
        // An open YouTube page goes on renewing the session, which would end the one just kept.
        drop()
        super.onDestroy()
    }

    // ---- The steps ---------------------------------------------------------------------------

    private fun restart() {
        following?.cancel()
        fromDevice = false
        asking.value = false
        web.value?.stopLoading()
        if (hasGoogle) step.value = Step.Choose else typeIt()
    }

    /** Android's own list of the accounts on this device. The app learns only which one you pick. */
    private fun pick() {
        report.add("Account list opened")
        runCatching { picked.launch(AccountManager.newChooseAccountIntent(null, null, arrayOf(GOOGLE), null, null, null, null)) }.onFailure {
            report.add("Account list: ${SignInReport.reason(it)}")
            form(Step.Page("This device has no list of accounts to pick from, so sign in here."))
        }
    }

    private fun typeIt() {
        email = null
        report.add("Google's page opened without an account")
        form(Step.Page())
    }

    /** Asks Android to sign the picked account in to YouTube, the way browsers do; else Google's page with the email filled in. */
    private fun signInWith(who: Account) {
        email = who.name
        report.add("Account picked on this device")
        step.value = Step.Working("Asking Google to sign in ${who.name}")
        lifecycleScope.launch {
            val link = runCatching { deviceLink(who) }.onFailure {
                if (it is CancellationException && !isActive) throw it
                report.add("Android's sign-in for it: refused, ${SignInReport.reason(it)}")
            }.getOrNull()
            if (link != null) {
                report.add("Android's sign-in for it: accepted")
                fromDevice = true
                newWays()
                open(link, Step.Working("Signing in to YouTube"))
            } else fillIn()
        }
    }

    private fun fillIn() {
        fromDevice = false
        form(Step.Page("Google wants you to confirm it's you. Your email is filled in."))
    }

    private fun newWays() { ways.clear(); ways += GoogleSignIn.routes(attempt++) }

    /** Google's sign-in form, from nothing. */
    private fun form(show: Step) {
        newWays()
        val way = ways.removeFirst()
        report.add("Way: ${way.label}")
        open(GoogleSignIn.page(way, email), show)
    }

    private suspend fun deviceLink(who: Account): String? {
        val asked = AccountManager.get(this).getAuthToken(who, GoogleSignIn.deviceToken, null, this, null, null)
        val answer = lifecycleScope.async(Dispatchers.IO) { runCatching { asked.result?.getString(AccountManager.KEY_AUTHTOKEN) } }
        // Google may put a question of its own on top first; only time spent waiting on this screen counts.
        var waited = 0L
        while (answer.isActive) {
            delay(250)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) waited += 250
            if (waited >= DEVICE_WAIT) { asked.cancel(true); answer.cancel(); error("no answer in ${DEVICE_WAIT / 1000} seconds") }
        }
        val text = answer.await().getOrThrow()
        return GoogleSignIn.deviceLink(text) ?: error(if (text.isNullOrBlank()) "an empty answer" else "an answer that isn't a sign-in link")
    }

    private fun open(url: String, show: Step) {
        following?.cancel()
        // Some rear seat screens come without Android's web page viewer, or with it turned off.
        val w = web.value ?: runCatching { page() }.getOrElse {
            report.add("Web page viewer: ${SignInReport.reason(it)}")
            fail("Signing in needs Android System WebView", "It's missing or turned off on this device. Install or update it from the app store, then try again.")
            return
        }
        web.value = w
        loading.value = true
        step.value = show
        here = ""; stuck = false; blocked = false
        // Start clean, so an old or half-finished sign-in can't get mixed in.
        CookieManager.getInstance().removeAllCookies { w.loadUrl(url); follow() }
    }

    /**
     * Follows the page by what's there, not by the page saying it finished (it doesn't always): once
     * YouTube has a session, checks it; when a way ends on YouTube's error page or goes nowhere,
     * takes the next one. Google knows the person by then, so the next ones ask nothing.
     */
    private fun follow() {
        following?.cancel()
        following = lifecycleScope.launch {
            var still = 0L
            var from = here
            var asks = 0
            while (web.value != null) {
                delay(STEP)
                if (here != from) { from = here; still = 0 } else still += STEP
                val place = GoogleSignIn.place(here)
                val google = YtAuth.signedIn(CookieManager.getInstance().getCookie("https://accounts.google.com"))
                val atYouTube = place == GoogleSignIn.Place.YOUTUBE || place == GoogleSignIn.Place.OOPS
                val over = when {
                    YtAuth.signedIn(session()) && (atYouTube || still >= 8_000) -> when (settle()) {
                        Settled.IN, Settled.STOPPED -> return@launch
                        Settled.VISITOR -> true
                    }
                    place == GoogleSignIn.Place.OOPS -> { report.add("YouTube showed its sign-in error page. Google: ${if (google) "signed in" else "not signed in"}"); true }
                    stuck && still >= 1_500 -> true
                    place == GoogleSignIn.Place.YOUTUBE && still >= 6_000 -> { report.add("On YouTube, but it isn't signed in. Google: ${if (google) "signed in" else "not signed in"}"); true }
                    // Signed in at Google, and nothing happens any more (a tip page, or a blank one).
                    google && still >= 20_000 -> { report.add("Google is signed in, but its page went nowhere"); true }
                    fromDevice && !google && still >= DEVICE_WAIT -> { report.add("Android's sign-in for it went nowhere"); fillIn(); return@launch }
                    else -> { if (still >= 12_000 && step.value is Step.Working) step.value = Step.Page(CONFIRM); false }
                }
                if (!over) continue
                if (fromDevice && !google) { fillIn(); return@launch }
                // Google doesn't know the person either: one more go at its page, not four.
                if (!google && ++asks > 1) { gaveUp(); return@launch }
                val way = ways.removeFirstOrNull() ?: run { gaveUp(); return@launch }
                report.add("Way: ${way.label}")
                here = ""; from = ""; still = 0; stuck = false
                step.value = if (google) Step.Working("Finishing with YouTube") else Step.Page(CONFIRM)
                web.value?.loadUrl(GoogleSignIn.page(way, email))
            }
        }
    }

    private enum class Settled { IN, VISITOR, STOPPED }

    /** YouTube has a session: waits for the last part of it, then asks YouTube who it belongs to before keeping it. */
    private suspend fun settle(): Settled {
        step.value = Step.Working("Signing in to YouTube")
        suspend fun complete(ms: Long): Boolean {
            var t = 0L
            while (!GoogleSignIn.complete(session()) && t < ms) { delay(500); t += 500 }
            return GoogleSignIn.complete(session())
        }
        if (!complete(5_000)) {
            // YouTube's own step sets it, and passes a signed-in person straight on.
            report.add("YouTube's part of the session is late, asked again")
            web.value?.loadUrl(GoogleSignIn.page(GoogleSignIn.Route.SITE, email))
            complete(8_000)
        }
        report.add("Session: ${GoogleSignIn.parts(session())}")
        var last: Exception? = null
        for (wait in listOf(600L, 2_000L, 4_000L)) {
            delay(wait)
            val cookies = session() ?: continue
            step.value = Step.Working("Checking with YouTube")
            try {
                val me = account.check(cookies)
                report.add("YouTube's check: signed in")
                // Stop YouTube's page before it renews what was just checked.
                drop()
                CookieManager.getInstance().flush()
                account.onWebSignIn(cookies, me)
                finish()
                return Settled.IN
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.add("YouTube's check: ${SignInReport.reason(e)}")
                last = e
            }
        }
        val e = last
        if (e == null || e is YtWebException && e.signedOut) return Settled.VISITOR
        fail(
            "Couldn't check your sign-in",
            (e as? YtWebException)?.message ?: "YouTube couldn't be reached. Check the internet connection, then try again.",
        ) { step.value = Step.Working("Checking with YouTube"); follow() }
        return Settled.STOPPED
    }

    /** Every way ended without YouTube knowing the person: say so, with the likeliest reason when there's a sign of one. */
    private suspend fun gaveUp() {
        step.value = Step.Working("Looking for the reason")
        val shut = account.unreachable(GoogleSignIn.HOSTS)
        shut.forEach { report.add("Can't be reached from this device: $it") }
        if (blocked || shut.isNotEmpty()) fail(
            "Something is blocking the sign-in",
            "This device can't reach ${shut.firstOrNull() ?: "accounts.youtube.com"}, which Google needs to sign you in to YouTube. An ad blocker, VPN or private DNS often causes this. Turn it off for now, then try again.",
        ) else fail(
            "Google signed you in, but YouTube didn't",
            "$APP_NAME went on by itself in more than one way, and YouTube accepted none. Try again. If it fails twice, ${if (remote) "open the details" else "copy the details"} so the cause can be found.",
        )
    }

    private fun fail(title: String, text: String, again: () -> Unit = { restart() }) {
        asking.value = false
        report.add("Shown: $title")
        step.value = Step.Failed(title, text, again)
    }

    private fun session(): String? = CookieManager.getInstance().getCookie("https://www.youtube.com")

    // ---- Google's page -----------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun page(): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        if (remote) settings.textZoom = 125
        // Lets the device's password manager offer the saved password.
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                loading.value = false
                arrived(url)
                // Google's address carries the email already; if its box came up empty all the same, put it there.
                val e = email
                if (e != null && step.value is Step.Page && GoogleSignIn.asksWho(url)) view.evaluateJavascript(GoogleSignIn.fillEmail(e), null)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = arrived(url)

            // "Open in the app" links would end the sign-in on an error page; web pages are all it needs.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme.orEmpty().lowercase()
                val out = scheme != "https" && scheme != "http" || request.url.host == "play.google.com"
                if (out) {
                    report.add("A link to another app was left out (${if (scheme.startsWith("http")) "Google Play" else scheme})")
                    if (request.isForMainFrame) stuck = true
                }
                return out
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) notOpened("${error.description} (${error.errorCode})", request.url.toString())
                else if (request.url.host in GoogleSignIn.HOSTS) { report.add("Didn't load: ${request.url.host}, ${error.description}"); blocked = true }
            }

            // Never goes on past a page that can't be trusted; a wrong clock is the usual cause on car screens.
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                if (YtAuth.signedIn(session()) || GoogleSignIn.place(error.url) == GoogleSignIn.Place.OTHER) return
                report.add("Page didn't open: certificate problem ${error.primaryError}")
                val clock = error.primaryError in listOf(SslError.SSL_DATE_INVALID, SslError.SSL_EXPIRED, SslError.SSL_NOTYETVALID)
                fail(
                    "Couldn't open Google's page safely",
                    if (clock) "This device's date and time look wrong. Set them right in Android's settings, then try again."
                    else "The connection couldn't be checked. Check the device's date and time, try another network, or update Android System WebView.",
                )
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                report.add("The web page viewer stopped${if (detail.didCrash()) " (crashed)" else " (low memory)"}")
                following?.cancel()
                drop()
                fail("Google's page stopped", "This device ran out of memory for it. Close other apps, then try again.")
                return true
            }
        }
    }

    internal fun notOpened(why: String, url: String = "") {
        report.add("Page didn't open: ${if (url.isBlank()) "" else GoogleSignIn.plain(url) + ", "}$why")
        // The session is there already: the check decides.
        if (YtAuth.signedIn(session())) return
        following?.cancel()
        if (runCatching { java.net.URI(url.substringBefore('?')).host }.getOrNull() == "accounts.youtube.com") {
            // Google got through and this one didn't.
            blocked = true
            lifecycleScope.launch { gaveUp() }
        } else fail("Couldn't open Google's page", "Check this device's internet connection, then try again.")
    }

    private fun arrived(url: String) {
        if (isFinishing || step.value is Step.Failed || step.value is Step.Choose || url == "about:blank") return
        if (here != url) report.page(url)
        here = url
        when (GoogleSignIn.place(url)) {
            GoogleSignIn.Place.REFUSED -> {
                following?.cancel()
                fail(
                    "Google didn't allow signing in here",
                    "Google says this app or device may not be secure enough for this account. That's Google's own check. Try again, or use another account.",
                )
            }
            GoogleSignIn.Place.GOOGLE -> when {
                fromDevice && GoogleSignIn.asksWho(url) -> { report.add("Android's sign-in didn't carry over to Google's page"); fillIn() }
                // Google has a question after all: the person has to see it.
                step.value is Step.Working && "/signin/" in url.substringBefore('?') -> step.value = Step.Page(CONFIRM)
            }
            else -> Unit
        }
    }

    private fun drop() {
        val w = web.value ?: return
        web.value = null
        runCatching { w.stopLoading(); (w.parent as? ViewGroup)?.removeView(w); w.destroy() }
    }

    // ---- What it looks like ------------------------------------------------------------------

    private val chooseText = "Pick a Google account that's already on this device. You don't type your email, and Google may ask you to confirm it's you."

    private fun copyDetails() {
        copyText(this, report.text())
    }

    @Composable
    private fun TouchScreen() {
        val s = step.value
        Column(Modifier.fillMaxSize().background(V.bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { finish() }) { Icon(Icons.Rounded.Close, "Cancel", tint = V.ink) }
                Text("Sign in to YouTube", style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
                // Always there, also when the page itself is what goes wrong.
                if (s is Step.Page || s is Step.Working) TextButton(onClick = { copyDetails() }) { Text("Copy details", style = Type.button, color = V.ink2) }
                else Icon(Icons.Rounded.Lock, null, tint = V.ink2)
            }
            when (s) {
                is Step.Page -> GooglePage(s)
                is Step.Working -> Middle {
                    CircularProgressIndicator(color = V.red)
                    Text(s.text, style = Type.body.copy(fontSize = 16.sp), color = V.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
                }
                Step.Choose -> Middle {
                    VidsMark(72.dp)
                    Text("Choose your account", style = Type.header, color = V.ink, modifier = Modifier.padding(top = 20.dp))
                    Text(chooseText, style = Type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
                    Solid("Pick an account") { pick() }
                    TextButton(onClick = { typeIt() }, modifier = Modifier.padding(top = 8.dp)) { Text("Type an email instead", style = Type.button.copy(fontSize = 15.sp), color = V.ink) }
                }
                is Step.Failed -> Middle {
                    Text(s.title, style = Type.header, color = V.ink, textAlign = TextAlign.Center)
                    Text(s.text, style = Type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
                    Solid("Try again") { s.again() }
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinePill("Copy details") { copyDetails() }
                        OutlinePill("Send details") { runCatching { share(this@SignInActivity, "$APP_NAME sign-in details", report.text()) }.onFailure { copyDetails() } }
                    }
                }
            }
        }
    }

    @Composable
    private fun Middle(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.verticalScroll(rememberScrollState()).widthIn(max = 440.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }

    @Composable
    private fun TvScreen() = Box(Modifier.fillMaxSize()) {
        var details by remember { mutableStateOf(false) }
        when (val s = step.value) {
            is Step.Page -> Column(Modifier.fillMaxSize().background(V.bg)) {
                Text("Sign in to YouTube", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
                GooglePage(s)
            }
            is Step.Working -> TvScale {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = V.red)
                    Text(s.text, color = TvColors.ink, fontSize = 20.sp, modifier = Modifier.padding(top = 22.dp))
                }
            }
            Step.Choose -> TvScale { TvAsk("Choose your account", chooseText, listOf("Pick an account" to { pick() }, "Type an email" to { typeIt() }, "Not now" to { finish() }), onBack = { finish() }, picture = { VidsMark(56.dp) }) }
            is Step.Failed -> if (!details) TvScale { TvAsk(s.title, s.text, listOf("Try again" to { s.again() }, "Show details" to { details = true }, "Close" to { finish() }), onBack = { finish() }) }
        }
        // Nothing to paste into on a TV, so the details can be shown to take a picture of.
        if (details) TvScale(clear = step.value !is Step.Failed) { TvDetails(report.text()) { details = false } }
        else if (asking.value) TvScale(clear = true) {
            TvAsk("Stop signing in?", "", listOf("Keep going" to { asking.value = false }, "Show details" to { asking.value = false; details = true }, "Stop" to { finish() }), onBack = { asking.value = false })
        }
    }

    @Composable
    private fun GooglePage(s: Step.Page) {
        if (loading.value) LinearProgressIndicator(Modifier.fillMaxWidth(), color = V.red) else Spacer(Modifier.height(4.dp))
        val lines = listOf(s.note, if (remote) "Move the pointer with the arrows and press OK to tap. To type, tap a box first. Press Back for more." else "").filter { it.isNotBlank() }
        if (lines.isNotEmpty()) Text(lines.joinToString(" "), style = Type.body.copy(fontSize = if (remote) 16.sp else 14.sp), color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Box(Modifier.fillMaxSize().clipToBounds()) {
            web.value?.let { w -> key(w) { AndroidView({ (w.parent as? ViewGroup)?.removeView(w); w }, Modifier.fillMaxSize()) } }
            pointer.value?.let { at ->
                Icon(
                    painterResource(R.drawable.ic_pointer), null, tint = Color.Unspecified,
                    modifier = Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }.size(34.dp),
                )
            }
        }
    }

    // ---- The remote --------------------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val web = web.value
        if (!remote || asking.value || step.value !is Step.Page || web == null || web.width == 0) return super.dispatchKeyEvent(event)
        val down = event.action == KeyEvent.ACTION_DOWN
        val at = pointer.value ?: Offset(web.width / 2f, web.height / 3f)
        // Slow at first to hit small links, faster while the key is held.
        val step = resources.displayMetrics.density.coerceAtLeast(web.width / 960f) * (6 + 3 * event.repeatCount).coerceAtMost(26)
        val move = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> Offset(-step, 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> Offset(step, 0f)
            KeyEvent.KEYCODE_DPAD_UP -> Offset(0f, -step)
            KeyEvent.KEYCODE_DPAD_DOWN -> Offset(0f, step)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                // Enter while typing sends the form; otherwise OK taps where the pointer is.
                if (event.keyCode != KeyEvent.KEYCODE_DPAD_CENTER && pointer.value == null) return super.dispatchKeyEvent(event)
                if (down && event.repeatCount == 0) tap(web, at)
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
        if (down) {
            val to = at + move
            if (to.y < 0 && web.canScrollVertically(-1)) web.scrollBy(0, to.y.toInt() * 2)
            if (to.y > web.height - 8 && web.canScrollVertically(1)) web.scrollBy(0, (to.y - web.height + 8).toInt() * 2)
            pointer.value = Offset(to.x.coerceIn(0f, web.width - 8f), to.y.coerceIn(0f, web.height - 8f))
        }
        return true
    }

    private fun tap(web: WebView, at: Offset) {
        val t = SystemClock.uptimeMillis()
        for ((action, time) in listOf(MotionEvent.ACTION_DOWN to t, MotionEvent.ACTION_UP to t + 60)) {
            val e = MotionEvent.obtain(t, time, action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            web.dispatchTouchEvent(e)
            e.recycle()
        }
    }

    private companion object {
        const val GOOGLE = "com.google"
        /** How long Android gets to answer for the picked account. */
        const val DEVICE_WAIT = 20_000L
        const val STEP = 400L
        const val CONFIRM = "Google wants you to confirm it's you."
    }
}
