package com.keval.vids.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.keval.music.core.vids.RefusedException
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp

/**
 * YouTube's own player, for when YouTube gives Duet no videos. It's YouTube's page as other apps
 * and websites show it, without the owner's sign-in, and nothing is laid over it or taken out of it.
 */
object Official {
    /** This is what went wrong: YouTube refused the connection. */
    fun fits(problem: String?): Boolean = problem != null && RefusedException.WORDS in problem

    fun page(id: String) = "https://www.youtube-nocookie.com/embed/${Uri.encode(id)}?autoplay=1&playsinline=1&rel=0"
    /** YouTube wants to know which app shows its player. */
    val from = mapOf("Referer" to "https://com.keval.vids")
    private val HOSTS = setOf("www.youtube-nocookie.com", "www.youtube.com", "youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")
    fun stays(u: Uri) = u.scheme == "https" && u.host == "www.youtube-nocookie.com" && u.path.orEmpty().startsWith("/embed/")
    fun known(u: Uri) = u.scheme == "https" && u.host in HOSTS

    /** Opens it in YouTube's app, or its music app; else in the browser. Never in Duet itself, which opens such links too. */
    fun open(c: Context, id: String, song: Boolean) {
        val at = Uri.parse(if (song) "https://music.youtube.com/watch?v=$id" else "https://www.youtube.com/watch?v=$id")
        for (i in ways(at, song)) try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
        android.widget.Toast.makeText(c, "YouTube isn't on this device.", android.widget.Toast.LENGTH_LONG).show()
    }
    internal fun ways(at: Uri, song: Boolean): List<Intent> =
        (if (song) listOf("com.google.android.apps.youtube.music") else listOf("com.google.android.youtube", "com.google.android.youtube.tv")).map { Intent(Intent.ACTION_VIEW, at).setPackage(it) } +
            // The browser by its own name, so this link doesn't come straight back here.
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(at)
}

/** Plays [id] in YouTube's own player; it stops when this leaves the screen. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfficialPlayer(id: String, modifier: Modifier) = key(id) {
    val page = remember { arrayOfNulls<WebView>(1) }
    // Not behind other apps: YouTube's player is only for watching.
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) { page[0]?.onResume(); onStopOrDispose { page[0]?.onPause() } }
    AndroidView(
        modifier = modifier.background(androidx.compose.ui.graphics.Color.Black),
        factory = { c ->
            WebView(c).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.apply { javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false; allowFileAccess = false; allowContentAccess = false; setSupportMultipleWindows(false) }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (Official.stays(request.url)) return false
                        // "Watch on YouTube" goes to YouTube's app; nothing else leads anywhere.
                        if (request.isForMainFrame && request.hasGesture() && Official.known(request.url)) Official.open(c, id, song = false)
                        return true
                    }
                }
                loadUrl(Official.page(id), Official.from)
                page[0] = this
            }
        },
        onRelease = { page[0] = null; it.stopLoading(); it.loadUrl("about:blank"); it.destroy() },
    )
}

/** Under the picture while YouTube's own player stands in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfficialRow(v: Video, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(V.chip).padding(14.dp)) {
        Text("Playing in YouTube's own player", style = Type.cardTitle, color = V.ink)
        Text("YouTube is refusing this connection for now. It may show ads, and it stops when you leave this page.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinePill("Open in YouTube") { Official.open(c, v.id, song = false) }
            OutlinePill("Try again in Duet") { VidsApp.app.player.retry() }
        }
    }
}

/** A song YouTube refused, in YouTube's own player over the page. */
@Composable
fun OfficialSong(v: Video, onDismiss: () -> Unit) = Dialog(onDismissRequest = onDismiss) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(V.bg)) {
        OfficialPlayer(v.id, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Column(Modifier.padding(16.dp)) {
            Text(v.title, style = Type.cardTitle, color = V.ink, maxLines = 2)
            Text("YouTube's own player. It stops when you close this.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
            OutlinePill("Close", onClick = onDismiss)
        }
    }
}
