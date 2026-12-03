package com.example.core.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.database.VaultDao
import com.example.core.database.VaultEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class VaultLockResult(
    val succeeded: Int,
    val failed: Int,
    val errors: List<String>
)

class VaultManager(
    private val context: Context,
    private val vaultDao: VaultDao,
    private val cryptoManager: VaultCryptoManager = VaultCryptoManager()
) {
    private val vaultDir: File by lazy {
        File(context.filesDir, "rm_vault_store").apply {
            if (!exists()) mkdirs()
            ensureNoMedia(this)
        }
    }

    private val tempViewDir: File by lazy {
        File(context.cacheDir, "rm_vault_temp").apply {
            if (!exists()) mkdirs()
            ensureNoMedia(this)
        }
    }

    val entriesFlow: Flow<List<VaultEntryEntity>> = vaultDao.observeAllEntries()

    private fun ensureNoMedia(dir: File) {
        val noMedia = File(dir, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }

    suspend fun lockFile(
        sourceFile: File,
        mimeType: String,
        vaultAlbum: String = "Default",
        removeOriginalAfterVerify: Boolean = true,
        width: Int = 0,
        height: Int = 0,
        durationMs: Long = 0L
    ): Result<VaultEntryEntity> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.isFile) { "Source file not found: ${sourceFile.name}" }
            val entryId = UUID.randomUUID().toString()
            val encName = "$entryId.rmv"
            val destFile = File(vaultDir, encName)

            val verification = FileInputStream(sourceFile).use { fis ->
                cryptoManager.encryptStreamToFile(fis, destFile)
            }
            if (!verification.verified || !destFile.exists()) {
                destFile.delete()
                throw SecurityException("Failed to verify encrypted file")
            }

            val entry = VaultEntryEntity(
                id = entryId,
                originalName = sourceFile.name,
                originalPath = sourceFile.absolutePath,
                originalRelativeParent = sourceFile.parentFile?.name ?: "",
                originalMimeType = mimeType,
                isDirectory = false,
                originalSize = sourceFile.length(),
                encryptedFileName = encName,
                encryptedSize = verification.encryptedFileSize,
                sha256Original = verification.originalSha256,
                vaultAlbum = vaultAlbum,
                createdAt = System.currentTimeMillis(),
                modifiedAt = sourceFile.lastModified(),
                width = width,
                height = height,
                durationMs = durationMs
            )
            vaultDao.insertEntry(entry)

            if (removeOriginalAfterVerify) {
                sourceFile.delete()
            }
            entry
        }
    }

    suspend fun lockFolder(
        folder: File,
        removeOriginalAfterVerify: Boolean = true
    ): VaultLockResult = withContext(Dispatchers.IO) {
        var succeeded = 0
        var failed = 0
        val errors = mutableListOf<String>()

        if (!folder.exists() || !folder.isDirectory) {
            return@withContext VaultLockResult(0, 1, listOf("Folder does not exist"))
        }

        val rootPath = folder.absolutePath
        val files = folder.walkTopDown().filter { it.isFile }.toList()
        for (file in files) {
            val relParent = file.parentFile?.absolutePath
                ?.removePrefix(rootPath)
                ?.trimStart(File.separatorChar)
                ?: ""
            val mime = android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase())
                ?: "application/octet-stream"
            val entryId = UUID.randomUUID().toString()
            val encName = "$entryId.rmv"
            val destFile = File(vaultDir, encName)
            val res = runCatching {
                val verification = FileInputStream(file).use { fis ->
                    cryptoManager.encryptStreamToFile(fis, destFile)
                }
                if (!verification.verified) throw SecurityException("Verification failed")
                val entry = VaultEntryEntity(
                    id = entryId,
                    originalName = file.name,
                    originalPath = file.absolutePath,
                    originalRelativeParent = if (relParent.isBlank()) folder.name else "${folder.name}/$relParent",
                    originalMimeType = mime,
                    isDirectory = false,
                    originalSize = file.length(),
                    encryptedFileName = encName,
                    encryptedSize = verification.encryptedFileSize,
                    sha256Original = verification.originalSha256,
                    vaultAlbum = folder.name,
                    createdAt = System.currentTimeMillis(),
                    modifiedAt = file.lastModified()
                )
                vaultDao.insertEntry(entry)
                if (removeOriginalAfterVerify) file.delete()
            }
            if (res.isSuccess) succeeded++ else {
                failed++
                destFile.delete()
                errors.add("${file.name}: ${res.exceptionOrNull()?.message}")
            }
        }
        if (removeOriginalAfterVerify && failed == 0) {
            folder.deleteRecursively()
        }
        VaultLockResult(succeeded, failed, errors)
    }

    suspend fun lockFromUri(
        uri: Uri,
        mimeType: String?,
        vaultAlbum: String = "Default",
        width: Int = 0,
        height: Int = 0,
        durationMs: Long = 0L
    ): Result<VaultEntryEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "item_${System.currentTimeMillis()}"
            var size = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
            val entryId = UUID.randomUUID().toString()
            val encName = "$entryId.rmv"
            val destFile = File(vaultDir, encName)

            val verification = resolver.openInputStream(uri)?.use { input ->
                cryptoManager.encryptStreamToFile(input, destFile)
            } ?: throw IllegalStateException("Cannot open input stream for URI")

            val entry = VaultEntryEntity(
                id = entryId,
                originalName = displayName,
                originalPath = uri.toString(),
                originalRelativeParent = "",
                originalMimeType = mimeType ?: resolver.getType(uri) ?: "application/octet-stream",
                isDirectory = false,
                originalSize = size,
                encryptedFileName = encName,
                encryptedSize = verification.encryptedFileSize,
                sha256Original = verification.originalSha256,
                vaultAlbum = vaultAlbum,
                width = width,
                height = height,
                durationMs = durationMs
            )
            vaultDao.insertEntry(entry)
            entry
        }
    }

    suspend fun decryptToTempFile(entry: VaultEntryEntity): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val encFile = File(vaultDir, entry.encryptedFileName)
            require(encFile.exists()) { "Encrypted payload missing" }
            val ext = entry.originalName.substringAfterLast('.', "")
            val tempFile = File(tempViewDir, "${entry.id}_view${if (ext.isNotEmpty()) ".$ext" else ""}")
            FileOutputStream(tempFile).use { fos ->
                cryptoManager.decryptFileToStream(encFile, fos)
            }
            tempFile
        }
    }

    suspend fun decryptThumbnailBytes(entry: VaultEntryEntity): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val encFile = File(vaultDir, entry.encryptedFileName)
            if (!encFile.exists()) return@runCatching null
            if (entry.originalSize > 20 * 1024 * 1024L) return@runCatching null
            cryptoManager.decryptFileToBytes(encFile)
        }.getOrNull()
    }

    suspend fun restoreEntry(
        entry: VaultEntryEntity,
        fallbackDirectory: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val encFile = File(vaultDir, entry.encryptedFileName)
            require(encFile.exists()) { "Encrypted vault file missing" }

            val originalTarget = if (entry.originalPath.startsWith("/")) File(entry.originalPath) else null
            val targetDir = when {
                originalTarget?.parentFile != null && (originalTarget.parentFile!!.exists() || originalTarget.parentFile!!.mkdirs()) && originalTarget.parentFile!!.canWrite() ->
                    originalTarget.parentFile!!
                else -> {
                    if (entry.originalRelativeParent.isNotBlank()) {
                        File(fallbackDirectory, entry.originalRelativeParent).apply { mkdirs() }
                    } else {
                        fallbackDirectory.apply { mkdirs() }
                    }
                }
            }

            var destFile = File(targetDir, entry.originalName)
            if (destFile.exists()) {
                val base = entry.originalName.substringBeforeLast('.')
                val ext = entry.originalName.substringAfterLast('.', "")
                destFile = File(targetDir, "${base}_restored_${System.currentTimeMillis()}${if (ext.isNotEmpty()) ".$ext" else ""}")
            }

            val restoredHash = FileOutputStream(destFile).use { fos ->
                cryptoManager.decryptFileToStream(encFile, fos)
            }
            if (entry.sha256Original.isNotBlank() && restoredHash != entry.sha256Original) {
                destFile.delete()
                throw SecurityException("Restored file integrity check failed")
            }

            encFile.delete()
            vaultDao.deleteEntryById(entry.id)
            destFile
        }
    }

    suspend fun deletePermanently(entry: VaultEntryEntity) = withContext(Dispatchers.IO) {
        File(vaultDir, entry.encryptedFileName).delete()
        vaultDao.deleteEntryById(entry.id)
    }

    suspend fun renameEntry(id: String, newName: String) {
        vaultDao.renameEntry(id, newName)
    }

    suspend fun moveEntryToAlbum(id: String, album: String) {
        vaultDao.moveEntryToAlbum(id, album)
    }

    fun clearTempDecryptedCache() {
        tempViewDir.listFiles()?.forEach { it.delete() }
    }

    suspend fun wipeAllVaultData() = withContext(Dispatchers.IO) {
        vaultDir.listFiles()?.forEach { if (it.name != ".nomedia") it.delete() }
        clearTempDecryptedCache()
        vaultDao.deleteAllEntries()
    }

    suspend fun exportEncryptedBackup(
        destinationFile: File,
        passphrase: CharArray
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = vaultDao.getAllEntriesOnce()
            ZipOutputStream(BufferedOutputStream(FileOutputStream(destinationFile))).use { zos ->
                // Write metadata manifest JSON
                val manifestJson = buildString {
                    append("[")
                    entries.forEachIndexed { index, e ->
                        if (index > 0) append(",")
                        append("{")
                        append("\"id\":\"${escapeJson(e.id)}\",")
                        append("\"originalName\":\"${escapeJson(e.originalName)}\",")
                        append("\"originalPath\":\"${escapeJson(e.originalPath)}\",")
                        append("\"originalRelativeParent\":\"${escapeJson(e.originalRelativeParent)}\",")
                        append("\"originalMimeType\":\"${escapeJson(e.originalMimeType)}\",")
                        append("\"originalSize\":${e.originalSize},")
                        append("\"encryptedFileName\":\"${escapeJson(e.encryptedFileName)}\",")
                        append("\"sha256Original\":\"${escapeJson(e.sha256Original)}\",")
                        append("\"vaultAlbum\":\"${escapeJson(e.vaultAlbum)}\",")
                        append("\"createdAt\":${e.createdAt},")
                        append("\"modifiedAt\":${e.modifiedAt},")
                        append("\"width\":${e.width},")
                        append("\"height\":${e.height},")
                        append("\"durationMs\":${e.durationMs}")
                        append("}")
                    }
                    append("]")
                }
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifestJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                for (entry in entries) {
                    val encFile = File(vaultDir, entry.encryptedFileName)
                    if (encFile.exists()) {
                        zos.putNextEntry(ZipEntry("blobs/${entry.encryptedFileName}.rmb"))
                        cryptoManager.exportWithPassphrase(encFile, passphrase, zos)
                        zos.closeEntry()
                    }
                }
            }
            entries.size
        }
    }

    suspend fun importEncryptedBackup(
        backupUri: Uri,
        passphrase: CharArray
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "vault_restore_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                var manifestStr: String? = null
                context.contentResolver.openInputStream(backupUri)?.use { input ->
                    ZipInputStream(BufferedInputStream(input)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val name = entry.name
                            if (!entry.isDirectory) {
                                if (name == "manifest.json") {
                                    manifestStr = zis.readBytes().toString(Charsets.UTF_8)
                                } else if (name.startsWith("blobs/") && !name.contains("..")) {
                                    val blobName = File(name).name
                                    val outFile = File(tempDir, blobName)
                                    FileOutputStream(outFile).use { zis.copyTo(it) }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                } ?: throw IllegalStateException("Cannot read backup file")

                val jsonArray = org.json.JSONArray(manifestStr ?: "[]")
                var restoredCount = 0
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val encName = obj.getString("encryptedFileName")
                    val rmbFile = File(tempDir, "$encName.rmb")
                    if (rmbFile.exists()) {
                        val destFile = File(vaultDir, encName)
                        FileInputStream(rmbFile).use { fis ->
                            cryptoManager.importFromPassphrase(fis, passphrase, destFile)
                        }
                        val entity = VaultEntryEntity(
                            id = obj.getString("id"),
                            originalName = obj.getString("originalName"),
                            originalPath = obj.optString("originalPath", ""),
                            originalRelativeParent = obj.optString("originalRelativeParent", ""),
                            originalMimeType = obj.optString("originalMimeType", "application/octet-stream"),
                            isDirectory = false,
                            originalSize = obj.optLong("originalSize", 0L),
                            encryptedFileName = encName,
                            encryptedSize = destFile.length(),
                            sha256Original = obj.optString("sha256Original", ""),
                            vaultAlbum = obj.optString("vaultAlbum", "Default"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            modifiedAt = obj.optLong("modifiedAt", System.currentTimeMillis()),
                            width = obj.optInt("width", 0),
                            height = obj.optInt("height", 0),
                            durationMs = obj.optLong("durationMs", 0L)
                        )
                        vaultDao.insertEntry(entity)
                        restoredCount++
                    }
                }
                restoredCount
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    private fun escapeJson(str: String): String =
        str.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}
