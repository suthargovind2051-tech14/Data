package com.cricketcoach.app.video

import android.content.Context
import com.cricketcoach.core.Json
import java.io.File
import java.util.Locale

/** one ball on video. [inMs] is where to start watching and [hitMs] where bat met ball, both from the start of the file */
data class Clip(val id: String, val file: File, val inMs: Int, val hitMs: Int, val lenMs: Int, val fps: Int, val width: Int, val height: Int, val turn: Int, val keep: Boolean) {
    val upright get() = if (turn % 180 == 0) width to height else height to width
    fun json() = String.format(Locale.US, "{\"in\":%d,\"hit\":%d,\"len\":%d,\"fps\":%d,\"w\":%d,\"h\":%d,\"turn\":%d,\"keep\":%b}", inMs, hitMs, lenMs, fps, width, height, turn, keep)
}

/**
 * The clips on this phone. They never take more room than the player allows: when the limit is reached the oldest go first,
 * clips marked Keep stay. Everything else goes by itself after 30 days, and nothing is saved when the phone is nearly full.
 * Clips live in the app's own space: not in the gallery, not in any backup, gone when the app is removed.
 */
class ClipStore(val dir: File, private val now: () -> Long = System::currentTimeMillis, private val free: () -> Long = { dir.usableSpace }) {
    init { dir.mkdirs() }
    private fun safe(id: String) = id.filter { it.isLetterOrDigit() || it == '-' }.take(80)
    private fun video(id: String) = File(dir, "${safe(id)}.mp4")
    private fun note(id: String) = File(dir, "${safe(id)}.json")
    /** where a new clip is written before it counts */
    fun draft(id: String) = File(dir, "${safe(id)}.part")

    @Synchronized fun get(id: String): Clip? { val v = video(id); val n = note(id); if (!v.exists() || !n.exists()) return null
        return runCatching { val o = Json.parse(n.readText()); val i = { k: String, d: Int -> o.num(k, d.toDouble()).toInt() }; Clip(safe(id), v, i("in", 0), i("hit", 0), i("len", 0), i("fps", 30), i("w", 1280), i("h", 720), i("turn", 0), o.bool("keep", false)) }.getOrNull() }
    @Synchronized fun all(): List<Clip> = (dir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".mp4") }.sortedBy { it.lastModified() }.mapNotNull { get(it.name.removeSuffix(".mp4")) }
    fun bytes(): Long = (dir.listFiles() ?: emptyArray()).sumOf { it.length() }

    /** @return false when there was no room, because of the limit or a nearly full phone; then nothing is stored */
    @Synchronized fun add(c: Clip, limitMb: Int): Boolean {
        val d = draft(c.id); val size = d.length(); val limit = limitMb * 1_000_000L
        if (size == 0L || free() < KEEP_FREE + size) { d.delete(); return false }
        var over = bytes() - limit // the draft is in there already
        for (o in all()) { if (over <= 0) break; if (o.keep) continue; over -= o.file.length() + note(o.id).length(); delete(o.id) }
        if (over > 0) { d.delete(); return false }
        note(c.id).writeText(c.json()); if (!d.renameTo(video(c.id))) { d.delete(); note(c.id).delete(); return false }
        video(c.id).setLastModified(now()); return true
    }
    @Synchronized fun keep(id: String, on: Boolean): Clip? { val c = get(id) ?: return null; note(id).writeText(c.copy(keep = on).json()); return get(id) }
    @Synchronized fun delete(id: String) { video(id).delete(); note(id).delete(); draft(id).delete() }
    @Synchronized fun clear() { dir.listFiles()?.forEach { it.delete() } }
    /** at start: old ones, half-written ones, ones that are over a lowered limit, and those of balls marked "not a ball" */
    @Synchronized fun tidy(limitMb: Int, gone: Set<String> = emptySet()) {
        dir.listFiles()?.filter { it.name.endsWith(".part") && now() - it.lastModified() > 600_000 }?.forEach { it.delete() }
        all().forEach { if (it.id in gone || !it.keep && now() - it.file.lastModified() > DAYS * 86_400_000L) delete(it.id) }
        var over = bytes() - limitMb * 1_000_000L; for (o in all()) { if (over <= 0) break; if (!o.keep) { over -= o.file.length(); delete(o.id) } }
    }
    companion object {
        const val DAYS = 30L; const val KEEP_FREE = 1_000_000_000L
        val LIMITS = listOf(250, 500, 1000, 2000)
        fun of(ctx: Context) = ClipStore(File(ctx.applicationContext.noBackupFilesDir, "clips"))
        fun size(b: Long) = if (b >= 1_000_000_000L) String.format(Locale.US, "%.1f GB", b / 1e9).replace(".0", "") else "${Math.round(b / 1e6)} MB"
    }
}
