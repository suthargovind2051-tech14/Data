package com.keval.vids.ui

import com.keval.vids.VidsApp
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Search
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.keval.vids.data.Feeds

/**
 * The Video side's bars make room while you scroll down and are back as soon as you scroll up, as
 * on YouTube. They follow the finger, and only their drawing moves.
 */
class Bars : NestedScrollConnection {
    /** How far they're out of the way, 0 to 1. */
    var away by mutableFloatStateOf(0f)
        private set
    /** The way they go, in pixels. */
    var travel = 1f
    /** How far down the list is, as far as that's known. */
    private var depth = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f) {
            depth = (depth - consumed.y).coerceAtLeast(0f)
            away = (away - consumed.y / travel).coerceIn(0f, 1f)
        }
        return Offset.Zero
    }

    /** Never halfway, and never gone near the top, where that would leave a gap. */
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        go(if (away > 0.5f && depth >= travel) 1f else 0f)
        return Velocity.Zero
    }

    private suspend fun go(to: Float) { if (away != to) animate(away, to, animationSpec = tween(180, easing = Motion.IN)) { v, _ -> away = v } }

    suspend fun show() { depth = 0f; go(0f) }
}

private val MARK_ROW = 54.dp
private val TAB_ROW = 48.dp

/** The room a list under the [VideoHeader] leaves for it. */
val videoHeader: Dp @Composable get() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + MARK_ROW + TAB_ROW

const val SUBS = "Subs"

/** The Video side's head: the mark and the switch, and under them Home, your subscriptions and YouTube's topics as words in a row. */
@Composable
fun VideoHeader(model: AppModel, nav: Nav) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val names = listOf("Home", SUBS) + model.homeChips.filter { it != Feeds.ALL && it != "Home" && it != SUBS }.distinct()
    val on = if (nav.tab == 2) SUBS else if (model.homeChip == Feeds.ALL) "Home" else model.homeChip
    val bg = V.bg
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().graphicsLayer { translationY = -nav.bars.away * (MARK_ROW + TAB_ROW).toPx() }.background(bg)) {
            Spacer(Modifier.height(top))
            Row(Modifier.fillMaxWidth().height(MARK_ROW).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // With the ghost there's less room: smaller buttons, and on very narrow phones no mark.
                val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
                val ghost = VidsApp.app.settings.privateButton.flow.collectAsState().value
                if (!ghost || wide >= 356) { VidsMark(32.dp); Spacer(Modifier.width(10.dp)) }
                SideSwitch(nav)
                Spacer(Modifier.weight(1f))
                if (ghost && wide < 396) {
                    GhostButton(38.dp)
                    Box(Modifier.size(38.dp).press(to = 0.85f) { nav.push(Page.Notifications) }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Notifications, "Notifications", tint = V.ink) }
                    Box(Modifier.size(38.dp).press(to = 0.85f) { nav.push(Page.Search) }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Search, "Search", tint = V.ink) }
                } else {
                    GhostButton()
                    IconButton(onClick = { nav.push(Page.Notifications) }) { Icon(Icons.Outlined.Notifications, "Notifications", tint = V.ink) }
                    SearchAction(nav)
                }
            }
            val row = rememberLazyListState()
            // The one you're on is in sight.
            LaunchedEffect(on, names.size) { val i = names.indexOf(on); if (i >= 0 && row.layoutInfo.visibleItemsInfo.none { it.index == i }) row.scrollToItem(i) }
            LazyRow(Modifier.fillMaxWidth().height(TAB_ROW), state = row, contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                items(names, key = { it }) { name ->
                    val here = name == on
                    val spot by animateColorAsState(HERE(V.dark).let { if (here) it else it.copy(alpha = 0f) }, tween(220), label = "tab")
                    val ink by animateColorAsState(if (here) V.ink else V.ink2, tween(220), label = "tab ink")
                    Box(
                        Modifier.semantics { selected = here }.press(to = 0.93f) {
                            when (name) {
                                SUBS -> nav.goTab(2)
                                else -> { if (nav.tab != 0 || here) nav.goTab(0); model.homeChip = if (name == "Home") Feeds.ALL else name }
                            }
                        }.height(36.dp).clip(RoundedCornerShape(50)).background(spot).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(name, style = Type.chip.copy(fontWeight = if (here) FontWeight.Bold else FontWeight.Medium), color = ink, maxLines = 1) }
                }
            }
        }
        // The clock and the battery stay readable while the head is away.
        Spacer(Modifier.fillMaxWidth().height(top).background(bg))
    }
}

@Suppress("FunctionName")
private fun HERE(dark: Boolean) = if (dark) Color(0xFF33262A) else Color(0xFFF6E6E9)
