package app.cricfy.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// ---------- Room: what the app shows before it reaches the server ----------

@Entity(tableName = "saved") data class Saved(@PrimaryKey val key: String, val json: String, val at: Long)
@Entity(tableName = "votes") data class WaitingVote(@PrimaryKey val matchId: String, val vote: String, val timeVersion: Int, val at: Long)
/** Things that must happen only once on this phone: a reminder, a celebration. */
@Entity(tableName = "seen") data class Seen(@PrimaryKey val key: String, val at: Long)

@Dao interface SavedDao {
    @Query("select * from saved") suspend fun all(): List<Saved>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(vararg s: Saved)
    @Query("select * from votes") suspend fun votes(): List<WaitingVote>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addVote(v: WaitingVote)
    @Query("delete from votes where matchId = :id and at = :at") suspend fun dropVote(id: String, at: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun see(s: Seen): Long
    @Query("select count(*) from seen where `key` = :key") suspend fun seen(key: String): Int
    @Query("delete from seen where at < :before") suspend fun forget(before: Long)
    @Query("delete from saved") suspend fun clearSaved()
    @Query("delete from votes") suspend fun clearVotes()
    @Query("delete from seen") suspend fun clearSeen()
}
@Database(entities = [Saved::class, WaitingVote::class, Seen::class], version = 1, exportSchema = false)
abstract class LocalDb : RoomDatabase() { abstract fun dao(): SavedDao }
fun openDb(c: Context): LocalDb = Room.databaseBuilder(c, LocalDb::class.java, "cricfy.db").fallbackToDestructiveMigration(true).build()

// ---------- settings ----------

private val Context.store by preferencesDataStore("settings")

data class Prefs(val theme: String = "system", val sound: Boolean = true, val vibration: Boolean = true, val server: String = "", val askedNotifications: Boolean = false, val bookHintSeen: Boolean = false)

class Settings(private val c: Context) {
    private object K {
        val theme = stringPreferencesKey("theme"); val sound = booleanPreferencesKey("sound"); val vibration = booleanPreferencesKey("vibration")
        val server = stringPreferencesKey("server"); val asked = booleanPreferencesKey("asked_notifications"); val hint = booleanPreferencesKey("book_hint")
        val token = stringPreferencesKey("token"); val lastEvent = stringPreferencesKey("last_event"); val pushOn = booleanPreferencesKey("push_on")
    }
    val prefs: Flow<Prefs> = c.store.data.map { p ->
        Prefs(p[K.theme] ?: "system", p[K.sound] ?: true, p[K.vibration] ?: true, p[K.server].orEmpty(), p[K.asked] ?: false, p[K.hint] ?: false)
    }
    private suspend fun <T> put(k: Preferences.Key<T>, v: T?) { c.store.edit { if (v == null) it.remove(k) else it[k] = v } }
    private suspend fun <T> get(k: Preferences.Key<T>): T? = c.store.data.first()[k]
    suspend fun theme(v: String) = put(K.theme, v)
    suspend fun sound(v: Boolean) = put(K.sound, v)
    suspend fun vibration(v: Boolean) = put(K.vibration, v)
    suspend fun server(v: String) = put(K.server, v)
    suspend fun askedNotifications() = put(K.asked, true)
    suspend fun bookHint() = put(K.hint, true)
    suspend fun lastEvent(): String? = get(K.lastEvent)
    suspend fun lastEvent(v: String?) = put(K.lastEvent, v)
    /** The public Firebase settings, as the server gave them. Read at start-up, before anything else runs. */
    private val early = c.getSharedPreferences("early", Context.MODE_PRIVATE)
    var firebase: String?
        get() = early.getString("firebase", null)
        set(v) { early.edit().putString("firebase", v).apply() }
    suspend fun pushOn(): Boolean = get(K.pushOn) ?: false
    suspend fun pushOn(v: Boolean) = put(K.pushOn, v)

    /** The login token, locked with a key that never leaves the phone's Keystore. */
    suspend fun token(): String? = get(K.token)?.let { runCatching { Lock.open(it) }.getOrNull() }
    suspend fun token(v: String?) = put(K.token, v?.let { Lock.close(it) })
}

private object Lock {
    private const val ALIAS = "cricfy_token"
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    fun close(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }
    fun open(s: String): String {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
        return String(c.doFinal(b, 12, b.size - 12))
    }
}
