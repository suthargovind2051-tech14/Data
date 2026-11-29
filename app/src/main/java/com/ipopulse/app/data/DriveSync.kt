package com.ipopulse.app.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupSettings(
    val alertMainboard: Boolean = true,
    val alertSme: Boolean = false,
    val alertEvents: Boolean = true,
    val intervalMin: Long = 60L,
)

@Serializable
data class Backup(
    val app: String = "IPO Pulse",
    val version: Int = 1,
    val savedAt: Long = 0L,
    val pans: List<PanCard> = emptyList(),
    val applied: List<String> = emptyList(),
    val results: Map<String, String> = emptyMap(),
    val settings: BackupSettings = BackupSettings(),
)

data class DriveState(
    val connected: Boolean = false,
    val fileName: String? = null,
    val isGoogleDrive: Boolean = false,
    val lastSaved: Long = 0L,
    val busy: Boolean = false,
    val error: String? = null,
)

/**
 * Keeps a backup file (PAN cards, applied IPOs, allotment results, settings) in the
 * user's Google Drive. The user picks their Google account and folder in Android's own
 * Google Drive picker; after that every change is saved to that file automatically.
 */
object DriveSync {
    const val FILE_NAME = "IPO-Pulse-backup.json"
    private const val DRIVE_AUTHORITY_HINT = "com.google.android.apps.docs"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private lateinit var app: Context
    private lateinit var sp: SharedPreferences
    val state = MutableStateFlow(DriveState())

    @OptIn(FlowPreview::class)
    @Synchronized
    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        sp = app.getSharedPreferences("drive_sync", Context.MODE_PRIVATE)
        val uri = sp.getString("uri", null)?.let { Uri.parse(it) }
        state.value = DriveState(
            connected = uri != null && hasPermission(uri),
            fileName = sp.getString("name", null),
            isGoogleDrive = uri?.authority?.contains(DRIVE_AUTHORITY_HINT) == true,
            lastSaved = sp.getLong("saved", 0L),
        )
        // Save automatically a few seconds after anything the user owns changes.
        Repo.scope.launch {
            combine(PanStore.pans, Repo.applied, Repo.results, PrefsVersion.flow) { _, _, _, _ -> Unit }
                .drop(1)
                .debounce(3_000)
                .collect { if (state.value.connected) save() }
        }
    }

    private fun currentUri(): Uri? = sp.getString("uri", null)?.let { Uri.parse(it) }

    private fun hasPermission(uri: Uri): Boolean =
        app.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

    private fun snapshot(): Backup = Backup(
        savedAt = System.currentTimeMillis(),
        pans = PanStore.pans.value,
        applied = Repo.applied.value.toList(),
        results = Repo.results.value,
        settings = BackupSettings(Prefs.alertMainboard, Prefs.alertSme, Prefs.alertEvents, Prefs.intervalMin),
    )

    private fun displayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun remember(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.takePersistableUriPermission(uri, flags) }
        val name = displayName(uri) ?: FILE_NAME
        sp.edit().putString("uri", uri.toString()).putString("name", name).apply()
        state.value = state.value.copy(
            connected = true,
            fileName = name,
            isGoogleDrive = uri.authority?.contains(DRIVE_AUTHORITY_HINT) == true,
            error = null,
        )
    }

    /** Called with the file the user created in the Drive picker. */
    suspend fun connectNew(uri: Uri): Boolean {
        remember(uri)
        return save()
    }

    /** Called with an existing backup file the user picked: restore it, then keep syncing to it. */
    suspend fun restoreFrom(uri: Uri): Result<Backup> = withContext(Dispatchers.IO) {
        state.value = state.value.copy(busy = true, error = null)
        try {
            val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalStateException("Couldn't open the file")
            val b = json.decodeFromString<Backup>(text)
            apply(b)
            remember(uri)
            save()
            Result.success(b)
        } catch (e: Exception) {
            state.value = state.value.copy(error = "Couldn't restore: ${e.message ?: e.javaClass.simpleName}")
            Result.failure(e)
        } finally {
            state.value = state.value.copy(busy = false)
        }
    }

    private fun apply(b: Backup) {
        b.pans.forEach { p -> if (PanStore.pans.value.none { it.pan == p.pan }) PanStore.addCard(p) }
        b.applied.forEach { Repo.setApplied(it, true) }
        Repo.mergeResults(b.results)
        Prefs.alertMainboard = b.settings.alertMainboard
        Prefs.alertSme = b.settings.alertSme
        Prefs.alertEvents = b.settings.alertEvents
        Prefs.intervalMin = b.settings.intervalMin
    }

    suspend fun save(): Boolean = withContext(Dispatchers.IO) {
        val uri = currentUri() ?: return@withContext false
        state.value = state.value.copy(busy = true)
        try {
            val bytes = json.encodeToString(snapshot()).toByteArray(Charsets.UTF_8)
            val out = app.contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("Drive file not writable")
            out.use { it.write(bytes) }
            val now = System.currentTimeMillis()
            sp.edit().putLong("saved", now).apply()
            state.value = state.value.copy(lastSaved = now, error = null, connected = true)
            true
        } catch (e: Exception) {
            state.value = state.value.copy(error = "Couldn't save to Drive: ${e.message ?: e.javaClass.simpleName}")
            false
        } finally {
            state.value = state.value.copy(busy = false)
        }
    }

    fun disconnect() {
        currentUri()?.let { u ->
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        sp.edit().clear().apply()
        state.value = DriveState()
    }
}

/** Bumped whenever a setting changes, so Drive sync notices settings edits too. */
object PrefsVersion {
    val flow = MutableStateFlow(0)
    fun bump() { flow.value = flow.value + 1 }
}
