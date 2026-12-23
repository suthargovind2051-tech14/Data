package com.cricketcoach.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cricketcoach.app.data.Profile
import com.cricketcoach.app.ui.components.Btn
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type

/** First launch: batting hand, watch wrist, bowling arm. Every number in the app depends on these. */
@Composable
fun OnboardingScreen(start: Profile, restore: @Composable () -> Unit = {}, onDone: (Profile) -> Unit) {
    val p = LocalPal.current
    var step by remember { mutableIntStateOf(0) }
    var prof by remember { mutableStateOf(start) }
    Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { i -> Box(Modifier.height(4.dp).weight(1f).clip(RoundedCornerShape(2.dp)).background(if (i <= step) p.act else p.tr)) }
        }
        Spacer(Modifier.height(28.dp))
        AnimatedContent(step, label = "onboarding") { s ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (s) {
                    0 -> Question("1 of 3", "How do you bat?", "Everything is mirrored for your side.",
                        Option("Right-handed", "Stand with your left shoulder to the bowler", prof.rightHanded) { d -> drawBatter(d, false) },
                        Option("Left-handed", "Stand with your right shoulder to the bowler", !prof.rightHanded) { d -> drawBatter(d, true) },
                    ) { first -> prof = prof.copy(rightHanded = first); step = 1 }.also { restore() }
                    1 -> Question("2 of 3", "Which wrist is the watch on?", "Detection reads your swing from this wrist.",
                        Option("Left wrist", if (prof.rightHanded) "Your top hand when batting. Best accuracy." else "Your bottom hand when batting", prof.leftWrist) { d -> drawWrist(d, true) },
                        Option("Right wrist", if (!prof.rightHanded) "Your top hand when batting. Best accuracy." else "Your bottom hand when batting", !prof.leftWrist) { d -> drawWrist(d, false) },
                    ) { first -> prof = prof.copy(leftWrist = first); step = 2 }
                    2 -> Question("3 of 3", "Which arm do you bowl with?", "Pace needs the watch on your bowling arm.",
                        Option("Right arm", if (!prof.leftWrist) "Watch on bowling arm: pace measured" else "Watch on front arm: balls, run-up, rhythm", prof.rightArm) { d -> drawArm(d, false) },
                        Option("Left arm", if (prof.leftWrist) "Watch on bowling arm: pace measured" else "Watch on front arm: balls, run-up, rhythm", !prof.rightArm) { d -> drawArm(d, true) },
                    ) { first -> prof = prof.copy(rightArm = first); step = 3 }
                    else -> Summary(prof)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) Btn("Back", Modifier.weight(1f), p.sf2, p.tx) { step-- }
            if (step == 3) Btn("Let's play", Modifier.weight(2f)) { onDone(prof.copy(onboarded = true)) }
        }
    }
}

private class Option(val title: String, val sub: String, val selected: Boolean, val art: (DrawScope) -> Unit)

@Composable
private fun Question(kicker: String, title: String, sub: String, a: Option, b: Option, onPick: (Boolean) -> Unit) {
    val p = LocalPal.current
    Text(kicker, style = Type.strong(14), color = p.mu)
    Text(title, style = Type.wide(30), color = p.tx)
    Text(sub, color = p.mu, style = Type.text(14))
    Spacer(Modifier.height(6.dp))
    listOf(a to true, b to false).forEach { (o, first) ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (o.selected) p.act.copy(alpha = .12f) else p.sf)
            .border(2.dp, if (o.selected) p.act else p.line, RoundedCornerShape(22.dp)).clickable(role = Role.Button) { onPick(first) }
            .semantics { contentDescription = o.title + ". " + o.sub }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(p.sf2), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(48.dp)) { o.art(this) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(o.title, color = p.tx, style = Type.strong(17))
                Text(o.sub, color = p.mu, style = Type.text(13))
            }
            Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (o.selected) p.act else p.mu, CircleShape).padding(5.dp)) {
                if (o.selected) Box(Modifier.fillMaxSize().clip(CircleShape).background(p.act))
            }
        }
    }
}

@Composable
private fun Summary(prof: Profile) {
    val p = LocalPal.current
    Text("All set", style = Type.strong(14), color = p.mu)
    Text("Here's what you'll get", style = Type.wide(30), color = p.tx)
    val rows = listOf(
        Triple("Batting", if (prof.rightHanded) "Right-handed" else "Left-handed", if (prof.onTopHand) "Watch on your top hand, the best place: timing, shot type and bat speed." else "Watch on your bottom hand. It works, but your top hand reads swings better."),
        Triple("Bowling", if (prof.rightArm) "Right arm" else "Left arm", if (prof.onBowlingArm) "Watch on your bowling arm: balls, run-up, rhythm and estimated pace." else "Watch on your front arm: balls, run-up and rhythm. No pace, because the front arm can't show it."),
        Triple("First thing to do", "2 minutes", "On the watch, tap the three dots, then Teach my shots. It learns how you play each one."),
    )
    rows.forEach { (t, v, d) ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(20.dp)).padding(16.dp)) {
            Row { Text(t, color = p.mu, style = Type.text(13), modifier = Modifier.weight(1f)); Text(v, color = p.act, style = Type.strong(13)) }
            Text(d, color = p.tx, style = Type.text(14), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

// ---- tiny illustrations ----
private val INK = Color(0xFFA1A1AA); private val VOLT = Color(0xFFF5F5F7)
private fun drawBatter(d: DrawScope, lefty: Boolean) = with(d) {
    scale(if (lefty) -1f else 1f, 1f) {
        val s = size.width; val st = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(INK, s * .1f, Offset(s * .42f, s * .16f))
        drawLine(INK, Offset(s * .42f, s * .27f), Offset(s * .42f, s * .62f), 3.dp.toPx(), StrokeCap.Round)
        drawLine(INK, Offset(s * .42f, s * .62f), Offset(s * .3f, s * .95f), 3.dp.toPx(), StrokeCap.Round)
        drawLine(INK, Offset(s * .42f, s * .62f), Offset(s * .56f, s * .95f), 3.dp.toPx(), StrokeCap.Round)
        drawLine(VOLT, Offset(s * .5f, s * .42f), Offset(s * .82f, s * .9f), 5.dp.toPx(), StrokeCap.Round)
        drawArc(INK, 200f, 90f, false, Offset(s * .3f, s * .3f), Size(s * .3f, s * .3f), style = st)
    }
}
private fun drawWrist(d: DrawScope, left: Boolean) = with(d) {
    scale(if (left) 1f else -1f, 1f) {
        val s = size.width
        drawRoundRect(INK, Offset(s * .05f, s * .38f), Size(s * .9f, s * .24f), androidx.compose.ui.geometry.CornerRadius(30f))
        drawCircle(VOLT, s * .17f, Offset(s * .62f, s * .5f))
        drawCircle(Color(0xFF050607), s * .12f, Offset(s * .62f, s * .5f))
        drawLine(VOLT, Offset(s * .62f, s * .5f), Offset(s * .68f, s * .44f), 2.dp.toPx(), StrokeCap.Round)
    }
}
private fun drawArm(d: DrawScope, left: Boolean) = with(d) {
    scale(if (left) -1f else 1f, 1f) {
        val s = size.width; val st = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(INK, s * .1f, Offset(s * .45f, s * .2f))
        drawLine(INK, Offset(s * .45f, s * .3f), Offset(s * .45f, s * .7f), 3.dp.toPx(), StrokeCap.Round)
        drawArc(VOLT, 200f, 250f, false, Offset(s * .2f, s * .05f), Size(s * .6f, s * .6f), style = st)
        drawCircle(Color(0xFFC4301F), s * .07f, Offset(s * .78f, s * .18f))
    }
}
