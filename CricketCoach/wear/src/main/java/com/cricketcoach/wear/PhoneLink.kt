package com.cricketcoach.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * Sends balls and session markers to the phone over the Wearable Data Layer.
 * Every message goes through one queue on the watch and leaves it, oldest first, only once it has been sent.
 * So nothing is lost when the phone is out of range, and a session's end can never overtake its start.
 */
object PhoneLink {
    /** the radio; replaced in tests */
    interface Transport {
        suspend fun nodes(): List<String>
        suspend fun send(node: String, path: String, data: ByteArray)
    }
    @Volatile internal var transport: ((Context) -> Transport) = { ctx ->
        object : Transport {
            override suspend fun nodes() = Wearable.getNodeClient(ctx).connectedNodes.await().map { it.id }
            override suspend fun send(node: String, path: String, data: ByteArray) { Wearable.getMessageClient(ctx).sendMessage(node, path, data).await() }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sending = Mutex()
    private val fileLock = Any()
    private fun file(ctx: Context) = File(ctx.filesDir, "outbox.txt")
    private fun queue(ctx: Context): List<String> = synchronized(fileLock) { file(ctx).let { f -> if (f.exists()) f.readLines().filter { it.contains('\t') } else emptyList() } }

    /** queue a message in the order it was called, then try to deliver everything waiting */
    fun post(ctx: Context, path: String, payload: String): Job {
        val app = ctx.applicationContext
        synchronized(fileLock) { file(app).appendText(path + "\t" + payload.replace("\n", " ") + "\n") }
        return flush(app)
    }

    /** Sensor recordings are big, so they wait in their own files and are sent after everything else. */
    fun raw(ctx: Context, id: String, payload: String) {
        val dir = File(ctx.applicationContext.filesDir, "raw").apply { mkdirs() }
        File(dir, "$id.json").writeText(payload)
        dir.listFiles()?.sortedBy { it.lastModified() }?.dropLast(MAX_RAW)?.forEach { it.delete() } // the phone has been away for a long time
        flush(ctx)
    }
    private const val MAX_RAW = 300

    /** said once, now or never: progress is worthless later */
    fun now(ctx: Context, path: String, payload: String): Job { val app = ctx.applicationContext; return scope.launch { runCatching { val t = transport(app); t.nodes().forEach { t.send(it, path, payload.toByteArray()) } }.onFailure { Log.w("PhoneLink", "not said: $path", it) } } }

    fun flush(ctx: Context): Job { val app = ctx.applicationContext; return scope.launch { drain(app) } }

    private suspend fun drain(ctx: Context) = sending.withLock {
        try {
            val t = transport(ctx)
            val nodes = t.nodes()
            LiveState.phone(nodes.isNotEmpty())
            if (nodes.isEmpty()) return@withLock
            while (true) {
                val line = queue(ctx).firstOrNull() ?: break
                val i = line.indexOf('\t')
                nodes.forEach { t.send(it, line.substring(0, i), line.substring(i + 1).toByteArray()) }
                synchronized(fileLock) { // sent: take it off the front, keeping anything added meanwhile
                    val rest = queue(ctx).drop(1); val f = file(ctx)
                    if (rest.isEmpty()) f.delete() else { val tmp = File(f.path + ".tmp"); tmp.writeText(rest.joinToString("\n", postfix = "\n")); tmp.renameTo(f) }
                }
            }
            for (f in File(ctx.filesDir, "raw").listFiles()?.sortedBy { it.lastModified() } ?: emptyList()) { val body = f.readBytes(); nodes.forEach { t.send(it, "/cc/raw", body) }; f.delete() }
        } catch (t: Exception) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.w("PhoneLink", "phone not reachable, keeping the queue", t); LiveState.phone(false)
        }
    }
}
