package com.keval.music.core.vids

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.cert.CertificateFactory

/** One piece of the APK. [name] is the file's name in the updates folder; [id] its Drive id, when known. */
@Serializable
data class UpdatePart(val name: String = "", val id: String = "", val size: Long = 0, val sha256: String = "")

/** A version of the app, as described by its "<App>-<version>.json" in the updates folder. */
@Serializable
data class AppUpdate(
    val versionCode: Int = 0,
    val versionName: String = "",
    val date: String = "",
    /** The whole APK: its size in bytes and its SHA-256. */
    val size: Long = 0,
    val sha256: String = "",
    /** What's new, a few short lines. */
    val notes: List<String> = emptyList(),
    /** The oldest Android (API level) it runs on; 0 when not given. */
    val minSdk: Int = 0,
    val parts: List<UpdatePart> = emptyList(),
)

/** A file in the public folder. */
data class FolderFile(val id: String, val name: String)

/**
 * Updates from a public Google Drive folder: "<App>-<version>.json" says what the version is and
 * lists the pieces of the APK, which lie next to it. No Google account, key or Play services.
 */
object Updates {
    /** The app's names up to 1.0.107, in 1.0.108 and 1.0.109, and from 1.0.110 to 1.0.116. */
    private const val BEFORE = "Unskip|Vidzee|Vidzy"
    /** The biggest APK the app will download. */
    const val MAX_SIZE = 300L * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true }
    private val SHA = Regex("[0-9a-f]{64}")
    private val ID = Regex("[A-Za-z0-9_-]{10,128}")

    fun folderUrl(folder: String) = "https://drive.google.com/embeddedfolderview?id=$folder#list"
    fun fileUrl(id: String) = "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t"

    /** The files in the folder's public page. Null when this isn't that page (not shared, a sign-in page). */
    fun files(html: String): List<FolderFile>? {
        val starts = Regex("id=\"entry-([A-Za-z0-9_-]+)\"").findAll(html).toList()
        if (starts.isEmpty()) return if ("flip-list" in html || "flip-entries" in html || "folder-" in html && "flip-" in html) emptyList() else null
        return starts.mapIndexedNotNull { i, m ->
            val piece = html.substring(m.range.last, starts.getOrNull(i + 1)?.range?.first ?: html.length)
            val name = Regex("flip-entry-title[^>]*>([^<]+)<").find(piece)?.groupValues?.get(1)?.let(::unescape)?.trim() ?: return@mapIndexedNotNull null
            FolderFile(m.groupValues[1], name)
        }
    }

    private fun unescape(s: String) = Regex("&#(\\d+);").replace(s) { m -> m.groupValues[1].toInt().toChar().toString() }
        .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    /** The version descriptions in the folder, newest first, by the version in their names. [app] is the app's name; the ones it had before count too. */
    fun releases(app: String, files: List<FolderFile>): List<FolderFile> {
        val name = Regex("(?:${Regex.escape(app)}|$BEFORE)-(\\d+(?:\\.\\d+)*)\\.json", RegexOption.IGNORE_CASE)
        return files.mapNotNull { f -> name.matchEntire(f.name)?.let { m -> f to m.groupValues[1].split('.').map { it.toLongOrNull() ?: 0L } } }
            .sortedWith { a, b -> compare(b.second, a.second) }.map { it.first }
    }

    private fun compare(a: List<Long>, b: List<Long>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val c = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    /**
     * The version in [text], ready to download: every piece has its Drive id (given, or found by
     * its name among [files]). Null when anything is missing or doesn't add up.
     */
    fun parse(text: String, files: List<FolderFile>): AppUpdate? {
        val body = text.substring((text.indexOf('{')).coerceAtLeast(0))
        val u = runCatching { json.decodeFromString(AppUpdate.serializer(), body) }.getOrNull() ?: return null
        val parts = u.parts.map { p ->
            p.copy(id = p.id.trim().ifBlank { files.firstOrNull { it.name == p.name && p.name.isNotBlank() }?.id.orEmpty() }, sha256 = p.sha256.trim().lowercase())
        }
        val r = u.copy(sha256 = u.sha256.trim().lowercase(), parts = parts)
        val good = r.versionCode > 0 && r.versionName.isNotBlank() && r.size in 1..MAX_SIZE && SHA.matches(r.sha256) &&
            parts.isNotEmpty() && parts.all { it.size > 0 && ID.matches(it.id) && SHA.matches(it.sha256) } && parts.sumOf { it.size } == r.size
        return r.takeIf { good }
    }

    fun sha256(file: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return hex(d.digest())
    }

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    /**
     * SHA-256 of the certificates an APK says it's signed with (signature schemes 2 and 3), for
     * devices whose Android won't read them from a file. It only reads them: whether the
     * signature is good is checked by Android's installer.
     */
    fun certificates(apk: File): Set<String> = runCatching {
        RandomAccessFile(apk, "r").use { f ->
            // The end record says where the list of files starts; the signing block lies right before it.
            val tail = ByteArray(minOf(f.length(), 65_557L).toInt())
            f.seek(f.length() - tail.size); f.readFully(tail)
            val t = le(tail)
            val end = (tail.size - 22 downTo 0).first { t.getInt(it) == 0x06054b50 && it + 22 + (t.getShort(it + 20).toInt() and 0xffff) == tail.size }
            val central = t.getInt(end + 16).toLong() and 0xffffffffL
            val foot = ByteArray(24).also { f.seek(central - 24); f.readFully(it) }
            require(String(foot, 8, 16, Charsets.US_ASCII) == "APK Sig Block 42")
            val size = le(foot).getLong(0)
            require(size in 24..(16L shl 20))
            val block = ByteArray((size - 24).toInt()).also { f.seek(central - size); f.readFully(it) }
            val b = le(block)
            val out = HashSet<String>()
            while (b.remaining() >= 12) {
                val len = b.getLong()
                val id = b.getInt()
                val value = slice(b, (len - 4).toInt())
                if (id == 0x7109871a || id == 0xf05368c0.toInt()) {
                    val signers = take(value)
                    while (signers.hasRemaining()) {
                        val signed = take(take(signers))
                        take(signed) // digests
                        val certs = take(signed)
                        if (certs.hasRemaining()) out += fingerprint(bytes(take(certs)))
                    }
                }
            }
            out
        }
    }.getOrDefault(emptySet())

    /** SHA-256 of an X.509 certificate's own bytes. */
    fun fingerprint(cert: ByteArray): String {
        val c = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cert))
        return hex(MessageDigest.getInstance("SHA-256").digest(c.encoded))
    }

    private fun le(b: ByteArray): ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun take(b: ByteBuffer): ByteBuffer = slice(b, b.getInt())
    private fun slice(b: ByteBuffer, n: Int): ByteBuffer {
        require(n in 0..b.remaining())
        val s = b.slice().order(ByteOrder.LITTLE_ENDIAN)
        s.limit(n)
        b.position(b.position() + n)
        return s
    }
    private fun bytes(b: ByteBuffer) = ByteArray(b.remaining()).also { b.get(it) }
}

/** Whether this is a TV, from what the device says about itself and what is really plugged in. */
data class ScreenFacts(
    /** Android itself runs in TV mode. */
    val tvMode: Boolean = false,
    /** Says it's a TV: Android TV, Google TV, Fire TV. */
    val tvFeature: Boolean = false,
    /** A touchscreen Android can see right now (not just a claim). */
    val touchPanel: Boolean = false,
    /** Says it has a touchscreen, true or not. */
    val touchClaimed: Boolean = false,
    /** Can make calls, so it's a phone. */
    val phone: Boolean = false,
    /** Runs on a battery. */
    val battery: Boolean = false,
    /** A car's own screen, or a computer. */
    val carOrPc: Boolean = false,
    /** Wider than it is tall. */
    val wide: Boolean = true,
)

object Screens {
    const val AUTO = 0
    const val TOUCH = 1
    const val TV = 2

    /** [choice] from Settings wins; else TVs and TV boxes get the TV view, anything you can touch the other. */
    fun isTv(choice: Int, f: ScreenFacts): Boolean = when (choice) {
        TOUCH -> false
        TV -> true
        else -> when {
            f.tvMode -> true
            // Some rear seat screens say they are TVs. A real touchscreen settles it.
            f.touchPanel -> false
            f.tvFeature -> true
            // Boxes and sticks that run plain Android: a wide picture, nothing to touch, no phone, no battery.
            else -> f.wide && !f.phone && !f.carOrPc && (!f.touchClaimed || !f.battery)
        }
    }
}
