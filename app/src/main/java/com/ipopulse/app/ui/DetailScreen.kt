package com.ipopulse.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.GmpPoint
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.Repo
import com.ipopulse.app.data.SubRow
import com.ipopulse.app.data.TextParse
import com.ipopulse.app.data.today
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(id: String, onBack: () -> Unit, onCheck: (String) -> Unit) {
    val all by Repo.views.collectAsState()
    val loading by Repo.detailLoading.collectAsState()
    val pans by PanStore.pans.collectAsState()
    val applied by Repo.applied.collectAsState()
    val v = all.firstOrNull { it.id == id }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(id) { Repo.refreshDetail(id) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(v?.name ?: "IPO", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { scope.launch { Repo.refreshDetail(id, 0L) } }) {
                        Icon(Icons.Filled.Refresh, "Refresh")
                    }
                    if (v != null) {
                        IconButton(onClick = { shareText(ctx, shareSummary(v)) }) { Icon(Icons.Filled.Share, "Share") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        if (v == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("IPO not found") }
            return@Scaffold
        }
        val d = v.detail
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (id in loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            item { HeroCard(v) }
            item {
                AllotmentCard(
                    v = v,
                    panCount = pans.size,
                    applied = id in applied,
                    onToggleApplied = { Repo.setApplied(id, it) },
                    onCheck = { onCheck(id) },
                )
            }
            item { TimelineCard(v) }
            if (d != null && d.subscription.isNotEmpty()) item { SubscriptionCard(d.subscription) }
            if (d != null && d.gmpHistory.size >= 2) item { GmpTrendCard(d.gmpHistory) }
            if (d != null && d.kpis.isNotEmpty()) {
                item {
                    SectionCard("Valuation") {
                        d.kpis.entries.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                pair.forEach { (k, value) -> InfoCell(k, value, Modifier.weight(1f)) }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            if (d != null && d.facts.isNotEmpty()) {
                item {
                    SectionCard("Issue details") {
                        d.facts.forEach { (k, value) -> KeyValueRow(k, value) }
                    }
                }
            }
            val about = d?.about
            if (about != null) {
                item {
                    var expanded by remember { mutableStateOf(false) }
                    SectionCard("About the company") {
                        Text(
                            about,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (expanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Read more") }
                    }
                }
            }
            if (d != null && d.tables.isNotEmpty()) {
                item {
                    Text(
                        "More data",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(d.tables) { t -> ExpandableCard(t.title) { DataTableView(t) } }
            }
            if (d == null && id !in loading) {
                item {
                    Text(
                        "Detailed data isn't loaded yet. Tap refresh at the top.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                Column {
                    Text(
                        "Data from ipowatch.in, updated ${Fmt.ago(d?.fetchedAt ?: 0L)}. GMP is an unofficial grey-market " +
                            "indicator, not a promise of listing price.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    v.ipo.url?.let { u -> TextButton(onClick = { openUrl(ctx, u) }) { Text("Open source page") } }
                }
            }
        }
    }
}

private fun shareSummary(v: IpoView): String = buildString {
    append("${v.name} IPO (${if (v.isSme) "SME" else "Mainboard"})\n")
    append("Price: ${v.priceLabel} • Lot: ${v.lot ?: "—"}\n")
    append("Dates: ${Fmt.d(v.open)} – ${Fmt.d(v.close)} • Listing: ${Fmt.d(v.listing)}\n")
    if (v.gmp != null) append("GMP: ${Fmt.signedRupee(v.gmp)} ${Fmt.pct(v.gmpPct)}\n")
    if (v.subscription != null) append("Subscribed: ${v.subscription}\n")
    v.ipo.url?.let { append(it) }
}

@Composable
private fun HeroCard(v: IpoView) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(if (v.isSme) "SME" else "Mainboard", if (v.isSme) Palette.Warn else Palette.Info)
                Pill(phaseLabel(v), phaseColor(v.phase))
                v.ipo.exchange?.let { Pill(it, MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Spacer(Modifier.height(14.dp))
            Text("Grey market premium (GMP)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    Fmt.signedRupee(v.gmp),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = gmpColor(v.gmp),
                )
                Spacer(Modifier.width(10.dp))
                if (v.gmpPct != null) {
                    Text(
                        Fmt.pct(v.gmpPct),
                        style = MaterialTheme.typography.titleMedium,
                        color = gmpColor(v.gmp),
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            val sub = listOfNotNull(
                v.estListing?.let { "Est. listing ${Fmt.rupee(it)}" },
                v.ipo.gmpUpdated?.let { "GMP updated $it" },
            ).joinToString(" • ")
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                InfoCell("Price band", v.priceLabel, Modifier.weight(1f))
                InfoCell("Lot size", v.lot?.let { "$it shares" } ?: "—", Modifier.weight(1f))
                InfoCell("Min. investment", v.minInvest?.let { Fmt.rupee(it) } ?: "—", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                InfoCell("Issue size", v.detail?.issueSize?.substringBefore("/")?.trim() ?: "—", Modifier.weight(1f))
                InfoCell("Subscribed", v.subscription ?: "—", Modifier.weight(1f), valueColor = subColor(v.subscriptionTimes))
                InfoCell("Registrar", v.registrar?.name ?: v.detail?.registrar ?: "—", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun subColor(x: Double?): Color = when {
    x == null -> Color.Unspecified
    x >= 10 -> Palette.Up
    x >= 1 -> MaterialTheme.colorScheme.onSurface
    else -> Palette.Down
}

@Composable
private fun AllotmentCard(v: IpoView, panCount: Int, applied: Boolean, onToggleApplied: (Boolean) -> Unit, onCheck: () -> Unit) {
    SectionCard(
        "Allotment",
        action = {
            FilterChip(selected = applied, onClick = { onToggleApplied(!applied) }, label = { Text(if (applied) "Applied" else "Mark applied") })
        },
    ) {
        val a = v.allotment
        val est = if (v.allotmentEstimated) " (expected)" else ""
        Text(
            if (a == null) "Allotment date not announced yet" else "Allotment: ${Fmt.dw(a)} • ${Fmt.rel(a)}$est",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Registrar: ${v.registrar?.name ?: v.detail?.registrar ?: "not known yet (BSE/NSE pages work for all IPOs)"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = onCheck, modifier = Modifier.fillMaxWidth(), enabled = v.phase != Phase.UPCOMING) {
            Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (panCount > 0) "Check allotment for $panCount PAN card(s)" else "Check allotment")
        }
    }
}

@Composable
private fun TimelineCard(v: IpoView) {
    val t = today()
    val steps: List<Triple<String, LocalDate?, Boolean>> = listOf(
        Triple("IPO opens", v.open, false),
        Triple("IPO closes", v.close, false),
        Triple("Allotment", v.allotment, v.allotmentEstimated),
        Triple("Refunds", v.refund, false),
        Triple("Demat credit", v.demat, false),
        Triple("Listing", v.listing, v.listingEstimated),
    ).filter { it.second != null || it.first == "IPO opens" || it.first == "Listing" }
    SectionCard("Timeline") {
        steps.forEach { (label, date, est) ->
            val color = when {
                date == null -> MaterialTheme.colorScheme.outline
                date == t -> MaterialTheme.colorScheme.primary
                date.isBefore(t) -> Palette.Up
                else -> MaterialTheme.colorScheme.outline
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (date == null) "TBA" else Fmt.dw(date) + if (est) "*" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (date == t) FontWeight.Bold else FontWeight.Medium,
                    )
                    if (date != null) {
                        Text(Fmt.rel(date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (steps.any { it.third }) {
            Text(
                "* expected (T+1 allotment, T+3 listing); exact date shows once announced",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SubscriptionCard(rows: List<SubRow>) {
    SectionCard("Subscription status") {
        rows.forEach { r ->
            val x = TextParse.numbers(r.times).firstOrNull()
            val total = r.category.lowercase().startsWith("total")
            Column(Modifier.padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.category,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (total) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        r.times,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = subColor(x),
                    )
                }
                if (x != null) {
                    val frac = (ln(1 + x) / ln(101.0)).toFloat().coerceIn(0.02f, 1f)
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = if (x >= 1) Palette.Up else Palette.Warn,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun GmpTrendCard(points: List<GmpPoint>) {
    SectionCard("GMP trend") {
        GmpChart(points)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(points.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(points.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        points.takeLast(6).reversed().forEach { p ->
            KeyValueRow(p.label, Fmt.signedRupee(p.gmp), valueColor = gmpColor(p.gmp))
        }
    }
}

@Composable
private fun GmpChart(points: List<GmpPoint>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(130.dp).padding(vertical = 6.dp)) {
        if (points.size < 2) return@Canvas
        val vals = points.map { it.gmp.toFloat() }
        val mn = min(vals.min(), 0f)
        val mx = max(vals.max(), mn + 1f)
        val stepX = size.width / (vals.size - 1)
        fun y(v: Float) = size.height - (v - mn) / (mx - mn) * size.height
        drawLine(grid, Offset(0f, y(0f)), Offset(size.width, y(0f)), strokeWidth = 1.dp.toPx())
        val path = Path()
        vals.forEachIndexed { i, v ->
            if (i == 0) path.moveTo(0f, y(v)) else path.lineTo(i * stepX, y(v))
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.30f), Color.Transparent)))
        drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(line, 4.dp.toPx(), Offset((vals.size - 1) * stepX, y(vals.last())))
    }
}
