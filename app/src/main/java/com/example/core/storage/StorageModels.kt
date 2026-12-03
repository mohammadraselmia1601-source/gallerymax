package com.example.core.storage

import android.net.Uri
import com.example.core.preferences.SortField

enum class MediaType { IMAGE, VIDEO }

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val path: String,
    val relativePath: String,
    val bucketId: String,
    val bucketName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateTakenMs: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val type: MediaType
) {
    val effectiveDateMs: Long
        get() = if (dateTakenMs > 0L) dateTakenMs else dateModifiedSec * 1000L
}

data class MediaExifInfo(
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val aperture: String? = null,
    val shutterSpeed: String? = null,
    val iso: String? = null,
    val focalLength: String? = null,
    val dateOriginal: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val orientation: String? = null
)

data class MediaAlbum(
    val bucketId: String,
    val name: String,
    val coverUri: Uri?,
    val mediaCount: Int,
    val totalSizeBytes: Long,
    val latestTimestampMs: Long,
    val pathHint: String,
    val isCustom: Boolean = false,
    val customAlbumId: Long? = null,
    val isHidden: Boolean = false,
    val isLocked: Boolean = false,
    val isFavorite: Boolean = false
)

enum class FileCategory {
    FOLDER, IMAGE, VIDEO, AUDIO, ARCHIVE, APK, DOCUMENT, TEXT, CODE, OTHER
}

data class FileNode(
    val name: String,
    val path: String,
    val uri: Uri? = null,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val extension: String,
    val mimeType: String,
    val category: FileCategory,
    val isHidden: Boolean,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val childCount: Int = 0,
    val isSafDocument: Boolean = false
)

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val path: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean,
    val isPrimary: Boolean,
    val safUri: Uri? = null
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedRatio: Float get() = if (totalBytes > 0) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class ClipboardAction { COPY, CUT }

data class FileClipboard(
    val files: List<FileNode>,
    val action: ClipboardAction
)

data class FileOperationProgress(
    val title: String,
    val currentFile: String,
    val processedItems: Int,
    val totalItems: Int,
    val processedBytes: Long,
    val totalBytes: Long,
    val isIndeterminate: Boolean = false
) {
    val fraction: Float
        get() = when {
            totalBytes > 0 -> (processedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalItems > 0 -> (processedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class FileTab(
    val id: String,
    val title: String,
    val currentPath: String,
    val safTreeUri: Uri? = null,
    val history: List<String> = emptyList(),
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true
)
