package com.example.core.storage

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.example.core.preferences.ConflictPolicy
import com.example.core.preferences.SortField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

class FileSystemRepository(private val context: Context?) {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun getPrimaryStoragePath(): String = Environment.getExternalStorageDirectory().absolutePath

    fun getStorageVolumes(safUris: Set<String> = emptySet()): List<StorageVolumeInfo> {
        val volumes = mutableListOf<StorageVolumeInfo>()
        val primaryDir = Environment.getExternalStorageDirectory()
        val primaryStat = runCatching { StatFs(primaryDir.absolutePath) }.getOrNull()
        volumes.add(
            StorageVolumeInfo(
                id = "primary",
                label = "Internal Storage",
                path = primaryDir.absolutePath,
                totalBytes = primaryStat?.totalBytes ?: 0L,
                freeBytes = primaryStat?.availableBytes ?: 0L,
                isRemovable = false,
                isPrimary = true
            )
        )

        val storageManager = context?.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && storageManager != null && context != null) {
            storageManager.storageVolumes.forEach { vol ->
                val dir = vol.directory
                if (dir != null && dir.absolutePath != primaryDir.absolutePath) {
                    val stat = runCatching { StatFs(dir.absolutePath) }.getOrNull()
                    volumes.add(
                        StorageVolumeInfo(
                            id = vol.uuid ?: dir.absolutePath,
                            label = vol.getDescription(context) ?: if (vol.isRemovable) "USB / SD Card" else "External Volume",
                            path = dir.absolutePath,
                            totalBytes = stat?.totalBytes ?: 0L,
                            freeBytes = stat?.availableBytes ?: 0L,
                            isRemovable = vol.isRemovable,
                            isPrimary = false
                        )
                    )
                }
            }
        } else if (context != null) {
            context.getExternalFilesDirs(null).drop(1).forEachIndexed { idx, file ->
                if (file != null) {
                    val rootPath = file.absolutePath.substringBefore("/Android/data")
                    val rootDir = File(rootPath)
                    if (rootDir.exists() && volumes.none { it.path == rootDir.absolutePath }) {
                        val stat = runCatching { StatFs(rootDir.absolutePath) }.getOrNull()
                        volumes.add(
                            StorageVolumeInfo(
                                id = "ext_$idx",
                                label = "SD Card / External ${idx + 1}",
                                path = rootDir.absolutePath,
                                totalBytes = stat?.totalBytes ?: 0L,
                                freeBytes = stat?.availableBytes ?: 0L,
                                isRemovable = true,
                                isPrimary = false
                            )
                        )
                    }
                }
            }
        }

        safUris.forEach { raw ->
            val ctx = context ?: return@forEach
            val uri = Uri.parse(raw)
            val doc = runCatching { DocumentFile.fromTreeUri(ctx, uri) }.getOrNull()
            if (doc != null && doc.exists()) {
                volumes.add(
                    StorageVolumeInfo(
                        id = "saf_${raw.hashCode()}",
                        label = "SAF: ${doc.name ?: "Mounted Folder"}",
                        path = raw,
                        totalBytes = 0L,
                        freeBytes = 0L,
                        isRemovable = true,
                        isPrimary = false,
                        safUri = uri
                    )
                )
            }
        }
        return volumes
    }

    suspend fun listDirectory(
        path: String,
        showHidden: Boolean,
        sortField: SortField,
        ascending: Boolean
    ): Result<List<FileNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory) {
                throw IllegalStateException("Directory not accessible: $path")
            }
            val raw = dir.listFiles()
                ?: throw SecurityException("Permission denied for $path. Grant Storage/All Files Access or mount via SAF.")
            val nodes = raw.mapNotNull { file ->
                if (!showHidden && file.isHidden) return@mapNotNull null
                fileToNode(file)
            }
            sortFileNodes(nodes, sortField, ascending)
        }
    }

    suspend fun listSafDirectory(
        treeUri: Uri,
        showHidden: Boolean,
        sortField: SortField,
        ascending: Boolean
    ): Result<List<FileNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val ctx = context ?: throw IllegalStateException("Context unavailable for SAF")
            val doc = DocumentFile.fromTreeUri(ctx, treeUri)
                ?: throw IllegalStateException("SAF folder unavailable")
            val nodes = doc.listFiles().mapNotNull { child ->
                val name = child.name ?: return@mapNotNull null
                if (!showHidden && name.startsWith(".")) return@mapNotNull null
                val ext = if (child.isDirectory) "" else name.substringAfterLast('.', "").lowercase()
                val mime = child.type ?: guessMime(ext)
                FileNode(
                    name = name,
                    path = child.uri.toString(),
                    uri = child.uri,
                    isDirectory = child.isDirectory,
                    sizeBytes = child.length(),
                    lastModifiedMs = child.lastModified(),
                    extension = ext,
                    mimeType = mime,
                    category = categorize(child.isDirectory, ext, mime),
                    isHidden = name.startsWith("."),
                    isReadable = child.canRead(),
                    isWritable = child.canWrite(),
                    isSafDocument = true
                )
            }
            sortFileNodes(nodes, sortField, ascending)
        }
    }

    suspend fun queryCategoryFiles(
        categoryKey: String,
        showHidden: Boolean
    ): List<FileNode> = withContext(Dispatchers.IO) {
        val result = mutableListOf<FileNode>()
        when (categoryKey) {
            "RECENT" -> {
                val uri = MediaStore.Files.getContentUri("external")
                queryMediaStoreFiles(uri, null, null, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC", 120, result, showHidden)
            }
            "IMAGES" -> {
                queryMediaStoreFiles(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, null, "${MediaStore.Images.Media.DATE_MODIFIED} DESC", 300, result, showHidden)
            }
            "VIDEOS" -> {
                queryMediaStoreFiles(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null, null, "${MediaStore.Video.Media.DATE_MODIFIED} DESC", 300, result, showHidden)
            }
            "AUDIO" -> {
                queryMediaStoreFiles(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, null, "${MediaStore.Audio.Media.DATE_MODIFIED} DESC", 300, result, showHidden)
            }
            "ARCHIVES" -> {
                val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "zst", "iso", "cbz", "cbr", "zipx")
                scanCommonRootsForExtensions(archiveExts, showHidden, result)
            }
            "APK" -> {
                scanCommonRootsForExtensions(setOf("apk", "apks", "xapk"), showHidden, result)
            }
            "DOCUMENTS" -> {
                val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml", "log", "rtf", "epub")
                scanCommonRootsForExtensions(docExts, showHidden, result)
            }
        }
        result.distinctBy { it.path }
    }

    private fun queryMediaStoreFiles(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String,
        limit: Int,
        out: MutableList<FileNode>,
        showHidden: Boolean
    ) {
        val proj = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            @Suppress("DEPRECATION")
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )
        runCatching {
            val ctx = context ?: return
            ctx.contentResolver.query(uri, proj, selection, selectionArgs, sortOrder)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val sizeCol = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                var count = 0
                while (c.moveToNext() && count < limit) {
                    val path = if (dataCol >= 0) c.getString(dataCol) ?: "" else ""
                    val name = c.getString(nameCol) ?: continue
                    if (!showHidden && name.startsWith(".")) continue
                    val file = if (path.isNotBlank()) File(path) else null
                    if (file != null && file.isDirectory) continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val mime = if (mimeCol >= 0) c.getString(mimeCol) ?: guessMime(ext) else guessMime(ext)
                    val contentUri = Uri.withAppendedPath(uri, c.getLong(idCol).toString())
                    out.add(
                        FileNode(
                            name = name,
                            path = if (path.isNotBlank()) path else contentUri.toString(),
                            uri = contentUri,
                            isDirectory = false,
                            sizeBytes = if (sizeCol >= 0) c.getLong(sizeCol) else 0L,
                            lastModifiedMs = (if (modCol >= 0) c.getLong(modCol) else 0L) * 1000L,
                            extension = ext,
                            mimeType = mime,
                            category = categorize(false, ext, mime),
                            isHidden = name.startsWith("."),
                            isReadable = true,
                            isWritable = file?.canWrite() ?: false
                        )
                    )
                    count++
                }
            }
        }
    }

    private fun scanCommonRootsForExtensions(
        exts: Set<String>,
        showHidden: Boolean,
        out: MutableList<FileNode>
    ) {
        val root = Environment.getExternalStorageDirectory()
        val roots = listOf(
            root,
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        ).distinctBy { it.absolutePath }

        val visited = HashSet<String>()
        for (r in roots) {
            if (!r.exists() || !r.canRead()) continue
            r.walkTopDown()
                .maxDepth(5)
                .onEnter { dir ->
                    val skip = dir.name == "Android" && dir.parentFile?.absolutePath == root.absolutePath
                    !skip && (showHidden || !dir.isHidden)
                }
                .filter { it.isFile && (showHidden || !it.isHidden) }
                .forEach { file ->
                    if (file.extension.lowercase() in exts && visited.add(file.absolutePath)) {
                        out.add(fileToNode(file))
                    }
                }
        }
    }

    suspend fun calculateFolderSize(path: String): Pair<Long, Int> = withContext(Dispatchers.IO) {
        var total = 0L
        var filesCount = 0
        val root = File(path)
        if (!root.exists()) return@withContext 0L to 0
        if (root.isFile) return@withContext root.length() to 1
        root.walkTopDown().forEach {
            currentCoroutineContext().ensureActive()
            if (it.isFile) {
                total += it.length()
                filesCount++
            }
        }
        total to filesCount
    }

    suspend fun createFolder(parentPath: String, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = name.trim()
            require(clean.isNotEmpty() && !clean.contains('/') && !clean.contains("..")) { "Invalid folder name" }
            val dir = File(parentPath, clean)
            if (dir.exists()) throw IllegalStateException("Folder already exists")
            if (!dir.mkdirs()) throw SecurityException("Cannot create folder in $parentPath")
            dir
        }
    }

    suspend fun createEmptyFile(parentPath: String, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = name.trim()
            require(clean.isNotEmpty() && !clean.contains('/') && !clean.contains("..")) { "Invalid file name" }
            val file = File(parentPath, clean)
            if (file.exists()) throw IllegalStateException("File already exists")
            if (!file.createNewFile()) throw SecurityException("Cannot create file in $parentPath")
            file
        }
    }

    suspend fun rename(node: FileNode, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newName.trim()
            require(clean.isNotEmpty() && !clean.contains('/')) { "Invalid name" }
            if (node.isSafDocument && node.uri != null) {
                val ctx = context ?: throw IllegalStateException("Context unavailable")
                val doc = DocumentFile.fromSingleUri(ctx, node.uri)
                if (doc?.renameTo(clean) == true) return@runCatching File(clean)
                throw SecurityException("SAF rename failed")
            }
            val src = File(node.path)
            val dest = File(src.parentFile, clean)
            if (dest.exists()) throw IllegalStateException("A file or folder named '$clean' already exists")
            if (!src.renameTo(dest)) throw SecurityException("Permission denied renaming ${src.name}")
            context?.let { ctx -> runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(src.absolutePath, dest.absolutePath), null, null) } }
            dest
        }
    }

    suspend fun duplicate(node: FileNode): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(node.path)
            require(src.exists()) { "Source missing" }
            val dest = resolveKeepBothFile(src.parentFile!!, src.name)
            if (src.isDirectory) {
                src.copyRecursively(dest, overwrite = false)
            } else {
                FileInputStream(src).use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
            }
            context?.let { ctx -> runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), null, null) } }
            dest
        }
    }

    suspend fun deleteNodes(nodes: List<FileNode>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var deleted = 0
            for (node in nodes) {
                currentCoroutineContext().ensureActive()
                val ok = if (node.isSafDocument && node.uri != null) {
                    val ctx = context ?: continue
                    DocumentFile.fromSingleUri(ctx, node.uri)?.delete() == true
                } else {
                    val file = File(node.path)
                    if (file.isDirectory) file.deleteRecursively() else file.delete()
                }
                if (ok) {
                    deleted++
                    if (!node.isSafDocument) {
                        context?.let { ctx -> runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(node.path), null, null) } }
                    }
                }
            }
            deleted
        }
    }

    suspend fun copyOrMove(
        sources: List<FileNode>,
        destinationDirPath: String,
        move: Boolean,
        conflictPolicy: ConflictPolicy,
        onProgress: (FileOperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val destDir = File(destinationDirPath)
            require(destDir.exists() && destDir.isDirectory) { "Destination folder does not exist" }

            val totalBytes = sources.sumOf { node ->
                val f = File(node.path)
                if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
            }
            var processedBytes = 0L
            var completedItems = 0

            for (node in sources) {
                currentCoroutineContext().ensureActive()
                val src = File(node.path)
                if (!src.exists()) continue

                // Prevent moving a folder inside itself
                if (src.isDirectory && destDir.canonicalPath.startsWith(src.canonicalPath + File.separator)) {
                    throw IllegalArgumentException("Cannot copy or move '${src.name}' into itself")
                }

                var target = File(destDir, src.name)
                if (target.exists()) {
                    when (conflictPolicy) {
                        ConflictPolicy.SKIP -> {
                            completedItems++
                            continue
                        }
                        ConflictPolicy.RENAME, ConflictPolicy.KEEP_BOTH, ConflictPolicy.ASK -> {
                            target = resolveKeepBothFile(destDir, src.name)
                        }
                        ConflictPolicy.REPLACE -> {
                            if (target.isDirectory) target.deleteRecursively() else target.delete()
                        }
                    }
                }

                if (move && src.renameTo(target)) {
                    processedBytes += node.sizeBytes
                    completedItems++
                    onProgress(
                        FileOperationProgress(
                            title = "Moving files",
                            currentFile = src.name,
                            processedItems = completedItems,
                            totalItems = sources.size,
                            processedBytes = processedBytes,
                            totalBytes = totalBytes
                        )
                    )
                    context?.let { ctx -> runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(src.absolutePath, target.absolutePath), null, null) } }
                    continue
                }

                if (src.isDirectory) {
                    copyDirWithProgress(src, target, sources.size, completedItems, totalBytes) { added, name ->
                        processedBytes += added
                        onProgress(
                            FileOperationProgress(
                                title = if (move) "Moving folder" else "Copying folder",
                                currentFile = name,
                                processedItems = completedItems,
                                totalItems = sources.size,
                                processedBytes = processedBytes,
                                totalBytes = totalBytes
                            )
                        )
                    }
                    if (move) src.deleteRecursively()
                } else {
                    copyFileWithProgress(src, target) { chunkBytes ->
                        processedBytes += chunkBytes
                        onProgress(
                            FileOperationProgress(
                                title = if (move) "Moving files" else "Copying files",
                                currentFile = src.name,
                                processedItems = completedItems,
                                totalItems = sources.size,
                                processedBytes = processedBytes,
                                totalBytes = totalBytes
                            )
                        )
                    }
                    if (move) src.delete()
                }
                completedItems++
                    context?.let { ctx -> runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(target.absolutePath), null, null) } }
            }
            completedItems
        }
    }

    private suspend fun copyDirWithProgress(
        src: File,
        dest: File,
        totalItems: Int,
        completedItems: Int,
        totalBytes: Long,
        onChunk: (Long, String) -> Unit
    ) {
        dest.mkdirs()
        src.listFiles()?.forEach { child ->
            currentCoroutineContext().ensureActive()
            val childDest = File(dest, child.name)
            if (child.isDirectory) {
                copyDirWithProgress(child, childDest, totalItems, completedItems, totalBytes, onChunk)
            } else {
                copyFileWithProgress(child, childDest) { bytes -> onChunk(bytes, child.name) }
            }
        }
    }

    private suspend fun copyFileWithProgress(
        src: File,
        dest: File,
        onChunk: (Long) -> Unit
    ) {
        val buffer = ByteArray(65_536)
        FileInputStream(src).use { input ->
            FileOutputStream(dest).use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    onChunk(read.toLong())
                }
            }
        }
        dest.setLastModified(src.lastModified())
    }

    fun fileToNode(file: File): FileNode {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.extension.lowercase(Locale.ROOT)
        val mime = if (isDir) "inode/directory" else guessMime(ext)
        val children = if (isDir) file.list()?.size ?: 0 else 0
        return FileNode(
            name = file.name,
            path = file.absolutePath,
            uri = runCatching { Uri.fromFile(file) }.getOrNull(),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModifiedMs = file.lastModified(),
            extension = ext,
            mimeType = mime,
            category = categorize(isDir, ext, mime),
            isHidden = file.isHidden || file.name.startsWith("."),
            isReadable = file.canRead(),
            isWritable = file.canWrite(),
            childCount = children
        )
    }

    fun sortFileNodes(nodes: List<FileNode>, field: SortField, ascending: Boolean): List<FileNode> {
        val comparator = Comparator<FileNode> { a, b ->
            if (a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (field) {
                SortField.NAME -> a.name.lowercase().compareTo(b.name.lowercase())
                SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortField.DATE_MODIFIED -> a.lastModifiedMs.compareTo(b.lastModifiedMs)
                SortField.TYPE -> a.category.name.compareTo(b.category.name)
                SortField.EXTENSION -> a.extension.compareTo(b.extension)
            }
            if (ascending) cmp else -cmp
        }
        return nodes.sortedWith(comparator)
    }

    private fun resolveKeepBothFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val next = if (ext.isNotEmpty() && !name.startsWith(".")) "$base ($idx).$ext" else "$name ($idx)"
            candidate = File(dir, next)
            idx++
        }
        return candidate
    }

    fun guessMime(ext: String): String {
        val fromMap = runCatching {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
        }.getOrNull()
        return fromMap
            ?: when (ext.lowercase()) {
                "7z" -> "application/x-7z-compressed"
                "rar" -> "application/vnd.rar"
                "tar" -> "application/x-tar"
                "gz", "tgz" -> "application/gzip"
                "bz2", "tbz2" -> "application/x-bzip2"
                "xz", "txz" -> "application/x-xz"
                "zst" -> "application/zstd"
                "apk" -> "application/vnd.android.package-archive"
                "md" -> "text/markdown"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "mp4" -> "video/mp4"
                "txt" -> "text/plain"
                else -> "application/octet-stream"
            }
    }

    fun categorize(isDirectory: Boolean, ext: String, mime: String): FileCategory {
        if (isDirectory) return FileCategory.FOLDER
        val e = ext.lowercase()
        return when {
            e in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "dng", "raw", "arw", "cr2", "nef") || mime.startsWith("image/") -> FileCategory.IMAGE
            e in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts") || mime.startsWith("video/") -> FileCategory.VIDEO
            e in setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus") || mime.startsWith("audio/") -> FileCategory.AUDIO
            e in setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "zst", "iso", "cbz", "cbr", "zipx") -> FileCategory.ARCHIVE
            e in setOf("apk", "apks", "xapk") -> FileCategory.APK
            e in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "epub", "rtf") -> FileCategory.DOCUMENT
            e in setOf("kt", "java", "py", "js", "ts", "json", "xml", "yaml", "yml", "html", "css", "sh", "c", "cpp", "rs") -> FileCategory.CODE
            e in setOf("txt", "md", "log", "csv", "ini", "cfg", "properties") || mime.startsWith("text/") -> FileCategory.TEXT
            else -> FileCategory.OTHER
        }
    }
}
