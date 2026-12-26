package com.keval.music.core.tv

import com.keval.music.core.vids.Video
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/** What the phone asks the TV for. */
@Serializable
data class Ask(
    val what: String, val videos: List<Video> = emptyList(), val at: Int = 0, val ms: Long = 0, val song: Boolean = false, val title: String = "",
) {
    companion object {
        const val PLAY = "play"; const val PAUSE = "pause"; const val RESUME = "resume"; const val SEEK = "seek"; const val NEXT = "next"; const val PREVIOUS = "previous"
        /** The TV stops: it goes on somewhere else. */
        const val STOP = "stop"
        /** Only to say the phone is still there. */
        const val HERE = "here"
        internal val ALL = setOf(PLAY, PAUSE, RESUME, SEEK, NEXT, PREVIOUS, STOP, HERE)
    }
}

/** What the TV is doing, told every second and when it changes. */
@Serializable
data class Doing(val video: Video? = null, val playing: Boolean = false, val loading: Boolean = false, val ms: Long = 0, val length: Long = 0, val song: Boolean = false, val problem: String = "")

/** The keys of the devices that were paired, by their id. */
interface Keys {
    val id: String
    val name: String
    fun get(id: String): ByteArray?
    fun put(id: String, name: String, key: ByteArray)
    fun forget(id: String)
}

class LinkException(message: String) : IOException(message)

/**
 * Two devices on the same Wi-Fi. The first time they agree on a key: the TV shows six digits, and
 * both prove one digit after the other that they know them without ever sending them, so nobody in
 * between can listen in or guess more than once. After that the key they kept is enough. All that
 * follows is encrypted.
 */
internal class Line(val socket: Socket) : AutoCloseable {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    private var sendKey: SecretKeySpec? = null
    private var takeKey: SecretKeySpec? = null
    private var sent = 0L
    private var taken = 0L

    fun raw(b: ByteArray) = synchronized(output) { output.writeInt(b.size); output.write(b); output.flush() }
    fun raw(): ByteArray {
        val n = input.readInt()
        if (n !in 0..MOST) throw LinkException("That isn't Duet.")
        return ByteArray(n).also { input.readFully(it) }
    }

    fun seal(send: ByteArray, take: ByteArray) { sendKey = SecretKeySpec(send, "AES"); takeKey = SecretKeySpec(take, "AES") }

    private fun cipher(mode: Int, key: SecretKeySpec, n: Long) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).putLong(4, n).array())) }
    fun say(text: String) = synchronized(output) { raw(cipher(Cipher.ENCRYPT_MODE, sendKey!!, sent++).doFinal(text.toByteArray())) }
    /** Each message counts, so none can be left out, repeated or changed. */
    fun hear(): String = String(runCatching { val b = raw(); cipher(Cipher.DECRYPT_MODE, takeKey!!, taken++).doFinal(b) }.getOrElse { throw if (it is IOException) it else LinkException("The devices don't know each other any more.") })
    override fun close() { runCatching { socket.close() } }

    companion object { const val MOST = 512 * 1024 }
}

@Serializable
internal data class Hello(val app: String = "duet", val version: Int = 1, val id: String, val name: String, val pub: String, val nonce: String, val known: Boolean = false)

internal object Secrets {
    val json = Json { ignoreUnknownKeys = true }
    val random = SecureRandom()
    fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)
    fun text(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun hash(vararg b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").apply { b.forEach { update(ByteBuffer.allocate(4).putInt(it.size).array()); update(it) } }.digest()
    fun mac(key: ByteArray, vararg b: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(hash(*b))
    fun pair() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()!!

    /** The secret two keys make together; a point that isn't on the curve is refused. */
    fun shared(mine: java.security.PrivateKey, theirs: String): ByteArray {
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(theirs))) as ECPublicKey
        val c = pub.params; val p = (c.curve.field as java.security.spec.ECFieldFp).p; val (x, y) = pub.w.affineX to pub.w.affineY
        val fits = x.signum() >= 0 && x < p && y.signum() >= 0 && y < p && y.multiply(y).subtract(x.multiply(x).multiply(x)).subtract(c.curve.a.multiply(x)).subtract(c.curve.b).mod(p) == BigInteger.ZERO
        if (!fits || p.bitLength() != 256) throw LinkException("That isn't Duet.")
        return KeyAgreement.getInstance("ECDH").run { init(mine); doPhase(pub, true); generateSecret() }
    }

    /**
     * Six rounds, a digit each: both first lay down a sealed answer, then open it. Whoever doesn't
     * know the digits is found out in the round where they guess wrong.
     */
    fun prove(line: Line, code: String, all: ByteArray, tv: Boolean) {
        for (i in 0 until DIGITS) {
            val digit = byteArrayOf(i.toByte(), code[i].code.toByte())
            val mine = bytes(16)
            fun closed(who: Byte, n: ByteArray) = hash(byteArrayOf(who), n, digit, all)
            val (me, other) = if (tv) 1.toByte() to 0.toByte() else 0.toByte() to 1.toByte()
            val theirs: ByteArray
            if (tv) { theirs = line.raw(); line.raw(closed(me, mine)) } else { line.raw(closed(me, mine)); theirs = line.raw() }
            fun open() { val n = line.raw(); if (!MessageDigest.isEqual(theirs, closed(other, n))) throw LinkException(WRONG) }
            if (tv) { open(); line.raw(mine) } else { line.raw(mine); open() }
        }
    }

    const val DIGITS = 6
    const val WRONG = "That code isn't right. Try again with the new one on the TV."
}

/** The TV's end: waits for phones, shows a code to a new one, and does what a known one asks. */
class TvEnd(
    private val keys: Keys,
    /** A phone wants to pair: show this code; null when it's done or given up. */
    private val onCode: (code: String?, phone: String) -> Unit,
    /** How many phones are connected. */
    private val onPhones: (List<String>) -> Unit = {},
    private val onAsk: (Ask) -> Unit,
) : AutoCloseable {
    private val server = ServerSocket(0)
    val port: Int get() = server.localPort
    private val lines = CopyOnWriteArrayList<Pair<Line, String>>()
    @Volatile private var last = Doing()
    private val pairing = java.util.concurrent.Semaphore(1)
    private val failed = ArrayDeque<Long>()
    private val waiting = java.util.concurrent.Semaphore(8)

    init {
        thread(isDaemon = true, name = "tv-end") {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: continue
                if (!waiting.tryAcquire()) { runCatching { s.close() }; continue }
                thread(isDaemon = true, name = "phone") { try { Line(s).use(::serve) } catch (_: Exception) { } finally { waiting.release() } }
            }
        }
    }

    private fun serve(line: Line) {
        line.socket.soTimeout = 10_000; line.socket.tcpNoDelay = true
        val first = line.raw()
        val phone = Secrets.json.decodeFromString(Hello.serializer(), String(first)).also { if (it.app != "duet" || it.id.length !in 8..64) throw LinkException("That isn't Duet.") }
        val name = phone.name.filter { !it.isISOControl() }.take(40).ifBlank { "A phone" }
        val pair = Secrets.pair()
        val kept = keys.get(phone.id)
        val hello = Secrets.json.encodeToString(Hello.serializer(), Hello(id = keys.id, name = keys.name, pub = Secrets.text(pair.public.encoded), nonce = Secrets.text(Secrets.bytes(32)), known = kept != null)).toByteArray()
        line.raw(hello)
        val all = Secrets.hash(first, hello)
        val key = if (String(line.raw()) == "key" && kept != null) kept else {
            if (!mayPair()) throw LinkException("Too many tries.")
            if (!pairing.tryAcquire()) throw LinkException("Another phone is pairing.")
            val code = "%06d".format(Secrets.random.nextInt(1_000_000))
            try {
                val secret = Secrets.shared(pair.private, phone.pub)
                onCode(code, name)
                line.socket.soTimeout = PAIR_MS
                Secrets.prove(line, code, Secrets.hash(secret, all), tv = true)
                Secrets.mac(secret, "duet".toByteArray(), all).also { keys.put(phone.id, name, it) }
            } catch (e: Exception) { synchronized(failed) { failed += System.nanoTime() }; throw e } finally { onCode(null, name); pairing.release() }
        }
        line.seal(send = Secrets.mac(key, "tv".toByteArray(), all), take = Secrets.mac(key, "phone".toByteArray(), all))
        line.socket.soTimeout = QUIET_MS
        // Only somebody with the key can say this.
        if (line.hear() != "ready") return
        line.say("ready")
        val me = line to name
        lines += me; onPhones(lines.map { it.second })
        try {
            runCatching { line.say(Secrets.json.encodeToString(Doing.serializer(), last)) }
            while (true) {
                val ask = clean(Secrets.json.decodeFromString(Ask.serializer(), line.hear())) ?: continue
                if (ask.what != Ask.HERE) onAsk(ask)
            }
        } finally { lines -= me; onPhones(lines.map { it.second }) }
    }

    /** Five wrong codes in ten minutes are enough. */
    private fun mayPair(): Boolean = synchronized(failed) { val now = System.nanoTime(); while (failed.isNotEmpty() && now - failed.first() > 600_000_000_000L) failed.removeFirst(); failed.size < 5 }

    /** Told to every phone that's connected. */
    fun tell(d: Doing) {
        last = d
        if (lines.isEmpty()) return
        val text = Secrets.json.encodeToString(Doing.serializer(), d)
        lines.forEach { (l, _) -> try { l.say(text) } catch (_: Exception) { l.close() } }
    }

    override fun close() { runCatching { server.close() }; lines.forEach { it.first.close() } }

    companion object {
        private const val PAIR_MS = 120_000
        internal const val QUIET_MS = 20_000
        private val ID = Regex("[A-Za-z0-9_-]{11}")
        private val PICTURES = Regex("https://([a-z0-9-]+\\.)*(ytimg\\.com|googleusercontent\\.com|ggpht\\.com)/[^\\s]*")

        /** Only what the TV can use of what a phone says: videos by their id, pictures from YouTube. */
        internal fun clean(a: Ask): Ask? {
            if (a.what !in Ask.ALL) return null
            fun picture(u: String) = u.takeIf { it.length < 2_000 && PICTURES.matches(it) }.orEmpty()
            val videos = a.videos.take(200).filter { ID.matches(it.id) }.map { v -> Video(v.id, v.title.take(300), v.channel.take(200), v.channelUrl.takeIf { it.startsWith("https://www.youtube.com/") }.orEmpty().take(200), picture(v.channelAvatar), picture(v.thumb), v.durationSec.coerceAtLeast(0), v.views, v.uploaded.take(60), v.uploadedAt, v.live, v.short, v.verified) }
            if (a.what == Ask.PLAY && videos.isEmpty()) return null
            val wanted = a.videos.getOrNull(a.at)?.id
            return a.copy(videos = videos, at = videos.indexOfFirst { it.id == wanted }.coerceAtLeast(0), ms = a.ms.coerceIn(0, 360_000_000), title = a.title.take(200))
        }
    }
}

/** The phone's end: a line to one TV. Calls block; run them off the main thread. */
class PhoneEnd private constructor(private val line: Line, val tvId: String, val tvName: String, onDoing: (Doing) -> Unit, onGone: () -> Unit) : AutoCloseable {
    @Volatile private var over = false

    init {
        thread(isDaemon = true, name = "tv-says") {
            try { while (true) onDoing(Secrets.json.decodeFromString(Doing.serializer(), line.hear())) } catch (_: Exception) { } finally { line.close(); if (!over) onGone() }
        }
        thread(isDaemon = true, name = "still-here") { try { while (!over) { Thread.sleep(5_000); say(Ask(Ask.HERE)) } } catch (_: Exception) { } }
    }

    fun say(a: Ask) = line.say(Secrets.json.encodeToString(Ask.serializer(), a))
    override fun close() { over = true; line.close() }

    companion object {
        /** Connects to the TV at [host]; [code] asks for the six digits on it the first time (null: given up). */
        fun open(host: String, port: Int, keys: Keys, code: () -> String?, onDoing: (Doing) -> Unit, onGone: () -> Unit): PhoneEnd {
            val s = Socket()
            val line: Line
            try { s.connect(InetSocketAddress(host, port), 5_000); s.tcpNoDelay = true; s.soTimeout = 10_000; line = Line(s) } catch (e: IOException) { runCatching { s.close() }; throw LinkException("Couldn't reach the TV. Is Duet open on it, on the same Wi-Fi?") }
            var tv: Hello? = null
            var withKey = false
            try {
                val pair = Secrets.pair()
                val hello = Secrets.json.encodeToString(Hello.serializer(), Hello(id = keys.id, name = keys.name, pub = Secrets.text(pair.public.encoded), nonce = Secrets.text(Secrets.bytes(32)))).toByteArray()
                line.raw(hello)
                val answer = line.raw()
                tv = Secrets.json.decodeFromString(Hello.serializer(), String(answer))
                val all = Secrets.hash(hello, answer)
                val kept = keys.get(tv.id)?.takeIf { tv.known }
                withKey = kept != null
                line.raw((if (kept != null) "key" else "pair").toByteArray())
                var new = false
                val key = kept ?: run {
                    val said = code()?.filter { it.isDigit() } ?: throw LinkException("")
                    if (said.length != Secrets.DIGITS) throw LinkException(Secrets.WRONG)
                    val secret = Secrets.shared(pair.private, tv.pub)
                    try { Secrets.prove(line, said, Secrets.hash(secret, all), tv = false) } catch (e: LinkException) { throw e } catch (e: IOException) { throw LinkException(Secrets.WRONG) }
                    new = true
                    Secrets.mac(secret, "duet".toByteArray(), all)
                }
                line.seal(send = Secrets.mac(key, "phone".toByteArray(), all), take = Secrets.mac(key, "tv".toByteArray(), all))
                line.say("ready")
                if (line.hear() != "ready") throw LinkException("That isn't Duet.")
                if (new) keys.put(tv.id, tv.name.take(40), key)
                line.socket.soTimeout = TvEnd.QUIET_MS
                return PhoneEnd(line, tv.id, tv.name.filter { !it.isISOControl() }.take(40).ifBlank { "TV" }, onDoing, onGone)
            } catch (e: Exception) {
                line.close()
                // The TV forgot this phone (it was installed again): the next try asks for a code.
                if (withKey) { tv?.let { keys.forget(it.id) }; throw LinkException("Connect once more. The TV shows a new code.") }
                throw e as? LinkException ?: LinkException("The TV didn't answer. Try again.")
            }
        }
    }
}
