package com.cricketcoach.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.app.ui.components.Btn
import kotlinx.coroutines.delay

private const val TAG = "Replay3D"
private const val PAGE = "https://appassets.androidplatform.net/assets/replay/index.html"

/** What the page has reached so far; shown in the error card so a failure says exactly where it stopped. */
private enum class Stage { STARTING, PAGE_LOADED, SCRIPTS_READY, DRAWING }

/**
 * Hosts the three.js replay page.
 *
 * Kept deliberately plain, because each of these can leave WebGL blank on some phones:
 * no forced hardware layer, no Compose clip on the WebView (the page rounds its own corners),
 * and assets served over https by WebViewAssetLoader instead of file://.
 * The page reports back through the CCHost bridge, and any failure is shown on screen with the reason.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun Replay3D(cfg: String?, bg: Color, modifier: Modifier = Modifier, onSwing: (String) -> Unit = {}) {
    val told by rememberUpdatedState(onSwing)
    val p = LocalPal.current
    val ctx = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var stage by remember { mutableStateOf(Stage.STARTING) }
    var error by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val webInfo = remember {
        runCatching { WebViewCompat.getCurrentWebViewPackage(ctx)?.let { "${it.packageName} ${it.versionName}" } }.getOrNull() ?: "WebView package unknown"
    }

    // hand the ball to the page once its scripts are running, and again whenever the ball or theme changes
    LaunchedEffect(cfg, stage >= Stage.SCRIPTS_READY, web) {
        if (cfg != null && stage >= Stage.SCRIPTS_READY) web?.evaluateJavascript("CC.load($cfg)", null)
    }
    // if nothing is drawn within 30 s, say where it got stuck instead of showing an empty box
    LaunchedEffect(attempt) {
        delay(30_000)
        if (error == null && stage != Stage.DRAWING) error = when (stage) {
            Stage.STARTING -> "The 3D page didn't load."
            Stage.PAGE_LOADED -> "The 3D page loaded, but its scripts didn't start."
            Stage.SCRIPTS_READY -> "The 3D scene was set up, but it never drew a frame."
            Stage.DRAWING -> null
        }
    }

    Box(modifier.background(bg, RoundedCornerShape(24.dp))) {
        key(attempt) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    val main = Handler(Looper.getMainLooper())
                    val view = try { WebView(c) } catch (t: Throwable) {
                        Log.e(TAG, "WebView unavailable", t)
                        main.post { error = "Android System WebView isn't available on this phone (${t.javaClass.simpleName})." }
                        return@AndroidView android.view.View(c)
                    }
                    val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(c)).build()
                    WebView.setWebContentsDebuggingEnabled(true)
                    view.apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mediaPlaybackRequiresUserGesture = false
                        addJavascriptInterface(object {
                            @JavascriptInterface fun ready() = main.post { Log.d(TAG, "scripts ready"); if (stage < Stage.SCRIPTS_READY) stage = Stage.SCRIPTS_READY }
                            @JavascriptInterface fun drawn() = main.post { Log.d(TAG, "drawing"); stage = Stage.DRAWING; error = null }
                            /** whether the bat follows the real swing or a typical one */
                            @JavascriptInterface fun swing(what: String) = main.post { told(what) }
                            @JavascriptInterface fun error(msg: String) = main.post { Log.e(TAG, "page: $msg"); error = msg }
                        }, "CCHost")
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = loader.shouldInterceptRequest(r.url)
                            override fun onPageFinished(v: WebView, url: String?) { if (stage < Stage.PAGE_LOADED) stage = Stage.PAGE_LOADED }
                            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                                Log.e(TAG, "load error ${e.errorCode} ${e.description} ${r.url}")
                                if (r.isForMainFrame) error = "The 3D page couldn't load (${e.description})."
                            }
                            // without this, a crashed renderer would close the whole app
                            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                                Log.e(TAG, "renderer gone, crashed=${d.didCrash()}")
                                web = null
                                error = if (d.didCrash()) "The 3D engine crashed." else "The phone closed the 3D engine to free memory."
                                return true
                            }
                        }
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean { Log.d(TAG, "${m.message()} @${m.lineNumber()}"); return true }
                        }
                        // sideways drags and two-finger pinches turn the 3D view; a plain up or down drag still scrolls the page
                        var x0 = 0f; var y0 = 0f; var mine = false; val slop = android.view.ViewConfiguration.get(c).scaledTouchSlop / 2f
                        setOnTouchListener { v, m ->
                            when (m.actionMasked) {
                                android.view.MotionEvent.ACTION_DOWN -> { x0 = m.x; y0 = m.y; mine = false }
                                android.view.MotionEvent.ACTION_POINTER_DOWN -> mine = true
                                android.view.MotionEvent.ACTION_MOVE -> if (!mine && kotlin.math.abs(m.x - x0) > slop && kotlin.math.abs(m.x - x0) > kotlin.math.abs(m.y - y0)) mine = true
                            }
                            if (mine) v.parent?.requestDisallowInterceptTouchEvent(true)
                            false
                        }
                        loadUrl(PAGE)
                        web = this
                    }
                },
                onRelease = { (it as? WebView)?.destroy() },
            )
        }

        if (error == null && stage < Stage.SCRIPTS_READY) { // after this the page shows its own progress bar
            Text("Loading 3D", color = p.mu, style = Type.text(14), modifier = Modifier.align(Alignment.Center))
        }
        error?.let { msg ->
            Column(
                Modifier.align(Alignment.Center).padding(18.dp).clip(RoundedCornerShape(18.dp)).background(p.sf).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("3D replay couldn't start", color = p.tx, style = Type.strong(17))
                Text(msg, color = p.tx, style = Type.text(14))
                Text("$webInfo · stage: ${stage.name.lowercase()}", color = p.mu, style = Type.text(14))
                Text("Updating \"Android System WebView\" and \"Chrome\" in the Play Store usually fixes this. The numbers below still work.",
                    color = p.mu, style = Type.text(14))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Try again") { web = null; error = null; stage = Stage.STARTING; attempt++ }
                    Btn("Update WebView", bg = p.sf2, fg = p.tx) {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.webview")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            }
        }
    }
}
