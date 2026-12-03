package com.example.feature.analyzer

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.example.core.storage.FileCategory
import com.example.core.storage.FileNode
import com.example.core.storage.FileSystemRepository
import com.example.core.storage.HashUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class StorageAnalysisReport(
    val rootPath: String,
    val totalStorageBytes: Long,
    val freeStorageBytes: Long,
    val usedStorageBytes: Long,
    val imagesBytes: Long,
    val videosBytes: Long,
    val audioBytes: Long,
    val documentsBytes: Long,
    val archivesBytes: Long,
    val apkBytes: Long,
    val otherBytes: Long,
    val largeFiles: List<FileNode>,
    val emptyFolders: List<File>,
    val duplicateGroups: List<DuplicateGroup>
)

data class DuplicateGroup(
    val sha256: String,
    val fileSizeBytes: Long,
    val files: List<FileNode>
)

class StorageAnalyzerRepository(
    private val context: Context?,
    private val fsRepo: FileSystemRepository
) {
    suspend fun analyzeDirectory(
        targetDir: File = Environment.getExternalStorageDirectory(),
        includeDuplicates: Boolean = true
    ): StorageAnalysisReport = withContext(Dispatchers.IO) {
        val (total, free) = runCatching {
            val stat = StatFs(targetDir.absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
        val used = (total - free).coerceAtLeast(0L)

        var images = 0L
        var videos = 0L
        var audio = 0L
        var docs = 0L
        var archives = 0L
        var apks = 0L
        var other = 0L

        val largeFiles = mutableListOf<FileNode>()
        val emptyFolders = mutableListOf<File>()
        val sizeBuckets = HashMap<Long, MutableList<File>>()

        val extRootPath = runCatching { Environment.getExternalStorageDirectory().absolutePath }.getOrNull()
        if (targetDir.exists() && targetDir.canRead()) {
            targetDir.walkTopDown()
                .onEnter { dir ->
                    !(dir.name == "Android" && dir.parentFile?.absolutePath == extRootPath)
                }
                .forEach { file ->
                    coroutineContext.ensureActive()
                    if (file.isDirectory) {
                        val children = file.list()
                        if (children != null && children.isEmpty() && file.absolutePath != targetDir.absolutePath) {
                            emptyFolders.add(file)
                        }
                    } else if (file.isFile) {
                        val len = file.length()
                        val node = fsRepo.fileToNode(file)
                        when (node.category) {
                            FileCategory.IMAGE -> images += len
                            FileCategory.VIDEO -> videos += len
                            FileCategory.AUDIO -> audio += len
                            FileCategory.DOCUMENT, FileCategory.TEXT, FileCategory.CODE -> docs += len
                            FileCategory.ARCHIVE -> archives += len
                            FileCategory.APK -> apks += len
                            else -> other += len
                        }
                        if (len >= 25L * 1024 * 1024) {
                            largeFiles.add(node)
                        }
                        if (includeDuplicates && len > 0L) {
                            sizeBuckets.getOrPut(len) { mutableListOf() }.add(file)
                        }
                    }
                }
        }

        val dupGroups = mutableListOf<DuplicateGroup>()
        if (includeDuplicates) {
            for ((size, candidates) in sizeBuckets) {
                currentCoroutineContext().ensureActive()
                if (candidates.size < 2) continue
                val byHash = HashMap<String, MutableList<FileNode>>()
                for (f in candidates) {
                    currentCoroutineContext().ensureActive()
                    val sha = runCatching { HashUtils.computeSha256(f) }.getOrNull() ?: continue
                    byHash.getOrPut(sha) { mutableListOf() }.add(fsRepo.fileToNode(f))
                }
                byHash.forEach { (hash, nodes) ->
                    if (nodes.size >= 2) {
                        dupGroups.add(DuplicateGroup(sha256 = hash, fileSizeBytes = size, files = nodes))
                    }
                }
            }
        }

        StorageAnalysisReport(
            rootPath = targetDir.absolutePath,
            totalStorageBytes = total,
            freeStorageBytes = free,
            usedStorageBytes = used,
            imagesBytes = images,
            videosBytes = videos,
            audioBytes = audio,
            documentsBytes = docs,
            archivesBytes = archives,
            apkBytes = apks,
            otherBytes = other,
            largeFiles = largeFiles.sortedByDescending { it.sizeBytes }.take(100),
            emptyFolders = emptyFolders.take(200),
            duplicateGroups = dupGroups.sortedByDescending { it.fileSizeBytes * (it.files.size - 1) }
        )
    }
}
