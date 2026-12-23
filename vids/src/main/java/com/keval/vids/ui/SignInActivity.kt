package com.keval.vids.ui

import android.widget.Toast
import android.annotation.SuppressLint
import android.net.Uri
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

/**
 * Sign in to YouTube inside the app: Google's own sign-in page, in the app. Once it lands on
 * YouTube signed in, the session is kept (locked, on this phone) and the page closes. Nothing you
 * type goes to the app; it goes to Google.
 */
class SignInActivity : ComponentActivity() {
    private val loading = mutableStateOf(true)
    /** With a remote there's no finger to tap with, so the arrows move a pointer over the page. */
    private val remote by lazy { Screens.isTv(VidsApp.app.settings.layout.value, screenFacts(this)) }
    private val pointer = mutableStateOf<Offset?>(null)
    private var page: WebView? = null
    private var done = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Some rear seat screens come without Android's web page viewer, or with it turned off.
        val web = runCatching { WebView(this) }.getOrElse {
            Toast.makeText(this, "Signing in needs Android System WebView. Install or update it, then try again.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        page = web
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        web.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            if (remote) settings.textZoom = 125
            // Google turns away pages it sees as an app's embedded browser; look like Chrome.
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")
            cookies.setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    loading.value = false
                    check(url)
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = check(url)
            }
        }
        // Start clean, so an old or half-finished sign-in can't get mixed in.
        cookies.removeAllCookies { web.loadUrl(START) }
        setContent {
            VidsTheme(isSystemInDarkTheme()) {
                Column(Modifier.fillMaxSize().background(V.bg).statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().height(56.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) { Icon(Icons.Rounded.Close, "Cancel", tint = V.ink) }
                        Text("Sign in to YouTube", style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.Lock, null, tint = V.ink2)
                    }
                    if (loading.value) LinearProgressIndicator(Modifier.fillMaxWidth(), color = V.red)
                    else Spacer(Modifier.height(4.dp))
                    if (remote) Text(
                        "Move the pointer with the arrows and press OK to tap. To type, tap a box first.",
                        style = Type.body.copy(fontSize = 16.sp), color = V.ink2, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp),
                    )
                    Box(Modifier.fillMaxSize().clipToBounds()) {
                        AndroidView({ web }, Modifier.fillMaxSize())
                        pointer.value?.let { at ->
                            Icon(
                                painterResource(R.drawable.ic_pointer), null, tint = Color.Unspecified,
                                modifier = Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }.size(34.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val web = page
        if (!remote || web == null || web.width == 0) return super.dispatchKeyEvent(event)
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

    private fun check(url: String) {
        if (done) return
        val host = Uri.parse(url).host.orEmpty()
        if (!host.endsWith("youtube.com")) return
        val c = CookieManager.getInstance().getCookie("https://www.youtube.com")
        if (!YtAuth.signedIn(c)) return
        done = true
        CookieManager.getInstance().flush()
        VidsApp.app.account.onWebSignIn(c!!)
        finish()
    }

    private companion object {
        const val START = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&hl=en" +
            "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26hl%3Den%26next%3Dhttps%253A%252F%252Fm.youtube.com%252F"
    }
}
