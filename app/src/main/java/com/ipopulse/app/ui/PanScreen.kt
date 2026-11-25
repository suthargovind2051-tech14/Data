package com.ipopulse.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.PanCard
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Prefs
import com.ipopulse.app.data.Repo
import com.ipopulse.app.work.Notifier
import com.ipopulse.app.work.SyncWorker
import kotlinx.coroutines.launch

@Composable
fun PanScreen() {
    val pans by PanStore.pans.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf<PanCard?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text("PAN cards", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, Modifier.padding(end = 6.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Encrypted and stored only on this phone. Never uploaded anywhere.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(pans, key = { it.id }) { p ->
            val show = p.id in revealed
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.name, 40)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (show) p.pan else PanStore.mask(p.pan),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { revealed = if (show) revealed - p.id else revealed + p.id }) {
                        Text(if (show) "Hide" else "Show")
                    }
                    IconButton(onClick = { confirmDelete = p }) { Icon(Icons.Filled.Delete, "Remove") }
                }
            }
        }
        item {
            Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(8.dp))
                Text(if (pans.isEmpty()) "Add your first PAN card" else "Add another PAN card")
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
        item { SettingsSection() }
    }

    if (showAdd) {
        AddPanDialog(onDismiss = { showAdd = false }, onSaved = { showAdd = false })
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove ${p.name}?") },
            text = { Text("This PAN card will be deleted from the app.") },
            confirmButton = { TextButton(onClick = { PanStore.remove(p.id); confirmDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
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
                    label = { Text("Name (e.g. Me, Mom, Dad)") },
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
                    !PanStore.panRegex.matches(pan) -> error = "PAN should look like ABCDE1234F"
                    PanStore.pans.value.any { it.pan == pan } -> error = "This PAN is already saved"
                    PanStore.add(name, pan) -> onSaved()
                    else -> error = "Couldn't save this PAN"
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var main by remember { mutableStateOf(Prefs.alertMainboard) }
    var sme by remember { mutableStateOf(Prefs.alertSme) }
    var events by remember { mutableStateOf(Prefs.alertEvents) }
    var interval by remember { mutableLongStateOf(Prefs.intervalMin) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionCard("Alerts") {
            SwitchRow("Mainboard IPOs", "Allotment and IPO alerts for every mainboard issue", main) {
                main = it; Prefs.alertMainboard = it
            }
            SwitchRow("SME IPOs", "Also alert for SME issues (there are many)", sme) {
                sme = it; Prefs.alertSme = it
            }
            SwitchRow("Open / last day / listing", "Turn off to get allotment alerts only", events) {
                events = it; Prefs.alertEvents = it
            }
            Text(
                "IPOs you mark as \"Applied\" always alert, plus a reminder next day until every PAN is checked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { Notifier.test(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("Send a test alert") }
        }
        SectionCard("Auto-update") {
            Text("Check for new data in the background every", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30L to "30 min", 60L to "1 hr", 180L to "3 hr", 360L to "6 hr").forEach { (m, l) ->
                    FilterChip(
                        selected = interval == m,
                        onClick = { interval = m; Prefs.intervalMin = m; SyncWorker.schedule(ctx, m) },
                        label = { Text(l) },
                    )
                }
            }
            Text(
                "While the app is open it refreshes every 5 minutes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { scope.launch { Repo.refresh(force = true) } }, modifier = Modifier.weight(1f)) {
                    Text("Refresh now")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            ctx.startActivity(
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Battery settings") }
            }
            Text(
                "Some phones (Xiaomi, Oppo, Vivo, Realme, Samsung) stop background apps. Set IPO Pulse to \"Unrestricted\" battery for on-time alerts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        SectionCard("About the data") {
            Text(
                "IPO list, GMP, subscription, dates, financials and valuation are read from ipowatch.in. " +
                    "GMP is an unofficial grey-market indicator and can change quickly — it is not a promise of listing price. " +
                    "Allotment results come from the official registrar or BSE/NSE pages. This app is not investment advice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
