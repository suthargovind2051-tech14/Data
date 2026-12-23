package com.keval.vids.ui

import android.widget.Toast
import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.keval.music.core.yt.YtAuth
import com.keval.vids.VidsApp

/**
 * Sign in to YouTube inside the app: Google's own sign-in page, in the app. Once it lands on
 * YouTube signed in, the session is kept (locked, on this phone) and the page closes. Nothing you
 * type goes to the app; it goes to Google.
 */
class SignInActivity : ComponentActivity() {
    private val loading = mutableStateOf(true)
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
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        web.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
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
                    AndroidView({ web }, Modifier.fillMaxSize())
                }
            }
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
