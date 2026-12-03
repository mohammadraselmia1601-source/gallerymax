package com.example.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest

data class FileHashes(
    val md5: String,
    val sha1: String,
    val sha256: String
)

object HashUtils {
    suspend fun computeHashes(file: File): FileHashes = withContext(Dispatchers.IO) {
        FileInputStream(file).use { computeHashes(it) }
    }

    suspend fun computeHashes(input: InputStream): FileHashes = withContext(Dispatchers.IO) {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65_536)
        BufferedInputStream(input).use { bis ->
            while (isActive) {
                val read = bis.read(buffer)
                if (read <= 0) break
                md5.update(buffer, 0, read)
                sha1.update(buffer, 0, read)
                sha256.update(buffer, 0, read)
            }
        }
        FileHashes(
            md5 = md5.digest().toHex(),
            sha1 = sha1.digest().toHex(),
            sha256 = sha256.digest().toHex()
        )
    }

    suspend fun computeSha256(file: File): String = withContext(Dispatchers.IO) {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65_536)
        BufferedInputStream(FileInputStream(file)).use { bis ->
            while (isActive) {
                val read = bis.read(buffer)
                if (read <= 0) break
                sha256.update(buffer, 0, read)
            }
        }
        sha256.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
