package com.keval.vids.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ROWS = listOf("1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm")

/** The app's own keyboard for the car's screen: whether the phone's keyboard shows there isn't up to the app. */
@Composable
fun CarKeys(text: String, onText: (String) -> Unit, onSearch: () -> Unit) {
    // Lower keys on a low screen, so all five rows and the search line fit.
    val tall = ((LocalConfiguration.current.screenHeightDp - 56 - 40) / 5).coerceIn(28, 46).dp
    Column(Modifier.fillMaxWidth().background(V.sheet).navigationBarsPadding().padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ROWS.forEachIndexed { i, row ->
            Row(Modifier.widthIn(max = 900.dp).fillMaxWidth().height(tall).padding(horizontal = if (i == 2) 26.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { c -> Key(c.toString()) { onText(text + c) } }
                if (i == 3) Key("Delete", Icons.AutoMirrored.Outlined.Backspace, 1.6f) { onText(text.dropLast(1)) }
            }
        }
        Row(Modifier.widthIn(max = 900.dp).fillMaxWidth().height(tall), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key("Space", weight = 4f) { if (text.isNotEmpty()) onText("$text ") }
            Key("Search", Icons.Outlined.Search, 1.6f, strong = true, onClick = onSearch)
        }
    }
}

@Composable
private fun RowScope.Key(label: String, icon: ImageVector? = null, weight: Float = 1f, strong: Boolean = false, onClick: () -> Unit) {
    val ink: Color = if (strong) V.onInk else V.ink
    Box(
        Modifier.weight(weight).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(if (strong) V.on else V.chip).clickable(onClick = onClick).semantics { contentDescription = "Key $label" },
        contentAlignment = Alignment.Center,
    ) { if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(24.dp)) else Text(label, style = Type.body.copy(fontSize = 19.sp), color = ink) }
}
