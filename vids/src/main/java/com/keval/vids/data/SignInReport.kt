package com.keval.vids.data

import android.content.Context
import android.os.Build
import android.webkit.WebView
import com.keval.music.core.yt.GoogleSignIn
import com.keval.music.core.yt.YtWebException
import com.keval.vids.BuildConfig
import com.keval.vids.ui.APP_NAME
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What to send when signing in or syncing fails: the app and device, the steps it got through and
 * the error. Never an email, a password, a link or the session itself; only which parts of it were there.
 */
class SignInReport(private val context: Context) {
    private val lines = ArrayList<String>()

    fun add(line: String) {
        val l = GoogleSignIn.clean(line)
        if (lines.lastOrNull() != l) lines += l
        while (lines.size > 40) lines.removeAt(5)
    }

    /** A page the sign-in went through. */
    fun page(url: String?) { "Page: ${GoogleSignIn.plain(url)}".let { if (lines.lastOrNull() != it) lines += it } }

    fun text(): String = head(context) + lines.joinToString("\n") + "\n" + END

    companion object {
        private const val END = "There is no email, password or sign-in key in this text."

        private fun head(c: Context): String {
            val web = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
            return "$APP_NAME ${BuildConfig.VERSION_NAME}, ${SimpleDateFormat("d MMM yyyy HH:mm", Locale.ENGLISH).format(Date())}\n" +
                "Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "Web page viewer: ${web?.let { "${it.packageName} ${it.versionName}" } ?: "none"}\n"
        }

        fun reason(e: Throwable): String = (e as? YtWebException)?.detail?.ifBlank { null } ?: GoogleSignIn.clean("${e.javaClass.simpleName} ${e.message.orEmpty()}")

        /** A sync that failed. */
        fun sync(c: Context, e: Throwable, clockOff: Long): String =
            head(c) + "Sync with YouTube: ${reason(e)}\n" + (if (clockOff != 0L) "This device's clock is off by ${clockOff / 1000} seconds\n" else "") + END
    }
}
