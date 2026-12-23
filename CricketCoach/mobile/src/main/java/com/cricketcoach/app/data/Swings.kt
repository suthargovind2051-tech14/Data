package com.cricketcoach.app.data

import android.content.Context
import android.util.LruCache
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Json
import com.cricketcoach.core.Recording
import com.cricketcoach.core.SwingPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** how the wrist really moved on a ball. Newer balls carry it; for older ones it is worked out from the raw recording, if that was kept */
object Swings {
    private val seen = LruCache<String, String>(300)
    fun has(ctx: Context, e: BallEvent) = e.path.isNotEmpty() || e.kind == BallEvent.Kind.BAT && File(Recordings.dir(ctx), "${e.id}.json").exists()
    suspend fun path(ctx: Context, e: BallEvent): String { if (e.path.isNotEmpty() || e.kind != BallEvent.Kind.BAT) return e.path; seen.get(e.id)?.let { return it }
        return withContext(Dispatchers.IO) { runCatching { val f = File(Recordings.dir(ctx), "${e.id}.json"); if (!f.exists()) "" else SwingPath.of(Recording.decode(Json.parse(f.readText()).str("data", "")), e)?.encode() ?: "" }.getOrDefault("") }.also { seen.put(e.id, it) } }

    /** made-up swings for the sample session, one of each kind */
    fun sample(ctx: Context, lefty: Boolean, top: Boolean): (BallEvent) -> String { val o = runCatching { org.json.JSONObject(ctx.assets.open("sample_paths.json").use { String(it.readBytes()) }) }.getOrNull()
        return { e -> val s = when (e.shot) { BallEvent.Shot.COVER_DRIVE -> "cover"; BallEvent.Shot.STRAIGHT_DRIVE -> "straight"; BallEvent.Shot.PULL -> "pull"; BallEvent.Shot.FLICK -> "flick"; BallEvent.Shot.CUT -> "cut"; else -> "defence" }
            o?.optString("$s ${if (top) "l" else "r"} ${if (lefty) "L" else "R"} ${when (e.timing()) { BallEvent.Timing.EARLY -> 1; BallEvent.Timing.LATE -> 2; else -> 0 }}") ?: "" } }
}
