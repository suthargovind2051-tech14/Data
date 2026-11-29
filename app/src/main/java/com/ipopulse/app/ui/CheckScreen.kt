package com.ipopulse.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ipopulse.app.data.AllotStatus
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Registrars
import com.ipopulse.app.data.Repo
import kotlinx.coroutines.delay
import org.json.JSONArray

/** JavaScript helpers injected into registrar pages. */
private object Js {
    const val TEXT = "(function(){try{return document.body?document.body.innerText.slice(0,8000):''}catch(e){return ''}})()"

    // Picks the "PAN" search mode if the page has one, then types the PAN into PAN-looking inputs.
    private val FILL = """
        (function(p, ipo){
          try {
            // Pick this IPO in the registrar's company list.
            var norm = function(x){ return (x||'').toLowerCase().replace(/\b(limited|ltd|ipo|private|pvt|sme)\b/g,'').replace(/[^a-z0-9]/g,''); };
            var want = norm(ipo);
            var words = (ipo||'').toLowerCase().split(/[^a-z0-9]+/).filter(function(w){return w.length>1;}).slice(0,2).join('');
            document.querySelectorAll('select').forEach(function(s){
              if (s.options.length < 3 || !want) return;
              var best = -1;
              for (var i=0;i<s.options.length;i++){
                var o = norm(s.options[i].text);
                if (!o) continue;
                if (o === want || o.indexOf(want) === 0 || want.indexOf(o) === 0) { best = i; break; }
                if (best < 0 && words.length >= 6 && o.indexOf(words) === 0) best = i;
              }
              if (best >= 0 && s.selectedIndex !== best) { s.selectedIndex = best; s.dispatchEvent(new Event('change', {bubbles:true})); }
            });
            document.querySelectorAll('input[type=radio]').forEach(function(r){
              var lbl = (r.labels && r.labels[0]) ? r.labels[0].innerText : '';
              var t = ((r.value||'')+' '+(r.id||'')+' '+lbl).toLowerCase();
              if (/\bpan\b/.test(t) && !r.checked) { r.click(); }
            });
            document.querySelectorAll('select').forEach(function(s){
              if (s.options.length > 8) return;
              for (var i=0;i<s.options.length;i++){
                var o = s.options[i];
                var t = ((o.text||'')+' '+(o.value||'')).toLowerCase().trim();
                if ((/^pan\b/.test(t) || t.indexOf('pan no')>=0 || t.indexOf('pan number')>=0) && s.selectedIndex !== i) {
                  s.selectedIndex = i;
                  s.dispatchEvent(new Event('change', {bubbles:true}));
                }
              }
            });
            setTimeout(function(){
              var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
              document.querySelectorAll('input').forEach(function(i){
                var ty = (i.type||'text').toLowerCase();
                if (['text','search','tel',''].indexOf(ty) < 0) return;
                var t = ((i.name||'')+' '+(i.id||'')+' '+(i.placeholder||'')+' '+(i.getAttribute('aria-label')||'')+' '+(i.getAttribute('formcontrolname')||'')).toLowerCase();
                if (t.indexOf('pan') >= 0 && t.indexOf('company') < 0 && t.indexOf('captcha') < 0) {
                  setter.call(i, p);
                  i.dispatchEvent(new Event('input', {bubbles:true}));
                  i.dispatchEvent(new Event('change', {bubbles:true}));
                  i.style.outline = '2px solid #22c55e';
                }
              });
            }, 450);
          } catch(e) {}
          return 'ok';
        })('__PAN__', '__IPO__')
    """.trimIndent()

    fun fill(pan: String, ipo: String): String = FILL
        .replace("__PAN__", pan.filter { it.isLetterOrDigit() })
        .replace("__IPO__", ipo.filter { it.isLetterOrDigit() || it == ' ' || it == '&' })

    fun decode(raw: String?): String =
        if (raw == null || raw == "null") "" else runCatching { JSONArray("[$raw]").optString(0, "") }.getOrDefault("")
}

/** Reads a registrar result page and guesses the outcome (the user confirms with one tap). */
object Detector {
    private val negative = listOf(
        "not allotted", "non allotted", "non-allotted", "not alloted", "no allotment",
        "not been allotted", "allotted : 0", "allotted: 0", "allotted :0", "allotted - 0",
    )
    private val positive = Regex("""(shares|securities|qty|quantity)\s*allott?ed\s*[:\-]?\s*([1-9]\d*)""")

    fun detect(text: String): String? {
        val t = text.lowercase()
        if (negative.any { t.contains(it) }) return AllotStatus.NOT_ALLOTTED
        if (positive.containsMatchIn(t) || t.contains("congratulations")) return AllotStatus.ALLOTTED
        return null
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckScreen(ipoId: String, onBack: () -> Unit) {
    val all by Repo.views.collectAsState()
    val pans by PanStore.pans.collectAsState()
    val results by Repo.results.collectAsState()
    val v = all.firstOrNull { it.id == ipoId }
    val clipboard = LocalClipboardManager.current

    val registrar = v?.registrar
    val portals: List<Pair<String, String>> = remember(registrar) {
        buildList {
            registrar?.let { r ->
                r.urls.forEachIndexed { i, u -> add((if (r.urls.size > 1) "${r.name} (server ${i + 1})" else r.name) to u) }
            }
            addAll(Registrars.exchanges)
        }
    }
    var portal by rememberSaveable { mutableIntStateOf(0) }
    var idx by rememberSaveable {
        mutableIntStateOf(pans.indexOfFirst { results[Repo.key(ipoId, it.id)] == null }.coerceAtLeast(0))
    }
    if (idx > pans.lastIndex && pans.isNotEmpty()) idx = pans.lastIndex
    val pan = pans.getOrNull(idx)
    val panNumber = rememberUpdatedState(pan?.pan)
    val ipoName = rememberUpdatedState(v?.name ?: "")

    var web by remember { mutableStateOf<WebView?>(null) }
    var pageLoading by remember { mutableStateOf(true) }
    var detected by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var autoSaved by remember { mutableStateOf<String?>(null) }

    fun fill() {
        val p = panNumber.value ?: return
        web?.evaluateJavascript(Js.fill(p, ipoName.value), null)
    }

    fun record(status: String) {
        val p = pan ?: return
        Repo.setResult(ipoId, p.id, status)
        detected = null
        if (idx < pans.lastIndex) idx++
    }

    // Fill the PAN whenever we move to the next card, and watch the page for a result.
    LaunchedEffect(idx, web) {
        detected = null
        val w = web ?: return@LaunchedEffect
        delay(200)
        fill()
        var baseline: String? = null
        while (true) {
            delay(1500)
            w.evaluateJavascript(Js.TEXT) { raw ->
                val txt = Js.decode(raw)
                if (baseline == null) {
                    baseline = txt
                } else if (txt != baseline) {
                    val d = Detector.detect(txt)
                    val current = panNumber.value
                    if (d != null && current != null && txt.contains(current, ignoreCase = true)) {
                        // The page shows this PAN's result: save it and move on without a tap.
                        baseline = txt
                        autoSaved = "${statusLabel(d)} saved for ${pan?.name ?: current}"
                        record(d)
                    } else if (d != null) {
                        detected = d
                    }
                }
            }
        }
    }

    LaunchedEffect(portal, web) {
        val w = web ?: return@LaunchedEffect
        if (w.tag != portal) {
            w.tag = portal
            w.loadUrl(portals[portal.coerceIn(0, portals.lastIndex)].second)
        }
    }

    DisposableEffect(Unit) {
        onDispose { web?.destroy() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Check allotment", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${v?.name ?: ""} • ${portals.getOrNull(portal)?.first ?: ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Palette.muted(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = Palette.secondary(),
                    actionIconContentColor = Palette.secondary(),
                ),
                actions = {
                    IconButton(onClick = { web?.reload() }) { Icon(Icons.Outlined.Refresh, "Reload page") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Choose site") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        portals.forEachIndexed { i, (name, _) ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = { portal = i; menu = false },
                                leadingIcon = if (i == portal) {
                                    { Icon(Icons.Outlined.Check, null) }
                                } else null,
                            )
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (pan == null) {
                        Text(
                            "No PAN cards saved. Add them in the PANs tab — you can still check manually below.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { if (idx > 0) idx-- }, enabled = idx > 0) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous PAN")
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "PAN ${idx + 1} of ${pans.size} • ${pan.name}",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(pan.pan, style = MaterialTheme.typography.titleLarge.merge(Figures))
                                val s = results[Repo.key(ipoId, pan.id)]
                                Text(statusLabel(s), style = MaterialTheme.typography.labelSmall, color = statusColor(s))
                            }
                            IconButton(onClick = { if (idx < pans.lastIndex) idx++ }, enabled = idx < pans.lastIndex) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next PAN")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(onClick = { fill() }, label = { Text("Fill PAN") })
                            AssistChip(onClick = { clipboard.setText(AnnotatedString(pan.pan)) }, label = { Text("Copy PAN") })
                            AssistChip(onClick = { clipboard.setText(AnnotatedString(v?.name ?: "")) }, label = { Text("Copy IPO name") })
                        }
                        autoSaved?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.gain(), modifier = Modifier.padding(top = 8.dp))
                        }
                        val d = detected
                        if (d != null) {
                            Surface(
                                color = statusColor(d).copy(alpha = 0.15f),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            ) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Page shows: ${statusLabel(d)}",
                                        color = statusColor(d),
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { record(d) }) { Text("Save result") }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Allotted", { record(AllotStatus.ALLOTTED) }, Modifier.weight(1f))
                            SecondaryButton("Not allotted", { record(AllotStatus.NOT_ALLOTTED) }, Modifier.weight(1f))
                            SecondaryButton("Didn't apply", { record(AllotStatus.NOT_APPLIED) }, Modifier.weight(1f))
                        }
                    }
                }
            }
            if (pageLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Spacer(Modifier.height(4.dp).width(1.dp))
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                pageLoading = true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageLoading = false
                                val p = panNumber.value
                                if (p != null) view?.evaluateJavascript(Js.fill(p, ipoName.value), null)
                            }
                        }
                        tag = portal
                        loadUrl(portals[portal.coerceIn(0, portals.lastIndex)].second)
                        web = this
                    }
                },
            )
        }
    }
}
