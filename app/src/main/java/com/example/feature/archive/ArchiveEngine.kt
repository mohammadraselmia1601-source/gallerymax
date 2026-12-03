package com.example.feature.archive

import android.content.Context
import android.media.MediaScannerConnection
import com.example.core.storage.FileOperationProgress
import com.github.junrar.Archive as RarArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

enum class ArchiveOutputFormat(val label: String, val extension: String) {
    ZIP("ZIP", "zip"),
    SEVEN_Z("7Z", "7z"),
    TAR("TAR", "tar"),
    TAR_GZ("TAR.GZ", "tar.gz"),
    TAR_BZ2("TAR.BZ2", "tar.bz2"),
    TAR_XZ("TAR.XZ", "tar.xz")
}

enum class ArchiveCompressionLevel(val label: String) {
    STORE("Store"),
    FAST("Fast"),
    NORMAL("Normal"),
    MAXIMUM("Maximum")
}

data class ArchiveEntryInfo(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val uncompressedSize: Long,
    val compressedSize: Long,
    val lastModifiedMs: Long,
    val isEncrypted: Boolean
)

data class ArchiveInspection(
    val archiveFile: File,
    val formatName: String,
    val totalFiles: Int,
    val totalFolders: Int,
    val compressedSize: Long,
    val estimatedUncompressedSize: Long,
    val isEncrypted: Boolean,
    val entries: List<ArchiveEntryInfo>
) {
    val compressionRatioPercent: Int
        get() = if (estimatedUncompressedSize > 0) {
            ((1.0 - (compressedSize.toDouble() / estimatedUncompressedSize.toDouble())) * 100.0)
                .toInt()
                .coerceIn(0, 99)
        } else 0
}

data class ArchiveCreateOptions(
    val format: ArchiveOutputFormat,
    val compressionLevel: ArchiveCompressionLevel,
    val outputName: String,
    val password: String = "",
    val useAes256: Boolean = true,
    val splitVolumeSizeMb: Int = 0, // >0 supported for ZIP
    val preserveStructure: Boolean = true,
    val includeHiddenFiles: Boolean = false
)

class ArchiveEngine(private val context: Context?) {

    companion object {
        private const val MAX_EXTRACTED_BYTES_LIMIT = 20L * 1024 * 1024 * 1024 // 20 GB bomb cap
        private const val MAX_ARCHIVE_ENTRIES = 100_000
    }

    fun detectFormat(file: File): String {
        val name = file.name.lowercase()
        return when {
            name.endsWith(".tar.gz") || name.endsWith(".tgz") -> "TAR.GZ"
            name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> "TAR.BZ2"
            name.endsWith(".tar.xz") || name.endsWith(".txz") -> "TAR.XZ"
            name.endsWith(".zip") || name.endsWith(".zipx") -> "ZIP"
            name.endsWith(".cbz") -> "CBZ"
            name.endsWith(".7z") -> "7Z"
            name.endsWith(".tar") -> "TAR"
            name.endsWith(".gz") -> "GZIP"
            name.endsWith(".bz2") -> "BZIP2"
            name.endsWith(".xz") -> "XZ"
            name.endsWith(".rar") -> "RAR"
            name.endsWith(".cbr") -> "CBR"
            else -> file.extension.uppercase().ifBlank { "ARCHIVE" }
        }
    }

    /**
     * Prevents Zip Slip / path traversal by resolving against canonical destination root.
     */
    fun resolveSafeDestination(destRoot: File, entryPath: String): File {
        val sanitized = entryPath.replace('\\', '/').trimStart('/')
        val candidate = File(destRoot, sanitized)
        val rootCanonical = destRoot.canonicalPath
        val candCanonical = candidate.canonicalPath
        if (candCanonical != rootCanonical && !candCanonical.startsWith(rootCanonical + File.separator)) {
            throw SecurityException("Blocked unsafe archive entry path: $entryPath")
        }
        return candidate
    }

    suspend fun inspectArchive(file: File, password: String? = null): Result<ArchiveInspection> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(file.exists() && file.isFile) { "Archive file not found" }
                val format = detectFormat(file)
                val entries = mutableListOf<ArchiveEntryInfo>()
                var encrypted = false

                when (format) {
                    "ZIP", "CBZ" -> {
                        val zip = ZipFile(file)
                        zip.charset = StandardCharsets.UTF_8
                        if (!password.isNullOrEmpty() && zip.isEncrypted) {
                            zip.setPassword(password.toCharArray())
                        }
                        encrypted = zip.isEncrypted
                        for (fh in zip.fileHeaders) {
                            currentCoroutineContext().ensureActive()
                            entries.add(
                                ArchiveEntryInfo(
                                    path = fh.fileName.trimEnd('/'),
                                    name = fh.fileName.trimEnd('/').substringAfterLast('/'),
                                    isDirectory = fh.isDirectory,
                                    uncompressedSize = fh.uncompressedSize.coerceAtLeast(0L),
                                    compressedSize = fh.compressedSize.coerceAtLeast(0L),
                                    lastModifiedMs = fh.lastModifiedTimeEpoch,
                                    isEncrypted = fh.isEncrypted
                                )
                            )
                        }
                    }
                    "7Z" -> {
                        val builder = SevenZFile.builder().setFile(file)
                        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                        builder.get().use { sz ->
                            for (e in sz.entries) {
                                currentCoroutineContext().ensureActive()
                                entries.add(
                                    ArchiveEntryInfo(
                                        path = e.name.trimEnd('/'),
                                        name = e.name.trimEnd('/').substringAfterLast('/'),
                                        isDirectory = e.isDirectory,
                                        uncompressedSize = e.size.coerceAtLeast(0L),
                                        compressedSize = 0L,
                                        lastModifiedMs = if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0L,
                                        isEncrypted = false
                                    )
                                )
                            }
                        }
                    }
                    "TAR", "TAR.GZ", "TAR.BZ2", "TAR.XZ" -> {
                        openTarStream(file, format).use { tis ->
                            var entry = tis.nextEntry
                            while (entry != null) {
                                currentCoroutineContext().ensureActive()
                                entries.add(
                                    ArchiveEntryInfo(
                                        path = entry.name.trimEnd('/'),
                                        name = entry.name.trimEnd('/').substringAfterLast('/'),
                                        isDirectory = entry.isDirectory,
                                        uncompressedSize = entry.size.coerceAtLeast(0L),
                                        compressedSize = 0L,
                                        lastModifiedMs = entry.lastModifiedDate?.time ?: 0L,
                                        isEncrypted = false
                                    )
                                )
                                entry = tis.nextEntry
                            }
                        }
                    }
                    "GZIP", "BZIP2", "XZ" -> {
                        val innerName = file.nameWithoutExtension.ifBlank { "extracted_file" }
                        entries.add(
                            ArchiveEntryInfo(
                                path = innerName,
                                name = innerName,
                                isDirectory = false,
                                uncompressedSize = file.length(),
                                compressedSize = file.length(),
                                lastModifiedMs = file.lastModified(),
                                isEncrypted = false
                            )
                        )
                    }
                    "RAR", "CBR" -> {
                        val rar = if (!password.isNullOrEmpty()) RarArchive(file, password) else RarArchive(file)
                        rar.use { arc ->
                            encrypted = arc.isEncrypted
                            arc.fileHeaders.forEach { fh ->
                                currentCoroutineContext().ensureActive()
                                val cleanPath = fh.fileName.replace('\\', '/').trimEnd('/')
                                entries.add(
                                    ArchiveEntryInfo(
                                        path = cleanPath,
                                        name = cleanPath.substringAfterLast('/'),
                                        isDirectory = fh.isDirectory,
                                        uncompressedSize = fh.fullUnpackSize.coerceAtLeast(0L),
                                        compressedSize = fh.fullPackSize.coerceAtLeast(0L),
                                        lastModifiedMs = fh.mTime?.time ?: 0L,
                                        isEncrypted = fh.isEncrypted
                                    )
                                )
                            }
                        }
                    }
                    else -> throw UnsupportedOperationException("Browsing '$format' is not supported")
                }

                val filesCount = entries.count { !it.isDirectory }
                val foldersCount = entries.count { it.isDirectory }
                val estUncompressed = entries.sumOf { it.uncompressedSize }

                ArchiveInspection(
                    archiveFile = file,
                    formatName = format,
                    totalFiles = filesCount,
                    totalFolders = foldersCount,
                    compressedSize = file.length(),
                    estimatedUncompressedSize = estUncompressed,
                    isEncrypted = encrypted,
                    entries = entries
                )
            }
        }

    suspend fun extractArchive(
        archiveFile: File,
        destinationDir: File,
        password: String? = null,
        selectedPaths: Set<String>? = null, // null = extract all
        onProgress: (FileOperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destinationDir.exists()) destinationDir.mkdirs()
            val format = detectFormat(archiveFile)
            var extractedCount = 0
            var totalBytesExtracted = 0L

            fun guardBomb(bytesToAdd: Long) {
                extractedCount++
                totalBytesExtracted += bytesToAdd
                if (extractedCount > MAX_ARCHIVE_ENTRIES || totalBytesExtracted > MAX_EXTRACTED_BYTES_LIMIT) {
                    throw SecurityException("Extraction halted by archive safety limits")
                }
            }

            when (format) {
                "ZIP", "CBZ" -> {
                    val zip = ZipFile(archiveFile)
                    zip.charset = StandardCharsets.UTF_8
                    if (!password.isNullOrEmpty() && zip.isEncrypted) {
                        zip.setPassword(password.toCharArray())
                    }
                    val headers = zip.fileHeaders
                    val filtered = if (selectedPaths == null) headers else headers.filter { fh ->
                        val p = fh.fileName.trimEnd('/')
                        selectedPaths.any { sel -> p == sel || p.startsWith("$sel/") }
                    }
                    val totalSize = filtered.sumOf { it.uncompressedSize.coerceAtLeast(0L) }
                    val buffer = ByteArray(65_536)

                    for ((idx, fh) in filtered.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        val target = resolveSafeDestination(destinationDir, fh.fileName)
                        if (fh.isDirectory) {
                            target.mkdirs()
                            continue
                        }
                        target.parentFile?.mkdirs()
                        zip.getInputStream(fh).use { input ->
                            BufferedOutputStream(FileOutputStream(target)).use { output ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    guardBomb(read.toLong())
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                        onProgress(
                            FileOperationProgress(
                                title = "Extracting $format",
                                currentFile = target.name,
                                processedItems = idx + 1,
                                totalItems = filtered.size,
                                processedBytes = totalBytesExtracted,
                                totalBytes = totalSize
                            )
                        )
                    }
                }
                "7Z" -> {
                    val builder = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        val totalItems = sz.entries.count()
                        var processed = 0
                        val buffer = ByteArray(65_536)
                        var entry: SevenZArchiveEntry? = sz.nextEntry
                        while (entry != null) {
                            currentCoroutineContext().ensureActive()
                            val cleanPath = entry.name.trimEnd('/')
                            val include = selectedPaths == null || selectedPaths.any { sel ->
                                cleanPath == sel || cleanPath.startsWith("$sel/")
                            }
                            if (include) {
                                val target = resolveSafeDestination(destinationDir, entry.name)
                                if (entry.isDirectory) {
                                    target.mkdirs()
                                } else {
                                    target.parentFile?.mkdirs()
                                    BufferedOutputStream(FileOutputStream(target)).use { out ->
                                        while (true) {
                                            currentCoroutineContext().ensureActive()
                                            val read = sz.read(buffer)
                                            if (read <= 0) break
                                            guardBomb(read.toLong())
                                            out.write(buffer, 0, read)
                                        }
                                    }
                                }
                            }
                            processed++
                            onProgress(
                                FileOperationProgress(
                                    title = "Extracting 7Z",
                                    currentFile = cleanPath.substringAfterLast('/'),
                                    processedItems = processed,
                                    totalItems = totalItems,
                                    processedBytes = totalBytesExtracted,
                                    totalBytes = 0L,
                                    isIndeterminate = true
                                )
                            )
                            entry = sz.nextEntry
                        }
                    }
                }
                "TAR", "TAR.GZ", "TAR.BZ2", "TAR.XZ" -> {
                    openTarStream(archiveFile, format).use { tis ->
                        val buffer = ByteArray(65_536)
                        var entry = tis.nextEntry
                        var processed = 0
                        while (entry != null) {
                            currentCoroutineContext().ensureActive()
                            val cleanPath = entry.name.trimEnd('/')
                            val include = selectedPaths == null || selectedPaths.any { sel ->
                                cleanPath == sel || cleanPath.startsWith("$sel/")
                            }
                            if (include) {
                                val target = resolveSafeDestination(destinationDir, entry.name)
                                if (entry.isDirectory) {
                                    target.mkdirs()
                                } else {
                                    target.parentFile?.mkdirs()
                                    BufferedOutputStream(FileOutputStream(target)).use { out ->
                                        while (true) {
                                            currentCoroutineContext().ensureActive()
                                            val read = tis.read(buffer)
                                            if (read <= 0) break
                                            guardBomb(read.toLong())
                                            out.write(buffer, 0, read)
                                        }
                                    }
                                }
                            }
                            processed++
                            onProgress(
                                FileOperationProgress(
                                    title = "Extracting $format",
                                    currentFile = cleanPath.substringAfterLast('/'),
                                    processedItems = processed,
                                    totalItems = processed,
                                    processedBytes = totalBytesExtracted,
                                    totalBytes = 0L,
                                    isIndeterminate = true
                                )
                            )
                            entry = tis.nextEntry
                        }
                    }
                }
                "GZIP", "BZIP2", "XZ" -> {
                    val outName = archiveFile.nameWithoutExtension.ifBlank { "decompressed" }
                    val target = resolveSafeDestination(destinationDir, outName)
                    val compStream: InputStream = when (format) {
                        "GZIP" -> GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile)))
                        "BZIP2" -> BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile)))
                        else -> XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile)))
                    }
                    compStream.use { input ->
                        BufferedOutputStream(FileOutputStream(target)).use { out ->
                            val buffer = ByteArray(65_536)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                guardBomb(read.toLong())
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                }
                "RAR", "CBR" -> {
                    val rar = if (!password.isNullOrEmpty()) RarArchive(archiveFile, password) else RarArchive(archiveFile)
                    rar.use { arc ->
                        val headers = arc.fileHeaders
                        for ((idx, fh) in headers.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            val cleanPath = fh.fileName.replace('\\', '/').trimEnd('/')
                            val include = selectedPaths == null || selectedPaths.any { sel ->
                                cleanPath == sel || cleanPath.startsWith("$sel/")
                            }
                            if (!include) continue
                            val target = resolveSafeDestination(destinationDir, cleanPath)
                            if (fh.isDirectory) {
                                target.mkdirs()
                            } else {
                                target.parentFile?.mkdirs()
                                BufferedOutputStream(FileOutputStream(target)).use { out ->
                                    arc.extractFile(fh, out)
                                }
                                guardBomb(fh.fullUnpackSize.coerceAtLeast(0L))
                            }
                            onProgress(
                                FileOperationProgress(
                                    title = "Extracting $format",
                                    currentFile = target.name,
                                    processedItems = idx + 1,
                                    totalItems = headers.size,
                                    processedBytes = totalBytesExtracted,
                                    totalBytes = 0L
                                )
                            )
                        }
                    }
                }
                else -> throw UnsupportedOperationException("Extraction of $format is not supported")
            }

            context?.let { ctx ->
                runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(destinationDir.absolutePath), null, null) }
            }
            extractedCount
        }
    }

    suspend fun previewEntryBytes(
        archiveFile: File,
        entryPath: String,
        password: String? = null,
        maxBytes: Int = 512 * 1024
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val format = detectFormat(archiveFile)
            when (format) {
                "ZIP", "CBZ" -> {
                    val zip = ZipFile(archiveFile)
                    zip.charset = StandardCharsets.UTF_8
                    if (!password.isNullOrEmpty() && zip.isEncrypted) zip.setPassword(password.toCharArray())
                    val fh = zip.fileHeaders.firstOrNull { it.fileName.trimEnd('/') == entryPath }
                        ?: throw IllegalArgumentException("Entry not found")
                    zip.getInputStream(fh).use { it.readNBytesCompat(maxBytes) }
                }
                "7Z" -> {
                    val builder = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        var e = sz.nextEntry
                        while (e != null) {
                            if (e.name.trimEnd('/') == entryPath) {
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(16_384)
                                var total = 0
                                while (total < maxBytes) {
                                    val r = sz.read(buf, 0, minOf(buf.size, maxBytes - total))
                                    if (r <= 0) break
                                    out.write(buf, 0, r)
                                    total += r
                                }
                                return@runCatching out.toByteArray()
                            }
                            e = sz.nextEntry
                        }
                        throw IllegalArgumentException("Entry not found")
                    }
                }
                "TAR", "TAR.GZ", "TAR.BZ2", "TAR.XZ" -> {
                    openTarStream(archiveFile, format).use { tis ->
                        var e = tis.nextEntry
                        while (e != null) {
                            if (e.name.trimEnd('/') == entryPath) {
                                return@runCatching tis.readNBytesCompat(maxBytes)
                            }
                            e = tis.nextEntry
                        }
                        throw IllegalArgumentException("Entry not found")
                    }
                }
                "RAR", "CBR" -> {
                    val rar = if (!password.isNullOrEmpty()) RarArchive(archiveFile, password) else RarArchive(archiveFile)
                    rar.use { arc ->
                        val fh = arc.fileHeaders.firstOrNull { it.fileName.replace('\\', '/').trimEnd('/') == entryPath }
                            ?: throw IllegalArgumentException("Entry not found")
                        val out = java.io.ByteArrayOutputStream()
                        arc.extractFile(fh, out)
                        out.toByteArray().let { if (it.size > maxBytes) it.copyOf(maxBytes) else it }
                    }
                }
                else -> throw UnsupportedOperationException("Preview unavailable for $format")
            }
        }
    }

    suspend fun createArchive(
        sources: List<File>,
        destinationDir: File,
        options: ArchiveCreateOptions,
        onProgress: (FileOperationProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sources.isNotEmpty()) { "Select at least one file or folder" }
            if (!destinationDir.exists()) destinationDir.mkdirs()

            val cleanName = options.outputName.trim().ifEmpty { "archive_${System.currentTimeMillis()}" }
            val finalFileName = if (cleanName.lowercase().endsWith(".${options.format.extension}")) {
                cleanName
            } else {
                "$cleanName.${options.format.extension}"
            }
            val destFile = File(destinationDir, finalFileName)
            if (destFile.exists()) destFile.delete()

            val allFilesToPack = collectFilesForArchive(sources, options.includeHiddenFiles, options.preserveStructure)
            val totalBytes = allFilesToPack.sumOf { it.first.length() }
            var processedBytes = 0L

            when (options.format) {
                ArchiveOutputFormat.ZIP -> {
                    val zip = if (options.password.isNotEmpty()) {
                        ZipFile(destFile, options.password.toCharArray())
                    } else {
                        ZipFile(destFile)
                    }
                    zip.charset = StandardCharsets.UTF_8

                    val params = ZipParameters().apply {
                        compressionMethod = if (options.compressionLevel == ArchiveCompressionLevel.STORE) {
                            CompressionMethod.STORE
                        } else {
                            CompressionMethod.DEFLATE
                        }
                        compressionLevel = when (options.compressionLevel) {
                            ArchiveCompressionLevel.STORE -> CompressionLevel.NO_COMPRESSION
                            ArchiveCompressionLevel.FAST -> CompressionLevel.FAST
                            ArchiveCompressionLevel.NORMAL -> CompressionLevel.NORMAL
                            ArchiveCompressionLevel.MAXIMUM -> CompressionLevel.MAXIMUM
                        }
                        if (options.password.isNotEmpty()) {
                            isEncryptFiles = true
                            encryptionMethod = if (options.useAes256) EncryptionMethod.AES else EncryptionMethod.ZIP_STANDARD
                            aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                        }
                    }

                    if (options.splitVolumeSizeMb > 0) {
                        val splitBytes = options.splitVolumeSizeMb.toLong() * 1024L * 1024L
                        val filesOnly = allFilesToPack.map { it.first }
                        zip.createSplitZipFile(filesOnly, params, true, splitBytes)
                    } else {
                        for ((idx, pair) in allFilesToPack.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            val (file, entryName) = pair
                            val p = ZipParameters(params).apply { fileNameInZip = entryName }
                            zip.addFile(file, p)
                            processedBytes += file.length()
                            onProgress(
                                FileOperationProgress(
                                    title = "Creating ZIP",
                                    currentFile = file.name,
                                    processedItems = idx + 1,
                                    totalItems = allFilesToPack.size,
                                    processedBytes = processedBytes,
                                    totalBytes = totalBytes
                                )
                            )
                        }
                    }
                }
                ArchiveOutputFormat.SEVEN_Z -> {
                    SevenZOutputFile(destFile).use { szOut ->
                        val method = when (options.compressionLevel) {
                            ArchiveCompressionLevel.STORE -> SevenZMethod.COPY
                            else -> SevenZMethod.LZMA2
                        }
                        szOut.setContentCompression(method)
                        val buf = ByteArray(65_536)
                        for ((idx, pair) in allFilesToPack.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            val (file, entryName) = pair
                            val entry = szOut.createArchiveEntry(file, entryName)
                            szOut.putArchiveEntry(entry)
                            FileInputStream(file).use { fis ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val r = fis.read(buf)
                                    if (r <= 0) break
                                    szOut.write(buf, 0, r)
                                    processedBytes += r
                                }
                            }
                            szOut.closeArchiveEntry()
                            onProgress(
                                FileOperationProgress(
                                    title = "Creating 7Z",
                                    currentFile = file.name,
                                    processedItems = idx + 1,
                                    totalItems = allFilesToPack.size,
                                    processedBytes = processedBytes,
                                    totalBytes = totalBytes
                                )
                            )
                        }
                        szOut.finish()
                    }
                }
                ArchiveOutputFormat.TAR,
                ArchiveOutputFormat.TAR_GZ,
                ArchiveOutputFormat.TAR_BZ2,
                ArchiveOutputFormat.TAR_XZ -> {
                    val baseOut = BufferedOutputStream(FileOutputStream(destFile))
                    val wrappedOut = when (options.format) {
                        ArchiveOutputFormat.TAR_GZ -> GzipCompressorOutputStream(baseOut)
                        ArchiveOutputFormat.TAR_BZ2 -> BZip2CompressorOutputStream(baseOut)
                        ArchiveOutputFormat.TAR_XZ -> XZCompressorOutputStream(baseOut)
                        else -> baseOut
                    }
                    TarArchiveOutputStream(wrappedOut).use { tos ->
                        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        tos.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                        val buf = ByteArray(65_536)
                        for ((idx, pair) in allFilesToPack.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            val (file, entryName) = pair
                            val entry = TarArchiveEntry(file, entryName)
                            tos.putArchiveEntry(entry)
                            FileInputStream(file).use { fis ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val r = fis.read(buf)
                                    if (r <= 0) break
                                    tos.write(buf, 0, r)
                                    processedBytes += r
                                }
                            }
                            tos.closeArchiveEntry()
                            onProgress(
                                FileOperationProgress(
                                    title = "Creating ${options.format.label}",
                                    currentFile = file.name,
                                    processedItems = idx + 1,
                                    totalItems = allFilesToPack.size,
                                    processedBytes = processedBytes,
                                    totalBytes = totalBytes
                                )
                            )
                        }
                        tos.finish()
                    }
                }
            }

            context?.let { ctx ->
                runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(destFile.absolutePath), null, null) }
            }
            destFile
        }
    }

    private fun openTarStream(file: File, format: String): TarArchiveInputStream {
        val bis = BufferedInputStream(FileInputStream(file))
        val decompressed: InputStream = when (format) {
            "TAR.GZ" -> GzipCompressorInputStream(bis)
            "TAR.BZ2" -> BZip2CompressorInputStream(bis)
            "TAR.XZ" -> XZCompressorInputStream(bis)
            else -> bis
        }
        return TarArchiveInputStream(decompressed)
    }

    private fun collectFilesForArchive(
        sources: List<File>,
        includeHidden: Boolean,
        preserveStructure: Boolean
    ): List<Pair<File, String>> {
        val result = mutableListOf<Pair<File, String>>()
        for (src in sources) {
            if (!src.exists()) continue
            if (src.isFile) {
                if (includeHidden || !src.isHidden) {
                    result.add(src to src.name)
                }
            } else if (src.isDirectory) {
                val baseParent = src.parentFile?.absolutePath ?: src.absolutePath
                src.walkTopDown()
                    .onEnter { dir -> includeHidden || !dir.isHidden }
                    .filter { it.isFile && (includeHidden || !it.isHidden) }
                    .forEach { file ->
                        val entryPath = if (preserveStructure) {
                            file.absolutePath.removePrefix(baseParent).trimStart(File.separatorChar)
                                .replace(File.separatorChar, '/')
                        } else {
                            file.name
                        }
                        result.add(file to entryPath)
                    }
            }
        }
        return result
    }

    private fun InputStream.readNBytesCompat(maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val r = read(buf, 0, minOf(buf.size, maxBytes - total))
            if (r <= 0) break
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }
}
