package com.cricketcoach.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.data.AppIcon
import com.cricketcoach.app.data.Profile
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.app.ui.theme.Light
import com.cricketcoach.app.ui.theme.Dark
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import com.cricketcoach.core.BallEvent

/** the player, the watch, and how far each number can be trusted */
@Composable
fun YouScreen(prof: Profile, lastPace: BallEvent?, checked: Pair<Int, Int>, recordings: Int, onChange: ((Profile) -> Profile) -> Unit, onCalibrate: (Double, Double) -> Unit, onSample: () -> Unit, hasSample: Boolean, onClearSample: () -> Unit,
              onResetShots: () -> Unit, onRedoSetup: () -> Unit, onShare: () -> Unit, onClearRecordings: () -> Unit, updates: @Composable () -> Unit = {}, backup: @Composable () -> Unit = {}, video: @Composable () -> Unit = {}) {
    val p = LocalPal.current
    Title("Cricket Coach", "You")
    Section("Look", "The watch follows") { LookPicker(prof.light) { v -> onChange { it.copy(light = v) } } }
    Panel(Modifier.padding(top = 18.dp)) {
        Pair2("You bat", "Right-handed", "Left-handed", prof.rightHanded) { v -> onChange { it.copy(rightHanded = v) } }
        Pair2("You bowl", "Right arm", "Left arm", prof.rightArm) { v -> onChange { it.copy(rightArm = v) } }
        Pair2("Watch on", "Left wrist", "Right wrist", prof.leftWrist) { v -> onChange { it.copy(leftWrist = v) } }
        Text((if (prof.onTopHand) "Batting: top hand, the best place." else "Batting: bottom hand. Your top hand reads better.") + " " + (if (prof.onBowlingArm) "Bowling: on your bowling arm, so pace can be estimated." else "Bowling: on your front arm, so everything except pace."), style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 14.dp))
    }

    Section("How far to trust each number", "A wrist sensor feels your swing. It can't see the ball.") {
        if (checked.second > 0) { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) { Text("${checked.first} of ${checked.second}", style = Type.num(40), color = p.tx); Text("shots named right, on the balls you checked", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(start = 14.dp)) } ; Line() }
        listOf(
            Triple("Balls counted", "Measured", "Only full swings from a still stance, or clear contact. Tap Not a ball if one slips in."),
            Triple("Early, on time, late", "Measured", "From when your wrist peaks against the jolt of the ball. Within 15 ms counts as on time, because the sensor can't split it finer."),
            Triple("Shot type", "Worked out", "From the angle of your swing. When it's a close call the app asks you instead of guessing."),
            Triple("Bat speed", "Estimate", "Wrist speed times the length of your bat. Fine for comparing your own balls, not for comparing with a speed gun."),
            Triple("Your swing in 3D", "Measured", "Your forearm's angle and timing come from the watch. Body, wrists and grip are drawn to fit."),
            Triple("Running", if (prof.gps) "GPS or estimate" else "Estimate", "Time and steps are measured. Speed comes from the watch's GPS when it has a signal, otherwise from your steps and height."),
            Triple("Bowling pace", if (prof.onBowlingArm) (if (prof.paceCalibrated) "Tuned estimate" else "Rough estimate") else "Not shown", if (prof.onBowlingArm) "Arm speed times a typical factor. Enter one speed gun reading below and it becomes yours." else "Needs the watch on your bowling arm."),
            Triple("Length", "From you", "You tap where it landed. The watch can't see it."),
            Triple("Where the ball went", "Not measured", "The 3D replay draws a typical path for the shot. It's never used in your numbers."),
        ).forEachIndexed { i, (a, b, c) -> if (i > 0) Line(); Column(Modifier.padding(vertical = 11.dp)) { Row { Text(a, style = Type.strong(16), color = p.tx, modifier = Modifier.weight(1f)); Text(b, style = Type.strong(14), color = p.mu2) }; Text(c, style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 2.dp)) } }
    }

    Section("Make it more accurate", "What really helps") {
        Text("Teach it your shots", style = Type.strong(17), color = p.tx); Text("On the watch: three dots, then Teach my shots. Five of each.", style = Type.text(15), color = p.mu2)
        Btn("Forget what it learned", Modifier.padding(top = 10.dp).fillMaxWidth(), p.sf, p.tx, onResetShots)
        Spacer(Modifier.height(20.dp)); Line(); Spacer(Modifier.height(16.dp))
        Text("Share your recordings", style = Type.strong(17), color = p.tx)
        Text(if (recordings == 0) "Every ball you play is saved as raw sensor readings, on this phone only. After a session you can send them to whoever tunes the app." else "$recordings raw recordings on this phone. Nothing leaves it unless you share it. Real swings are what the detection needs to get better.", style = Type.text(15), color = p.mu2)
        if (recordings > 0) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("Share", Modifier.weight(1f), onClick = onShare); Btn("Delete all", Modifier.weight(1f), p.sf, p.late, onClearRecordings) }
        Flip("Keep recordings", null, prof.record) { v -> onChange { it.copy(record = v) } }
        if (prof.onBowlingArm) {
            Spacer(Modifier.height(16.dp)); Line(); Spacer(Modifier.height(16.dp))
            Text("Match a speed gun", style = Type.strong(17), color = p.tx); Text(if (lastPace == null) "Bowl one ball in front of a speed gun, then type what it showed." else "Your last ball was estimated at %.0f km/h. What did the gun show?".format(lastPace.paceKmh), style = Type.text(15), color = p.mu2)
            var m by remember { mutableStateOf("") }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(m, { m = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("km/h") }, singleLine = true, enabled = lastPace != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = p.tx, unfocusedTextColor = p.tx, focusedBorderColor = p.act, unfocusedBorderColor = p.tr, focusedLabelColor = p.mu2, unfocusedLabelColor = p.mu, disabledBorderColor = p.tr, disabledLabelColor = p.mu, cursorColor = p.tx))
                Btn("Match") { val v = m.toDoubleOrNull(); if (v != null && lastPace != null) { onCalibrate(v, lastPace.paceKmh); m = "" } }
            }
        }
    }

    Section("Watch") {
        Flip("Buzz on every ball", "One tap: on time. Two quick: early. One long: late. Three: missed.", prof.haptics) { v -> onChange { it.copy(haptics = v) } }
        Flip("Count misses", "Full swings from your stance that hit nothing. Turn off for shadow practice.", prof.countMisses) { v -> onChange { it.copy(countMisses = v) } }
        Flip("GPS for running", "Better speed and distance, a little more battery. Only during batting.", prof.gps) { v -> onChange { it.copy(gps = v) } }
        var h by remember(prof.heightM) { mutableFloatStateOf(prof.heightM.toFloat()) } // saved and sent once, when you let go
        Row(Modifier.padding(top = 14.dp)) { Text("Your height", style = Type.strong(16), color = p.tx, modifier = Modifier.weight(1f)); Text("%.2f m".format(h), style = Type.num(22), color = p.tx) }
        Slider(h, { h = it }, onValueChangeFinished = { val m = Math.round(h * 100) / 100.0; onChange { it.copy(heightM = m) } }, valueRange = 1.2f..2.1f, colors = SliderDefaults.colors(thumbColor = p.act, activeTrackColor = p.act, inactiveTrackColor = p.tr))
    }
    video()
    backup()
    updates()
    Section("App") {
        val ctx = LocalContext.current; var icon by remember { mutableStateOf(AppIcon.current(ctx)) }
        Text("App icon", style = Type.strong(16), color = p.tx, modifier = Modifier.padding(top = 16.dp)); Text("The watch follows. It can take a few seconds to change.", style = Type.text(14), color = p.mu)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { AppIcon.entries.forEach { i -> val on = i == icon
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) p.act else p.sf).clickable(role = Role.RadioButton) { if (!on) { AppIcon.choose(ctx, i); icon = i; onChange { it } } /* sends the settings, icon included, to the watch */ }.semantics { selected = on }.padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // the art carries Android's extra border: show the middle two thirds, as a home screen does
                Box(Modifier.size(80.dp).clip(RoundedCornerShape(25.dp)), contentAlignment = Alignment.Center) { Image(painterResource(i.art), null, Modifier.requiredSize(120.dp)) }
                Text(i.label, style = Type.strong(14), color = if (on) p.on else p.mu2, modifier = Modifier.padding(top = 10.dp))
            } } }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("Redo setup", Modifier.weight(1f), p.sf, p.tx, onRedoSetup); if (hasSample) Btn("Remove sample", Modifier.weight(1f), p.sf, p.late, onClearSample) else Btn("Show a sample", Modifier.weight(1f), p.sf, p.tx, onSample) }
    }
}

@Composable
private fun Pair2(label: String, a: String, b: String, first: Boolean, onSet: (Boolean) -> Unit) {
    val p = LocalPal.current; Text(label, style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(a to true, b to false).forEach { (t, v) -> Btn(t, Modifier.weight(1f), if (first == v) p.act else p.sf2, if (first == v) p.on else p.mu2) { onSet(v) } } }
}
@Composable
internal fun Flip(label: String, sub: String?, on: Boolean, onSet: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(label, style = Type.strong(16), color = p.tx); if (sub != null) Text(sub, style = Type.text(14), color = p.mu) }
        Switch(on, onSet, colors = SwitchDefaults.colors(checkedThumbColor = p.on, checkedTrackColor = p.act, uncheckedTrackColor = p.tr, uncheckedThumbColor = p.mu, uncheckedBorderColor = p.tr, checkedBorderColor = p.act))
    }
}

/** dark or light, each shown as a small picture of itself */
@Composable
private fun LookPicker(light: Boolean, onPick: (Boolean) -> Unit) { val p = LocalPal.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf(Triple(false, "Dark", "Easy on the eyes"), Triple(true, "Light", "Best in full sun")).forEach { (v, name, why) -> val q = if (v) Light else Dark; val on = v == light
        Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(p.sf).border(2.dp, if (on) p.act else p.tr, RoundedCornerShape(20.dp)).clickable(role = Role.RadioButton) { if (!on) onPick(v) }.semantics(mergeDescendants = true) { selected = on }.padding(10.dp)) {
            Canvas(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(12.dp)).background(q.bg).border(1.dp, q.tr, RoundedCornerShape(12.dp))) {
                val r = size.height * .33f; val c = Offset(size.height * .5f, size.height / 2); val w = 7.dp.toPx(); listOf(q.early, q.good, q.good, q.late, q.good, q.early).forEachIndexed { i, x -> drawArc(x, -90f + i * 60 + 4, 52f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(w)) }
                val x = size.height * .98f; val wide = size.width - x - 12.dp.toPx(); fun bar(y: Float, k: Float, h: Float, col: Color) = drawRoundRect(col, Offset(x, y), Size(wide * k, h), CornerRadius(h / 2))
                bar(20.dp.toPx(), .8f, 8.dp.toPx(), q.tx); bar(35.dp.toPx(), .55f, 6.dp.toPx(), q.mu); drawRoundRect(q.act, Offset(x, 54.dp.toPx()), Size(wide, 18.dp.toPx()), CornerRadius(6.dp.toPx()))
            }
            Text(name, style = Type.strong(16), color = p.tx, modifier = Modifier.padding(top = 10.dp, start = 4.dp)); Text(why, style = Type.text(13), color = p.mu, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
        } } } }
