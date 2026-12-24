package com.keval.vids.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.keval.music.core.yt.YtAuth
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Your YouTube sign-in (the web session's cookies), kept on this phone only and locked with a key
 * from Android's keystore, so other apps (and backups) can't read it. It's only ever sent to
 * YouTube itself.
 */
class SessionVault(context: Context, private val name: String) {
    private val prefs = context.getSharedPreferences("yt_session", Context.MODE_PRIVATE)
    @Volatile private var cached: String? = null

    fun load(): String? = cached ?: prefs.getString(name, null)?.let { decrypt(it) }?.also { cached = it }

    /** False when this device's key store wouldn't lock it: it then lasts until the app closes, and is never written down unlocked. */
    fun save(cookies: String): Boolean {
        cached = cookies
        val locked = runCatching { encrypt(cookies) }.getOrElse {
            // A key the device lost track of (some boxes do, after an update): make a new one, once.
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
                encrypt(cookies)
            }.getOrNull()
        }
        prefs.edit().apply { if (locked != null) putString(name, locked) else remove(name) }.apply()
        return locked != null
    }

    fun clear() {
        cached = null
        prefs.edit().remove(name).apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.iv + c.doFinal(text.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(b64: String): String? = runCatching {
        val all = Base64.decode(b64, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12)) }
        String(c.doFinal(all, 12, all.size - 12))
    }.getOrNull()

    private companion object {
        const val ALIAS = "yt_session"
    }
}

/**
 * Has YouTube's own mobile page add videos to your history when YouTube won't take the record
 * any other way: the watch page opens out of sight, muted, for a few seconds, the same as
 * watching on youtube.com. It only runs while nothing plays in the app (so it never interrupts
 * you); videos wait in line until then.
 */
class WatchMarker(private val app: Context, private val vault: SessionVault, private val busy: () -> Boolean) {
    private val main = Handler(Looper.getMainLooper())
    private val waiting = ArrayDeque<String>()
    private var web: WebView? = null
    private var running = false
    private var scheduled = false

    fun add(videoId: String) = main.post {
        if (videoId !in waiting) waiting.addLast(videoId)
        while (waiting.size > 30) waiting.removeFirst()
        next()
    }

    /** You cleared your YouTube history: what was waiting to go into it doesn't any more. */
    fun forget() = main.post { waiting.clear() }

    private fun next() {
        if (running) return
        if (waiting.isEmpty()) { close(); return }
        if (busy()) { later(); return }
        val id = waiting.removeFirst()
        running = true
        restore(vault)
        val w = web ?: create().also { web = it }
        w.loadUrl("https://m.youtube.com/watch?v=$id")
        watch(w, id, 0)
    }

    /** One try again in a minute (however many songs are waiting). */
    private fun later() {
        if (scheduled) return
        scheduled = true
        main.postDelayed({ scheduled = false; next() }, 60_000)
    }

    /** Checks every second; you started playing something: the page stops at once and waits. */
    private fun watch(w: WebView, id: String, second: Int) {
        main.postDelayed({
            when {
                busy() -> {
                    stop(w)
                    waiting.addFirst(id)
                    later()
                }
                second + 1 >= SECONDS -> { stop(w); next() }
                else -> watch(w, id, second + 1)
            }
        }, 1_000)
    }

    /** YouTube refreshes parts of the sign-in while its page is open, and the old ones stop working; keep the newest. */
    private fun keepNewest() {
        CookieManager.getInstance().getCookie("https://www.youtube.com")?.takeIf { YtAuth.signedIn(it) && it != vault.load() }?.let { vault.save(it) }
    }

    private fun stop(w: WebView) {
        running = false
        keepNewest()
        runCatching { w.stopLoading(); w.loadUrl("about:blank") }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(): WebView = WebView(app).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.userAgentString = settings.userAgentString.replace("; wv", "")
        CookieManager.getInstance().setAcceptCookie(true)
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                // Silent: keep the page's video muted while YouTube records the watch.
                view.evaluateJavascript(MUTE, null)
                keepNewest()
            }
        }
    }

    private fun close() {
        web?.let { runCatching { it.stopLoading(); it.destroy() } }
        web = null
    }

    companion object {
        /** Puts the saved sign-in back into the in-app browser if it lost it. */
        fun restore(vault: SessionVault) {
            val cm = CookieManager.getInstance()
            if (YtAuth.signedIn(cm.getCookie("https://m.youtube.com"))) return
            val saved = vault.load() ?: return
            saved.split(';').map { it.trim() }.filter { '=' in it }.forEach { kv ->
                val host = kv.substringBefore('=').startsWith("__Host-")
                cm.setCookie(if (host) "https://m.youtube.com" else "https://www.youtube.com", kv + if (host) "; Path=/; Secure" else "; Domain=.youtube.com; Path=/; Secure")
            }
            cm.flush()
        }

        private const val SECONDS = 15
        private const val MUTE = "(function(){function m(){document.querySelectorAll('video').forEach(function(v){v.muted=true;v.volume=0;if(v.paused)v.play().catch(function(){});});}m();setInterval(m,500);})();"
    }
}
