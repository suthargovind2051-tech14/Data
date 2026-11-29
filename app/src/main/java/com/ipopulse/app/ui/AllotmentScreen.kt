package com.ipopulse.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
    AllotStatus.ALLOTTED -> "Allotted"
    AllotStatus.NOT_ALLOTTED -> "Not allotted"
    AllotStatus.NOT_APPLIED -> "Didn't apply"
    else -> "Not checked"
}

@Composable
fun statusColor(s: String?): Color = when (s) {
    AllotStatus.ALLOTTED -> Palette.gain()
    AllotStatus.NOT_ALLOTTED -> Palette.loss()
    AllotStatus.NOT_APPLIED -> Palette.muted()
    else -> Palette.today()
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
                (v.phase == Phase.LISTED && a != null && !a.isBefore(t.minusDays(7)) && v.id in applied)
        }.sortedWith(
            compareBy<IpoView>(
                { if (it.id in applied) 0 else 1 },
                { it.allotment?.let { a -> abs(ChronoUnit.DAYS.between(t, a)) } ?: 99L },
            )
        )
    }
    val open = remember(all) { all.filter { it.phase == Phase.OPEN }.sortedBy { it.close } }
    val outToday = due.count { it.allotment == t }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Band {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)) {
                    Text("Allotment", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            outToday > 0 -> "$outToday allotment${if (outToday > 1) "s" else ""} out today"
                            due.isNotEmpty() -> "${due.size} IPO${if (due.size > 1) "s" else ""} waiting for allotment or listing"
                            else -> "No allotments due right now"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = Palette.bandToday,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Check fills in each PAN on the official registrar page. You pick the IPO, type the captcha " +
                            "and submit; the app reads the result and saves it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.bandMuted,
                    )
                }
            }
        }
        if (pans.isEmpty()) {
            item {
                Pad {
                    Panel {
                        Text("Add your PAN cards first", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Save them once and every allotment check goes through all of them.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.muted(),
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onGoPans, shape = RoundedCornerShape(14.dp)) { Text("Add PAN cards") }
                    }
                }
            }
        }
        items(due, key = { "due-" + it.id }) { v ->
            Pad { DueCard(v, pans, results, v.id in applied, onCheck = { onCheck(v.id) }, onOpen = { onOpen(v.id) }) }
        }
        if (open.isNotEmpty()) {
            item {
                Text(
                    "Open now. Mark the ones you applied for",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                )
            }
            item {
                Pad {
                    Panel(padding = 0) {
                        open.forEachIndexed { i, v ->
                            val on = v.id in applied
                            Row(
                                Modifier.fillMaxWidth().clickable { onOpen(v.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(v.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "Closes ${Fmt.dw(v.close)}, allotment ${Fmt.dw(v.allotment)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Palette.muted(),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Choice(if (on) "Applied" else "Applied?", on) { Repo.setApplied(v.id, !on) }
                            }
                            if (i < open.lastIndex) {
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
        item {
            Pad {
                Panel {
                    SectionTitle("Exchange allotment pages")
                    Text(
                        "These work for every IPO, whichever registrar it uses.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.muted(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Registrars.exchanges.forEach { (name, url) ->
                            OutlinedButton(onClick = { openUrl(ctx, url) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                                Text(name.substringBefore(" ("))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Pad(content: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp)) { content() }
}

@Composable
private fun DueCard(
    v: IpoView,
    pans: List<PanCard>,
    results: Map<String, String>,
    applied: Boolean,
    onCheck: () -> Unit,
    onOpen: () -> Unit,
) {
    val t = today()
    val a = v.allotment
    Panel(Modifier.clickable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(v.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (v.isSme) Tag("SME", Palette.today())
                    if (applied) Tag("Applied", MaterialTheme.colorScheme.primary, filled = true)
                    Text(
                        v.registrar?.name ?: "Registrar not known yet",
                        style = MaterialTheme.typography.labelMedium,
                        color = Palette.muted(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            val (label, color) = when {
                a == null -> "Date TBA" to Palette.muted()
                a == t -> "Out today" to Palette.today()
                a.isBefore(t) -> "Out" to Palette.gain()
                else -> Fmt.dw(a) to MaterialTheme.colorScheme.primary
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = color)
        }
        if (pans.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            pans.forEachIndexed { i, p ->
                val s = results[Repo.key(v.id, p.id)]
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(PanStore.mask(p.pan), style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = Palette.muted())
                    }
                    Text(statusLabel(s), style = MaterialTheme.typography.labelLarge, color = statusColor(s))
                }
                if (i < pans.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        val pending = pans.count { results[Repo.key(v.id, it.id)] == null }
        Button(onClick = onCheck, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Text(
                when {
                    pans.isEmpty() -> "Check allotment"
                    pending > 0 -> "Check $pending PAN card${if (pending > 1) "s" else ""}"
                    else -> "Check again"
                }
            )
        }
    }
}
