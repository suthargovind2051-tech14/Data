package com.ipopulse.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.Money
import com.ipopulse.app.data.Insights
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.Repo
import com.ipopulse.app.data.today
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class DayEvent(val label: String, val v: IpoView)

private val sortLabels = listOf("Default order", "Highest GMP", "Most subscribed", "Name A to Z")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpen: (String) -> Unit, onGoAccount: () -> Unit = {}) {
    val all by Repo.views.collectAsState()
    val refreshing by Repo.refreshing.collectAsState()
    val last by Repo.lastUpdated.collectAsState()
    val error by Repo.lastError.collectAsState()
    val applied by Repo.applied.collectAsState()
    val pans by com.ipopulse.app.data.PanStore.pans.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var seg by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var sortMenu by remember { mutableStateOf(false) }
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
    val base: List<IpoView> = if (query.isNotBlank()) {
        val q = query.trim().lowercase()
        segFiltered.filter { it.name.lowercase().contains(q) }.sortedBy { it.phase.ordinal }
    } else {
        when (tab) { 0 -> open; 1 -> upcoming; else -> past }
    }
    val shown = when (sort) {
        1 -> base.sortedByDescending { if (it.phase == Phase.LISTED) it.ipo.listingGainPct ?: -999.0 else it.gmpPct ?: -999.0 }
        2 -> base.sortedByDescending { it.subscriptionTimes ?: -1.0 }
        3 -> base.sortedBy { it.name.lowercase() }
        else -> base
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
    val updated = remember(last, tick, refreshing) { if (refreshing) "Updating" else "Updated ${Fmt.ago(last)}" }
    val refresh: () -> Unit = { scope.launch { Repo.refresh(force = true) } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PageHeader("IPOs", updated) {
            if (refreshing) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Palette.secondary(), strokeWidth = 2.dp)
                }
            } else {
                ActionIcon(Icons.Outlined.Refresh, "Refresh now", refresh)
            }
        }

        PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            ) {
                item { TodayCard(events, next, onOpen) }
                if (pans.isEmpty()) {
                    item {
                        Panel(Modifier.padding(top = 12.dp)) {
                            Text("Get allotment results for your family", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Save your PAN cards once. The app checks allotment for all of them and notifies you",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Palette.secondary(),
                            )
                            Spacer(Modifier.height(12.dp))
                            PrimaryButton("Add PAN cards", onGoAccount)
                        }
                    }
                }
                item {
                    Column(Modifier.padding(top = 16.dp, bottom = 12.dp)) {
                        SearchField(query) { query = it }
                        if (query.isBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Segmented(listOf("Open" to open.size, "Upcoming" to upcoming.size, "Past" to past.size), tab) { tab = it }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("All", "Mainboard", "SME").forEachIndexed { i, l -> Choice(l, seg == i) { seg = i } }
                            Spacer(Modifier.weight(1f))
                            Box {
                                Choice(if (sort == 0) "Sort" else sortLabels[sort], sort != 0) { sortMenu = true }
                                androidx.compose.material3.DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                    sortLabels.forEachIndexed { i, l ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(l, fontWeight = if (i == sort) FontWeight.Medium else FontWeight.Normal) },
                                            onClick = { sort = i; sortMenu = false },
                                        )
                                    }
                                }
                            }
                        }
                        if (error != null && !refreshing && all.isNotEmpty()) {
                            Text(
                                "Couldn't refresh. Showing data from ${Fmt.ago(last)}. Pull down to try again",
                                style = MaterialTheme.typography.bodySmall,
                                color = Palette.today(),
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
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

private val dayNum = DateTimeFormatter.ofPattern("d", Locale.ENGLISH)
private val monthName = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)

/** The day's IPO events, set like a passbook entry: a date stamp on the left, entries on the right. */
@Composable
private fun TodayCard(events: List<DayEvent>, next: Triple<LocalDate, String, IpoView>?, onOpen: (String) -> Unit) {
    val t = today()
    Panel(padding = 0) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Column(
                Modifier.width(88.dp).fillMaxHeight().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(t.format(monthName), style = MaterialTheme.typography.labelMedium, color = Palette.muted())
                Text(t.format(dayNum), style = MaterialTheme.typography.displaySmall.merge(Figures), color = MaterialTheme.colorScheme.primary)
                Text(t.format(weekday), style = MaterialTheme.typography.labelMedium, color = Palette.muted())
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.hairline()))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.Center) {
                if (events.isEmpty()) {
                    Text("Nothing due today", style = MaterialTheme.typography.bodyLarge)
                    if (next != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Next: ${next.third.name} ${next.second} ${Fmt.dw(next.first)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.secondary(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { onOpen(next.third.id) },
                        )
                    }
                } else {
                    events.take(4).forEachIndexed { i, e ->
                        if (i > 0) Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().clickable { onOpen(e.v.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Dot(Palette.today())
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.v.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.label, style = MaterialTheme.typography.labelMedium, color = Palette.secondary())
                            }
                            if (e.v.gmp != null) {
                                Text(Fmt.signedRupee(e.v.gmp), style = MaterialTheme.typography.bodyMedium.merge(Figures), color = gmpColor(e.v.gmp))
                            }
                        }
                    }
                    if (events.size > 4) {
                        Spacer(Modifier.height(8.dp))
                        Text("${events.size - 4} more today", style = MaterialTheme.typography.labelMedium, color = Palette.muted())
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(ControlShape).background(MaterialTheme.colorScheme.surface)
            .border(BorderStroke(1.dp, Palette.hairline()), ControlShape)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = Palette.muted())
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Company name", style = MaterialTheme.typography.bodyLarge, color = Palette.muted())
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search IPOs" },
            )
        }
        if (value.isNotEmpty()) {
            Icon(Icons.Outlined.Close, "Clear search", Modifier.size(20.dp).clickable { onChange("") }, tint = Palette.muted())
        }
    }
}

@Composable
fun Segmented(items: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(ControlShape).background(Palette.raised()).padding(4.dp)) {
        items.forEachIndexed { i, (label, count) ->
            val on = i == selected
            Row(
                Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                    .then(if (on) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
                    .clickable { onSelect(i) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.onSurface else Palette.secondary(),
                )
                Spacer(Modifier.width(8.dp))
                Text(count.toString(), style = MaterialTheme.typography.labelLarge.merge(Figures), color = Palette.muted())
            }
        }
    }
}

@Composable
private fun EmptyList(noData: Boolean, loading: Boolean, error: String?, query: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            noData && loading -> {
                CircularProgressIndicator(Modifier.size(28.dp), color = Palette.secondary(), strokeWidth = 2.dp)
                Spacer(Modifier.height(16.dp))
                Text("Loading live IPO data", style = MaterialTheme.typography.bodyLarge, color = Palette.secondary())
            }
            noData && error != null -> {
                Text("Couldn't load IPO data", style = MaterialTheme.typography.titleMedium)
                Text("Check your internet connection and try again", style = MaterialTheme.typography.bodyMedium, color = Palette.secondary())
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Try again", retry)
            }
            query.isNotBlank() -> Text("No IPO matches \"$query\"", style = MaterialTheme.typography.bodyLarge, color = Palette.secondary())
            else -> Text("No IPOs in this list right now", style = MaterialTheme.typography.bodyLarge, color = Palette.secondary())
        }
    }
}

@Composable
fun IpoRow(v: IpoView, applied: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(
        topStart = if (first) 16.dp else 0.dp, topEnd = if (first) 16.dp else 0.dp,
        bottomStart = if (last) 16.dp else 0.dp, bottomEnd = if (last) 16.dp else 0.dp,
    )
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(v.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusLine(v)
                        if (v.isSme) Tag("SME")
                        if (applied) Tag("Applied")
                        if (v.phase == Phase.OPEN || v.phase == Phase.UPCOMING) {
                            val verdictTag = remember(v) { Insights.of(v).tag }
                            if (verdictTag != "Wait") Tag(verdictTag)
                        }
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (v.phase == Phase.LISTED) {
                    val lp = v.ipo.listingPrice
                    val cmp = v.ipo.cmp
                    Mini("Issue price", v.priceLabel, Modifier.weight(1f))
                    Mini(
                        "Listed at",
                        lp?.let { Fmt.rupee(it) } ?: "—",
                        Modifier.weight(1f),
                        change = Money.changePct(lp, v.priceHigh),
                    )
                    Mini(
                        "Now",
                        cmp?.let { Fmt.rupee(it) } ?: "—",
                        Modifier.weight(1f),
                        change = Money.changePct(cmp, v.priceHigh),
                    )
                } else {
                    Mini("Price", v.priceLabel, Modifier.weight(1.3f))
                    Mini("Lot", v.lot?.toString() ?: "—", Modifier.weight(0.7f))
                    Mini("Subscribed", v.subscription ?: "—", Modifier.weight(1f))
                    val profit = Money.retailProfit(v)
                    Mini(
                        if (Money.retailLots(v) > 1) "Profit/${Money.retailLots(v)} lots" else "Profit/lot",
                        profit?.let { Fmt.signedRupee(it) } ?: "—",
                        Modifier.weight(1.1f),
                        color = gmpColor(profit),
                    )
                }
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.hairline())
    }
}

@Composable
private fun Mini(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    change: Double? = null,
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.muted(), maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(Figures), color = color, maxLines = 1)
        if (change != null) {
            Text(Fmt.pct(change), style = MaterialTheme.typography.labelSmall.merge(Figures), color = gmpColor(change))
        }
    }
}
