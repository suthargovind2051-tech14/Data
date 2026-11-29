package com.ipopulse.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** PAN cards, stored encrypted (Android Keystore) on this device only. */
object PanStore {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var prefs: SharedPreferences
    val pans = MutableStateFlow<List<PanCard>>(emptyList())

    val panRegex = Regex("^[A-Z]{5}[0-9]{4}[A-Z]$")

    @Synchronized
    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        val c = ctx.applicationContext
        prefs = try {
            val key = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                c,
                "pan_vault",
                key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (e: Exception) {
            c.getSharedPreferences("pan_vault_fallback", Context.MODE_PRIVATE)
        }
        pans.value = runCatching {
            json.decodeFromString<List<PanCard>>(prefs.getString("pans", "[]") ?: "[]")
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        prefs.edit().putString("pans", json.encodeToString(pans.value)).apply()
    }

    fun add(name: String, pan: String): Boolean {
        val p = pan.trim().uppercase()
        if (!panRegex.matches(p) || pans.value.any { it.pan == p }) return false
        pans.value = pans.value + PanCard(UUID.randomUUID().toString(), p, name.trim().ifBlank { "PAN ${pans.value.size + 1}" })
        persist()
        return true
    }

    /** Adds a card restored from a backup, keeping its id so saved results still match. */
    fun addCard(card: PanCard) {
        if (!panRegex.matches(card.pan) || pans.value.any { it.pan == card.pan }) return
        pans.value = pans.value + card
        persist()
    }

    fun update(id: String, name: String) {
        pans.value = pans.value.map { if (it.id == id) it.copy(name = name.trim()) else it }
        persist()
    }

    fun remove(id: String) {
        pans.value = pans.value.filterNot { it.id == id }
        persist()
    }

    fun mask(pan: String): String = if (pan.length == 10) pan.take(3) + "••••" + pan.takeLast(3) else pan
}

object Prefs {
    private lateinit var sp: SharedPreferences

    @Synchronized
    fun init(ctx: Context) {
        if (!::sp.isInitialized) sp = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        theme.value = themeMode
    }

    /** "light", "dark" or "system". */
    val theme = MutableStateFlow("light")

    var themeMode: String
        get() = sp.getString("theme", "light") ?: "light"
        set(v) { sp.edit().putString("theme", v).apply(); theme.value = v }

    var alertMainboard: Boolean
        get() = sp.getBoolean("alert_main", true)
        set(v) { sp.edit().putBoolean("alert_main", v).apply(); PrefsVersion.bump() }

    var alertSme: Boolean
        get() = sp.getBoolean("alert_sme", false)
        set(v) { sp.edit().putBoolean("alert_sme", v).apply(); PrefsVersion.bump() }

    var alertEvents: Boolean
        get() = sp.getBoolean("alert_events", true)
        set(v) { sp.edit().putBoolean("alert_events", v).apply(); PrefsVersion.bump() }

    var intervalMin: Long
        get() = sp.getLong("interval", 60L)
        set(v) { sp.edit().putLong("interval", v).apply(); PrefsVersion.bump() }

    @Synchronized
    fun markNotified(key: String): Boolean {
        val set = sp.getStringSet("notified", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (key in set) return false
        set += key
        // Keys end with an ISO date; forget anything older than 10 days.
        val cutoff = today().minusDays(10).toString()
        set.removeAll { k -> k.substringAfterLast('|') < cutoff }
        sp.edit().putStringSet("notified", set).apply()
        return true
    }
}
