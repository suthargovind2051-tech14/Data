package com.cricketcoach.app.data

import android.content.Context
import androidx.room.*
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Run
import kotlinx.coroutines.flow.Flow

/** Every ball keeps its full JSON from the watch, plus indexed columns for fast queries. */
@Entity(tableName = "balls", indices = [Index("sessionId"), Index("timeMs")])
data class BallRow(
    @PrimaryKey val id: String,
    val sessionId: String,
    val kind: String,
    val timeMs: Long,
    val json: String,
) {
    /** null when the stored text can't be read: one damaged ball must not take the app down */
    fun event(): BallEvent? = runCatching { BallEvent.fromJson(json) }.getOrNull()
    companion object { fun of(e: BallEvent) = BallRow(e.id, e.sessionId, e.kind.name, e.timeMs, e.toJson()) }
}

@Entity(tableName = "sessions")
data class SessionRow(
    @PrimaryKey val id: String,
    val startMs: Long,
    val endMs: Long = 0,
    val mode: String = "BAT",
    val sample: Boolean = false,
)

/** one stretch of running while batting, as the watch sent it */
@Entity(tableName = "runs", indices = [Index("sessionId")])
data class RunRow(@PrimaryKey val id: String, val sessionId: String, val timeMs: Long, val json: String) {
    fun run(): Run? = runCatching { Run.fromJson(json) }.getOrNull()
    companion object { fun of(r: Run) = RunRow(r.id, r.sessionId, r.timeMs, r.toJson()) }
}

/** a session and how many balls it has */
data class SessionCount(@Embedded val session: SessionRow, val balls: Int)

@Dao
interface CricketDao {
    @Upsert suspend fun upsertBall(b: BallRow)
    @Upsert suspend fun upsertSession(s: SessionRow)
    @Upsert suspend fun upsertRun(r: RunRow)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addBalls(b: List<BallRow>): List<Long>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addSessions(s: List<SessionRow>): List<Long>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addRuns(r: List<RunRow>): List<Long>
    @Query("SELECT * FROM sessions WHERE sample = 0 ORDER BY startMs") suspend fun realSessions(): List<SessionRow>
    @Query("SELECT * FROM runs WHERE COALESCE((SELECT s.sample FROM sessions s WHERE s.id = sessionId), 0) = 0 ORDER BY timeMs") suspend fun realRuns(): List<RunRow>
    /** runs of the newest sessions, the same ones as [history] */
    @Query("SELECT * FROM runs WHERE sessionId IN (SELECT id FROM sessions WHERE sample = :sample ORDER BY startMs DESC LIMIT 40) ORDER BY timeMs") fun runs(sample: Boolean): Flow<List<RunRow>>
    @Query("SELECT s.*, (SELECT COUNT(*) FROM balls b WHERE b.sessionId = s.id) AS balls FROM sessions s ORDER BY s.startMs DESC LIMIT 60") fun sessions(): Flow<List<SessionCount>>
    /** every ball of the newest sessions, for progress over time */
    @Query("SELECT * FROM balls WHERE sessionId IN (SELECT id FROM sessions WHERE sample = :sample ORDER BY startMs DESC LIMIT 40) ORDER BY timeMs") fun history(sample: Boolean): Flow<List<BallRow>>
    @Query("SELECT * FROM balls WHERE COALESCE((SELECT s.sample FROM sessions s WHERE s.id = sessionId), 0) = 0 ORDER BY timeMs") suspend fun allReal(): List<BallRow>
    @Query("SELECT * FROM balls WHERE id = :id") suspend fun ball(id: String): BallRow?
    @Query("SELECT * FROM sessions WHERE id = :id") suspend fun session(id: String): SessionRow?
    @Query("SELECT * FROM balls WHERE sessionId = :sid ORDER BY timeMs") fun balls(sid: String): Flow<List<BallRow>>
    /** sample balls and real balls are never mixed */
    @Query("DELETE FROM balls WHERE sessionId IN (SELECT id FROM sessions WHERE sample = 1)") suspend fun deleteSampleBalls()
    @Query("DELETE FROM runs WHERE sessionId IN (SELECT id FROM sessions WHERE sample = 1)") suspend fun deleteSampleRuns()
    @Query("DELETE FROM sessions WHERE sample = 1") suspend fun deleteSampleSessions()
}

@Database(entities = [BallRow::class, SessionRow::class, RunRow::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): CricketDao
    companion object {
        @Volatile private var inst: AppDb? = null
        /** 7.0 adds running. Everything already stored stays as it is */
        internal val TO_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `runs` (`id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `timeMs` INTEGER NOT NULL, `json` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_runs_sessionId` ON `runs` (`sessionId`)")
            }
        }
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "cricket.db").addMigrations(TO_2).build().also { inst = it }
        }
    }
}
