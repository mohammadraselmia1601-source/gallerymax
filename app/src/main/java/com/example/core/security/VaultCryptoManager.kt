package com.example.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

interface MasterKeyProvider {
    fun getOrCreateMasterKey(): SecretKey
}

class AndroidKeystoreMasterKeyProvider(
    private val alias: String = "rm_vault_master_key_v1"
) : MasterKeyProvider {
    override fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}

data class EncryptionVerificationResult(
    val encryptedFileSize: Long,
    val originalSha256: String,
    val verified: Boolean
)

/**
 * Chunked AES-256-GCM File Crypto Engine.
 *
 * File format (RMV1):
 * - 4 bytes magic: "RMV1"
 * - 4 bytes int: wrapped DEK length
 * - 12 bytes: wrap IV (for Android Keystore master key GCM)
 * - N bytes: wrapped 256-bit DEK ciphertext + 16B GCM tag
 * - 4 bytes int: chunk size (default 65536)
 * - Repeated chunks until EOF:
 *   - 4 bytes int: plaintext chunk length (1..chunkSize)
 *   - 12 bytes: chunk random IV
 *   - (plaintextLen + 16) bytes: AES-256-GCM ciphertext + auth tag with AAD = chunkIndex
 */
class VaultCryptoManager(
    private val masterKeyProvider: MasterKeyProvider = AndroidKeystoreMasterKeyProvider()
) {
    private val secureRandom = SecureRandom()

    companion object {
        private val MAGIC = byteArrayOf('R'.code.toByte(), 'M'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
        private const val CHUNK_SIZE = 65_536
        private const val IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val PBKDF2_ITERATIONS = 120_000
    }

    fun encryptStreamToFile(
        input: InputStream,
        destinationFile: File,
        onProgress: ((Long) -> Unit)? = null
    ): EncryptionVerificationResult {
        val masterKey = masterKeyProvider.getOrCreateMasterKey()
        val dekBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val dekKey = SecretKeySpec(dekBytes, "AES")

        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val wrapIv = wrapCipher.iv
        require(wrapIv.size == IV_LENGTH) { "Invalid IV length from Keystore" }
        val wrappedDek = wrapCipher.doFinal(dekBytes)
        // Clear raw DEK bytes only after dekKey usage finishes at the end
        val digest = MessageDigest.getInstance("SHA-256")

        val tempDest = File(destinationFile.parentFile, "${destinationFile.name}.tmp")
        var totalPlainBytes = 0L

        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tempDest))).use { out ->
                out.write(MAGIC)
                out.writeInt(wrappedDek.size)
                out.write(wrapIv)
                out.write(wrappedDek)
                out.writeInt(CHUNK_SIZE)

                val buffer = ByteArray(CHUNK_SIZE)
                val bufferedIn = BufferedInputStream(input)
                var chunkIndex = 0L

                while (true) {
                    val read = readFullyChunk(bufferedIn, buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    totalPlainBytes += read

                    val chunkIv = ByteArray(IV_LENGTH).also { secureRandom.nextBytes(it) }
                    val chunkCipher = Cipher.getInstance("AES/GCM/NoPadding")
                    chunkCipher.init(
                        Cipher.ENCRYPT_MODE,
                        dekKey,
                        GCMParameterSpec(GCM_TAG_BITS, chunkIv)
                    )
                    chunkCipher.updateAAD(longToBytes(chunkIndex))
                    val encryptedChunk = chunkCipher.doFinal(buffer, 0, read)

                    out.writeInt(read)
                    out.write(chunkIv)
                    out.write(encryptedChunk)
                    chunkIndex++
                    onProgress?.invoke(totalPlainBytes)
                }
                out.flush()
            }

            val originalSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            // Verify encrypted output by streaming decryption hash check before committing
            val verifiedHash = computeDecryptedSha256(tempDest)
            if (verifiedHash != originalSha256) {
                tempDest.delete()
                throw SecurityException("Encrypted output verification failed")
            }

            if (destinationFile.exists()) destinationFile.delete()
            if (!tempDest.renameTo(destinationFile)) {
                tempDest.copyTo(destinationFile, overwrite = true)
                tempDest.delete()
            }

            return EncryptionVerificationResult(
                encryptedFileSize = destinationFile.length(),
                originalSha256 = originalSha256,
                verified = true
            )
        } finally {
            dekBytes.fill(0)
        }
    }

    fun decryptFileToStream(
        encryptedFile: File,
        output: OutputStream,
        onProgress: ((Long) -> Unit)? = null
    ): String {
        val masterKey = masterKeyProvider.getOrCreateMasterKey()
        val digest = MessageDigest.getInstance("SHA-256")
        var totalWritten = 0L

        DataInputStream(BufferedInputStream(FileInputStream(encryptedFile))).use { dis ->
            val magic = ByteArray(4)
            dis.readFully(magic)
            if (!magic.contentEquals(MAGIC)) {
                throw SecurityException("Invalid RM Vault file header")
            }
            val wrappedLen = dis.readInt()
            if (wrappedLen <= 0 || wrappedLen > 4096) {
                throw SecurityException("Corrupted DEK header")
            }
            val wrapIv = ByteArray(IV_LENGTH)
            dis.readFully(wrapIv)
            val wrappedDek = ByteArray(wrappedLen)
            dis.readFully(wrappedDek)
            val chunkSize = dis.readInt()
            if (chunkSize <= 0 || chunkSize > 1024 * 1024) {
                throw SecurityException("Invalid chunk size")
            }

            val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            unwrapCipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            val dekBytes = unwrapCipher.doFinal(wrappedDek)
            val dekKey = SecretKeySpec(dekBytes, "AES")

            try {
                val bufferedOut = BufferedOutputStream(output)
                var chunkIndex = 0L
                while (true) {
                    val plainLen = try {
                        dis.readInt()
                    } catch (_: java.io.EOFException) {
                        break
                    }
                    if (plainLen <= 0 || plainLen > chunkSize) {
                        throw SecurityException("Invalid chunk length at $chunkIndex")
                    }
                    val chunkIv = ByteArray(IV_LENGTH)
                    dis.readFully(chunkIv)
                    val cipherChunk = ByteArray(plainLen + GCM_TAG_BYTES)
                    dis.readFully(cipherChunk)

                    val chunkCipher = Cipher.getInstance("AES/GCM/NoPadding")
                    chunkCipher.init(
                        Cipher.DECRYPT_MODE,
                        dekKey,
                        GCMParameterSpec(GCM_TAG_BITS, chunkIv)
                    )
                    chunkCipher.updateAAD(longToBytes(chunkIndex))
                    val plain = chunkCipher.doFinal(cipherChunk)
                    digest.update(plain)
                    bufferedOut.write(plain)
                    totalWritten += plain.size
                    chunkIndex++
                    onProgress?.invoke(totalWritten)
                }
                bufferedOut.flush()
            } finally {
                dekBytes.fill(0)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun decryptFileToBytes(encryptedFile: File): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        decryptFileToStream(encryptedFile, baos)
        return baos.toByteArray()
    }

    /**
     * Re-wraps an RMV1 file's DEK with a passphrase-derived AES-256 key for portable encrypted backup,
     * never exposing plaintext keys or exporting Android Keystore keys.
     */
    fun exportWithPassphrase(encryptedFile: File, passphrase: CharArray, outStream: OutputStream) {
        val masterKey = masterKeyProvider.getOrCreateMasterKey()
        DataInputStream(BufferedInputStream(FileInputStream(encryptedFile))).use { dis ->
            val magic = ByteArray(4)
            dis.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw SecurityException("Invalid vault file")
            val wrappedLen = dis.readInt()
            val wrapIv = ByteArray(IV_LENGTH).also { dis.readFully(it) }
            val wrappedDek = ByteArray(wrappedLen).also { dis.readFully(it) }
            val chunkSize = dis.readInt()

            val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            unwrapCipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            val dekBytes = unwrapCipher.doFinal(wrappedDek)

            val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
            val backupKey = derivePassphraseKey(passphrase, salt)
            val backupWrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            val backupIv = ByteArray(IV_LENGTH).also { secureRandom.nextBytes(it) }
            backupWrapCipher.init(Cipher.ENCRYPT_MODE, backupKey, GCMParameterSpec(GCM_TAG_BITS, backupIv))
            val backupWrappedDek = backupWrapCipher.doFinal(dekBytes)
            dekBytes.fill(0)

            val dos = DataOutputStream(BufferedOutputStream(outStream))
            dos.write(byteArrayOf('R'.code.toByte(), 'M'.code.toByte(), 'B'.code.toByte(), '1'.code.toByte()))
            dos.write(salt)
            dos.writeInt(backupWrappedDek.size)
            dos.write(backupIv)
            dos.write(backupWrappedDek)
            dos.writeInt(chunkSize)
            dis.copyTo(dos)
            dos.flush()
        }
    }

    fun importFromPassphrase(backupStream: InputStream, passphrase: CharArray, destinationFile: File) {
        val masterKey = masterKeyProvider.getOrCreateMasterKey()
        val dis = DataInputStream(BufferedInputStream(backupStream))
        val magic = ByteArray(4).also { dis.readFully(it) }
        val expected = byteArrayOf('R'.code.toByte(), 'M'.code.toByte(), 'B'.code.toByte(), '1'.code.toByte())
        if (!magic.contentEquals(expected)) throw SecurityException("Invalid backup file format")

        val salt = ByteArray(16).also { dis.readFully(it) }
        val wrappedLen = dis.readInt()
        if (wrappedLen <= 0 || wrappedLen > 4096) throw SecurityException("Corrupted backup header")
        val backupIv = ByteArray(IV_LENGTH).also { dis.readFully(it) }
        val backupWrappedDek = ByteArray(wrappedLen).also { dis.readFully(it) }
        val chunkSize = dis.readInt()

        val backupKey = derivePassphraseKey(passphrase, salt)
        val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        unwrapCipher.init(Cipher.DECRYPT_MODE, backupKey, GCMParameterSpec(GCM_TAG_BITS, backupIv))
        val dekBytes = unwrapCipher.doFinal(backupWrappedDek)

        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val localWrapIv = wrapCipher.iv
        val localWrappedDek = wrapCipher.doFinal(dekBytes)
        dekBytes.fill(0)

        DataOutputStream(BufferedOutputStream(FileOutputStream(destinationFile))).use { dos ->
            dos.write(MAGIC)
            dos.writeInt(localWrappedDek.size)
            dos.write(localWrapIv)
            dos.write(localWrappedDek)
            dos.writeInt(chunkSize)
            dis.copyTo(dos)
            dos.flush()
        }
    }

    private fun computeDecryptedSha256(file: File): String {
        return decryptFileToStream(file, OutputStream.nullOutputStream())
    }

    private fun derivePassphraseKey(passphrase: CharArray, salt: ByteArray): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, 256)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun readFullyChunk(input: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read == -1) break
            offset += read
        }
        return offset
    }

    private fun longToBytes(value: Long): ByteArray {
        return ByteBuffer.allocate(8).putLong(value).array()
    }
}
