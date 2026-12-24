package com.keval.vids.car

import android.content.Context
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Thumbnails for the car's screen: Android Auto only takes pictures served by the app on the
 * phone. Only pictures from YouTube's own picture servers are fetched; anything else is refused,
 * since any app may ask.
 */
class ArtProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        val url = address(uri) ?: throw FileNotFoundException("Not a picture of ours")
        return ParcelFileDescriptor.open(load(context!!, url), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "com.keval.vids.art"
        private const val MAX_BYTES = 5_000_000L
        private const val KEEP = 300
        private val HOSTS = listOf("ytimg.com", "ggpht.com", "googleusercontent.com")

        /** The app's own connections, which are open to YouTube already. */
        private val http by lazy {
            com.keval.vids.VidsApp.app.http.newBuilder().connectTimeout(8, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).followRedirects(false).build()
        }
        private val early = java.util.concurrent.Executors.newFixedThreadPool(4) { r -> Thread(r, "car-art").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
        private val busy = java.util.concurrent.ConcurrentHashMap<String, Any>()

        /** Fetches pictures a list is about to need. */
        fun ahead(context: Context, urls: List<String>) {
            val app = context.applicationContext
            urls.filter { ours(it) }.forEach { u -> early.execute { runCatching { load(app, u) } } }
        }

        /** The picture's file; two that ask for the same one at once fetch it once. */
        private fun load(context: Context, url: String): File {
            val dir = File(context.cacheDir, "car-art").apply { mkdirs() }
            val file = File(dir, MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })
            synchronized(busy.computeIfAbsent(file.name) { Any() }) {
                if (!file.exists() || file.length() == 0L) fetch(url, file) else file.setLastModified(System.currentTimeMillis())
            }
            busy.remove(file.name)
            return file
        }

        private fun fetch(url: String, to: File) {
            val tmp = File.createTempFile("art", null, to.parentFile)
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    val body = r.body
                    if (!r.isSuccessful || body == null || body.contentLength() > MAX_BYTES) throw FileNotFoundException("Couldn't load the picture")
                    tmp.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                tmp.renameTo(to)
            } catch (e: java.io.IOException) {
                throw FileNotFoundException(e.message)
            } finally {
                tmp.delete()
            }
            // Keep the newest few hundred.
            val all = to.parentFile?.listFiles().orEmpty()
            if (all.size > KEEP) all.sortedBy { it.lastModified() }.take(all.size - KEEP).forEach { it.delete() }
        }

        /** The picture's web address, when it's one of YouTube's. */
        fun address(uri: Uri): String? = runCatching { String(Base64.decode(uri.lastPathSegment, Base64.URL_SAFE)) }.getOrNull()?.takeIf { ours(it) }

        private fun ours(url: String): Boolean {
            val u = Uri.parse(url)
            val host = u.host ?: return false
            return u.scheme == "https" && u.userInfo == null && (u.port == -1 || u.port == 443) && HOSTS.any { host == it || host.endsWith(".$it") }
        }
    }
}
