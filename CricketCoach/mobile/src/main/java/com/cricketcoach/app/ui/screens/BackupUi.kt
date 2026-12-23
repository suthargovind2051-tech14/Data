package com.cricketcoach.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.backup.*
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

private fun moment(ms: Long) = dayName(ms) + SimpleDateFormat(", HH:mm", Locale.getDefault()).format(Date(ms))

@Composable
private fun Password(v: String, label: String, wrong: Boolean = false, onSet: (String) -> Unit) { val p = LocalPal.current
    OutlinedTextField(v, onSet, label = { Text(label) }, singleLine = true, isError = wrong, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = p.tx, unfocusedTextColor = p.tx, focusedBorderColor = p.act, unfocusedBorderColor = p.tr, focusedLabelColor = p.mu2, unfocusedLabelColor = p.mu, cursorColor = p.tx, errorTextColor = p.tx, errorBorderColor = p.late, errorLabelColor = p.late, errorCursorColor = p.tx)) }

/** everything about backup on the You page */
@Composable
fun BackupSection(now: Long = System.currentTimeMillis()) {
    val p = LocalPal.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val s by remember { Backup.state(ctx) }.collectAsState(null); var setup by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var off by remember { mutableStateOf(false) }; val st = s ?: return
    Section("Backup", if (st.on) null else "Every session safe in your Google Drive, saved by itself") {
        if (st.on && !setup) {
            Text(when { busy -> "Saving…"; st.error != null -> "The last backup didn't work"; else -> "Saved ${moment(st.doneMs).replaceFirstChar { it.lowercase() }}" }, style = Type.wide(20), color = if (st.stale(now) && !busy) p.late else p.tx)
            Text(st.error?.plus(".") ?: (st.name + if (st.onPhone) ", in Downloads on this phone. Copy it somewhere safe now and then." else ". It saves by itself after every change; the Drive app uploads it."), style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Back up now", Modifier.weight(1f)) { if (!busy) { busy = true; scope.launch { try { Backup.now(ctx) } catch (e: Exception) { Backup.failed(ctx, e.message ?: "The backup couldn't be saved") }; busy = false } } }
                Btn("Change place", Modifier.weight(1f), p.sf, p.tx) { setup = true } }
            Row(Modifier.padding(top = 8.dp)) { Btn(if (off) "Turn off for sure? The last file stays." else "Turn off automatic backup", Modifier.weight(1f), p.sf, p.late) { if (!off) off = true else scope.launch { Backup.turnOff(ctx); off = false } } }
        } else if (setup) BackupSetup { setup = false }
        else { Text("Sessions, balls, runs, your settings and what the watch has learned. Locked with your own password, so not even Google can read it.", style = Type.text(15), color = p.mu2); Btn("Set up backup", Modifier.padding(top = 12.dp).fillMaxWidth()) { setup = true } }
        if (!setup) RestorePanel(Modifier.padding(top = 8.dp))
    }
}

/** password twice, then where the file goes */
@Composable
private fun BackupSetup(onDone: () -> Unit) {
    val p = LocalPal.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun save(u: Uri, phone: Boolean) { busy = true; error = null; scope.launch { try { Backup.turnOn(ctx, u, a, phone); onDone() } catch (e: Exception) { error = "It couldn't be saved there. ${e.message ?: e.javaClass.simpleName}." }; busy = false } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> if (u != null) save(u, false) }
    fun check(): Boolean { error = if (a.length < BackupCodec.MIN_PASSWORD) "Use at least ${BackupCodec.MIN_PASSWORD} characters." else if (a != b) "The two passwords aren't the same." else null; return error == null && !busy }
    Text("Choose a password", style = Type.wide(20), color = p.tx); Text("You need it to restore on a new phone. It can't be recovered, not by me and not by Google, so write it down.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 2.dp))
    Password(a, "Backup password") { a = it; error = null }; Password(b, "Type it again", b.isNotEmpty() && !a.startsWith(b)) { b = it; error = null }
    error?.let { Text(it, style = Type.strong(14), color = p.late, modifier = Modifier.padding(top = 8.dp)) }
    Btn(if (busy) "Saving…" else "Choose where to save (Google Drive)", Modifier.padding(top = 12.dp).fillMaxWidth()) { if (check()) try { pick.launch(Backup.FILE) } catch (e: Exception) { error = "This phone's file picker didn't open. Save on this phone instead." } }
    Text("In the picker, tap the menu (☰), choose Drive, open a folder and tap Save.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 6.dp))
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("Cancel", Modifier.weight(1f), p.sf, p.tx, onDone); Btn("Save on this phone", Modifier.weight(1.5f), p.sf, p.tx) { if (check()) try { save(Backup.fileOnPhone(ctx), true) } catch (e: Exception) { error = e.message } } }
    Text("Clips and raw sensor recordings aren't in the backup, to keep it small.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 8.dp))
}

/** also on the first screen of a new phone */
@Composable
fun RestorePanel(modifier: Modifier = Modifier, label: String = "Restore from a backup") {
    val p = LocalPal.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var file by remember { mutableStateOf<Uri?>(null) }; var pw by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var say by remember { mutableStateOf<String?>(null) }; var bad by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { file = u; pw = ""; say = null } }
    Column(modifier) {
        if (file == null) Btn(label, Modifier.fillMaxWidth(), p.sf, p.tx) { say = null; try { pick.launch(arrayOf("*/*")) } catch (e: Exception) { bad = true; say = "This phone's file picker didn't open." } }
        else { Text("Backup password", style = Type.wide(20), color = p.tx); Password(pw, "The password you chose") { pw = it; say = null }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("Cancel", Modifier.weight(1f), p.sf, p.tx) { file = null; say = null }
                Btn(if (busy) "Restoring…" else "Restore", Modifier.weight(1.5f)) { if (!busy && pw.isNotEmpty()) { busy = true; scope.launch { try { val r = Backup.restore(ctx, withContext(Dispatchers.IO) { Backup.read(ctx, file!!) }, pw); bad = false; file = null
                    say = if (r.balls + r.sessions + r.runs == 0) "Everything in that backup is already here." else "Restored ${r.sessions} sessions and ${r.balls} balls from ${moment(r.savedMs).replaceFirstChar { it.lowercase() }}." } catch (e: Exception) { bad = true; say = (e.message ?: "It couldn't be restored") + "." }; busy = false } } } } }
        say?.let { Text(it, style = Type.strong(14), color = if (bad) p.late else p.tx, modifier = Modifier.padding(top = 8.dp)) }
    }
}

/** ball video: one switch, and how much room it may take */
@Composable
fun VideoSection(on: Boolean, limitMb: Int, onSwitch: (Boolean) -> Unit, onLimit: (Int) -> Unit) {
    val p = LocalPal.current; val ctx = LocalContext.current; val changed by com.cricketcoach.app.video.Film.changes.collectAsState(); var note by remember { mutableStateOf<String?>(null) }; var sure by remember { mutableStateOf(false) }
    val store = remember { com.cricketcoach.app.video.ClipStore.of(ctx) }; val used = remember(changed, on, limitMb) { store.bytes() }; val n = remember(changed, on, limitMb) { store.all().size }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { note = null; onSwitch(true) } else note = "The camera isn't allowed, so this stays off. You can allow it in the phone's settings for this app." }
    fun size(b: Long) = com.cricketcoach.app.video.ClipStore.size(b)
    Section("Ball video") {
        Flip("Film every ball", "This phone on a stand films you, and each ball becomes a short slow-motion clip. Off means the camera is never used.", on) { v -> sure = false; if (!v) onSwitch(false) else if (ctx.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) onSwitch(true) else ask.launch(android.Manifest.permission.CAMERA) }
        note?.let { Text(it, style = Type.strong(14), color = p.late, modifier = Modifier.padding(top = 8.dp)) }
        if (on) { Text("Most room clips may take", style = Type.strong(16), color = p.tx, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)); Choice(com.cricketcoach.app.video.ClipStore.LIMITS.map { size(it * 1_000_000L) }, com.cricketcoach.app.video.ClipStore.LIMITS.indexOf(limitMb).coerceAtLeast(0)) { onLimit(com.cricketcoach.app.video.ClipStore.LIMITS[it]) }
            Text((if (n == 0) "No clips yet." else "$n ${if (n == 1) "clip" else "clips"}, ${size(used)} used.") + " When it's full the oldest go first. Clips are deleted after ${com.cricketcoach.app.video.ClipStore.DAYS} days unless you tap Keep.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 8.dp)) }
        else if (n > 0) Text("Off. $n ${if (n == 1) "clip is" else "clips are"} still on this phone, ${size(used)}.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 8.dp))
        if (n > 0) Btn(if (sure) "Delete all $n for good?" else "Delete all clips", Modifier.padding(top = 10.dp).fillMaxWidth(), p.sf, p.late) { if (!sure) sure = true else { store.clear(); sure = false; com.cricketcoach.app.video.Film.changes.value++ } }
    }
}
