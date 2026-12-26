package com.keval.vids.data

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as Android
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.keval.music.core.vids.AppUpdate
import com.keval.music.core.vids.FolderFile
import com.keval.music.core.vids.UpdatePart
import com.keval.music.core.vids.Updates
import com.keval.music.core.vids.VidsText
import com.keval.vids.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

enum class UpdatePhase {
    /** Not asked yet, or the last check failed ([UpdateState.message] says why). */
    IDLE,
    CHECKING,
    /** This is the newest version. */
    LATEST,
    AVAILABLE,
    DOWNLOADING,
    /** The download stopped; trying again carries on where it was. */
    FAILED,
    /** Downloaded and checked: one tap opens Android's installer. */
    READY,
}

data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    /** The newest version (this one, when it's [UpdatePhase.LATEST]). */
    val update: AppUpdate? = null,
    val doneBytes: Long = 0,
    val message: String? = null,
) {
    val progress: Float get() = update?.let { if (it.size > 0) (doneBytes.toFloat() / it.size).coerceIn(0f, 1f) else 0f } ?: 0f
}

/** What an APK file says about itself. */
data class ApkFacts(val packageName: String, val versionCode: Long, val signers: Set<String>)

/** A step that can't work, in words for the person. */
private class UpdateException(message: String) : IOException(message)

/**
 * Updates from inside the app. It reads the public updates folder, downloads the APK's pieces
 * (carrying on after a break), and only offers a file that is this app, newer, complete and
 * signed with the same key. Android's own installer asks before anything is installed.
 */
class Updater(private val app: Context, private val settings: Settings, http: OkHttpClient, private val folder: String = BuildConfig.UPDATES_FOLDER) {
    private val http = http.newBuilder().readTimeout(40, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dir = File(app.cacheDir, "updates")
    private var job: Job? = null
    private var checkedAt = 0L
    /** One download at a time: a stopped one lets go of its files first. */
    private val one = Mutex()
    @Volatile private var call: Call? = null

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** There's a version to tell about now: the app shows it when no video is in the way. */
    private val _offer = MutableStateFlow(false)
    val offer: StateFlow<Boolean> = _offer.asStateFlow()

    /** Reads an APK file (a test puts its own answer here). */
    internal var read: (File) -> ApkFacts? = ::archive
    /** The version and key this app itself has. */
    internal var own: () -> ApkFacts = ::installed

    val versionName: String get() = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull().orEmpty()

    /** Looks for a new version; by itself at most every few hours, on your tap always. */
    fun check(byHand: Boolean = false) {
        val now = System.currentTimeMillis()
        if (job?.isActive == true || folder.isBlank()) return
        // Not again while you're being told, or when a download waits for you.
        if (!byHand && (now - checkedAt < EVERY_MS || _offer.value || _state.value.phase == UpdatePhase.READY || _state.value.phase == UpdatePhase.FAILED)) return
        val before = _state.value
        _state.value = before.copy(phase = UpdatePhase.CHECKING, message = null)
        job = scope.launch {
            try {
                val (update, ready) = withContext(Dispatchers.IO) { clean(); newest().let { it to (it != null && isNewer(it) && isReady(it)) } }
                checkedAt = System.currentTimeMillis()
                when {
                    update == null || !isNewer(update) -> _state.value = UpdateState(UpdatePhase.LATEST, update?.takeIf { it.versionCode.toLong() == own().versionCode })
                    else -> {
                        _state.value = UpdateState(if (ready) UpdatePhase.READY else UpdatePhase.AVAILABLE, update, if (ready) update.size else 0)
                        _offer.value = !byHand && settings.updateNews.value && (ready || !putOff(update))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = UpdateState(UpdatePhase.IDLE, message = "Couldn't check for updates. " + ((e as? UpdateException)?.message ?: VidsText.reason(e)))
            }
        }
    }

    /** The newest version when it's newer than this one, for the notification. The app itself then looks again as soon as it opens. */
    suspend fun fresh(): AppUpdate? = withContext(Dispatchers.IO) { newest()?.takeIf(::isNewer) }?.also { checkedAt = 0 }

    private fun isNewer(u: AppUpdate) = u.versionCode > own().versionCode && (u.minSdk <= 0 || u.minSdk <= Build.VERSION.SDK_INT)

    private fun putOff(u: AppUpdate) = settings.laterVersion.value == u.versionCode && today() - settings.laterDay.value < LATER_DAYS
    private fun today() = (System.currentTimeMillis() / 86_400_000L).toInt()

    /** Not now: this version isn't brought up again for a few days (it stays in Settings). */
    fun later() {
        _state.value.update?.let { settings.laterVersion.value = it.versionCode; settings.laterDay.value = today() }
        _offer.value = false
    }

    /** The person is looking at it already. */
    fun seen() { _offer.value = false }

    // ---- The folder ----

    private fun newest(): AppUpdate? {
        val files = Updates.files(text(Updates.folderUrl(folder), 4_000_000)) ?: throw UpdateException("The updates page didn't answer. Try again later.")
        // A version still being uploaded (or a broken one) is skipped for the one before it.
        for (f: FolderFile in Updates.releases(BuildConfig.APP_NAME, files).take(3)) Updates.parse(text(Updates.fileUrl(f.id), 200_000), files)?.let { return it }
        return null
    }

    private fun text(url: String, max: Long): String = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw UpdateException("The updates page didn't answer. Try again later.")
        r.body!!.source().let { s -> s.request(max); s.buffer.readUtf8() }
    }

    // ---- The download ----

    private fun home(u: AppUpdate) = File(dir, u.versionCode.toString())
    private fun apk(u: AppUpdate) = File(home(u), "update.apk")

    fun download() {
        val u = _state.value.update ?: return
        if (job?.isActive == true || _state.value.phase !in listOf(UpdatePhase.AVAILABLE, UpdatePhase.FAILED)) return
        _offer.value = false
        _state.value = UpdateState(UpdatePhase.DOWNLOADING, u, 0)
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) { one.withLock { fetch(u) } }
                _state.value = UpdateState(UpdatePhase.READY, u, u.size)
                _offer.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(phase = UpdatePhase.FAILED, message = (e as? UpdateException)?.message ?: "The download stopped. " + VidsText.reason(e)) }
            }
        }
    }

    /** Stops the download; what's there already is kept for next time. */
    fun cancel() {
        val u = _state.value.update ?: return
        if (_state.value.phase != UpdatePhase.DOWNLOADING) return
        job?.cancel()
        call?.cancel()
        _state.value = UpdateState(UpdatePhase.AVAILABLE, u)
    }

    private suspend fun fetch(u: AppUpdate) {
        val home = home(u).apply { mkdirs() }
        val done = u.parts.indices.sumOf { i -> File(home, "$i.ok").length() }
        if (home.usableSpace < u.size * 2 - done + SPARE) throw UpdateException("There isn't enough free space on this device. It needs about ${megabytes(u.size * 2 + SPARE)}.")
        u.parts.forEachIndexed { i, p ->
            val ok = File(home, "$i.ok")
            if (ok.length() == p.size && Updates.sha256(ok) == p.sha256) { show(u, i, p.size); return@forEachIndexed }
            ok.delete()
            var last: Throwable? = null
            for (attempt in 0 until 4) {
                coroutineContext.ensureActive()
                if (attempt > 0) delay(attempt * RETRY_MS)
                try { piece(u, i, p, home); last = null; break } catch (e: CancellationException) { throw e } catch (e: IOException) { coroutineContext.ensureActive(); last = e }
            }
            last?.let { throw it }
        }
        // Joined one by one, each piece deleted as it goes in, so it needs less room.
        val whole = File(home, "joining")
        FileOutputStream(whole).use { out -> u.parts.indices.forEach { i -> File(home, "$i.ok").inputStream().use { it.copyTo(out, 1 shl 16) } } }
        whole.renameTo(apk(u))
        u.parts.indices.forEach { File(home, "$it.ok").delete() }
        problem(u)?.let { home.deleteRecursively(); throw UpdateException(it) }
    }

    private fun show(u: AppUpdate, part: Int, inPart: Long) {
        val done = u.parts.take(part).sumOf { it.size } + inPart
        _state.update { if (it.phase == UpdatePhase.DOWNLOADING) it.copy(doneBytes = done) else it }
    }

    private suspend fun piece(u: AppUpdate, i: Int, p: UpdatePart, home: File) {
        val part = File(home, "$i.part")
        if (part.length() >= p.size) part.delete()
        val from = part.length()
        val ask = Request.Builder().url(Updates.fileUrl(p.id)).header("Accept-Encoding", "identity").apply { if (from > 0) header("Range", "bytes=$from-") }.build()
        val context = coroutineContext
        http.newCall(ask).also { call = it }.execute().use { r ->
            if (!r.isSuccessful) throw UpdateException("Google Drive didn't give the file. Try again later.")
            // A web page instead of the file: too many downloads, or it's not shared.
            if (r.header("Content-Type").orEmpty().startsWith("text/html")) throw UpdateException("Google Drive didn't give the file. Try again later.")
            val carryOn = r.code == 206 && r.header("Content-Range").orEmpty().startsWith("bytes $from-")
            var got = if (carryOn) from else 0L
            FileOutputStream(part, carryOn).use { out ->
                val b = ByteArray(1 shl 15)
                val s = r.body!!.byteStream()
                while (true) {
                    context.ensureActive()
                    val n = s.read(b)
                    if (n < 0) break
                    got += n
                    if (got > p.size) { out.close(); part.delete(); throw UpdateException("The file wasn't the right one. Try again later.") }
                    out.write(b, 0, n)
                    show(u, i, got)
                }
            }
            if (got < p.size) throw IOException("The connection was cut.")
        }
        if (Updates.sha256(part) != p.sha256) { part.delete(); throw UpdateException("The download was damaged. Try again.") }
        if (!part.renameTo(File(home, "$i.ok"))) throw UpdateException("Couldn't save the download.")
    }

    // ---- Is it really ours? ----

    private fun isReady(u: AppUpdate) = apk(u).exists() && problem(u) == null

    /** Null when the file is this app, that version, complete and signed with this app's key. */
    private fun problem(u: AppUpdate): String? {
        val f = apk(u)
        if (f.length() != u.size || Updates.sha256(f) != u.sha256) return "The download was damaged. Try again."
        val mine = own()
        val its = read(f) ?: return "The downloaded file isn't an app. Nothing was changed."
        val signers = its.signers.ifEmpty { Updates.certificates(f) }
        return when {
            its.packageName != mine.packageName -> "The downloaded file is a different app. Nothing was changed."
            its.versionCode != u.versionCode.toLong() || its.versionCode <= mine.versionCode -> "The downloaded file isn't a newer version. Nothing was changed."
            signers.isEmpty() || signers != mine.signers -> "The downloaded file wasn't signed by the maker of ${BuildConfig.APP_NAME}. Nothing was changed."
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun flags() = PackageManager.GET_SIGNATURES or if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0

    /** Some Androids can't read signatures from a file; then they're read from the file itself ([Updates.certificates]). */
    private fun archive(f: File): ApkFacts? = (runCatching { app.packageManager.getPackageArchiveInfo(f.path, flags()) }.getOrNull() ?: app.packageManager.getPackageArchiveInfo(f.path, 0))?.let(::facts)
    private fun installed(): ApkFacts = facts(app.packageManager.getPackageInfo(app.packageName, flags()))

    @Suppress("DEPRECATION")
    private fun facts(p: PackageInfo): ApkFacts {
        val signers = (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else null)?.takeIf { it.isNotEmpty() } ?: p.signatures
        return ApkFacts(p.packageName, PackageInfoCompat.getLongVersionCode(p), signers.orEmpty().map { Updates.fingerprint(it.toByteArray()) }.toSet())
    }

    /** Pieces of versions that are already installed. */
    private fun clean() {
        val mine = own().versionCode
        dir.listFiles()?.forEach { if ((it.name.toLongOrNull() ?: 0) <= mine) it.deleteRecursively() }
    }

    // ---- Install ----

    /** Android lets this app hand files to its installer (a switch each app needs once). */
    fun mayInstall(): Boolean = runCatching { app.packageManager.canRequestPackageInstalls() }.getOrDefault(true)

    /** The page with that switch, or the closest one this device has. False: none opened. */
    fun openPermission(from: Activity): Boolean = listOf(
        Intent(Android.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")),
        Intent(Android.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        Intent(Android.ACTION_SECURITY_SETTINGS),
        Intent(Android.ACTION_SETTINGS),
    ).any { i -> runCatching { from.startActivity(i) }.isSuccess }

    /** Opens Android's installer, which asks before it installs. Only ever from a tap. */
    fun install(from: Activity) {
        val u = _state.value.update ?: return
        if (_state.value.phase != UpdatePhase.READY) return
        scope.launch {
            val wrong = withContext(Dispatchers.IO) { runCatching { problem(u) }.getOrElse { "Couldn't open the downloaded file. Try again." } }
            if (wrong != null) {
                withContext(Dispatchers.IO) { home(u).deleteRecursively() }
                _state.value = UpdateState(UpdatePhase.FAILED, u, message = wrong)
                return@launch
            }
            val uri = FileProvider.getUriForFile(app, "com.keval.vids.files", apk(u))
            fun intent(action: String) = Intent(action).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                @Suppress("DEPRECATION")
                try { from.startActivity(intent(Intent.ACTION_VIEW)) } catch (e: ActivityNotFoundException) { from.startActivity(intent(Intent.ACTION_INSTALL_PACKAGE)) }
                _state.update { it.copy(message = null) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Android's installer didn't open on this device.") }
            }
        }
    }

    companion object {
        internal const val EVERY_MS = 60 * 60_000L
        private const val LATER_DAYS = 3
        private const val SPARE = 20L * 1024 * 1024
        internal var RETRY_MS = 2_000L

        fun megabytes(bytes: Long): String = "${(bytes + 999_999) / 1_000_000} MB"
    }
}
