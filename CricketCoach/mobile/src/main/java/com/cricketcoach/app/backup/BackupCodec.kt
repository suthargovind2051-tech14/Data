package com.cricketcoach.app.backup

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPassword : Exception("That password doesn't open this backup")
class NotABackup : Exception("That file isn't a Cricket Coach backup")

/**
 * A backup file is "CCB1", 16 random bytes for the key, 12 random bytes for the cipher, then everything, squeezed and
 * encrypted with AES-256-GCM. The key is made from the password (PBKDF2-SHA256, 210,000 rounds) and the password is not in the file.
 */
object BackupCodec {
    private val MAGIC = "CCB1".toByteArray()
    const val MIN_PASSWORD = 6
    private const val ROUNDS = 210_000
    private const val HEAD = 4 + 16 + 12

    fun lock(plain: ByteArray, password: String): ByteArray {
        val rnd = SecureRandom(); val salt = ByteArray(16).also(rnd::nextBytes); val iv = ByteArray(12).also(rnd::nextBytes)
        val small = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)); c.updateAAD(MAGIC)
        val body = c.doFinal(small)
        return ByteBuffer.allocate(HEAD + body.size).put(MAGIC).put(salt).put(iv).put(body).array()
    }

    fun open(file: ByteArray, password: String): ByteArray {
        if (file.size < HEAD + 16 || !file.copyOf(4).contentEquals(MAGIC)) throw NotABackup()
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(password, file.copyOfRange(4, 20)), GCMParameterSpec(128, file.copyOfRange(20, 32))); c.updateAAD(MAGIC)
        val small = try { c.doFinal(file, HEAD, file.size - HEAD) } catch (e: GeneralSecurityException) { throw WrongPassword() }
        return GZIPInputStream(small.inputStream()).use { it.readBytes() }
    }

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)
        return try { SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }
}
