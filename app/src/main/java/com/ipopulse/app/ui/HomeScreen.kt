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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.Repo
import com.ipopulse.app.data.today
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpen: (String) -> Unit) {
    val all by Repo.views.collectAsState()
    val refreshing by Repo.refreshing.collectAsState()
    val last by Repo.lastUpdated.collectAsState()
    val error by Repo.lastError.collectAsState()
    val applied by Repo.applied.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var seg by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            tick++
        }
    }

    val segFiltered = remember(all, seg) {
        all.filter { v -> when (seg) { 1 -> !v.isSme; 2 -> v.isSme; else -> true } }
    }
    val ongoing = remember(segFiltered) {
        segFiltered.filter { it.phase == Phase.OPEN }.sortedBy { it.close ?: LocalDate.MAX }
    }
    val upcoming = remember(segFiltered) {
        segFiltered.filter { it.phase == Phase.UPCOMING }.sortedBy { it.open ?: LocalDate.MAX }
    }
    val past = remember(segFiltered) {
        segFiltered.filter { it.phase == Phase.CLOSED || it.phase == Phase.LISTED }
            .sortedWith(
                compareBy<IpoView> { if (it.phase == Phase.CLOSED) 0 else 1 }
                    .thenByDescending { it.close ?: LocalDate.MIN }
            )
    }
    val shown: List<IpoView> = if (query.isNotBlank()) {
        val q = query.trim().lowercase()
        segFiltered.filter { it.name.lowercase().contains(q) }.sortedBy { it.phase.ordinal }
    } else {
        when (tab) { 0 -> ongoing; 1 -> upcoming; else -> past }
    }

    val t = today()
    val allotToday = all.count { it.allotment == t && it.phase != Phase.UPCOMING && it.phase != Phase.OPEN }
    val listToday = all.count { it.listing == t && it.phase != Phase.UPCOMING && it.phase != Phase.OPEN }
    val updatedText = remember(last, tick, refreshing) { if (refreshing) "Updating…" else "Updated ${Fmt.ago(last)}" }
    val refresh: () -> Unit = { scope.launch { Repo.refresh(force = true) } }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("IPO Pulse", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(updatedText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = refresh, enabled = !refreshing) { Icon(Icons.Filled.Refresh, "Refresh") }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatBox("Open now", ongoing.size, Palette.Up, Modifier.weight(1f)) { tab = 0; query = "" }
            StatBox("Allotment today", allotToday, Palette.Warn, Modifier.weight(1f)) { tab = 2; query = "" }
            StatBox("Listing today", listToday, Palette.Purple, Modifier.weight(1f)) { tab = 2; query = "" }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Search IPOs") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )

        if (query.isBlank()) {
            TabRow(selectedTabIndex = tab, containerColor = Color.Transparent, modifier = Modifier.padding(top = 6.dp)) {
                listOf("Ongoing" to ongoing.size, "Upcoming" to upcoming.size, "Past" to past.size)
                    .forEachIndexed { i, (label, n) ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text("$label ($n)", maxLines = 1) })
                    }
            }
        }

        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Mainboard", "SME").forEachIndexed { i, l ->
                FilterChip(selected = seg == i, onClick = { seg = i }, label = { Text(l) })
            }
        }

        if (error != null && !refreshing) {
            Text(
                "Couldn't update just now — showing saved data. Pull down to retry.",
                style = MaterialTheme.typography.labelMedium,
                color = Palette.Warn,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (shown.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                when {
                                    all.isEmpty() && refreshing -> "Loading IPOs…"
                                    all.isEmpty() -> "No data yet. Pull down to load."
                                    query.isNotBlank() -> "No IPO matches \"$query\""
                                    else -> "Nothing here right now"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(shown, key = { it.id }) { v ->
                    IpoCard(
                        v = v,
                        applied = v.id in applied,
                        onOpen = { onOpen(v.id) },
                        onToggleApplied = { Repo.setApplied(v.id, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: Int, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f)),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun keyDate(v: IpoView): Pair<String, String> {
    val t = today()
    return when (v.phase) {
        Phase.OPEN -> "Closes" to Fmt.d(v.close)
        Phase.UPCOMING -> "Opens" to (if (v.open != null) Fmt.d(v.open) else "TBA")
        Phase.CLOSED -> {
            val a = v.allotment
            if (a != null && !a.isBefore(t)) "Allotment" to Fmt.d(a) else "Listing" to Fmt.d(v.listing)
        }
        Phase.LISTED -> "Listed" to Fmt.d(v.listing)
    }
}

@Composable
fun IpoCard(v: IpoView, applied: Boolean, onOpen: () -> Unit, onToggleApplied: (Boolean) -> Unit) {
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.name)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        v.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(if (v.isSme) "SME" else "Mainboard", if (v.isSme) Palette.Warn else Palette.Info)
                        Pill(phaseLabel(v), phaseColor(v.phase))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("GMP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Fmt.signedRupee(v.gmp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = gmpColor(v.gmp))
                    if (v.gmpPct != null) {
                        Text(Fmt.pct(v.gmpPct), style = MaterialTheme.typography.labelMedium, color = gmpColor(v.gmp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoCell("Price", v.priceLabel, Modifier.weight(1.25f))
                InfoCell("Lot", v.lot?.toString() ?: "—", Modifier.weight(0.6f))
                InfoCell("Subscribed", v.subscription ?: "—", Modifier.weight(0.95f))
                val (kl, kd) = keyDate(v)
                InfoCell(kl, kd, Modifier.weight(0.9f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (v.estListing != null) "Est. listing ${Fmt.rupee(v.estListing)}" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = applied,
                    onClick = { onToggleApplied(!applied) },
                    label = { Text(if (applied) "Applied" else "Mark applied") },
                    leadingIcon = if (applied) {
                        { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }
                    } else null,
                )
            }
        }
    }
}
