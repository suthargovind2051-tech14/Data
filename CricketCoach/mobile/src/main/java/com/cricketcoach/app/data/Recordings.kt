package com.cricketcoach.app.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.cricketcoach.core.Json
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Raw sensor readings of real balls, so detection can be tuned on how this player really plays.
 * They stay on this phone and go nowhere unless the player shares them.
 */
object Recordings {
    private const val MAX = 3000
    fun dir(ctx: Context) = File(ctx.filesDir, "recordings").apply { mkdirs() }
    fun save(ctx: Context, body: String) {
        val id = Json.parse(body).str("id", "").filter { it.isLetterOrDigit() || it == '-' }.take(60); if (id.isEmpty()) return
        val d = dir(ctx); File(d, "$id.json").writeText(body)
        val all = d.listFiles() ?: return; if (all.size > MAX) all.sortedBy { it.lastModified() }.take(all.size - MAX).forEach { it.delete() }
    }
    fun count(ctx: Context) = dir(ctx).list()?.size ?: 0
    fun clear(ctx: Context) { dir(ctx).listFiles()?.forEach { it.delete() } }

    /** one zip: every recording, and what the app (and the player) said about each ball. No name, no account, nothing else. */
    fun zip(ctx: Context, balls: List<BallRow>): File {
        val out = File(File(ctx.cacheDir, "share").apply { mkdirs() }, "cricket-coach-recordings.zip")
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            z.putNextEntry(ZipEntry("balls.jsonl")); balls.forEach { z.write((it.json + "\n").toByteArray()) }; z.closeEntry()
            dir(ctx).listFiles()?.sortedBy { it.name }?.forEach { f -> z.putNextEntry(ZipEntry("raw/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        }
        return out
    }
    fun shareIntent(ctx: Context, f: File): Intent {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)
        return Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri("", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share recordings")
    }
}
