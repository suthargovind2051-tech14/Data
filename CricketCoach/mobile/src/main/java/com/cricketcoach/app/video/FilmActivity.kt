package com.cricketcoach.app.video

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.cricketcoach.app.data.Prefs
import com.cricketcoach.app.data.Profile
import com.cricketcoach.app.ui.components.Btn
import com.cricketcoach.app.ui.screens.clipTitle
import com.cricketcoach.app.ui.theme.CricketTheme
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** the phone on its stand. The camera is on only while this screen is open */
class FilmActivity : ComponentActivity() {
    private var rec: Recorder? = null; private var film: Film? = null; private var allowed by mutableStateOf(false); private var asked by mutableStateOf(false); private var surf: SurfaceHolder? = null
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; asked = true; if (ok) begin() }
    private val screen = object : DisplayManager.DisplayListener { override fun onDisplayChanged(id: Int) { rec?.turn(turned()) }; override fun onDisplayAdded(id: Int) {}; override fun onDisplayRemoved(id: Int) {} }
    @Suppress("DEPRECATION") private fun turned() = windowManager.defaultDisplay.rotation * 90

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); val prefs = Prefs(this)
        val prof: Profile = runBlocking { prefs.profile.first() }; if (!prof.video) { finish(); return } // off means off, whoever opens this
        allowed = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; if (!allowed && b == null) ask.launch(Manifest.permission.CAMERA)
        film = Film(this, ClipStore.of(this), prof.videoMb) { id, hit, around, out, done -> rec?.save(id, hit, around, out, done) ?: done(null) }; film!!.open()
        getSystemService(DisplayManager::class.java).registerDisplayListener(screen, null)
        setContent { CricketTheme(false) { FilmScreen(prof.videoMb) { onWatch(prefs) } } }
    }
    private fun onWatch(prefs: Prefs) { lifecycleScope.launch { val ok = prefs.startOnWatch("BAT"); android.widget.Toast.makeText(this@FilmActivity, if (ok) "Sent to your watch. If it doesn't start by itself, tap the notification there." else "Watch not connected", android.widget.Toast.LENGTH_LONG).show() } }

    private fun begin() { val h = surf ?: return; if (!allowed) return; val r = rec ?: Recorder(this) { s -> film?.camera(s) }.also { rec = it }; r.start(h.surface, turned()) }
    override fun onStop() { super.onStop(); rec?.release(); rec = null }
    override fun onDestroy() { super.onDestroy(); film?.close(); runCatching { getSystemService(DisplayManager::class.java).unregisterDisplayListener(screen) } }

    @Composable
    private fun FilmScreen(limitMb: Int, onWatch: () -> Unit) {
        val p = LocalPal.current; val v by film!!.view.collectAsState(); var dim by remember { mutableStateOf(false) }; var touched by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }; val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        // the picture isn't needed while you bat: go dark to save the battery, and stop altogether after 20 minutes without a ball
        LaunchedEffect(touched) { delay(45_000); if (v.cam.step == Recorder.State.Step.FILMING) dim = true }
        LaunchedEffect(dim) { window.attributes = window.attributes.apply { screenBrightness = if (dim) .01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
        LaunchedEffect(Unit) { while (true) { delay(30_000); if (SystemClock.elapsedRealtime() - maxOf(film!!.lastBallAt, touched) > 20 * 60_000) finish() } }
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { dim = false; touched = SystemClock.elapsedRealtime() } }) {
            val size = remember { runCatching { Recorder.sizeOf(this@FilmActivity) }.getOrDefault(android.util.Size(1280, 720)) }
            if (allowed) AndroidView({ c -> SurfaceView(c).apply { getHolder().setFixedSize(size.width, size.height); getHolder().addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) {}
                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { if (w == size.width && hh == size.height && surf == null) { surf = h; begin() } }
                override fun surfaceDestroyed(h: SurfaceHolder) { surf = null; rec?.stop() } }) } }, Modifier.align(Alignment.Center).then(if (wide) Modifier.fillMaxHeight().aspectRatio(size.width / size.height.toFloat(), true) else Modifier.fillMaxWidth().aspectRatio(size.height / size.width.toFloat())))
            if (dim) { Box(Modifier.fillMaxSize().background(Color(0xF2000000)), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${v.saved}", style = Type.num(96), color = Color(0xFFA1A1AA)); Text("clips saved. Still filming, tap to wake", style = Type.text(16), color = Color(0xFF85858D)) } }; return@Box }
            Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xD90B0B0D)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val on = v.cam.step == Recorder.State.Step.FILMING; Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) p.leather else p.mu)); Spacer(Modifier.width(9.dp))
                Text(when (v.cam.step) { Recorder.State.Step.FILMING -> "Filming, ${v.cam.fps} pictures a second"; Recorder.State.Step.FAILED -> "Not filming"; else -> if (allowed) "Starting the camera" else "Camera not allowed" }, style = Type.strong(15), color = p.tx)
            }
            Column(Modifier.align(if (wide) Alignment.BottomStart else Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).then(if (wide) Modifier.width(380.dp) else Modifier.fillMaxWidth()).clip(RoundedCornerShape(22.dp)).background(Color(0xE60B0B0D)).padding(18.dp)) {
                val last = v.last
                Text(if (!allowed) "The app needs the camera" else if (v.cam.step == Recorder.State.Step.FAILED) "The camera isn't working" else if (last != null) clipTitle(last) else if (!v.watch) "Looking for your watch" else "Ready", style = Type.wide(24), color = p.tx)
                Text(when { !allowed -> "Allow it to film your balls. Only the few seconds around each ball are kept, and only on this phone."; v.cam.step == Recorder.State.Step.FAILED -> v.cam.why + "."
                    v.full -> "No room: the ${ClipStore.size(limitMb * 1_000_000L)} for clips is full of clips you kept, or the phone is nearly full."
                    last != null -> (when (v.lastSaved) { true -> "Clip saved. "; false -> "That one wasn't caught on film. "; null -> "Saving the clip. " }) + "${v.saved} saved, ${ClipStore.size(v.bytes)} of ${ClipStore.size(limitMb * 1_000_000L)} used."
                    else -> "Stand the phone still, side-on, with all of you and the bat in the picture. Then start batting on your watch." }, style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!allowed) Btn("Allow the camera", Modifier.weight(1f)) { if (asked && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) else ask.launch(Manifest.permission.CAMERA) }
                    else if (v.cam.step == Recorder.State.Step.FAILED) Btn("Try again", Modifier.weight(1f)) { begin() } else if (last == null) Btn("Start on watch", Modifier.weight(1f), onClick = onWatch)
                    Btn("Done", Modifier.weight(1f), p.sf2, p.tx) { finish() }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); val now = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; if (now != allowed) allowed = now }
}
