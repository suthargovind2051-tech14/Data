@file:OptIn(ExperimentalMaterial3Api::class)
package app.cricfy.ui

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cricfy.R
import app.cricfy.app
import app.cricfy.core.initials
import app.cricfy.core.stableHash
import app.cricfy.data.ApiError
import app.cricfy.data.MatchPerson
import app.cricfy.data.Me
import app.cricfy.data.Person
import app.cricfy.data.Repo
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable fun tr(@StringRes id: Int, vararg a: Any): String = stringResource(id, *a)
@Composable fun trn(@PluralsRes id: Int, n: Int, vararg a: Any): String = pluralStringResource(id, n, *a)

val LocalRepo = staticCompositionLocalOf<Repo> { error("no repo") }
val feel: Feel @Composable get() = LocalContext.current.app.feel

val CardShape = RoundedCornerShape(20.dp)
val ButtonShape = RoundedCornerShape(14.dp)

// ---------- actions ----------

/** Runs one thing at a time. A second tap while it runs does nothing. The work goes on if the screen closes. */
@Stable class Act(private val repo: Repo) {
    var busy by mutableStateOf<Any?>(null); private set
    var error by mutableStateOf<Throwable?>(null)
    fun clear() { error = null }
    fun <T> run(key: Any = Unit, quiet: Boolean = false, done: (T) -> Unit = {}, block: suspend () -> Result<T>) {
        if (busy != null) return
        busy = key; error = null
        repo.scope.launch(kotlinx.coroutines.Dispatchers.Main.immediate) {
            try { block().onSuccess(done).onFailure { error = it; if (!quiet) repo.say(repo.explain(it)) } } finally { busy = null }
        }
    }
    fun fieldError(name: String): String? = (error as? ApiError)?.takeIf { it.field == name }?.message
}
@Composable fun rememberAct(): Act { val r = LocalRepo.current; return remember { Act(r) } }

// ---------- buttons ----------

fun Modifier.tap(shape: Shape = CardShape, enabled: Boolean = true, label: String? = null, role: Role = Role.Button, shrink: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (down && shrink && !LocalStill.current) .97f else 1f, tween(100), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }.clip(shape).clickable(src, ripple(), enabled, label, role, onClick)
}

enum class Kind { Primary, Soft, In, Out, OutSoft, Plain }

@Composable fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.Primary, icon: ImageVector? = null, busy: Boolean = false, enabled: Boolean = true, height: Dp = 52.dp, pad: Dp = 20.dp) {
    val p = pal
    val (bg, fg) = when (kind) {
        Kind.Primary -> p.primary to p.onPrimary; Kind.Soft -> p.raised to p.ink; Kind.In -> p.yes to p.onYes; Kind.Out -> p.no to p.onNo
        Kind.OutSoft -> p.noSoft to p.no; Kind.Plain -> Color.Transparent to p.primary
    }
    val on = enabled && !busy
    Row(
        modifier.tap(ButtonShape, on, onClick = onClick).background(if (enabled) bg else p.raised).heightIn(min = height).padding(horizontal = if (kind == Kind.Plain) 12.dp else pad, vertical = 10.dp)
            .semantics { if (busy) stateDescription = "…" },
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        val c = if (enabled) fg else p.ink2
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), c, 2.5.dp) else if (icon != null) Ico(icon, null, size = 20.dp, tint = c)
        if (busy || icon != null) Spacer(Modifier.width(8.dp))
        Text(text, color = c, style = Type.button, textAlign = TextAlign.Center)
    }
}
@Composable fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = pal.ink, bg: Color = Color.Transparent, enabled: Boolean = true) =
    Box(modifier.size(48.dp).tap(CircleShape, enabled, onClick = onClick).background(bg).semantics { contentDescription = label }, Alignment.Center) { Ico(icon, null, tint = if (enabled) tint else pal.ink2) }

// ---------- cards, chips, rows ----------

fun Modifier.panel(shape: Shape = CardShape, color: Color? = null): Modifier = composed {
    val p = pal
    (if (p.dark) this else dropShadow(shape, Shadow(radius = 20.dp, color = Color(0xFF0B1437).copy(alpha = .08f), offset = DpOffset(0.dp, 6.dp)))).clip(shape).background(color ?: p.surface)
}
@Composable fun Panel(modifier: Modifier = Modifier, pad: Dp = 16.dp, onClick: (() -> Unit)? = null, color: Color? = null, content: @Composable ColumnScope.() -> Unit) =
    Column((if (onClick != null) modifier.panel(color = color).tap(CardShape, onClick = onClick) else modifier.panel(color = color)).fillMaxWidth().padding(pad), content = content)

@Composable fun Chip(text: String, icon: ImageVector? = null, fg: Color = pal.ink, bg: Color = pal.raised, modifier: Modifier = Modifier) =
    Row(modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ico(icon, null, size = 16.dp, tint = fg); Spacer(Modifier.width(5.dp)) }
        Text(text, color = fg, style = Type.small)
    }
@Composable fun ChipIn(t: String) = Chip(t, Ic.check, pal.yes, pal.yesSoft)
@Composable fun ChipOut(t: String) = Chip(t, Ic.close, pal.no, pal.noSoft)
@Composable fun ChipWait(t: String) = Chip(t, Ic.clock, pal.wait, pal.waitSoft)

/** A choice that can be on or off, with a tick as well as a colour. */
@Composable fun Pick(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = pal
    Row(modifier.heightIn(min = 48.dp).tap(ButtonShape, role = Role.RadioButton, onClick = onClick).background(if (on) p.primary else p.raised).padding(horizontal = 14.dp, vertical = 8.dp).semantics { selected = on },
        Arrangement.Center, Alignment.CenterVertically) {
        if (on) { Ico(Ic.check, null, size = 18.dp, tint = p.onPrimary); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (on) p.onPrimary else p.ink, style = Type.button, textAlign = TextAlign.Center)
    }
}
@Composable fun Tick(on: Boolean, modifier: Modifier = Modifier) {
    val p = pal
    Box(modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(if (on) p.primary else Color.Transparent).border(2.dp, if (on) p.primary else p.ink2, RoundedCornerShape(8.dp)), Alignment.Center) { if (on) Ico(Ic.check, null, size = 18.dp, tint = p.onPrimary) }
}
@Composable fun SwitchRow(title: String, text: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).tap(ButtonShape, role = Role.Switch, shrink = false) { onChange(!on) }.padding(vertical = 8.dp).semantics(mergeDescendants = true) { toggleableState = androidx.compose.ui.state.ToggleableState(on) }, verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { Text(title, style = Type.strong); if (text != null) Text(text, style = Type.small, color = pal.ink2) }
    Spacer(Modifier.width(12.dp))
    Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = pal.primary, checkedThumbColor = pal.onPrimary, uncheckedTrackColor = pal.raised, uncheckedThumbColor = pal.ink2, uncheckedBorderColor = pal.ink2))
}
@Composable fun LinkRow(icon: ImageVector, title: String, text: String? = null, color: Color = pal.ink, trailing: @Composable (() -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).tap(ButtonShape, shrink = false, onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Ico(icon, null, tint = color); Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) { Text(title, style = Type.strong, color = color); if (text != null) Text(text, style = Type.small, color = pal.ink2) }
    if (trailing != null) trailing() else Ico(Ic.next, null, size = 20.dp, tint = pal.ink2)
}
@Composable fun Line() = HorizontalDivider(color = pal.line)
@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier, count: Int? = null, action: @Composable (() -> Unit)? = null) = FlowRow(modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(text, Modifier.semantics { heading() }, style = Type.heading); if (count != null) { Spacer(Modifier.width(8.dp)); Chip("$count") } }
    action?.invoke()
}
/** Two buttons side by side, or one above the other when the text is large. */
@Composable fun Duo(modifier: Modifier = Modifier, first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (LocalDensity.current.fontScale > 1.4f) Column(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { first(Modifier.fillMaxWidth()); second(Modifier.fillMaxWidth()) }
    else Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { first(Modifier.weight(1f)); second(Modifier.weight(1f)) }
}
/** A line of help, a warning or an answer from the server. */
@Composable fun Note(text: String, icon: ImageVector = Ic.warn, fg: Color = pal.wait, bg: Color = pal.waitSoft, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) = Row(
    modifier.fillMaxWidth().clip(ButtonShape).background(bg).padding(horizontal = 14.dp, vertical = if (action != null) 4.dp else 14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Ico(icon, null, size = 20.dp, tint = fg); Spacer(Modifier.width(10.dp))
    Text(text, Modifier.weight(1f), color = pal.ink, style = Type.small.copy(fontSize = 14.sp, lineHeight = 20.sp)); action?.invoke()
}

// ---------- people ----------

private val AVATARS = listOf(0xFF1D3FD8, 0xFFB03A1A, 0xFF7A2FB8, 0xFF0B6E7A, 0xFFA3246B, 0xFF4B5FA8, 0xFF7B5410, 0xFF2D6A45).map { Color(it) }
fun avatarColor(key: String) = AVATARS[stableHash(key) % AVATARS.size]

@Composable fun Avatar(name: String, username: String?, url: String?, size: Dp = 44.dp, guest: Boolean = false, modifier: Modifier = Modifier, ring: Color = pal.ink2) {
    Box(modifier.size(size).then(if (guest) Modifier.drawBehind {
        drawCircle(ring, this.size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
    }.padding(3.dp) else Modifier).clip(CircleShape).background(avatarColor(username ?: name)), Alignment.Center) {
        val d = LocalDensity.current
        Text(initials(name), color = Color.White, style = Type.button.copy(fontSize = with(d) { (size * .36f).toSp() }, lineHeight = with(d) { (size * .42f).toSp() }), maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
        if (url != null) AsyncImage(LocalRepo.current.full(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
@Composable fun Avatar(p: Person, size: Dp = 44.dp, modifier: Modifier = Modifier) = Avatar(p.name, p.username, p.avatar, size, modifier = modifier)
@Composable fun Avatar(p: MatchPerson, size: Dp = 44.dp, modifier: Modifier = Modifier, ring: Color = pal.ink2) = Avatar(p.name, p.username, p.avatar, size, p.guest, modifier, ring)
@Composable fun Avatar(p: Me, size: Dp = 44.dp, modifier: Modifier = Modifier) = Avatar(p.name, p.username, p.avatar, size, modifier = modifier)

@Composable fun PersonRow(name: String, sub: String?, avatar: @Composable () -> Unit, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) = Row(
    (if (onClick != null) modifier.tap(ButtonShape, shrink = false, onClick = onClick) else modifier).fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    avatar(); Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) { Text(name, style = Type.strong); if (!sub.isNullOrEmpty()) Text(sub, style = Type.small, color = pal.ink2) }
    trailing()
}

// ---------- numbers ----------

/** Digits roll to their new value. */
@Composable fun Rolling(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    if (LocalStill.current) { Text(text, modifier, color, style = style); return }
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { i, ch ->
            key(text.length - i) {
                AnimatedContent(ch, transitionSpec = {
                    if (!targetState.isDigit()) fadeIn(tween(200)) togetherWith fadeOut(tween(200)) using SizeTransform(false)
                    else { val up = targetState > initialState; (slideInVertically(tween(400)) { if (up) it else -it } + fadeIn(tween(300))) togetherWith (slideOutVertically(tween(400)) { if (up) -it else it } + fadeOut(tween(300))) using SizeTransform(false) }
                }, label = "digit") { Text("$it", color = color, style = style, softWrap = false) }
            }
        }
    }
}

// ---------- typing ----------

@Composable fun Input(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, hint: String? = null, placeholder: String = "", keyboard: KeyboardType = KeyboardType.Text,
    ime: ImeAction = ImeAction.Next, prefix: String? = null, single: Boolean = true, visual: VisualTransformation = VisualTransformation.None, trailing: @Composable (() -> Unit)? = null, onDone: (() -> Unit)? = null, onLeave: (() -> Unit)? = null,
    options: KeyboardOptions = KeyboardOptions.Default,
) {
    val p = pal; val still = LocalStill.current
    val shake = remember { Animatable(0f) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(error) { if (error != null && !still) for (x in listOf(6f, -6f, 6f, -6f, 0f)) shake.animateTo(x, tween(60)) }
    Column(modifier.fillMaxWidth()) {
        Text(label, style = Type.small, color = p.ink2, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).graphicsLayer { translationX = shake.value * density }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (prefix != null) Box(Modifier.fillMaxHeight().heightIn(min = 52.dp).clip(ButtonShape).background(p.line).padding(horizontal = 14.dp), Alignment.Center) { Text(prefix, style = Type.strong) }
            val focus = LocalFocusManager.current
            BasicTextField(
                value, onChange, Modifier.weight(1f).onFocusChanged { if (focused && !it.isFocused) onLeave?.invoke(); focused = it.isFocused }.semantics { contentDescription = label; if (error != null) error(error) },
                textStyle = Type.body.copy(color = p.ink), singleLine = single, visualTransformation = visual, cursorBrush = SolidColor(p.primary),
                keyboardOptions = options.copy(keyboardType = keyboard, imeAction = if (single) ime else ImeAction.Default),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); onDone?.invoke() }),
                decorationBox = { inner ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(ButtonShape).background(p.raised).border(2.dp, if (error != null) p.no else if (focused) p.primary else Color.Transparent, ButtonShape).padding(start = 14.dp, end = if (trailing != null) 2.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).padding(vertical = 12.dp)) { if (value.isEmpty()) Text(placeholder, color = p.ink2); inner() }
                        trailing?.invoke()
                    }
                },
            )
        }
        val below = error ?: hint
        if (below != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (error != null) { Ico(Ic.warn, null, size = 16.dp, tint = p.no); Spacer(Modifier.width(6.dp)) }
            Text(below, Modifier.semantics { if (error != null) liveRegion = LiveRegionMode.Polite }, style = Type.small, color = if (error != null) p.no else p.ink2)
        }
    }
}

// ---------- empty, loading, error ----------

/** The app's ball. Also the picture on empty screens and the pull-down spinner. */
fun DrawScope.drawBall(center: Offset, r: Float, turn: Float = 32f) {
    drawCircle(Brush.radialGradient(0f to Color(0xFFFFA861), .55f to Color(0xFFF26A1B), 1f to Color(0xFFC2410C), center = center + Offset(-r * .28f, -r * .4f), radius = r * 1.6f), r, center)
    rotate(turn, center) {
        val w = r * .13f
        drawLine(Color.White, center + Offset(0f, -r * .96f), center + Offset(0f, r * .96f), w * 1.1f, StrokeCap.Round)
        val dash = PathEffect.dashPathEffect(floatArrayOf(r * .13f, r * .21f))
        for (x in listOf(-.3f, .3f)) drawLine(Color.White, center + Offset(r * x, -r * .85f), center + Offset(r * x, r * .85f), w, StrokeCap.Round, dash)
    }
}
enum class Scene { Turf, Friends, Venue, Coins, Bell }
@Composable fun SmallDrawing(scene: Scene, modifier: Modifier = Modifier) {
    val p = pal
    Canvas(modifier.size(148.dp, 104.dp)) {
        val u = size.width / 148f; fun o(x: Float, y: Float) = Offset(x * u, y * u)
        val line = Stroke(3 * u, cap = StrokeCap.Round); val soft = p.raised
        drawOval(soft, o(8f, 82f), Size(132 * u, 18 * u))
        when (scene) {
            Scene.Turf -> { // three stumps and a ball
                for (x in listOf(58f, 74f, 90f)) drawLine(p.primary, o(x, 34f), o(x, 90f), 5 * u, StrokeCap.Round)
                drawLine(p.primary, o(56f, 30f), o(73f, 30f), 4 * u, StrokeCap.Round); drawLine(p.primary, o(75f, 30f), o(92f, 30f), 4 * u, StrokeCap.Round); drawBall(o(116f, 80f), 11 * u)
            }
            Scene.Friends -> { for ((x, c) in listOf(52f to p.primary, 96f to p.yes)) { drawCircle(c, 13 * u, o(x, 38f), style = line); drawArc(c, 180f, 180f, false, o(x - 24, 62f), Size(48 * u, 50 * u), style = line) }; drawBall(o(74f, 82f), 8 * u) }
            Scene.Venue -> { drawRoundRect(p.turf, o(24f, 28f), Size(100 * u, 60 * u), androidx.compose.ui.geometry.CornerRadius(10 * u)); drawRoundRect(p.turfDark, o(48f, 48f), Size(52 * u, 20 * u), androidx.compose.ui.geometry.CornerRadius(3 * u)); drawBall(o(74f, 30f), 11 * u) }
            Scene.Coins -> { for (i in 0..2) { drawOval(p.surface, o(44f, 70f - i * 13), Size(60 * u, 20 * u)); drawOval(p.primary, o(44f, 70f - i * 13), Size(60 * u, 20 * u), style = line) }; drawBall(o(118f, 82f), 8 * u) }
            Scene.Bell -> { drawArc(p.primary, 180f, 180f, false, o(52f, 24f), Size(44 * u, 46 * u), style = line); drawLine(p.primary, o(52f, 47f), o(46f, 74f), 3 * u, StrokeCap.Round); drawLine(p.primary, o(96f, 47f), o(102f, 74f), 3 * u, StrokeCap.Round); drawLine(p.primary, o(44f, 74f), o(104f, 74f), 3 * u, StrokeCap.Round); drawBall(o(74f, 84f), 7 * u) }
        }
    }
}
@Composable fun Empty(scene: Scene, text: String, button: String? = null, modifier: Modifier = Modifier, onClick: () -> Unit = {}) = Column(modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    SmallDrawing(scene); Spacer(Modifier.height(16.dp))
    Text(text, textAlign = TextAlign.Center, color = pal.ink2, modifier = Modifier.widthIn(max = 320.dp))
    if (button != null) { Spacer(Modifier.height(16.dp)); Btn(button, onClick) }
}
@Composable fun ErrorBox(text: String, onRetry: () -> Unit, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Ico(Ic.warn, null, size = 36.dp, tint = pal.wait); Spacer(Modifier.height(12.dp))
    Text(text, textAlign = TextAlign.Center, color = pal.ink2, modifier = Modifier.widthIn(max = 320.dp).semantics { liveRegion = LiveRegionMode.Polite }); Spacer(Modifier.height(16.dp))
    Btn(tr(R.string.try_again), onRetry, kind = Kind.Soft, icon = Ic.refresh)
}
/** Grey shapes in the place of the content, with a slow shimmer. */
@Composable fun Ghost(modifier: Modifier = Modifier, shape: Shape = CardShape) {
    val p = pal; val still = LocalStill.current
    val x = if (still) null else rememberInfiniteTransition(label = "shimmer").animateFloat(-1f, 2f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "x")
    Box(modifier.clip(shape).background(p.raised).drawBehind { x?.value?.let { v -> drawRect(Brush.linearGradient(listOf(Color.Transparent, p.surface.copy(alpha = .7f), Color.Transparent), Offset(size.width * v, 0f), Offset(size.width * (v + .5f), size.height * .3f))) } })
}
@Composable fun GhostRows(n: Int = 4) = Column(Modifier.semantics { contentDescription = "…" }, Arrangement.spacedBy(12.dp)) {
    repeat(n) { Row(verticalAlignment = Alignment.CenterVertically) { Ghost(Modifier.size(44.dp), CircleShape); Spacer(Modifier.width(12.dp)); Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Ghost(Modifier.size(150.dp, 16.dp), ButtonShape); Ghost(Modifier.size(90.dp, 12.dp), ButtonShape) } } }
}

// ---------- pages ----------

/** On first load items rise 12 dp, 30 ms apart, the first 8 only. */
fun Modifier.rise(index: Int): Modifier = composed {
    var done by rememberSaveable { mutableStateOf(false) }
    if (done || index >= 8 || LocalStill.current) return@composed this
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(250, 30 * index)); done = true }
    graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 12.dp.toPx() }
}

@Composable fun TopBar(title: String?, onBack: (() -> Unit)?, big: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = if (onBack != null) 8.dp else 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 52.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (onBack != null) IconBtn(Ic.back, tr(R.string.back), onBack)
    Text(title.orEmpty(), Modifier.weight(1f).padding(start = if (big) 0.dp else 4.dp).semantics { heading() }, style = if (big) Type.title else Type.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
    actions()
}

/** Every screen: a top bar, a list that can be pulled down, and the main button within reach of the thumb. */
@Composable fun Page(
    title: String?, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, bottom: @Composable (ColumnScope.() -> Unit)? = null, refresh: (suspend () -> Unit)? = null,
    state: LazyListState = rememberLazyListState(), gap: Dp = 12.dp, tab: Boolean = false, content: LazyListScope.() -> Unit,
) {
    val fade = stillFade()
    Column(Modifier.fillMaxSize().background(pal.bg).then(fade).then(if (tab) Modifier else Modifier.imePadding())) {
        // A big title that scrolls away, and then a small one in the bar.
        val scrolled by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 } }
        TopBar(if (tab || scrolled) title else null, onBack, tab, actions)
        OfflineBar()
        val list = @Composable {
            LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp + if (tab || bottom != null) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) { if (!tab && title != null) item("title") { Text(title, Modifier.fillMaxWidth().semantics { heading() }, style = Type.title) }; content() }
        }
        Box(Modifier.weight(1f).widthIn(max = 640.dp).align(Alignment.CenterHorizontally)) { if (refresh != null) Pull(refresh, list) else list() }
        if (bottom != null) Column(Modifier.fillMaxWidth().background(pal.surface).then(if (tab) Modifier else Modifier.navigationBarsPadding()).padding(horizontal = 20.dp, vertical = 12.dp).widthIn(max = 600.dp).align(Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp), content = bottom)
    }
}
/** With animations removed, a screen still arrives with a short fade. */
@Composable fun stillFade(): Modifier {
    if (!LocalStill.current) return Modifier
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { ownPace { a.animateTo(1f, tween(150)) } }
    return Modifier.graphicsLayer { alpha = a.value }
}

@Composable fun Pull(refresh: suspend () -> Unit, content: @Composable () -> Unit) {
    var on by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope(); val s = rememberPullToRefreshState()
    PullToRefreshBox(on, { on = true; scope.launch { try { refresh() } finally { on = false } } }, state = s, indicator = {
        val spin = if (on && !LocalStill.current) rememberInfiniteTransition(label = "ball").animateFloat(0f, 360f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "turn").value else s.distanceFraction * 220
        val y = s.distanceFraction.coerceIn(0f, 1.3f)
        if (y > 0.01f || on) Canvas(Modifier.align(Alignment.TopCenter).graphicsLayer { translationY = (if (on) 1f else y) * 56.dp.toPx() - 34.dp.toPx() }.size(34.dp)) { drawBall(center, size.width / 2, 32f + spin) }
    }) { content() }
}

@Composable fun OfflineBar() {
    val repo = LocalRepo.current; val off by repo.offline.collectAsState(); val snap by repo.snap.collectAsState()
    // Looked at again while it lasts, since either side can come back first.
    val phone by produceState(false, off) { while (off) { value = repo.phoneOnline(); kotlinx.coroutines.delay(3000) } }
    AnimatedVisibility(off) {
        Row(Modifier.fillMaxWidth().background(pal.waitSoft).padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Ico(Ic.clock, null, size = 16.dp, tint = pal.wait); Spacer(Modifier.width(8.dp))
            Text(snap.updatedAt?.let { tr(if (phone) R.string.no_answer_since else R.string.offline_since, app.cricfy.core.fmtTime(it)) } ?: tr(if (phone) R.string.no_answer else R.string.offline), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small)
        }
    }
}

// ---------- sheets ----------

@Composable fun Sheet(onClose: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onClose, sheetState = rememberModalBottomSheetState(true), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = pal.surface, contentColor = pal.ink, tonalElevation = 0.dp,
) {
    LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { if (title != null) Text(title, Modifier.semantics { heading() }, style = Type.heading); content() } }
    }
}
/** Asks first, and names the thing. */
@Composable fun Confirm(title: String, text: String?, yes: String, no: String, onNo: () -> Unit, busy: Boolean = false, danger: Boolean = true, extra: @Composable (() -> Unit)? = null, onYes: () -> Unit) = Sheet(onNo, title) {
    if (text != null) Text(text, color = pal.ink2)
    extra?.invoke()
    Btn(yes, onYes, Modifier.fillMaxWidth(), if (danger) Kind.Out else Kind.Primary, busy = busy)
    Btn(no, onNo, Modifier.fillMaxWidth(), Kind.Soft)
}

val springy = spring<Float>(dampingRatio = .6f, stiffness = 380f)
val calm = spring<Float>(dampingRatio = .8f, stiffness = 380f)
/** Runs a fade at normal speed even when the phone removes animations. */
suspend fun <T> ownPace(block: suspend () -> T): T = kotlinx.coroutines.withContext(object : androidx.compose.ui.MotionDurationScale { override val scaleFactor = 1f }) { block() }
