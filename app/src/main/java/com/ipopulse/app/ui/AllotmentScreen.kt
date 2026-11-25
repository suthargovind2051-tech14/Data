package com.ipopulse.app.ui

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.AllotStatus
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.PanCard
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.Registrars
import com.ipopulse.app.data.Repo
import com.ipopulse.app.data.today
import java.time.temporal.ChronoUnit
import kotlin.math.abs

fun statusLabel(s: String?): String = when (s) {
    AllotStatus.ALLOTTED -> "Allotted 🎉"
    AllotStatus.NOT_ALLOTTED -> "Not allotted"
    AllotStatus.NOT_APPLIED -> "Didn't apply"
    else -> "Not checked"
}

@Composable
fun statusColor(s: String?): Color = when (s) {
    AllotStatus.ALLOTTED -> Palette.Up
    AllotStatus.NOT_ALLOTTED -> Palette.Down
    AllotStatus.NOT_APPLIED -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> Palette.Warn
}

@Composable
fun AllotmentScreen(onCheck: (String) -> Unit, onOpen: (String) -> Unit, onGoPans: () -> Unit) {
    val all by Repo.views.collectAsState()
    val pans by PanStore.pans.collectAsState()
    val results by Repo.results.collectAsState()
    val applied by Repo.applied.collectAsState()
    val ctx = LocalContext.current
    val t = today()

    val due = remember(all, applied) {
        all.filter { v ->
            val a = v.allotment
            v.phase == Phase.CLOSED ||
                (v.phase == Phase.LISTED && a != null && !a.isBefore(t.minusDays(7)))
        }.sortedWith(
            compareBy<IpoView>(
                { if (it.id in applied) 0 else 1 },
                { it.allotment?.let { a -> abs(ChronoUnit.DAYS.between(t, a)) } ?: 99L },
            )
        )
    }
    val open = remember(all) { all.filter { it.phase == Phase.OPEN }.sortedBy { it.name } }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text("Allotment", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Tap Check: the app opens the official registrar page and fills each saved PAN for you. " +
                        "Registrars require a captcha, so you just pick the IPO, type the captcha and submit — " +
                        "the app reads the result and saves it per PAN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pans.isEmpty()) {
            item {
                SectionCard("No PAN cards saved") {
                    Text("Add your PAN cards once and every allotment check uses all of them.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onGoPans) { Text("Add PAN cards") }
                }
            }
        }
        if (due.isEmpty()) {
            item {
                Text(
                    "No allotments due right now. IPOs move here after they close.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else {
            item { SectionTitle("Allotment due / out") }
            items(due, key = { "due-" + it.id }) { v ->
                AllotIpoCard(v, pans, results, v.id in applied, onCheck = { onCheck(v.id) }, onOpen = { onOpen(v.id) })
            }
        }
        if (open.isNotEmpty()) {
            item { SectionTitle("Open now — mark the ones you applied for") }
            items(open, key = { "open-" + it.id }) { v ->
                Card(
                    onClick = { onOpen(v.id) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Closes ${Fmt.d(v.close)} • allotment ${Fmt.d(v.allotment)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val on = v.id in applied
                        FilterChip(selected = on, onClick = { Repo.setApplied(v.id, !on) }, label = { Text(if (on) "Applied" else "Applied?") })
                    }
                }
            }
        }
        item {
            SectionCard("Exchange allotment pages (work for every IPO)") {
                Registrars.exchanges.forEach { (name, url) ->
                    OutlinedButton(onClick = { openUrl(ctx, url) }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun AllotIpoCard(
    v: IpoView,
    pans: List<PanCard>,
    results: Map<String, String>,
    applied: Boolean,
    onCheck: () -> Unit,
    onOpen: () -> Unit,
) {
    val t = today()
    val a = v.allotment
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.name, 36)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        v.registrar?.name ?: v.detail?.registrar ?: "Registrar: check BSE/NSE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val label = when {
                    a == null -> "Date TBA"
                    a == t -> "Out today"
                    a.isBefore(t) -> "Out"
                    else -> "On ${Fmt.d(a)}"
                }
                Pill(label, if (a != null && !a.isAfter(t)) Palette.Up else Palette.Warn)
            }
            if (applied) {
                Spacer(Modifier.height(4.dp))
                Pill("You applied", Palette.Info)
            }
            if (pans.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                pans.forEach { p ->
                    val s = results[Repo.key(v.id, p.id)]
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(PanStore.mask(p.pan), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Text(statusLabel(s), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = statusColor(s))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val pending = pans.count { results[Repo.key(v.id, it.id)] == null }
            Button(onClick = onCheck, modifier = Modifier.fillMaxWidth()) {
                Text(if (pans.isEmpty()) "Check allotment" else if (pending > 0) "Check $pending PAN card(s)" else "Re-check")
            }
        }
    }
}
