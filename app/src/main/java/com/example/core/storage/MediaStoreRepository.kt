package com.example.core.storage

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MediaStoreRepository(private val context: Context) {

    fun observeAllMedia(): Flow<List<MediaItem>> = callbackFlow {
        suspend fun emitLatest() {
            trySend(queryAllMedia())
        }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(queryAllMediaSync())
            }
        }

        val resolver = context.contentResolver
        runCatching {
            resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        }

        emitLatest()

        awaitClose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun queryAllMedia(): List<MediaItem> = withContext(Dispatchers.IO) {
        queryAllMediaSync()
    }

    private fun queryAllMediaSync(): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        items += queryImagesSync()
        items += queryVideosSync()
        return items.sortedByDescending { it.effectiveDateMs }
    }

    private fun queryImagesSync(): List<MediaItem> {
        val list = mutableListOf<MediaItem>()
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Images.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.MIME_TYPE)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else -1
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val modCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val wCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= 0L && path.isNotEmpty() && !File(path).exists()) continue
                    list.add(
                        MediaItem(
                            id = id,
                            uri = ContentUris.withAppendedId(uri, id),
                            name = cursor.getString(nameCol) ?: "Image",
                            path = path,
                            relativePath = if (relCol >= 0) cursor.getString(relCol) ?: "" else "",
                            bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: "other" else "other",
                            bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) ?: "Other" else "Other",
                            mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "image/*" else "image/*",
                            sizeBytes = size,
                            dateTakenMs = if (takenCol >= 0) cursor.getLong(takenCol) else 0L,
                            dateModifiedSec = if (modCol >= 0) cursor.getLong(modCol) else 0L,
                            width = if (wCol >= 0) cursor.getInt(wCol) else 0,
                            height = if (hCol >= 0) cursor.getInt(hCol) else 0,
                            durationMs = 0L,
                            type = MediaType.IMAGE
                        )
                    )
                }
            }
        }
        return list
    }

    private fun queryVideosSync(): List<MediaItem> {
        val list = mutableListOf<MediaItem>()
        val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Video.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
            add(MediaStore.Video.Media.BUCKET_ID)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_TAKEN)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val takenCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_TAKEN)
                val modCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val wCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val hCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= 0L && path.isNotEmpty() && !File(path).exists()) continue
                    list.add(
                        MediaItem(
                            id = id,
                            uri = ContentUris.withAppendedId(uri, id),
                            name = cursor.getString(nameCol) ?: "Video",
                            path = path,
                            relativePath = if (relCol >= 0) cursor.getString(relCol) ?: "" else "",
                            bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: "video" else "video",
                            bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) ?: "Videos" else "Videos",
                            mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "video/*" else "video/*",
                            sizeBytes = size,
                            dateTakenMs = if (takenCol >= 0) cursor.getLong(takenCol) else 0L,
                            dateModifiedSec = if (modCol >= 0) cursor.getLong(modCol) else 0L,
                            width = if (wCol >= 0) cursor.getInt(wCol) else 0,
                            height = if (hCol >= 0) cursor.getInt(hCol) else 0,
                            durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L,
                            type = MediaType.VIDEO
                        )
                    )
                }
            }
        }
        return list
    }

    suspend fun readExif(item: MediaItem): MediaExifInfo = withContext(Dispatchers.IO) {
        if (item.type != MediaType.IMAGE) return@withContext MediaExifInfo()
        runCatching {
            context.contentResolver.openInputStream(item.uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val latLong = exif.latLong
                MediaExifInfo(
                    cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE),
                    cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                    shutterSpeed = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { "${it}s" },
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
                    focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { "${it}mm" },
                    dateOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                    latitude = latLong?.getOrNull(0),
                    longitude = latLong?.getOrNull(1),
                    orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    ).toString()
                )
            } ?: MediaExifInfo()
        }.getOrDefault(MediaExifInfo())
    }

    fun buildDeletePendingIntent(uris: List<Uri>): PendingIntent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uris.isNotEmpty()) {
            return MediaStore.createDeleteRequest(context.contentResolver, uris)
        }
        return null
    }

    suspend fun deleteDirect(items: List<MediaItem>): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (item in items) {
            val deleted = runCatching {
                val rows = context.contentResolver.delete(item.uri, null, null)
                if (rows > 0) true else if (item.path.isNotBlank()) File(item.path).delete() else false
            }.getOrDefault(false)
            if (deleted) count++
        }
        count
    }

    suspend fun renameMedia(item: MediaItem, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (item.path.isNotBlank()) {
                val file = File(item.path)
                val target = File(file.parentFile, newName)
                if (file.exists() && file.renameTo(target)) {
                    scanFile(target.absolutePath)
                    return@runCatching
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
                }
                val rows = context.contentResolver.update(item.uri, values, null, null)
                if (rows <= 0) throw IllegalStateException("Rename requires Manage All Files or direct ownership")
            } else {
                throw IllegalStateException("Unable to rename file")
            }
        }
    }

    suspend fun copyOrMoveMediaToAlbumFolder(
        items: List<MediaItem>,
        targetFolderName: String,
        move: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            for (item in items) {
                val baseDir = if (item.type == MediaType.VIDEO) {
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                } else {
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                }
                val albumDir = File(baseDir, targetFolderName).apply { mkdirs() }
                val destFile = resolveUniqueFile(albumDir, item.name)
                if (item.path.isNotBlank() && File(item.path).exists() && File(item.path).canRead()) {
                    FileInputStream(File(item.path)).use { input ->
                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                    }
                } else {
                    context.contentResolver.openInputStream(item.uri)?.use { input ->
                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                    } ?: continue
                }
                scanFile(destFile.absolutePath)
                if (move && item.path.isNotBlank()) {
                    val src = File(item.path)
                    if (src.exists() && src.delete()) {
                        context.contentResolver.delete(item.uri, null, null)
                    }
                }
                count++
            }
            count
        }
    }

    fun scanFile(path: String) {
        MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_$idx.$ext" else "${base}_$idx"
            candidate = File(dir, nextName)
            idx++
        }
        return candidate
    }
}
