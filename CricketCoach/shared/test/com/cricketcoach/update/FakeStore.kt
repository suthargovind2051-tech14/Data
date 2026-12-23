package com.cricketcoach.update

import com.cricketcoach.core.Updates
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest

/** a tiny web server standing in for the internet */
class FakeStore(private val which: String) {
    private val sock = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1")); private val base = "http://127.0.0.1:${sock.localPort}/"
    val app = ByteArray(300_000) { (it * 7 % 251).toByte() }
    @Volatile var online = true; @Volatile var list = ""; @Volatile var served = app; @Volatile var appRequests = 0; @Volatile var slow = false
    val source = Updates(base + "list", base)
    fun offer(phone: Int, watch: Int, name: String = "9.0") { val sha = MessageDigest.getInstance("SHA-256").digest(app).joinToString("") { "%02x".format(it) }
        list = "{\"name\":\"$name\",\"notes\":\"Faster shot names|Clearer replay\"," + listOf("phone" to phone, "watch" to watch).joinToString(",") { (w, c) -> "\"${w}Code\":$c,\"${w}Url\":\"${base}app\",\"${w}Size\":${app.size},\"${w}Sha256\":\"$sha\"" } + "}" }
    init {
        Updater.forget(); Updater.app = which; Updater.source = source
        kotlin.concurrent.thread(isDaemon = true) { while (!sock.isClosed) runCatching { sock.accept().use { s ->
            val head = s.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine() }.takeWhile { it.isNotEmpty() }.toList() }
            if (online) { val isApp = head[0].contains("/app"); if (isApp) appRequests++; val b = if (isApp) served else list.toByteArray(); val o = s.getOutputStream(); o.write("HTTP/1.1 200 OK\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                if (isApp && slow) { o.write(b, 0, b.size / 2); o.flush(); while (slow) Thread.sleep(10); o.write(b, b.size / 2, b.size - b.size / 2) } else o.write(b); o.flush() }
        } } }
    }
    fun close() { slow = false; Updater.forget(); sock.close() }
}
