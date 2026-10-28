package uz.lifeos.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.lifeos.app.data.backup.BackupCrypto
import java.io.ByteArrayOutputStream

/** REQ-BAK-03: noto'g'ri parol aniq xato; qisqartirilgan fayl aniqlanadi; round-trip aynan teng. */
class BackupCryptoTest {
    private fun enc(data: ByteArray, pw: String): ByteArray =
        ByteArrayOutputStream().also { BackupCrypto.encrypt(data, pw.toCharArray(), it, iterations = 20_000) }.toByteArray()

    @Test
    fun round_trip_various_sizes() {
        for (size in listOf(0, 1, 1 shl 20, (1 shl 20) + 3, 2 * (1 shl 20) + 17)) {
            val data = ByteArray(size) { (it * 7 + 3).toByte() }
            val e = enc(data, "parol123")
            assertTrue(BackupCrypto.isEncrypted(e))
            assertArrayEquals(data, BackupCrypto.decrypt(e.inputStream(), "parol123".toCharArray()))
        }
    }

    @Test
    fun wrong_password_and_truncation_fail() {
        val data = ByteArray(3 * (1 shl 20)) { it.toByte() }
        val e = enc(data, "parol123")
        assertTrue(runCatching { BackupCrypto.decrypt(e.inputStream(), "xato-parol".toCharArray()) }.exceptionOrNull() is BackupCrypto.WrongPasswordOrCorrupt)
        val cut = e.copyOf(e.size / 2)
        assertTrue(runCatching { BackupCrypto.decrypt(cut.inputStream(), "parol123".toCharArray()) }.isFailure)
        val tampered = e.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        assertTrue(runCatching { BackupCrypto.decrypt(tampered.inputStream(), "parol123".toCharArray()) }.isFailure)
    }
}
