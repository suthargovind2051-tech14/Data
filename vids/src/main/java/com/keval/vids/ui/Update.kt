package com.keval.vids.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.keval.music.core.vids.AppUpdate
import com.keval.vids.VidsApp
import com.keval.vids.data.UpdatePhase
import com.keval.vids.data.UpdateState
import com.keval.vids.data.Updater
import java.util.Locale

/** The activity a screen is in. */
fun Context.activity(): Activity? = generateSequence(this) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }

/** What the update page says and offers, the same for touch and TV. */
class UpdateWords(val title: String, val line: String, val button: String?, val second: String? = null)

/** "24 Dec 2026", from "2026-12-24". */
private fun day(date: String): String = runCatching {
    java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
}.getOrDefault(date)

fun updateWords(s: UpdateState, versionName: String, mayInstall: Boolean): UpdateWords {
    val u = s.update
    val size = u?.let { Updater.megabytes(it.size) }.orEmpty()
    return when (s.phase) {
        UpdatePhase.IDLE -> UpdateWords("$APP_NAME $versionName", s.message ?: "See if there's a newer version.", if (s.message != null) "Try again" else "Check for updates")
        UpdatePhase.CHECKING -> UpdateWords("$APP_NAME $versionName", "Checking for updates...", null)
        UpdatePhase.LATEST -> UpdateWords("$APP_NAME $versionName", s.message ?: "You have the newest version.", "Check again")
        UpdatePhase.AVAILABLE -> UpdateWords("$APP_NAME ${u?.versionName}", listOf("A new version is ready", u?.date?.takeIf { it.isNotBlank() }?.let { "from ${day(it)}" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" ") + ". You have $versionName.", "Download ($size)")
        UpdatePhase.DOWNLOADING -> UpdateWords("$APP_NAME ${u?.versionName}", "Downloading ${Updater.megabytes(s.doneBytes)} of $size. You can keep watching meanwhile.", null, "Stop")
        UpdatePhase.FAILED -> UpdateWords("$APP_NAME ${u?.versionName}", s.message ?: "The download stopped.", "Try again")
        UpdatePhase.READY -> when {
            s.message != null -> UpdateWords("$APP_NAME ${u?.versionName}", s.message, "Install")
            !mayInstall -> UpdateWords(
                "One switch first",
                "Android asks you to let $APP_NAME install updates. Turn on \"Install unknown apps\" (some screens say \"Unknown sources\") for $APP_NAME, then come back here. You do this once.",
                "Open settings",
            )
            else -> UpdateWords("$APP_NAME ${u?.versionName}", "Downloaded and checked. Android will ask you to confirm, and $APP_NAME closes while it installs.", "Install")
        }
    }
}

/** What the button under [updateWords] does. */
fun updateAct(updater: Updater, s: UpdateState, mayInstall: Boolean, from: Activity?) {
    when (s.phase) {
        UpdatePhase.IDLE, UpdatePhase.LATEST -> updater.check(byHand = true)
        // A failed download carries on where it stopped.
        UpdatePhase.AVAILABLE, UpdatePhase.FAILED -> updater.download()
        UpdatePhase.READY -> if (from != null) {
            // Never while something plays: the installer closes the app.
            VidsApp.app.player.exo.pause()
            if (mayInstall) updater.install(from) else updater.openPermission(from)
        }
        UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING -> Unit
    }
}

/** True once the person has let the app open Android's installer; looks again when they come back from Settings. */
@Composable
fun rememberMayInstall(): Boolean {
    val updater = VidsApp.app.updater
    var may by remember { mutableStateOf(updater.mayInstall()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { may = updater.mayInstall() }
    return may
}

/** The line under "App update" in Settings. */
fun updateSetting(s: UpdateState, versionName: String): String = when (s.phase) {
    UpdatePhase.AVAILABLE, UpdatePhase.FAILED -> "Version ${s.update?.versionName} is ready to download"
    UpdatePhase.DOWNLOADING -> "Downloading, ${(s.progress * 100).toInt()}%"
    UpdatePhase.READY -> "Version ${s.update?.versionName} is ready to install"
    UpdatePhase.LATEST -> "Version $versionName, the newest"
    else -> "Version $versionName"
}

@Composable
private fun Notes(u: AppUpdate?, title: String) {
    if (u == null || u.notes.isEmpty()) return
    Text(title, style = Type.cardTitle, color = V.ink, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
    u.notes.forEach { n ->
        Row(Modifier.padding(vertical = 4.dp)) {
            Box(Modifier.padding(top = 8.dp, end = 12.dp).size(5.dp).clip(RoundedCornerShape(3.dp)).background(V.ink2))
            Text(n, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
        }
    }
}

@Composable
private fun Solid(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = V.on, contentColor = V.onInk), modifier = Modifier.height(48.dp)) { Text(text, style = Type.button.copy(fontSize = 15.sp)) }
}

/** Settings > App update on a phone, tablet or rear seat screen. */
@Composable
fun UpdateScreen(nav: Nav) {
    val updater = VidsApp.app.updater
    val s by updater.state.collectAsState()
    val may = rememberMayInstall()
    val from = LocalContext.current.activity()
    LaunchedEffect(Unit) { updater.seen(); if (s.phase == UpdatePhase.IDLE) updater.check(byHand = true) }
    val w = updateWords(s, updater.versionName, may)
    Column(Modifier.fillMaxSize()) {
        TopBar("App update", onBack = { nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).widthIn(max = 640.dp).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VidsMark(60.dp)
                Text(w.title, style = Type.header, color = V.ink, modifier = Modifier.padding(start = 16.dp))
            }
            Text(w.line, style = Type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = V.ink2, modifier = Modifier.padding(top = 16.dp))
            if (s.phase == UpdatePhase.CHECKING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 18.dp), color = V.link, trackColor = V.chip)
            if (s.phase == UpdatePhase.DOWNLOADING || s.phase == UpdatePhase.FAILED && s.doneBytes > 0) {
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(top = 18.dp).height(6.dp), color = V.link, trackColor = V.chip)
            }
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                w.button?.let { b -> Solid(b) { updateAct(updater, s, may, from) } }
                w.second?.let { b -> OutlinePill(b) { updater.cancel() } }
            }
            Notes(s.update, if (s.phase == UpdatePhase.LATEST) "In this version" else "What's new")
            Spacer(Modifier.height(30.dp))
        }
    }
}

/** Tells about a new version when the app opens; nothing is downloaded or installed until the person taps. */
@Composable
fun UpdateSheet(nav: Nav) {
    val updater = VidsApp.app.updater
    val s by updater.state.collectAsState()
    val u = s.update ?: return
    val ready = s.phase == UpdatePhase.READY
    ModalBottomSheet(onDismissRequest = { updater.later() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VidsMark(48.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text("$APP_NAME ${u.versionName}", style = Type.header, color = V.ink)
                    Text(if (ready) "Ready to install" else "A new version, ${Updater.megabytes(u.size)}", style = Type.body, color = V.ink2)
                }
            }
            Notes(u, "What's new")
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { updater.later() }) { Text("Later", style = Type.button.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = V.ink) }
                Spacer(Modifier.weight(1f))
                Solid(if (ready) "Install" else "Update") {
                    if (!ready) updater.download()
                    updater.seen()
                    nav.push(Page.Update)
                }
                Spacer(Modifier.width(2.dp))
            }
        }
    }
}

/** "Using a remote?" on the touch layout, "Using touch?" on the TV one. Asked once. */
@Composable
fun LayoutQuestion(tv: Boolean, onAnswer: (Boolean) -> Unit) {
    val title = if (tv) "Using a touch screen?" else "Using a remote?"
    val text = if (tv) "The touch view is made for fingers. You can change this in Settings, under Screen layout." else "The TV view is made for a remote and a big screen. You can change this in Settings, under Screen layout."
    val yes = if (tv) "Switch to touch view" else "Switch to TV view"
    TvScale(clear = true) { TvAsk(title, text, listOf(yes to { onAnswer(true) }, "Keep this view" to { onAnswer(false) }), onBack = { onAnswer(false) }) }
}
