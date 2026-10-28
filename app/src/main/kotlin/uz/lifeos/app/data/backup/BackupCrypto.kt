package uz.lifeos.app.data.backup

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Shifrlangan backup konteyneri (20.1):
 * `LIFEOSBAK1 | iterations(int) | salt(16) | noncePrefix(8)` + bo'laklar `[len(int) | AES-256-GCM(chunk)]`.
 * Nonce = prefiks(8) + hisoblagich(4); AAD = sha256(header) + bo'lak raqami + "oxirgi" belgisi
 * (qisqartirilgan fayl aniqlanadi). Kalit — PBKDF2-HMAC-SHA256.
 */
object BackupCrypto {
    private val MAGIC = "LIFEOSBAK1".toByteArray(Charsets.US_ASCII)
    const val DEFAULT_ITERATIONS = 600_000
    private const val CHUNK = 1 shl 20
    private const val TAG_BITS = 128

    class WrongPasswordOrCorrupt : Exception("wrong_password_or_corrupt")

    fun isEncrypted(head: ByteArray): Boolean = head.size >= MAGIC.size && head.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    fun encrypt(plain: ByteArray, password: CharArray, out: OutputStream, iterations: Int = DEFAULT_ITERATIONS) {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val prefix = ByteArray(8).also(rnd::nextBytes)
        val header = ByteArrayOutputStream().apply {
            write(MAGIC)
            DataOutputStream(this).writeInt(iterations)
            write(salt); write(prefix)
        }.toByteArray()
        val key = deriveKey(password, salt, iterations)
        val headerHash = MessageDigest.getInstance("SHA-256").digest(header)
        val dout = DataOutputStream(out)
        dout.write(header)
        var offset = 0
        var index = 0
        do {
            val len = minOf(CHUNK, plain.size - offset)
            val last = offset + len >= plain.size
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, index)))
            cipher.updateAAD(aad(headerHash, index, last))
            val ct = cipher.doFinal(plain, offset, len)
            dout.writeInt(ct.size)
            dout.write(ct)
            offset += len
            index++
        } while (offset < plain.size)
        dout.flush()
    }

    fun decrypt(input: InputStream, password: CharArray): ByteArray {
        val din = DataInputStream(input)
        val magic = ByteArray(MAGIC.size).also { din.readFully(it) }
        if (!magic.contentEquals(MAGIC)) throw WrongPasswordOrCorrupt()
        val iterations = din.readInt()
        if (iterations < 10_000 || iterations > 10_000_000) throw WrongPasswordOrCorrupt()
        val salt = ByteArray(16).also { din.readFully(it) }
        val prefix = ByteArray(8).also { din.readFully(it) }
        val header = ByteArrayOutputStream().apply {
            write(magic); DataOutputStream(this).writeInt(iterations); write(salt); write(prefix)
        }.toByteArray()
        val headerHash = MessageDigest.getInstance("SHA-256").digest(header)
        val key = deriveKey(password, salt, iterations)
        val out = ByteArrayOutputStream()
        var index = 0
        var sawLast = false
        while (true) {
            val len = try { din.readInt() } catch (e: EOFException) { break }
            if (len <= 0 || len > CHUNK + 64) throw WrongPasswordOrCorrupt()
            val ct = ByteArray(len).also { din.readFully(it) }
            val plain = tryDecrypt(key, prefix, index, headerHash, ct, false)
                ?: tryDecrypt(key, prefix, index, headerHash, ct, true)
                ?: throw WrongPasswordOrCorrupt()
            if (plain.second) sawLast = true
            out.write(plain.first)
            index++
            if (plain.second) break
        }
        if (!sawLast) throw WrongPasswordOrCorrupt()
        return out.toByteArray()
    }

    private fun tryDecrypt(key: SecretKeySpec, prefix: ByteArray, index: Int, headerHash: ByteArray, ct: ByteArray, last: Boolean): Pair<ByteArray, Boolean>? =
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, index)))
            cipher.updateAAD(aad(headerHash, index, last))
            cipher.doFinal(ct) to last
        } catch (e: AEADBadTagException) {
            null
        } catch (e: javax.crypto.BadPaddingException) {
            null
        }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun nonce(prefix: ByteArray, index: Int): ByteArray =
        ByteBuffer.allocate(12).put(prefix).putInt(index).array()

    private fun aad(headerHash: ByteArray, index: Int, last: Boolean): ByteArray =
        ByteBuffer.allocate(headerHash.size + 5).put(headerHash).putInt(index).put(if (last) 1.toByte() else 0.toByte()).array()
}
