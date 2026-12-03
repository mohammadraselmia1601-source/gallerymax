package com.example

import com.example.core.security.MasterKeyProvider
import com.example.core.security.VaultCryptoManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.createTempDirectory
import kotlin.random.Random

class VaultCryptoManagerTest {

    private class InMemoryMasterKeyProvider : MasterKeyProvider {
        private val key: SecretKey = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
        override fun getOrCreateMasterKey(): SecretKey = key
    }

    @Test
    fun `encrypt and decrypt multi-chunk payload verifies integrity`() {
        val dir = createTempDirectory("vault_test").toFile()
        try {
            val crypto = VaultCryptoManager(InMemoryMasterKeyProvider())
            val plain = Random(42).nextBytes(200_000) // > 3 chunks (64KB each)
            val encFile = File(dir, "sample.rmv")

            val result = crypto.encryptStreamToFile(ByteArrayInputStream(plain), encFile)
            assertTrue(result.verified)
            assertTrue(encFile.length() > plain.size)

            val out = ByteArrayOutputStream()
            val decryptedSha = crypto.decryptFileToStream(encFile, out)
            assertEquals(result.originalSha256, decryptedSha)
            assertArrayEquals(plain, out.toByteArray())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(expected = Exception::class)
    fun `tampered ciphertext fails GCM tag verification`() {
        val dir = createTempDirectory("vault_tamper").toFile()
        try {
            val crypto = VaultCryptoManager(InMemoryMasterKeyProvider())
            val plain = "Sensitive document payload".toByteArray()
            val encFile = File(dir, "tamper.rmv")
            crypto.encryptStreamToFile(ByteArrayInputStream(plain), encFile)

            // Flip a byte near the end of the encrypted payload
            RandomAccessFile(encFile, "rw").use { raf ->
                val pos = raf.length() - 5
                raf.seek(pos)
                val b = raf.readByte()
                raf.seek(pos)
                raf.writeByte((b.toInt() xor 0xFF))
            }

            crypto.decryptFileToStream(encFile, ByteArrayOutputStream())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `passphrase backup export and import succeeds across keys`() {
        val dir = createTempDirectory("vault_backup").toFile()
        try {
            val cryptoA = VaultCryptoManager(InMemoryMasterKeyProvider())
            val plain = Random(99).nextBytes(75_000)
            val encFile = File(dir, "orig.rmv")
            val res = cryptoA.encryptStreamToFile(ByteArrayInputStream(plain), encFile)

            val backupFile = File(dir, "backup.rmb")
            backupFile.outputStream().use { fos ->
                cryptoA.exportWithPassphrase(encFile, "StrongPassphrase!1".toCharArray(), fos)
            }

            val restoredFile = File(dir, "restored.rmv")
            backupFile.inputStream().use { fis ->
                cryptoA.importFromPassphrase(fis, "StrongPassphrase!1".toCharArray(), restoredFile)
            }

            val out = ByteArrayOutputStream()
            val sha = cryptoA.decryptFileToStream(restoredFile, out)
            assertEquals(res.originalSha256, sha)
            assertArrayEquals(plain, out.toByteArray())
        } finally {
            dir.deleteRecursively()
        }
    }
}
