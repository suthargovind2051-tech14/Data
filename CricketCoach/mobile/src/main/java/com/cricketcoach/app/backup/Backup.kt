package com.cricketcoach.app.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.*
import com.cricketcoach.app.CricketApp
import com.cricketcoach.app.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.backupStore by preferencesDataStore("backup")

/** what a restore brought back */
data class Restored(val sessions: Int, val balls: Int, val runs: Int, val savedMs: Long)

/** [uri] empty = off. [error] is what went wrong last time, in words for the player */
data class BackupState(val uri: String = "", val name: String = "", val doneMs: Long = 0, val error: String? = null, val onPhone: Boolean = false) {
    val on get() = uri.isNotEmpty()
    fun stale(now: Long) = on && (error != null || now - doneMs > 86_400_000L)
}

/**
 * Backs everything up to one file the player chose once in Android's own file picker, normally inside Google Drive; the
 * Drive app then uploads it. No Google sign-in in this app. Every save is encrypted with the backup password first.
 */
object Backup {
    private const val WORK = "backup"
    const val FILE = "CricketCoach-backup.ccbackup"
    private object K { val uri = stringPreferencesKey("uri"); val name = stringPreferencesKey("name"); val pass = stringPreferencesKey("pass"); val done = longPreferencesKey("done"); val error = stringPreferencesKey("error"); val phone = booleanPreferencesKey("phone") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saving = Mutex()

    fun state(ctx: Context): Flow<BackupState> = ctx.backupStore.data.map { BackupState(it[K.uri] ?: "", it[K.name] ?: "", it[K.done] ?: 0, it[K.error], it[K.phone] ?: false) }

    // ---- the contents ----
    suspend fun export(ctx: Context): ByteArray {
        val all = (ctx.applicationContext as CricketApp).repo.everything(); val prefs = Prefs(ctx); val p = prefs.profile.first(); val (shots, stride) = prefs.learned()
        fun <T> arr(l: List<T>, f: (T) -> Any) = JSONArray().also { a -> l.forEach { a.put(f(it)) } }
        return JSONObject().put("app", "cricket-coach").put("version", 1).put("savedMs", System.currentTimeMillis())
            .put("sessions", arr(all.sessions) { JSONObject().put("id", it.id).put("startMs", it.startMs).put("endMs", it.endMs).put("mode", it.mode) })
            .put("balls", arr(all.balls) { it.json }).put("runs", arr(all.runs) { it.json }) // as text, so every field survives exactly
            .put("profile", JSONObject().put("light", p.light).put("leftWrist", p.leftWrist).put("rightHanded", p.rightHanded).put("rightArm", p.rightArm).put("heightM", p.heightM).put("batLeverM", p.batLeverM).put("paceFactor", p.paceFactor)
                .put("batSpeedFactor", p.batSpeedFactor).put("haptics", p.haptics).put("countMisses", p.countMisses).put("record", p.record).put("paceCalibrated", p.paceCalibrated).put("gps", p.gps))
            .put("learned", JSONObject().put("shots", shots).put("stride", stride)).toString().toByteArray()
    }

    /** adds what is missing and changes nothing that is already here, except on a fresh phone, where the settings come back too */
    suspend fun restore(ctx: Context, file: ByteArray, password: String): Restored = withContext(Dispatchers.IO) {
        val o = try { JSONObject(String(BackupCodec.open(file, password))) } catch (e: org.json.JSONException) { throw NotABackup() }
        if (o.optString("app") != "cricket-coach") throw NotABackup(); if (o.optInt("version") > 1) throw IllegalStateException("This backup was made by a newer version. Update this app first")
        fun <T : Any> list(k: String, f: (JSONArray, Int) -> T?): List<T> { val a = o.optJSONArray(k) ?: return emptyList(); return (0 until a.length()).mapNotNull { i -> runCatching { f(a, i) }.getOrNull() } } // one damaged ball doesn't stop the rest
        val all = Repo.All(list("sessions") { a, i -> a.getJSONObject(i).let { SessionRow(it.getString("id"), it.getLong("startMs"), it.optLong("endMs"), it.optString("mode", "BAT")) } },
            list("balls") { a, i -> BallRow.of(com.cricketcoach.core.BallEvent.fromJson(a.getString(i))).copy(json = a.getString(i)) }, list("runs") { a, i -> RunRow.of(com.cricketcoach.core.Run.fromJson(a.getString(i))) })
        val (s, b, r) = (ctx.applicationContext as CricketApp).repo.merge(all); val prefs = Prefs(ctx)
        o.optJSONObject("profile")?.let { q -> if (!prefs.profile.first().onboarded) prefs.update { d -> d.copy(light = q.optBoolean("light", d.light), leftWrist = q.optBoolean("leftWrist", d.leftWrist), rightHanded = q.optBoolean("rightHanded", d.rightHanded), rightArm = q.optBoolean("rightArm", d.rightArm),
            heightM = q.optDouble("heightM", d.heightM), batLeverM = q.optDouble("batLeverM", d.batLeverM), paceFactor = q.optDouble("paceFactor", d.paceFactor), batSpeedFactor = q.optDouble("batSpeedFactor", d.batSpeedFactor), haptics = q.optBoolean("haptics", d.haptics), countMisses = q.optBoolean("countMisses", d.countMisses),
            record = q.optBoolean("record", d.record), paceCalibrated = q.optBoolean("paceCalibrated", d.paceCalibrated), gps = q.optBoolean("gps", d.gps), onboarded = true) } }
        o.optJSONObject("learned")?.let { l -> val shots = l.optString("shots"); val k = l.optDouble("stride", 1.0); if (prefs.learned().first.isEmpty()) prefs.learned(shots, k); if (shots.isNotEmpty() || k != 1.0) prefs.teachWatch(shots, k) }
        schedule(ctx); Restored(s, b, r, o.optLong("savedMs"))
    }

    // ---- on, off, now ----
    /** remembers the file and saves to it straight away; if that fails nothing is switched on and the reason is thrown */
    suspend fun turnOn(ctx: Context, uri: Uri, password: String, onPhone: Boolean) = withContext(Dispatchers.IO) {
        if (!onPhone) runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        val old = ctx.backupStore.data.first()
        try {
            val at = put(ctx, uri, BackupCodec.lock(export(ctx), password), onPhone)
            ctx.backupStore.edit { it[K.uri] = at.toString(); it[K.name] = nameOf(ctx, at); it[K.pass] = box.seal(password); it[K.done] = System.currentTimeMillis(); it[K.phone] = onPhone; it.remove(K.error) }
        } catch (e: Exception) { ctx.backupStore.edit { it.clear(); it.putAll(*old.asMap().map { (k, v) -> @Suppress("UNCHECKED_CAST") ((k as Preferences.Key<Any>) to v) }.toTypedArray()) }; throw e }
        old[K.uri]?.takeIf { it != uri.toString() }?.let { forgetPermission(ctx, it) }
    }
    /** the last file stays where it is */
    suspend fun turnOff(ctx: Context) { runCatching { WorkManager.getInstance(ctx).cancelUniqueWork(WORK) }; ctx.backupStore.data.first()[K.uri]?.let { forgetPermission(ctx, it) }; ctx.backupStore.edit { it.clear() } }
    private fun forgetPermission(ctx: Context, uri: String) = runCatching { ctx.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }

    suspend fun now(ctx: Context) = withContext(Dispatchers.IO) { saving.withLock {
        val s = ctx.backupStore.data.first(); val uri = s[K.uri] ?: return@withLock
        val pass = s[K.pass]?.let(box::open) ?: throw NeedsPlayer("The backup password isn't on this phone any more. Set up backup again")
        val at = put(ctx, Uri.parse(uri), BackupCodec.lock(export(ctx), pass), s[K.phone] == true); ctx.backupStore.edit { if (it[K.uri] == uri) { it[K.uri] = at.toString(); it[K.done] = System.currentTimeMillis(); it.remove(K.error) } }
    } }
    internal suspend fun failed(ctx: Context, why: String) { ctx.backupStore.edit { if (it[K.uri] != null) it[K.error] = why } }

    /** a save soon after things stop changing: many changes, one save */
    fun schedule(ctx: Context, seconds: Long = 20) { val app = ctx.applicationContext; scope.launch { runCatching {
        if (app.backupStore.data.first()[K.uri] == null) return@launch
        WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<BackupWorker>().setInitialDelay(seconds, TimeUnit.SECONDS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build())
    } } }
    /** when the app opens: catch up if the last save is old or went wrong */
    fun catchUp(ctx: Context) { val app = ctx.applicationContext; scope.launch { if (state(app).first().stale(System.currentTimeMillis())) schedule(app, 5) } }

    // ---- files ----
    fun read(ctx: Context, uri: Uri): ByteArray = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("That file couldn't be opened")
    /** the file in Downloads can disappear: deleted by hand, or tidied away by Android while it was still empty. Then a new one is made */
    private fun put(ctx: Context, uri: Uri, bytes: ByteArray, onPhone: Boolean): Uri { var at = uri; var tries = 0
        while (true) try { write(ctx, at, bytes); return at } catch (e: java.io.IOException) { if (!onPhone || e.cause !is java.io.FileNotFoundException || ++tries > 3) throw e; Thread.sleep(300L * tries); at = fileOnPhone(ctx) } }
    /** storage apps differ in what they accept, so the usual ways are tried in turn */
    fun write(ctx: Context, uri: Uri, bytes: ByteArray) {
        var last: Exception? = null
        for (mode in listOf("wt", "rwt", "w")) try { (ctx.contentResolver.openOutputStream(uri, mode) ?: continue).use { it.write(bytes); it.flush() }; return }
            catch (e: SecurityException) { throw NeedsPlayer("This app may no longer write to the backup file. Choose the place again") } catch (e: java.io.FileNotFoundException) { last = e } catch (e: Exception) { last = e }
        throw java.io.IOException("The backup file couldn't be opened. If this keeps happening, check that you're signed in to Drive, or choose the place again", last)
    }
    private fun nameOf(ctx: Context, uri: Uri): String = runCatching { ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: FILE

    /** a file in Downloads/CricketCoach: no picker and no permission needed */
    fun fileOnPhone(ctx: Context): Uri {
        if (Build.VERSION.SDK_INT < 29) return Uri.fromFile(File(File(ctx.getExternalFilesDir(null), "Backups").apply { mkdirs() }, FILE))
        val r = ctx.contentResolver; val all = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        r.query(all, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf(FILE, "%CricketCoach%"), null)?.use { if (it.moveToFirst()) return ContentUris.withAppendedId(all, it.getLong(0)) }
        return r.insert(all, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, FILE); put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CricketCoach") }) ?: throw IllegalStateException("The file couldn't be made in Downloads")
    }

    /** keeps the backup password on this phone, locked with a key that never leaves it; replaced in tests */
    interface Box { fun seal(plain: String): String; fun open(sealed: String): String? }
    @Volatile internal var box: Box = object : Box {
        private fun key(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (ks.getEntry("cricket_backup", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("cricket_backup", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()) }.generateKey()
        }
        override fun seal(plain: String): String { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key()); return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP) }
        override fun open(sealed: String): String? = runCatching { val b = Base64.decode(sealed, Base64.NO_WRAP); val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b.copyOf(12))); String(c.doFinal(b, 12, b.size - 12)) }.getOrNull()
    }
}

/** trying again won't help: the player has to choose the file or password again */
class NeedsPlayer(why: String) : Exception(why)

class BackupWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = try { Backup.now(applicationContext); Result.success() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: NeedsPlayer) { Backup.failed(applicationContext, e.message!!); Result.failure() }
        catch (e: Exception) { if (runAttemptCount >= 5) { Backup.failed(applicationContext, e.message ?: "The backup couldn't be saved"); Result.failure() } else Result.retry() }
}
