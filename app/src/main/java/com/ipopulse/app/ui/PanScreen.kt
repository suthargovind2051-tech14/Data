package com.ipopulse.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.DriveSync
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.PanCard
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Prefs
import com.ipopulse.app.data.Repo
import com.ipopulse.app.work.Notifier
import com.ipopulse.app.work.SyncWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PanScreen() {
    val pans by PanStore.pans.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf<PanCard?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Band {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)) {
                    Text("Account", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${pans.size} PAN card${if (pans.size == 1) "" else "s"} saved on this phone",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Palette.bandMuted,
                    )
                }
            }
        }
        item { Pad { DrivePanel() } }
        item {
            Pad {
                Panel {
                    SectionTitle("PAN cards")
                    Text(
                        "Stored encrypted on this phone, and in your Drive backup if you turn it on.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.muted(),
                    )
                    Spacer(Modifier.height(6.dp))
                    pans.forEachIndexed { i, p ->
                        val show = p.id in revealed
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (show) p.pan else PanStore.mask(p.pan),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = Palette.muted(),
                                )
                            }
                            TextButton(onClick = { revealed = if (show) revealed - p.id else revealed + p.id }) {
                                Text(if (show) "Hide" else "Show")
                            }
                            IconButton(onClick = { confirmDelete = p }) {
                                Icon(Icons.Filled.Delete, "Remove ${p.name}", tint = Palette.muted())
                            }
                        }
                        if (i < pans.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                        Text(if (pans.isEmpty()) "Add your first PAN card" else "Add another PAN card")
                    }
                }
            }
        }
        item { Pad { AlertsPanel() } }
        item { Pad { UpdatesPanel() } }
        item { Pad { AppearancePanel() } }
        item {
            Text(
                "IPO list, GMP, subscription, dates and financials come from ipowatch.in; past listings from ipomarket.in. " +
                    "GMP is unofficial and can change quickly. Allotment results come from the official registrar or " +
                    "BSE/NSE pages. This app is not investment advice.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.muted(),
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }

    if (showAdd) AddPanDialog(onDismiss = { showAdd = false }, onSaved = { showAdd = false })
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove ${p.name}?") },
            text = { Text("This PAN card will be removed from the app and from your Drive backup.") },
            confirmButton = { TextButton(onClick = { PanStore.remove(p.id); confirmDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun Pad(content: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp)) { content() }
}

@Composable
private fun DrivePanel() {
    val st by DriveSync.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            message = if (DriveSync.connectNew(uri)) "Backup is on. Changes save to your Drive automatically." else null
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            DriveSync.restoreFrom(uri).onSuccess { b ->
                message = "Restored ${b.pans.size} PAN card${if (b.pans.size == 1) "" else "s"} and ${b.applied.size} applied IPOs."
            }
        }
    }

    Panel {
        SectionTitle("Google Drive backup")
        if (!st.connected) {
            Text(
                "Keep your PAN cards, applied IPOs, allotment results and settings in your Google Drive, " +
                    "so they come back on a new phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "On the next screen, open the menu and choose Drive, pick your Google account, then tap Save.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.muted(),
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { create.launch(DriveSync.FILE_NAME) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Back up to Google Drive") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Restore from Google Drive") }
        } else {
            val where = if (st.isGoogleDrive) "Google Drive" else "the selected storage"
            Text("Saving to $where", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "${st.fileName ?: DriveSync.FILE_NAME}, ${if (st.busy) "saving now" else "last saved ${remember(st.lastSaved, tick) { Fmt.ago(st.lastSaved) }}"}",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.muted(),
            )
            if (!st.isGoogleDrive) {
                Text(
                    "This file isn't in Google Drive. Disconnect and choose Drive to back up to your Google account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.today(),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { scope.launch { if (DriveSync.save()) message = "Saved to Drive." } },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    enabled = !st.busy,
                ) { Text("Save now") }
                OutlinedButton(
                    onClick = { DriveSync.disconnect(); message = "Backup turned off. Your Drive file was kept." },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Turn off") }
            }
        }
        val note = st.error ?: message
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = if (st.error != null) Palette.loss() else Palette.gain(),
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun AddPanDialog(onDismiss: () -> Unit, onSaved: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var pan by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add PAN card") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    label = { Text("Whose card (e.g. Me, Mom)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    value = pan,
                    onValueChange = { pan = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(10); error = null },
                    label = { Text("PAN number") },
                    placeholder = { Text("ABCDE1234F") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !PanStore.panRegex.matches(pan) -> error = "Enter 10 characters like ABCDE1234F"
                    PanStore.pans.value.any { it.pan == pan } -> error = "This PAN is already saved"
                    PanStore.add(name, pan) -> onSaved()
                    else -> error = "Couldn't save this PAN"
                }
            }) { Text("Save PAN") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AlertsPanel() {
    val ctx = LocalContext.current
    var main by remember { mutableStateOf(Prefs.alertMainboard) }
    var sme by remember { mutableStateOf(Prefs.alertSme) }
    var events by remember { mutableStateOf(Prefs.alertEvents) }
    Panel {
        SectionTitle("Alerts")
        SwitchRow("Mainboard IPOs", "Allotment, opening, last day and listing", main) { main = it; Prefs.alertMainboard = it }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("SME IPOs", "There are many each week", sme) { sme = it; Prefs.alertSme = it }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Opening, last day and listing", "Turn off to get allotment alerts only", events) { events = it; Prefs.alertEvents = it }
        Text(
            "IPOs you mark as applied always alert, with a reminder the next day until every PAN is checked.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.muted(),
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { Notifier.test(ctx) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text("Send a test alert")
        }
    }
}

@Composable
private fun UpdatesPanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var interval by remember { mutableLongStateOf(Prefs.intervalMin) }
    Panel {
        SectionTitle("Auto-update")
        Text("Refresh in the background every", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30L to "30 min", 60L to "1 hr", 180L to "3 hr", 360L to "6 hr").forEach { (m, l) ->
                Choice(l, interval == m) { interval = m; Prefs.intervalMin = m; SyncWorker.schedule(ctx, m) }
            }
        }
        Text(
            "While the app is open it refreshes every 5 minutes.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.muted(),
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { scope.launch { Repo.refresh(force = true) } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Text("Refresh now")
            }
            OutlinedButton(
                onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Battery settings") }
        }
        Text(
            "On Xiaomi, Oppo, Vivo, Realme and Samsung phones, set IPO Pulse to Unrestricted battery so alerts arrive on time.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.muted(),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun AppearancePanel() {
    val mode by Prefs.theme.collectAsState()
    Panel {
        SectionTitle("Appearance")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("light" to "Light", "dark" to "Dark", "system" to "Phone setting").forEach { (k, l) ->
                Choice(l, mode == k) { Prefs.themeMode = k }
            }
        }
        Spacer(Modifier.width(1.dp))
    }
}
