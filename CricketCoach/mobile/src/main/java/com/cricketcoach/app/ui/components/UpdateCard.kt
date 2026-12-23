package com.cricketcoach.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.data.WatchUp
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.update.UpdateState
import com.cricketcoach.update.UpdateState.Step

/** a new version: what's in it, and the one button that moves it along */
@Composable
fun UpdateCard(s: UpdateState, onGo: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPal.current; val i = s.info ?: return
    Panel(modifier) {
        Text(when (s.step) { Step.DOWNLOADING -> "Getting version ${i.name}"; Step.INSTALLING -> "Installing version ${i.name}"; else -> "Version ${i.name} is ready" }, style = Type.strong(19), color = p.tx)
        when (s.step) {
            Step.ALLOW -> Text("Android needs your OK once. On the next screen, switch on Cricket Coach, then come back here.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp))
            Step.CONFIRM -> Text("Tap Update when Android asks. The app closes when it's done, so open it again.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp))
            Step.INSTALLING -> Text("The app closes when it's done, so open it again. Your data stays.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp))
            else -> i.notes.split("|").filter { it.isNotBlank() }.forEach { Text(it.trim(), style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp)) }
        }
        if (s.problem != null) Text(s.problem!!, style = Type.strong(15), color = p.late, modifier = Modifier.padding(top = 8.dp))
        if (s.step == Step.DOWNLOADING) {
            Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.tr).semantics { progressBarRangeInfo = ProgressBarRangeInfo(s.percent / 100f, 0f..1f) }) { Box(Modifier.fillMaxWidth(s.percent / 100f).fillMaxHeight().background(p.act)) }
            Row(Modifier.padding(top = 10.dp)) { Text("${s.percent}% of ${mb(i.size)}", style = Type.text(15), color = p.mu2, modifier = Modifier.weight(1f).padding(top = 12.dp)); Btn("Stop", bg = p.sf2, fg = p.tx, onClick = onStop) }
        } else if (s.step != Step.INSTALLING) Btn(when (s.step) { Step.ALLOW -> "Continue"; Step.CONFIRM -> "Show it again"; else -> "Update, ${mb(i.size)}" }, Modifier.padding(top = 14.dp).fillMaxWidth(), onClick = onGo)
    }
}
/** the watch's update, run from here */
@Composable
fun WatchCard(w: WatchUp, new: String?, direct: Boolean, onGo: (Boolean) -> Unit, onStop: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPal.current; val v = w.info?.name ?: new ?: ""
    Panel(modifier) {
        val (head, sub) = when (w.step) {
            WatchUp.Step.NONE -> "Watch: version $v is ready" to if (direct) "Your phone gets it and sends it to the watch." else "This one time, update on the watch itself. After that your phone can do it."
            WatchUp.Step.GETTING -> "Getting it for your watch" to null
            WatchUp.Step.ASKING -> "Asking your watch" to null
            WatchUp.Step.ALLOW -> "Your watch needs your OK, just once" to "Tap the notification on the watch, switch on Cricket Coach, then go back. The rest happens by itself."
            WatchUp.Step.SENDING -> "Sending to your watch" to "Keep them close together."
            WatchUp.Step.INSTALLING -> "Installing on your watch" to "Nearly there."
            WatchUp.Step.CONFIRM -> "Your watch is asking" to "Tap the notification on the watch, then Update."
            WatchUp.Step.DONE -> "Your watch has version $v" to "All done."
        }
        Text(head, style = Type.strong(19), color = p.tx); if (sub != null) Text(sub, style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp))
        if (w.problem != null) Text(w.problem, style = Type.strong(15), color = p.late, modifier = Modifier.padding(top = 8.dp))
        if (w.step == WatchUp.Step.GETTING || w.step == WatchUp.Step.SENDING) { Bar(w.percent, "Watch update"); Text("${w.percent}%", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 8.dp)) }
        when (w.step) {
            WatchUp.Step.NONE -> Btn(if (w.problem != null) "Try again" else "Update the watch", Modifier.padding(top = 14.dp).fillMaxWidth()) { onGo(new == null) }
            WatchUp.Step.DONE -> Btn("OK", Modifier.padding(top = 14.dp).fillMaxWidth(), onClick = onDone)
            WatchUp.Step.INSTALLING -> {}
            else -> Btn("Stop", Modifier.padding(top = 14.dp).fillMaxWidth(), p.sf2, p.tx, onStop)
        }
    }
}
@Composable
private fun Bar(percent: Int, what: String) { val p = LocalPal.current
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.tr).semantics { contentDescription = what; progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f) }) { Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(p.act)) } }

private fun mb(b: Long) = "${Math.max(1, Math.round(b / 1_000_000.0))} MB"

/** the Updates part of You: both devices, always the truth about each */
@Composable
fun UpdatesSection(s: UpdateState, phone: String, watch: String?, watchNew: String?, onCheck: () -> Unit, onGo: () -> Unit, onStop: () -> Unit, w: WatchUp, direct: Boolean, onWatch: (Boolean) -> Unit, onWatchStop: () -> Unit, onWatchDone: () -> Unit) {
    val p = LocalPal.current
    Section("Updates") {
        @Composable fun row(a: String, b: String, c: String) = Row(Modifier.padding(vertical = 10.dp)) { Column(Modifier.weight(1f)) { Text(a, style = Type.strong(16), color = p.tx); Text(c, style = Type.text(14), color = p.mu) }; Text(b, style = Type.num(22), color = p.tx) }
        row("Phone", phone, if (s.offered) "Version ${s.info!!.name} is ready" else when (s.step) { Step.CHECKING -> "Looking"; Step.LATEST -> "This is the newest version"; else -> s.problem ?: "Looks for a new one when you open the app" })
        Line()
        row("Watch", watch ?: "–", if (watch == null) "Open the app on your watch once, and its version shows here" else if (watchNew != null) "Version $watchNew is ready" else if (s.step == Step.LATEST || s.offered) "This is the newest version" else "As of the last time it was in range")
        if (s.offered) UpdateCard(s, onGo, onStop, Modifier.padding(top = 8.dp))
        else Btn("Check for updates", Modifier.padding(top = 8.dp).fillMaxWidth(), p.sf, p.tx) { if (s.step != Step.CHECKING) onCheck() }
        if (watchNew != null || w.step != WatchUp.Step.NONE || w.problem != null) WatchCard(w, watchNew, direct, onWatch, onWatchStop, onWatchDone, Modifier.padding(top = 8.dp))
        else if (direct && s.step == Step.LATEST) Btn("Send to the watch again", Modifier.padding(top = 8.dp).fillMaxWidth(), p.sf, p.tx) { onWatch(true) } // a repair, if the watch misbehaves
    }
}
