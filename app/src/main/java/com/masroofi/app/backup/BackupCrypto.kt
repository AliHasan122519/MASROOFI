package com.masroofi.app.backup

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BadBackupException(message: String) : Exception(message)

/**
 * Passphrase-protected backup container:  MAGIC(8) | version(1) | iterations(4) | salt(16) | iv(12) | AES-256-GCM(ciphertext+tag).
 * The key is PBKDF2-HMAC-SHA256(passphrase, salt, iterations). The header is authenticated as GCM associated data, so
 * tampering with the iteration count or salt is detected. A wrong passphrase and a corrupted file both fail authentication.
 */
object BackupCrypto {
    private val MAGIC = "MSRFBAK1".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    const val ITERATIONS = 210_000
    private const val MAX_ITER = 2_000_000
    const val MIN_PASSPHRASE = 8

    private fun key(pass: CharArray, salt: ByteArray, iter: Int): SecretKeySpec {
        val spec = PBEKeySpec(pass, salt, iter, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    fun encrypt(passphrase: CharArray, plain: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        require(passphrase.size >= MIN_PASSPHRASE) { "كلمة المرور قصيرة (8 أحرف على الأقل)" }
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes); val iv = ByteArray(12).also(rnd::nextBytes)
        val header = ByteArrayOutputStream().also { b -> DataOutputStream(b).apply { write(MAGIC); writeByte(VERSION); writeInt(iterations); write(salt); write(iv) } }.toByteArray()
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv)); updateAAD(header) }
        return header + c.doFinal(plain)
    }

    fun decrypt(passphrase: CharArray, blob: ByteArray): ByteArray {
        val headerLen = MAGIC.size + 1 + 4 + 16 + 12
        if (blob.size < headerLen + 16 || !blob.copyOf(MAGIC.size).contentEquals(MAGIC)) throw BadBackupException("ليس ملف نسخة احتياطية من مصروفي")
        if (blob[MAGIC.size].toInt() != VERSION) throw BadBackupException("إصدار نسخة غير مدعوم")
        val iter = java.nio.ByteBuffer.wrap(blob, MAGIC.size + 1, 4).int
        if (iter !in 10_000..MAX_ITER) throw BadBackupException("ملف تالف")
        val salt = blob.copyOfRange(MAGIC.size + 5, MAGIC.size + 21); val iv = blob.copyOfRange(MAGIC.size + 21, headerLen)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(passphrase, salt, iter), GCMParameterSpec(128, iv)); updateAAD(blob, 0, headerLen) }
        return try { c.doFinal(blob, headerLen, blob.size - headerLen) } catch (e: AEADBadTagException) { throw BadBackupException("كلمة المرور خاطئة أو الملف تالف") }
    }
}
