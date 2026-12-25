package com.keval.vids.ui

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.keval.music.core.vids.Screens
import com.keval.music.core.yt.WebProfile
import com.keval.vids.VidsApp
import com.keval.vids.data.YtAccount
import com.keval.vids.screenFacts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private sealed interface Setup {
    data class Working(val text: String) : Setup
    /** Your other channels to pick from; [new]: one that was just made. */
    data class Pick(val channels: List<WebProfile>, val new: String = "", /** YouTube's page was open, and no channel was found after it. */ val none: Boolean = false) : Setup
    data object Page : Setup
    data class Failed(val text: String) : Setup
}

/**
 * Settings > Music channel. Picks the channel of your Google account that songs go to. A new one is
 * made by you on YouTube's own page, opened here with your sign-in; the app only looks which
 * channels there are. On a TV, where typing on a web page is a chore, you make it on the phone.
 */
class MusicChannelActivity : ComponentActivity() {
    private val account get() = VidsApp.app.account
    private val step = mutableStateOf<Setup>(Setup.Working(LOOKING))
    private val web = mutableStateOf<WebView?>(null)
    private val loading = mutableStateOf(true)
    private val remote by lazy { Screens.isTv(VidsApp.app.settings.layout.value, screenFacts(this)) }
    private var known: Set<String> = emptySet()
    private var main: WebProfile? = null
    private var job: Job? = null
    /** YouTube's page was open, and may have switched the browser to the new channel. */
    private var visited = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Nothing else uses the app's browser meanwhile.
        account.signingIn(true)
        onBackPressedDispatcher.addCallback(this) {
            val w = web.value
            when {
                step.value is Setup.Page && w?.canGoBack() == true -> w.goBack()
                step.value is Setup.Page -> look()
                else -> finish()
            }
        }
        setContent { VidsTheme(when (if (remote) 2 else VidsApp.app.settings.theme.value) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }) { if (remote) TvScreen() else TouchScreen() } }
        look()
    }

    override fun onDestroy() {
        if (visited) account.takeFromBrowser(back = false)
        drop()
        account.signingIn(false)
        super.onDestroy()
    }

    private fun go(work: suspend () -> Unit) {
        job?.cancel()
        job = lifecycleScope.launch {
            try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { step.value = Setup.Failed(e.message ?: "YouTube didn't answer.") }
        }
    }

    private fun WebProfile.usable() = !main

    /** How YouTube answered, for a problem report: field names only, no names, addresses or keys. */
    private val told = ArrayList<String>()
    private fun copyDetails() {
        val text = "$APP_NAME ${com.keval.vids.BuildConfig.VERSION_NAME}, music channel\n" + told.distinct().takeLast(12).joinToString("\n")
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("details", text))
        android.widget.Toast.makeText(this, "Copied. Paste it in the chat.", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun look() = go {
        step.value = Setup.Working(LOOKING)
        val came = visited
        leavePage()
        show(account.channels { told += it }, after = came)
    }

    private fun show(all: List<WebProfile>, new: String = "", after: Boolean = false) {
        main = all.firstOrNull { it.main } ?: main
        val mine = all.filter { it.usable() }
        known = mine.mapTo(HashSet()) { it.pageId }
        step.value = Setup.Pick(mine.sortedByDescending { it.pageId == new }, new, none = after && mine.isEmpty())
    }

    private fun use(c: WebProfile) = go {
        step.value = Setup.Working("Switching songs to ${c.name}...")
        account.music.choose(c)
        finish()
    }

    /** YouTube's own page for your channels. It's watched for a new one, not for what you type. */
    private fun make() = go {
        account.lendToBrowser()
        visited = true
        val w = web.value ?: page().also { web.value = it }
        w.loadUrl(MAKE)
        step.value = Setup.Page
        while (lifecycleScope.isActive) {
            delay(4_000)
            val all = runCatching { account.channels(browser = true) { told += it } }.getOrElse { if (it is CancellationException) throw it; null } ?: continue
            val new = all.firstOrNull { it.usable() && it.pageId !in known } ?: continue
            step.value = Setup.Working("Found ${new.name}...")
            leavePage()
            show(all, new.pageId)
            break
        }
    }

    /** Puts the browser back on the main channel, so what it adds to your history stays your videos, and keeps its sign-in. */
    private suspend fun leavePage() {
        if (!visited) return
        val w = web.value
        var back = false
        if (w != null) {
            loading.value = true
            w.loadUrl(main?.signIn?.takeIf { it.startsWith("https://www.youtube.com/") } ?: (YtAccount.MAIN_CHANNEL + "%2F"))
            back = withTimeoutOrNull(10_000) { delay(500); while (loading.value) delay(200); true } == true
        }
        CookieManager.getInstance().flush()
        account.takeFromBrowser(back)
        visited = false
        drop()
    }

    private fun drop() {
        val w = web.value ?: return
        web.value = null
        runCatching { w.stopLoading(); (w.parent as? ViewGroup)?.removeView(w); w.destroy() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun page() = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        // YouTube only shows all of this on its desktop site.
        settings.userAgentString = DESKTOP
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) { loading.value = true }
            override fun onPageFinished(view: WebView, url: String) { loading.value = false }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.scheme != "https"
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) { handler.cancel() }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                job?.cancel(); drop()
                step.value = Setup.Failed("The page stopped. Close other apps, then try again.")
                return true
            }
        }
    }

    @Composable
    private fun TouchScreen() = Column(Modifier.fillMaxSize().background(V.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (step.value is Setup.Page) look() else finish() }) { Icon(Icons.Rounded.Close, "Close", tint = V.ink) }
            Text("Music channel", style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
        }
        when (val s = step.value) {
            is Setup.Working -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = V.red)
                Text(s.text, style = Type.body.copy(fontSize = 16.sp), color = V.ink, modifier = Modifier.padding(top = 20.dp))
            }
            is Setup.Failed -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.text, style = Type.body.copy(fontSize = 16.sp), color = V.ink)
                Solid("Try again") { look() }
            }
            is Setup.Page -> Column(Modifier.fillMaxSize().imePadding()) {
                if (loading.value) LinearProgressIndicator(Modifier.fillMaxWidth(), color = V.red) else Box(Modifier.height(4.dp))
                Text(HOW, style = Type.body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                Box(Modifier.padding(start = 16.dp, bottom = 10.dp)) { OutlinePill("I made it") { look() } }
                Box(Modifier.fillMaxSize().clipToBounds()) { web.value?.let { w -> AndroidView({ (w.parent as? ViewGroup)?.removeView(w); w }, Modifier.fillMaxSize()) } }
            }
            is Setup.Pick -> PickChannel(s.channels, s.new, account.music.state.value.channel?.pageId.orEmpty(), onPick = ::use, onMake = ::make, missing = s.none, onAgain = ::look, onDetails = ::copyDetails)
        }
    }

    @Composable
    private fun TvScreen() = TvScale {
        when (val s = step.value) {
            is Setup.Failed -> TvAsk("Music channel", s.text, listOf("Try again" to { look() }, "Close" to { finish() }), onBack = { finish() })
            is Setup.Pick -> TvAsk(
                "Music channel", if (s.channels.isEmpty()) "Make a channel for your songs on your phone: open $APP_NAME there, then Settings, Music channel. After that, check again here." else WHY,
                s.channels.take(4).map { c -> c.name to { use(c); Unit } } + listOf("Check again" to { look() }, "Close" to { finish() }), onBack = { finish() },
            )
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = V.red)
                Text((s as? Setup.Working)?.text.orEmpty(), color = TvColors.ink, fontSize = 20.sp, modifier = Modifier.padding(top = 22.dp))
            }
        }
    }

    private companion object {
        const val MAKE = "https://www.youtube.com/channel_switcher"
        const val LOOKING = "Looking at your channels..."
        const val HOW = "Tap Create a channel, type a name such as My Music, and tap Create. $APP_NAME notices the new channel by itself. Pinch to make the page larger."
        const val DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    }
}

private const val WHY = "Songs you play and like go to this channel on YouTube Music, and it learns your taste in music. Your videos stay on your main channel."

/** Your channels to pick one for songs from, and the way to a new one. */
@Composable
internal fun PickChannel(channels: List<WebProfile>, new: String, now: String, onPick: (WebProfile) -> Unit, onMake: () -> Unit, missing: Boolean = false, onAgain: () -> Unit = {}, onDetails: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (missing) "No other channel found yet" else if (new.isNotBlank()) "Your new channel is ready" else "A channel for your songs", style = Type.header.copy(fontSize = 24.sp, lineHeight = 30.sp), color = V.ink)
            Text(if (missing) "If you just made one, YouTube may need a minute. Check again. If it still isn't found, copy the details and send them. They hold no names, passwords or keys." else WHY, style = Type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = V.ink2, modifier = Modifier.padding(bottom = 10.dp))
            channels.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(V.chip).clickable { onPick(c) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(c.photo, c.name, 44.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(c.name, style = Type.cardTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (c.pageId == now) "Your songs go here now" else c.handle.ifBlank { "Use for songs" }, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (c.pageId == now) Icon(Icons.Rounded.Check, null, tint = V.ink)
                }
            }
            if (missing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Solid("Check again", onAgain); OutlinePill("Copy details", onDetails)
            }
            else Box(Modifier.padding(top = 10.dp)) { if (channels.isEmpty()) Solid("Make it on YouTube", onMake) else OutlinePill("Make another channel", onMake) }
            if (channels.isEmpty() && !missing) Text("YouTube's own page opens here. It's free, stays in your Google account, and you can delete it any time.", style = Type.meta, color = V.ink2)
        }
    }
}
