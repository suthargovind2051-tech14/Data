package com.ipopulse.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.AutoAllotment
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.Insights
import com.ipopulse.app.data.Money
import com.ipopulse.app.data.Level
import com.ipopulse.app.data.Tone
import com.ipopulse.app.data.Verdict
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

    if (v == null) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Text("This IPO is no longer in the list", color = Palette.muted())
        }
        return
    }
    val d = v.detail
    val isLoading = id in loading

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Header(
                    v = v,
                    loading = isLoading,
                    onBack = onBack,
                    onRefresh = { scope.launch { Repo.refreshDetail(id, 0L) } },
                    onShare = { shareText(ctx, shareSummary(v)) },
                )
            }
            item { Pad { VerdictCard(Insights.of(v)) } }
        item { Pad { MomentCard(v) } }
            item { Pad { FactsPanel(v) } }
            if (v.phase != Phase.UPCOMING) {
                item {
                    Pad {
                        AllotmentPanel(
                            v = v,
                            panCount = pans.size,
                            applied = id in applied,
                            onToggleApplied = { Repo.setApplied(id, !(id in applied)) },
                            onCheck = { onCheck(id) },
                        )
                    }
                }
            } else {
                item {
                    Pad {
                        Panel {
                            SwitchRow(
                                "I'm applying",
                                "Get the allotment alert and a reminder until every PAN is checked",
                                id in applied,
                            ) { Repo.setApplied(id, it) }
                        }
                    }
                }
            }
            item { Pad { TimelinePanel(v) } }
            if (d != null && d.subscription.isNotEmpty()) item { Pad { SubscriptionPanel(d.subscription) } }
            if (d != null && d.kpis.isNotEmpty()) {
                item {
                    Pad {
                        Panel {
                            SectionTitle("Valuation")
                            d.kpis.entries.chunked(2).forEach { pair ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                    pair.forEach { (k, value) -> Fact(k, value, Modifier.weight(1f)) }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            if (d != null && d.facts.isNotEmpty()) {
                item {
                    Pad {
                        Panel {
                            SectionTitle("Issue details")
                            val entries = d.facts.entries.toList()
                            entries.forEachIndexed { i, (k, value) -> KeyValueRow(k, value, divider = i < entries.lastIndex) }
                        }
                    }
                }
            }
            val about = d?.about
            if (about != null) {
                item {
                    Pad {
                        var expanded by remember { mutableStateOf(false) }
                        Panel {
                            SectionTitle("About the company")
                            Text(
                                about,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = if (expanded) Int.MAX_VALUE else 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Read more") }
                        }
                    }
                }
            }
            if (d != null && d.tables.isNotEmpty()) {
                item {
                    Text(
                        "From the prospectus",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 20.dp, top = 12.dp),
                    )
                }
                items(d.tables) { t -> Pad { ExpandPanel(t.title) { DataTableView(t) } } }
            }
            item { Pad { ExpandPanel("What these terms mean") { Glossary() } } }
        if (d == null && !isLoading) {
                item {
                    Text(
                        "Detailed data for this IPO isn't available yet. Tap refresh at the top to try again",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.muted(),
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        "GMP is the grey-market premium: an unofficial signal of demand, not a promise of the listing price. " +
                            "Data from ipowatch.in, updated ${Fmt.ago(d?.fetchedAt ?: 0L)}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.muted(),
                    )
                    v.ipo.url?.let { u -> TextButton(onClick = { openUrl(ctx, u) }) { Text("Open the source page") } }
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
        SystemBarScrims(bottom = true)
    }
}

@Composable
private fun Pad(content: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp)) { content() }
}

private fun shareSummary(v: IpoView): String = buildString {
    append("${v.name} IPO (${if (v.isSme) "SME" else "Mainboard"})\n")
    append("Price ${v.priceLabel}, lot ${v.lot ?: "—"}\n")
    append("Open ${Fmt.d(v.open)} to ${Fmt.d(v.close)}, listing ${Fmt.d(v.listing)}\n")
    if (v.gmp != null) append("GMP ${Fmt.signedRupee(v.gmp)} (${Fmt.pct(v.gmpPct)})\n")
    if (v.subscription != null) append("Subscribed ${v.subscription}\n")
    v.ipo.url?.let { append(it) }
}

@Composable
private fun Header(v: IpoView, loading: Boolean, onBack: () -> Unit, onRefresh: () -> Unit, onShare: () -> Unit) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
            Spacer(Modifier.weight(1f))
            if (loading) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Palette.secondary(), strokeWidth = 2.dp)
                }
            } else {
                ActionIcon(Icons.Outlined.Refresh, "Refresh", onRefresh)
            }
            ActionIcon(Icons.Outlined.Share, "Share", onShare)
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp)) {
            Text(v.name, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusLine(v)
                Tag(if (v.isSme) "SME" else "Mainboard")
                v.ipo.exchange?.takeIf { !it.equals("Mainboard", true) }?.let { Tag(it) }
            }
        }
    }
}

@Composable
private fun Glossary() {
    val terms = listOf(
        "GMP" to "Grey market premium: what unofficial traders pay above the issue price before listing. A hint of listing demand, not a guarantee",
        "Subscribed (x)" to "How many times the shares on offer were bid for. 10x means bids for ten times the shares available",
        "QIB" to "Qualified institutional buyers: mutual funds, banks, insurers. Their demand is watched most closely",
        "NII / HNI" to "Non-institutional investors applying for more than ₹2 lakh (sNII up to ₹10 lakh, bNII above)",
        "Retail" to "Individuals applying for up to ₹2 lakh. Allotment is by lottery when demand is high",
        "Lot size" to "The minimum number of shares you can apply for, and the step for larger applications",
        "Allotment" to "The registrar decides who gets shares. Money is blocked in your bank until then, and released if you get none",
        "Listing" to "The first day the shares trade on BSE/NSE. Listing gain is the change from the issue price",
        "Fresh issue / OFS" to "Fresh issue money goes to the company. Offer for sale (OFS) money goes to existing owners selling their shares",
        "P/E" to "Price to earnings: how many years of current profit the price represents. Lower than peers can mean better value",
        "ROE / RoNW" to "Return on equity: profit made for every ₹100 of shareholders' money",
        "SME" to "Small and medium enterprise IPO on NSE Emerge or BSE SME: bigger lot sizes and thinner trading",
    )
    terms.forEachIndexed { i, (term, meaning) ->
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(term, style = MaterialTheme.typography.titleSmall)
            Text(meaning, style = MaterialTheme.typography.bodySmall, color = Palette.secondary())
        }
        if (i < terms.lastIndex) HorizontalDivider(color = Palette.hairline())
    }
}

/** Plain-language reading of the numbers, with the decisive points highlighted. */
@Composable
private fun VerdictCard(verdict: Verdict) {
    var all by remember { mutableStateOf(false) }
    Panel {
        Text("Summary", style = MaterialTheme.typography.labelMedium, color = Palette.muted())
        Spacer(Modifier.height(4.dp))
        Text(verdict.headline, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            LevelFact("Listing outlook", verdict.listing, Modifier.weight(1f))
            LevelFact("Fundamentals", verdict.fundamentals, Modifier.weight(1f))
        }
        val shown = if (all) verdict.points else verdict.highlights
        if (shown.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Palette.hairline())
            Spacer(Modifier.height(8.dp))
            shown.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Dot(
                        when (p.tone) { Tone.GOOD -> Palette.gain(); Tone.BAD -> Palette.loss(); Tone.NEUTRAL -> Palette.idle() },
                        Modifier.padding(top = 7.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(p.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (verdict.points.size > verdict.highlights.size) {
                TextButton(onClick = { all = !all }) {
                    Text(if (all) "Show key points only" else "Show all ${verdict.points.size} points")
                }
            }
        }
        Text(
            "Worked out from GMP, subscription and the prospectus figures. Not investment advice",
            style = MaterialTheme.typography.labelSmall,
            color = Palette.muted(),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun LevelFact(label: String, level: Level, modifier: Modifier) {
    val color = when (level) {
        Level.STRONG -> Palette.gain()
        Level.WEAK -> Palette.loss()
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.muted())
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(if (level == Level.UNKNOWN) Palette.idle() else color)
            Spacer(Modifier.width(8.dp))
            Text(
                Insights.word(level).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleMedium,
                color = if (level == Level.UNKNOWN) Palette.secondary() else color,
            )
        }
    }
}

/** The page's one rich moment: the GMP (or listing gain) and how it moved. */
@Composable
private fun MomentCard(v: IpoView) {
    Panel {
        val gain = v.ipo.listingGainPct
        if (v.phase == Phase.LISTED && gain != null) {
            Text("Listing gain", style = MaterialTheme.typography.labelMedium, color = Palette.muted())
            Text(Fmt.pct(gain), style = MaterialTheme.typography.displaySmall.merge(Figures), color = gmpColor(gain))
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                Fact("Issue price", v.priceLabel, Modifier.weight(1f))
                Fact(
                    "Listing price",
                    v.ipo.listingPrice?.let { "${Fmt.rupee(it)}  ${Fmt.pct(Money.changePct(it, v.priceHigh))}" } ?: "—",
                    Modifier.weight(1f),
                    valueColor = gmpColor(Money.changePct(v.ipo.listingPrice, v.priceHigh)),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                Fact(
                    "Current price",
                    v.ipo.cmp?.let { "${Fmt.rupee(it)}  ${Fmt.pct(Money.changePct(it, v.priceHigh))}" } ?: "Not available",
                    Modifier.weight(1f),
                    valueColor = gmpColor(Money.changePct(v.ipo.cmp, v.priceHigh)),
                )
                val lots = Money.retailLots(v)
                val p = Money.currentProfit(v) ?: Money.listingProfit(v)
                Fact(
                    if (Money.currentProfit(v) != null) "Profit now, $lots lot${if (lots > 1) "s" else ""}" else "At listing, $lots lot${if (lots > 1) "s" else ""}",
                    p?.let { Fmt.signedRupee(it) } ?: "—",
                    Modifier.weight(1f),
                    valueColor = gmpColor(p),
                )
            }
        } else {
            Text("Grey market premium", style = MaterialTheme.typography.labelMedium, color = Palette.muted())
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Fmt.signedRupee(v.gmp), style = MaterialTheme.typography.displaySmall.merge(Figures), color = gmpColor(v.gmp))
                if (v.gmpPct != null) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        Fmt.pct(v.gmpPct),
                        style = MaterialTheme.typography.titleLarge.merge(Figures),
                        color = Palette.secondary(),
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            val line = when {
                v.estListing != null -> "Expected listing ${Fmt.rupee(v.estListing)} against ${v.priceLabel}"
                v.gmp == null -> "No grey-market quote yet"
                else -> ""
            }
            if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Palette.secondary())
            val retail = Money.retailProfit(v)
            if (retail != null) {
                Spacer(Modifier.height(16.dp))
                Text("Expected profit at today's GMP", style = MaterialTheme.typography.labelMedium, color = Palette.muted())
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    val rl = Money.retailLots(v)
                    Fact(
                        "Retail, $rl lot${if (rl > 1) "s" else ""}",
                        Fmt.signedRupee(retail),
                        Modifier.weight(1f),
                        valueColor = gmpColor(retail),
                    )
                    val sh = Money.shniProfit(v)
                    val sl = Money.shniLots(v)
                    if (sh != null && sl != null) {
                        Fact("Small HNI, $sl lots", Fmt.signedRupee(sh), Modifier.weight(1f), valueColor = gmpColor(sh))
                    }
                }
            }
        }
        val pts = v.detail?.gmpHistory.orEmpty()
        if (pts.size >= 2) {
            Spacer(Modifier.height(16.dp))
            GmpChart(pts)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(pts.first().label, style = MaterialTheme.typography.labelSmall, color = Palette.muted(), modifier = Modifier.weight(1f))
                Text("GMP by day", style = MaterialTheme.typography.labelSmall, color = Palette.muted(), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Text(pts.last().label, style = MaterialTheme.typography.labelSmall, color = Palette.muted(), modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }
        v.ipo.gmpUpdated?.let {
            Spacer(Modifier.height(8.dp))
            Text("Last GMP update $it", style = MaterialTheme.typography.labelSmall, color = Palette.muted())
        }
    }
}

@Composable
private fun FactsPanel(v: IpoView) {
    Panel {
        Row(Modifier.fillMaxWidth()) {
            Fact("Price band", v.priceLabel, Modifier.weight(1f))
            Fact("Lot size", v.lot?.let { "$it shares" } ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth()) {
            Fact("Minimum to apply", v.minInvest?.let { Fmt.rupee(it) } ?: "—", Modifier.weight(1f))
            Fact("Subscribed", v.subscription ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth()) {
            Fact("Issue size", issueSize(v.detail?.issueSize), Modifier.weight(1f))
            Fact("Registrar", v.registrar?.name ?: v.detail?.registrar ?: "—", Modifier.weight(1f))
        }
    }
}

/** "Approx 360.76 Cr 1,88,87,738 Equity Shares" -> "₹360.76 Cr" */
private fun issueSize(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    val m = Regex("""([\d,.]+)\s*Cr""", RegexOption.IGNORE_CASE).find(raw)
    return if (m != null) "₹${m.groupValues[1]} Cr" else raw.substringBefore("/").removePrefix("Approx").trim()
}

@Composable
private fun subColor(x: Double?): Color = when {
    x == null -> Color.Unspecified
    x >= 10 -> Palette.gain()
    x >= 1 -> MaterialTheme.colorScheme.onSurface
    else -> Palette.loss()
}

@Composable
private fun AllotmentPanel(v: IpoView, panCount: Int, applied: Boolean, onToggleApplied: () -> Unit, onCheck: () -> Unit) {
    Panel {
        SectionTitle("Allotment")
        val a = v.allotment
        val est = if (v.allotmentEstimated) " (expected)" else ""
        Text(
            if (a == null) "Allotment date not announced yet" else "${Fmt.dw(a)}, ${Fmt.rel(a)}$est",
            style = MaterialTheme.typography.bodyLarge,
        )
        val auto = AutoAllotment.isAutomatic(v)
        Text(
            if (auto) "${v.registrar?.name} results are checked automatically for every saved PAN"
            else "Checked on ${v.registrar?.name ?: "the BSE/NSE allotment pages"}; it needs a captcha, so the app fills everything else",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.muted(),
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            if (panCount > 0) "Check allotment for $panCount PAN card${if (panCount > 1) "s" else ""}" else "Check allotment",
            onCheck,
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        SecondaryButton(if (applied) "Marked as applied, tap to undo" else "I applied for this IPO", onToggleApplied, Modifier.fillMaxWidth())
    }
}

@Composable
private fun TimelinePanel(v: IpoView) {
    val t = today()
    val steps: List<Triple<String, LocalDate?, Boolean>> = listOf(
        Triple("IPO opens", v.open, false),
        Triple("IPO closes", v.close, false),
        Triple("Allotment", v.allotment, v.allotmentEstimated),
        Triple("Refunds", v.refund, false),
        Triple("Shares in demat", v.demat, false),
        Triple("Listing", v.listing, v.listingEstimated),
    ).filter { it.second != null || it.first == "IPO opens" || it.first == "Listing" }
    val dotDone = MaterialTheme.colorScheme.primary
    val dotToday = Palette.today()
    val dotLater = Palette.idle()
    Panel {
        SectionTitle("Timeline")
        steps.forEachIndexed { i, (label, date, est) ->
            val color = when {
                date == null -> dotLater
                date == t -> dotToday
                date.isBefore(t) -> dotDone
                else -> dotLater
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.width(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Dot(color, Modifier.padding(top = 8.dp))
                    if (i < steps.lastIndex) {
                        Box(Modifier.width(1.dp).height(36.dp).background(Palette.hairline()))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (date != null && date.isAfter(t)) Palette.secondary() else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (date == null) "To be announced" else Fmt.dw(date) + if (est) " (expected)" else "",
                        style = MaterialTheme.typography.bodyMedium.merge(Figures),
                        color = if (date == t) dotToday else MaterialTheme.colorScheme.onSurface,
                    )
                    if (date != null) {
                        Text(Fmt.rel(date), style = MaterialTheme.typography.labelSmall, color = Palette.muted())
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionPanel(rows: List<SubRow>) {
    Panel {
        SectionTitle("Subscription by investor type")
        rows.forEachIndexed { i, r ->
            val x = TextParse.numbers(r.times).firstOrNull()
            val total = r.category.lowercase().startsWith("total")
            Column(Modifier.padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.category,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (total) FontWeight.Medium else FontWeight.Normal,
                        color = if (total) MaterialTheme.colorScheme.onSurface else Palette.secondary(),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        r.times,
                        style = MaterialTheme.typography.titleMedium.merge(Figures),
                        color = if (total) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (x != null) {
                    val frac = (ln(1 + x) / ln(101.0)).toFloat().coerceIn(0.02f, 1f)
                    val barColor = if (total) MaterialTheme.colorScheme.primary else Palette.idle()
                    Box(
                        Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(Palette.raised()),
                    ) {
                        Box(Modifier.fillMaxWidth(frac).height(4.dp).clip(RoundedCornerShape(2.dp)).background(barColor))
                    }
                }
            }
            if (total && i < rows.lastIndex) HorizontalDivider(color = Palette.hairline())
        }
        Text(
            "Bars use a log scale, so 1x, 10x and 100x are evenly spaced",
            style = MaterialTheme.typography.labelSmall,
            color = Palette.muted(),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun GmpPanel(points: List<GmpPoint>) {
    Panel {
        SectionTitle("How the GMP moved")
        GmpChart(points)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(points.first().label, style = MaterialTheme.typography.labelSmall, color = Palette.muted(), modifier = Modifier.weight(1f))
            Text(points.last().label, style = MaterialTheme.typography.labelSmall, color = Palette.muted())
        }
        Spacer(Modifier.height(8.dp))
        val recent = points.takeLast(5).reversed()
        recent.forEachIndexed { i, p ->
            KeyValueRow(p.label, Fmt.signedRupee(p.gmp), valueColor = gmpColor(p.gmp), divider = i < recent.lastIndex)
        }
    }
}

@Composable
private fun GmpChart(points: List<GmpPoint>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(120.dp).padding(vertical = 8.dp)) {
        if (points.size < 2) return@Canvas
        val vals = points.map { it.gmp.toFloat() }
        val mn = min(vals.min(), 0f)
        val mx = max(vals.max(), mn + 1f)
        val stepX = size.width / (vals.size - 1)
        fun y(v: Float) = size.height - (v - mn) / (mx - mn) * size.height
        drawLine(grid, Offset(0f, y(0f)), Offset(size.width, y(0f)), strokeWidth = 1.dp.toPx())
        val path = Path()
        vals.forEachIndexed { i, v -> if (i == 0) path.moveTo(0f, y(v)) else path.lineTo(i * stepX, y(v)) }
        drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(line, 4.dp.toPx(), Offset((vals.size - 1) * stepX, y(vals.last())))
    }
}
