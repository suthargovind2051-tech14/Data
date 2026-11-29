package com.ipopulse.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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

private data class DayEvent(val label: String, val v: IpoView)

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
    val open = remember(segFiltered) {
        segFiltered.filter { it.phase == Phase.OPEN }.sortedBy { it.close ?: LocalDate.MAX }
    }
    val upcoming = remember(segFiltered) {
        segFiltered.filter { it.phase == Phase.UPCOMING }.sortedBy { it.open ?: LocalDate.MAX }
    }
    val past = remember(segFiltered) {
        segFiltered.filter { it.phase == Phase.CLOSED || it.phase == Phase.LISTED }
            .sortedWith(
                compareBy<IpoView> { if (it.phase == Phase.CLOSED) 0 else 1 }
                    .thenByDescending { it.listing ?: it.close ?: LocalDate.MIN }
            )
    }
    val shown: List<IpoView> = if (query.isNotBlank()) {
        val q = query.trim().lowercase()
        segFiltered.filter { it.name.lowercase().contains(q) }.sortedBy { it.phase.ordinal }
    } else {
        when (tab) { 0 -> open; 1 -> upcoming; else -> past }
    }

    val t = today()
    val events = remember(all, tick) {
        buildList {
            all.forEach { v ->
                if (v.phase == Phase.OPEN && v.open == t) add(DayEvent("Opens", v))
                if (v.phase == Phase.OPEN && v.close == t) add(DayEvent("Last day", v))
                if (v.phase == Phase.CLOSED && v.allotment == t) add(DayEvent("Allotment", v))
                if (v.listing == t && v.phase != Phase.UPCOMING && v.phase != Phase.OPEN) add(DayEvent("Lists", v))
            }
        }.sortedBy { if (it.v.isSme) 1 else 0 }
    }
    val next = remember(all, tick) {
        all.flatMap { v ->
            listOfNotNull(
                v.open?.takeIf { it.isAfter(t) }?.let { Triple(it, "opens", v) },
                v.allotment?.takeIf { it.isAfter(t) && v.phase != Phase.UPCOMING }?.let { Triple(it, "allotment", v) },
                v.listing?.takeIf { it.isAfter(t) && v.phase == Phase.CLOSED }?.let { Triple(it, "lists", v) },
            )
        }.minWithOrNull(compareBy<Triple<LocalDate, String, IpoView>> { it.first }.thenBy { if (it.third.isSme) 1 else 0 })
    }
    val updated = remember(last, tick, refreshing) { if (refreshing) "Updating…" else "Updated ${Fmt.ago(last)}" }
    val refresh: () -> Unit = { scope.launch { Repo.refresh(force = true) } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Band {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("IPO Pulse", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Text(updated, style = MaterialTheme.typography.labelMedium, color = Palette.bandMuted)
                }
                if (refreshing) {
                    CircularProgressIndicator(Modifier.size(22.dp).padding(end = 2.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(14.dp))
                } else {
                    IconButton(onClick = refresh) { Icon(Icons.Filled.Refresh, "Refresh now", tint = Color.White) }
                }
            }
            TodayBoard(events, next, onOpen)
        }

        Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp)) {
            SearchField(query) { query = it }
            Spacer(Modifier.height(12.dp))
            if (query.isBlank()) {
                Segmented(
                    listOf("Open" to open.size, "Upcoming" to upcoming.size, "Past" to past.size),
                    tab,
                ) { tab = it }
                Spacer(Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Mainboard", "SME").forEachIndexed { i, l -> Choice(l, seg == i) { seg = i } }
            }
            if (error != null && !refreshing && all.isNotEmpty()) {
                Text(
                    "Couldn't refresh. Showing data from ${Fmt.ago(last)}. Pull down to try again.",
                    style = MaterialTheme.typography.labelMedium,
                    color = Palette.today(),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
            ) {
                if (shown.isEmpty()) {
                    item { EmptyList(all.isEmpty(), refreshing || last == 0L, error, query, refresh) }
                }
                itemsIndexed(shown, key = { _, v -> v.id }) { i, v ->
                    IpoRow(v, v.id in applied, first = i == 0, last = i == shown.lastIndex) { onOpen(v.id) }
                }
            }
        }
    }
}

@Composable
private fun TodayBoard(events: List<DayEvent>, next: Triple<LocalDate, String, IpoView>?, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp)) {
        Text("Today, ${Fmt.dw(today())}", style = MaterialTheme.typography.labelLarge, color = Palette.bandToday)
        Spacer(Modifier.height(8.dp))
        if (events.isEmpty()) {
            Text("Nothing due today.", style = MaterialTheme.typography.bodyLarge, color = Color.White)
            if (next != null) {
                Text(
                    "Next: ${next.third.name} ${next.second} ${Fmt.dw(next.first)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.bandMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { onOpen(next.third.id) },
                )
            }
        } else {
            events.take(5).forEach { e ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(e.v.id) }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(e.label, style = MaterialTheme.typography.labelLarge, color = Palette.bandToday, modifier = Modifier.width(92.dp))
                    Text(
                        e.v.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (e.v.gmp != null) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            Fmt.signedRupee(e.v.gmp),
                            style = MaterialTheme.typography.titleSmall.merge(Figures),
                            color = if ((e.v.gmp ?: 0.0) >= 0) Palette.bandGain else Palette.bandLoss,
                        )
                    }
                }
            }
            if (events.size > 5) {
                Text("and ${events.size - 5} more", style = MaterialTheme.typography.labelMedium, color = Palette.bandMuted)
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = Palette.muted())
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text("Search by company name", style = MaterialTheme.typography.bodyLarge, color = Palette.muted())
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Close, "Clear search", tint = Palette.muted(),
                modifier = Modifier.size(22.dp).clickable { onChange("") },
            )
        }
    }
}

@Composable
fun Segmented(items: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
        items.forEachIndexed { i, (label, count) ->
            val on = i == selected
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.primary else Palette.muted(),
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelLarge.merge(Figures),
                    color = if (on) MaterialTheme.colorScheme.primary else Palette.muted(),
                )
            }
        }
    }
}

@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Text(
        text,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .then(
                if (selected) Modifier.background(primary)
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun EmptyList(noData: Boolean, loading: Boolean, error: String?, query: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            noData && loading -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(14.dp))
                Text("Loading live IPO data", style = MaterialTheme.typography.bodyLarge, color = Palette.muted())
            }
            noData && error != null -> {
                Text("Couldn't load IPO data", style = MaterialTheme.typography.titleMedium)
                Text("Check your internet connection.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted())
                Spacer(Modifier.height(12.dp))
                Choice("Try again", true, retry)
            }
            query.isNotBlank() -> Text("No IPO named \"$query\"", style = MaterialTheme.typography.bodyLarge, color = Palette.muted())
            else -> Text("No IPOs in this list right now", style = MaterialTheme.typography.bodyLarge, color = Palette.muted())
        }
    }
}

@Composable
fun IpoRow(v: IpoView, applied: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(
        topStart = if (first) 18.dp else 0.dp, topEnd = if (first) 18.dp else 0.dp,
        bottomStart = if (last) 18.dp else 0.dp, bottomEnd = if (last) 18.dp else 0.dp,
    )
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(v.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (v.isSme) Tag("SME", Palette.today())
                        if (applied) Tag("Applied", MaterialTheme.colorScheme.primary, filled = true)
                        Text(statusLine(v), style = MaterialTheme.typography.labelMedium, color = phaseColor(v), maxLines = 1)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val gain = v.ipo.listingGainPct
                    if (v.phase == Phase.LISTED && gain != null) {
                        Text(Fmt.pct(gain), style = MaterialTheme.typography.titleLarge.merge(Figures), color = gmpColor(gain))
                        Text("on listing", style = MaterialTheme.typography.labelSmall, color = Palette.muted())
                    } else {
                        Text(Fmt.signedRupee(v.gmp), style = MaterialTheme.typography.titleLarge.merge(Figures), color = gmpColor(v.gmp))
                        Text(
                            if (v.gmpPct != null) "GMP ${Fmt.pct(v.gmpPct)}" else "GMP",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.muted(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (v.phase == Phase.LISTED) {
                    Mini("Issue price", v.priceLabel)
                    Mini("Listed at", v.ipo.listingPrice?.let { Fmt.rupee(it) } ?: "—")
                    val now = v.ipo.cmp
                    if (now != null) Mini("Now", "${Fmt.rupee(now)} ${Fmt.pct(v.ipo.returnPct)}".trim())
                } else {
                    Mini("Price", v.priceLabel)
                    Mini("Lot", v.lot?.toString() ?: "—")
                    Mini("Subscribed", v.subscription ?: "—")
                }
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun Mini(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.muted())
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(Figures), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
