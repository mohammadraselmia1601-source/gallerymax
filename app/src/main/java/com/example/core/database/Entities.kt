package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "favorite_media",
    indices = [Index(value = ["mediaId"], unique = true)]
)
data class FavoriteMediaEntity(
    @PrimaryKey val mediaId: Long,
    val uri: String,
    val path: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_albums")
data class CustomAlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val coverUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isLocked: Boolean = false,
    val isHidden: Boolean = false,
    val isFavorite: Boolean = false
)

@Entity(
    tableName = "album_media_cross_ref",
    primaryKeys = ["albumId", "mediaId"],
    indices = [Index(value = ["albumId"]), Index(value = ["mediaId"])]
)
data class AlbumMediaCrossRef(
    val albumId: Long,
    val mediaId: Long,
    val uri: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "hidden_albums")
data class HiddenAlbumEntity(
    @PrimaryKey val bucketId: String,
    val displayName: String,
    val hiddenAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "locked_albums")
data class LockedAlbumEntity(
    @PrimaryKey val bucketId: String,
    val displayName: String,
    val lockedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorite_albums")
data class FavoriteAlbumEntity(
    @PrimaryKey val bucketId: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "album_custom_covers")
data class AlbumCustomCoverEntity(
    @PrimaryKey val bucketId: String,
    val coverUri: String
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["path"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val path: String,
    val isSafUri: Boolean = false,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "folder_prefs")
data class FolderPrefEntity(
    @PrimaryKey val path: String,
    val viewMode: String,
    val sortField: String,
    val ascending: Boolean
)

@Entity(
    tableName = "vault_entries",
    indices = [Index(value = ["vaultAlbum"]), Index(value = ["originalPath"])]
)
data class VaultEntryEntity(
    @PrimaryKey val id: String,
    val originalName: String,
    val originalPath: String,
    val originalRelativeParent: String = "",
    val originalMimeType: String,
    val isDirectory: Boolean,
    val originalSize: Long,
    val encryptedFileName: String,
    val encryptedSize: Long,
    val sha256Original: String,
    val vaultAlbum: String = "Default",
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L
)
