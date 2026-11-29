package com.ipopulse.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.Countdown
import com.ipopulse.app.data.DataTable
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.today

// Radii: controls 10, cards/panels 16, tags 6. Spacing on a 4px grid.
val ControlShape = RoundedCornerShape(10.dp)
val CardShape = RoundedCornerShape(16.dp)
val TagShape = RoundedCornerShape(6.dp)

/** Quiet page header: title, one line of context, and up to two icon actions. */
@Composable
fun PageHeader(title: String, subtitle: String?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted())
        }
        actions()
    }
}

@Composable
fun ActionIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(ControlShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(22.dp), tint = Palette.secondary())
    }
}

/** Keeps scrolled content from running under the status bar (and, optionally, the navigation buttons). */
@Composable
fun SystemBarScrims(bottom: Boolean = false) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(bg).align(Alignment.TopCenter))
        if (bottom) {
            Box(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(bg).align(Alignment.BottomCenter))
        }
    }
}

/** Signature detail: a small status dot. */
@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(color))
}

/** Current time, refreshed every [periodMs] while on screen. */
@Composable
fun rememberNow(periodMs: Long = 1000L): Long {
    val now by produceState(System.currentTimeMillis(), periodMs) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun StatusLine(v: IpoView, modifier: Modifier = Modifier) {
    // Tick every second only when a countdown is showing.
    val live = v.phase == Phase.OPEN || v.phase == Phase.UPCOMING
    val now = if (live) rememberNow(1000L) else System.currentTimeMillis()
    val urgent = v.phase == Phase.OPEN && (Countdown.left(Countdown.closesAt(v), now) ?: Long.MAX_VALUE) < 86_400_000L
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Dot(if (urgent) Palette.today() else statusColor(v))
        Spacer(Modifier.width(8.dp))
        // The visible text ticks; screen readers get one steady sentence instead of an update every second.
        val steady = remember(v.id, v.phase) {
            when (v.phase) {
                Phase.OPEN -> "Bidding closes at 5 PM on ${Fmt.dw(v.close)}"
                Phase.UPCOMING -> if (v.open != null) "Bidding opens at 10 AM on ${Fmt.dw(v.open)}" else "Dates not announced"
                else -> statusLine(v)
            }
        }
        Text(
            statusLine(v, now),
            style = MaterialTheme.typography.bodySmall.merge(Figures),
            color = if (urgent) Palette.today() else Palette.secondary(),
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { contentDescription = steady },
        )
    }
}

/** Quiet tag for meta such as "SME". */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), TagShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = Palette.muted(),
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
    )
}

/** Card on the page: white with a hairline. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Int = 20, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Palette.hairline()),
    ) {
        Column(Modifier.padding(padding.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun Fact(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.muted(), maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.merge(Figures),
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: Color = Color.Unspecified, strong: Boolean = false, divider: Boolean = true) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.secondary(), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (strong) FontWeight.Medium else FontWeight.Normal,
                color = valueColor,
                modifier = Modifier.weight(1.3f),
            )
        }
        if (divider) HorizontalDivider(color = Palette.hairline())
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.heightIn(min = 48.dp).clip(ControlShape)
            .background(if (enabled) c.primary else c.primary.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = c.onPrimary, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 44.dp).clip(ControlShape)
            .background(Palette.raised())
            .border(BorderStroke(1.dp, Palette.hairline()), ControlShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

/** Filter or option control: the selected one gets a surface step and a hairline. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier.clip(ControlShape)
            .then(
                if (selected) Modifier.background(MaterialTheme.colorScheme.surface)
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), ControlShape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) MaterialTheme.colorScheme.onSurface else Palette.secondary(),
        maxLines = 1,
    )
}

@Composable
fun ExpandPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Palette.hairline()),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 2)
                Icon(
                    if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (open) "Collapse" else "Expand",
                    tint = Palette.muted(),
                    modifier = Modifier.size(20.dp),
                )
            }
            if (open) Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) { content() }
        }
    }
}

@Composable
fun DataTableView(t: DataTable) {
    val twoCol = t.headers.size <= 2 && t.rows.all { it.size <= 2 }
    if (twoCol) {
        if (t.headers.size == 2) KeyValueRow(t.headers[0], t.headers[1], strong = true)
        t.rows.forEachIndexed { i, r ->
            KeyValueRow(r.getOrElse(0) { "" }, r.getOrElse(1) { "" }, divider = i < t.rows.lastIndex)
        }
        return
    }
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        if (t.headers.isNotEmpty()) TableLine(t.headers, header = true)
        t.rows.forEach { TableLine(it, header = false) }
    }
}

@Composable
private fun TableLine(cells: List<String>, header: Boolean) {
    Row(Modifier.padding(vertical = 8.dp)) {
        cells.forEachIndexed { i, c ->
            Text(
                c,
                modifier = Modifier.width(if (i == 0) 176.dp else 116.dp).padding(end = 12.dp),
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium.merge(Figures),
                fontWeight = if (i == 0 && !header) FontWeight.Medium else FontWeight.Normal,
                color = if (header) Palette.muted() else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted())
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedTrackColor = Palette.raised(),
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )
    }
}

// ---------- IPO wording and colours ----------

@Composable
fun gmpColor(g: Double?): Color = when {
    g == null || g == 0.0 -> MaterialTheme.colorScheme.onSurface
    g > 0 -> Palette.gain()
    else -> Palette.loss()
}

@Composable
fun statusColor(v: IpoView): Color {
    val t = today()
    return when {
        v.phase == Phase.OPEN && v.close == t -> Palette.today()
        v.phase == Phase.OPEN -> Palette.gain()
        v.phase == Phase.CLOSED && (v.allotment == t || v.listing == t) -> Palette.today()
        else -> Palette.idle()
    }
}

/** What is happening with this IPO right now, in plain words. */
fun statusLine(v: IpoView, nowMs: Long = System.currentTimeMillis()): String {
    val t = today()
    return when (v.phase) {
        Phase.OPEN -> {
            val left = Countdown.left(Countdown.closesAt(v), nowMs)
            when {
                left == null -> "Bidding closed"
                left < 86_400_000L -> "Closes in ${Countdown.format(left)}"
                else -> "Open till ${Fmt.dw(v.close)}, ${Countdown.format(left)} left"
            }
        }
        Phase.UPCOMING -> {
            val left = Countdown.left(Countdown.opensAt(v), nowMs)
            when {
                v.open == null -> "Dates not announced"
                left != null && left < 86_400_000L -> "Opens in ${Countdown.format(left)}"
                else -> "Opens ${Fmt.dw(v.open)}"
            }
        }
        Phase.CLOSED -> when {
            v.listing == t -> "Lists today"
            v.allotment == t -> "Allotment today"
            v.allotment?.isAfter(t) == true -> "Allotment ${Fmt.dw(v.allotment)}"
            else -> "Lists ${Fmt.dw(v.listing)}"
        }
        Phase.LISTED -> "Listed ${Fmt.dw(v.listing)}"
    }
}

fun openUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun shareText(ctx: Context, text: String) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ctx.startActivity(Intent.createChooser(send, "Share IPO").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
