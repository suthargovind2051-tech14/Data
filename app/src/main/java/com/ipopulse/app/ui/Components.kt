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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ipopulse.app.data.DataTable
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.today

/** The indigo header band. It runs under the status bar. */
@Composable
fun Band(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .statusBarsPadding(),
        content = content,
    )
}

/** Small outlined tag, e.g. "SME" or "Closes today". */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (filled) Modifier.background(color.copy(alpha = 0.14f))
                else Modifier.border(BorderStroke(1.dp, color.copy(alpha = 0.55f)), RoundedCornerShape(6.dp))
            )
            .padding(horizontal = 7.dp, vertical = 2.dp),
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

/** A white sheet on the grey page. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(padding.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun Fact(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.muted(), maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge.merge(Figures),
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: Color = Color.Unspecified, bold: Boolean = false, divider: Boolean = true) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.muted(), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
                color = valueColor,
                modifier = Modifier.weight(1.3f),
            )
        }
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun ExpandPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 2)
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (open) "Collapse" else "Expand",
                    tint = Palette.muted(),
                )
            }
            if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { content() }
        }
    }
}

@Composable
fun DataTableView(t: DataTable) {
    val twoCol = t.headers.size <= 2 && t.rows.all { it.size <= 2 }
    if (twoCol) {
        if (t.headers.size == 2) KeyValueRow(t.headers[0], t.headers[1], bold = true)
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
    Row(Modifier.padding(vertical = 7.dp)) {
        cells.forEachIndexed { i, c ->
            Text(
                c,
                modifier = Modifier.width(if (i == 0) 180.dp else 116.dp).padding(end = 12.dp),
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium.merge(Figures),
                fontWeight = if (header || i == 0) FontWeight.SemiBold else FontWeight.Normal,
                color = if (header) Palette.muted() else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted())
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---------- IPO wording and colours ----------

@Composable
fun gmpColor(g: Double?): Color = when {
    g == null || g == 0.0 -> Palette.muted()
    g > 0 -> Palette.gain()
    else -> Palette.loss()
}

@Composable
fun phaseColor(v: IpoView): Color {
    val t = today()
    return when (v.phase) {
        Phase.OPEN -> if (v.close == t) Palette.today() else Palette.gain()
        Phase.UPCOMING -> MaterialTheme.colorScheme.primary
        Phase.CLOSED -> Palette.today()
        Phase.LISTED -> Palette.muted()
    }
}

/** What is happening with this IPO right now, in plain words. */
fun statusLine(v: IpoView): String {
    val t = today()
    return when (v.phase) {
        Phase.OPEN -> if (v.close == t) "Closes today" else "Open till ${Fmt.dw(v.close)}"
        Phase.UPCOMING -> if (v.open == null) "Dates not announced" else "Opens ${Fmt.dw(v.open)}"
        Phase.CLOSED -> when {
            v.listing == t -> "Lists today"
            v.allotment == t -> "Allotment today"
            v.allotment?.isAfter(t) == true -> "Allotment ${Fmt.dw(v.allotment)}"
            else -> "Lists ${Fmt.dw(v.listing)}"
        }
        Phase.LISTED -> "Listed ${Fmt.dy(v.listing)}"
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
