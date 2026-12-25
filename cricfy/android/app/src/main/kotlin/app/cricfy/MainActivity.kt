package app.cricfy

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.cricfy.data.Session
import app.cricfy.ui.Root
import kotlinx.coroutines.flow.MutableStateFlow

/** What the app was opened with: a place to go to, or a picture shared from a UPI app. */
class Door { val go = MutableStateFlow<String?>(null); val picture = MutableStateFlow<Uri?>(null) }

class MainActivity : ComponentActivity() {
    val door = Door()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        splash.setKeepOnScreenCondition { app.repo.session.value == Session.Loading }
        if (savedInstanceState == null) read(intent)
        setContent { Root(app.repo, door) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); read(intent) }

    private fun read(i: Intent?) {
        val d = i?.data
        if (d?.scheme == "cricfy" && d.host == "go") door.go.value = d.toString().removePrefix("cricfy://go/")
        if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("image/") == true) IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { door.picture.value = it; door.go.value = "proof" }
    }

    /** Keeps money screens out of the recent-apps picture. Before Android 13 only a full block exists, so `strict` screens alone use it. */
    fun hide(on: Boolean, strict: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!on)
        else if (strict) { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    fun bright(on: Boolean) { window.attributes = window.attributes.apply { screenBrightness = if (on) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
}
