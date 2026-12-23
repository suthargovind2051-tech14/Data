package com.keval.music.core.jam

import com.keval.music.core.RoomLogic
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A room host's identity. The room code is derived from the public key, so a listener can
 * check that room updates really come from the host who owns the code.
 */
class JamIdentity private constructor(val keyPair: KeyPair) {
    val publicKeyB64: String = b64(keyPair.public.encoded)
    val privateKeyB64: String get() = b64(keyPair.private.encoded)
    val code: String = JamCrypto.codeFor(publicKeyB64)

    fun sign(data: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run {
        initSign(keyPair.private)
        update(data)
        sign()
    }

    companion object {
        fun generate(): JamIdentity = JamIdentity(
            KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), SecureRandom()) }.generateKeyPair(),
        )

        fun restore(publicB64: String, privateB64: String): JamIdentity? = try {
            val kf = KeyFactory.getInstance("EC")
            JamIdentity(
                KeyPair(
                    kf.generatePublic(X509EncodedKeySpec(unb64(publicB64))),
                    kf.generatePrivate(PKCS8EncodedKeySpec(unb64(privateB64))),
                ),
            )
        } catch (e: Exception) {
            null
        }
    }
}

internal fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
internal fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)

object JamCrypto {
    private val random = SecureRandom()

    /** 8 readable characters (~40 bits) from the host's public key. */
    fun codeFor(publicKeyB64: String): String {
        val digest = sha256("keval-jam-code|$publicKeyB64".toByteArray())
        var n = BigInteger(1, digest)
        val base = BigInteger.valueOf(RoomLogic.ALPHABET.length.toLong())
        val sb = StringBuilder()
        repeat(RoomLogic.CODE_LENGTH) {
            val (q, r) = n.divideAndRemainder(base)
            sb.append(RoomLogic.ALPHABET[r.toInt()])
            n = q
        }
        return sb.toString()
    }

    /** Relay topic for a room; the code itself never appears on the relay. */
    fun topicFor(code: String): String = "kevalmusic/v1/" + hex(sha256("keval-jam-topic|$code".toByteArray())).take(32)

    fun encrypt(code: String, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(code), GCMParameterSpec(128, iv))
        return iv + cipher.doFinal(plain)
    }

    /** Null when the data wasn't encrypted for this room (wrong code, tampered, garbage). */
    fun decrypt(code: String, data: ByteArray): ByteArray? = try {
        if (data.size < 12 + 16) null else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(code), GCMParameterSpec(128, data, 0, 12))
            cipher.doFinal(data, 12, data.size - 12)
        }
    } catch (e: Exception) {
        null
    }

    fun verify(publicKeyB64: String, data: ByteArray, signature: ByteArray): Boolean = try {
        val pk: PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(unb64(publicKeyB64)))
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(pk)
            update(data)
            verify(signature)
        }
    } catch (e: Exception) {
        false
    }

    private fun key(code: String) = SecretKeySpec(sha256("keval-jam-key|$code".toByteArray()), "AES")

    /**
     * What a room's messages are encrypted with: the code, plus the room's [secret] for password
     * and invite-only rooms (so the code alone can't read them).
     */
    fun roomKey(code: String, secret: String): String = if (secret.isEmpty()) code else "$code|$secret"

    /** The secret for a password room: the password itself never goes on the relay. */
    fun passwordSecret(code: String, password: String): String =
        "pw" + hex(sha256("keval-jam-pw|$code|${password.trim()}".toByteArray())).take(30)

    /** A fresh secret for an invite-only room. */
    fun inviteSecret(): String = "in" + hex(ByteArray(15).also(random::nextBytes))

    const val CHECK = "vibe-ok"

    /** Lets a phone test a secret against the room's lobby before using it. */
    fun check(code: String, secret: String): String = b64(encrypt(roomKey(code, secret), CHECK.toByteArray()))
    fun checks(code: String, secret: String, check: String): Boolean =
        runCatching { decrypt(roomKey(code, secret), unb64(check))?.let { String(it) == CHECK } }.getOrNull() == true

    /**
     * Seals [plain] for one phone: only the owner of [theirPublicB64] can open it (ECDH between
     * the two keys, then AES-GCM).
     */
    fun seal(mine: JamIdentity, theirPublicB64: String, plain: ByteArray): String? = runCatching {
        val k = shared(mine, theirPublicB64)
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        b64(iv + c.doFinal(plain))
    }.getOrNull()

    fun open(mine: JamIdentity, theirPublicB64: String, sealed: String): ByteArray? = runCatching {
        val data = unb64(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, shared(mine, theirPublicB64), GCMParameterSpec(128, data, 0, 12)) }
        c.doFinal(data, 12, data.size - 12)
    }.getOrNull()

    private fun shared(mine: JamIdentity, theirPublicB64: String): SecretKeySpec {
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(unb64(theirPublicB64)))
        val ka = javax.crypto.KeyAgreement.getInstance("ECDH").apply { init(mine.keyPair.private); doPhase(pub, true) }
        return SecretKeySpec(sha256("keval-jam-box|".toByteArray() + ka.generateSecret()), "AES")
    }

    fun shortHash(s: String): String = hex(sha256("keval-jam-id|$s".toByteArray())).take(16)

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}
