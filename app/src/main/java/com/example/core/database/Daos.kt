package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GalleryDao {
    @Query("SELECT * FROM favorite_media ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteMediaEntity>>

    @Query("SELECT mediaId FROM favorite_media")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(item: FavoriteMediaEntity)

    @Query("DELETE FROM favorite_media WHERE mediaId = :mediaId")
    suspend fun removeFavorite(mediaId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_media WHERE mediaId = :mediaId)")
    suspend fun isFavorite(mediaId: Long): Boolean

    @Query("SELECT * FROM custom_albums ORDER BY createdAt DESC")
    fun observeCustomAlbums(): Flow<List<CustomAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomAlbum(album: CustomAlbumEntity): Long

    @Query("UPDATE custom_albums SET name = :newName WHERE id = :albumId")
    suspend fun renameCustomAlbum(albumId: Long, newName: String)

    @Query("UPDATE custom_albums SET coverUri = :coverUri WHERE id = :albumId")
    suspend fun updateCustomAlbumCover(albumId: Long, coverUri: String?)

    @Query("UPDATE custom_albums SET isHidden = :hidden WHERE id = :albumId")
    suspend fun setCustomAlbumHidden(albumId: Long, hidden: Boolean)

    @Query("UPDATE custom_albums SET isLocked = :locked WHERE id = :albumId")
    suspend fun setCustomAlbumLocked(albumId: Long, locked: Boolean)

    @Query("UPDATE custom_albums SET isFavorite = :favorite WHERE id = :albumId")
    suspend fun setCustomAlbumFavorite(albumId: Long, favorite: Boolean)

    @Query("DELETE FROM custom_albums WHERE id = :albumId")
    suspend fun deleteCustomAlbum(albumId: Long)

    @Query("SELECT * FROM album_media_cross_ref WHERE albumId = :albumId ORDER BY addedAt DESC")
    fun observeAlbumMedia(albumId: Long): Flow<List<AlbumMediaCrossRef>>

    @Query("SELECT * FROM album_media_cross_ref")
    fun observeAllAlbumCrossRefs(): Flow<List<AlbumMediaCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addMediaToAlbum(ref: AlbumMediaCrossRef)

    @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId AND mediaId = :mediaId")
    suspend fun removeMediaFromAlbum(albumId: Long, mediaId: Long)

    @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId")
    suspend fun clearAlbumMedia(albumId: Long)

    @Query("SELECT * FROM hidden_albums")
    fun observeHiddenAlbums(): Flow<List<HiddenAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun hideAlbum(entity: HiddenAlbumEntity)

    @Query("DELETE FROM hidden_albums WHERE bucketId = :bucketId")
    suspend fun unhideAlbum(bucketId: String)

    @Query("SELECT * FROM locked_albums")
    fun observeLockedAlbums(): Flow<List<LockedAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun lockAlbum(entity: LockedAlbumEntity)

    @Query("DELETE FROM locked_albums WHERE bucketId = :bucketId")
    suspend fun unlockAlbum(bucketId: String)

    @Query("SELECT * FROM favorite_albums")
    fun observeFavoriteAlbums(): Flow<List<FavoriteAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun favoriteAlbum(entity: FavoriteAlbumEntity)

    @Query("DELETE FROM favorite_albums WHERE bucketId = :bucketId")
    suspend fun unfavoriteAlbum(bucketId: String)

    @Query("SELECT * FROM album_custom_covers")
    fun observeCustomCovers(): Flow<List<AlbumCustomCoverEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setCustomCover(entity: AlbumCustomCoverEntity)
}

@Dao
interface SearchAndFilesDao {
    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT 20")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearchHistory(item: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun deleteSearchQuery(query: String)

    @Query("SELECT * FROM bookmarks ORDER BY addedAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE path = :path")
    suspend fun removeBookmarkByPath(path: String)

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE path = :path)")
    fun observeIsBookmarked(path: String): Flow<Boolean>

    @Query("SELECT * FROM folder_prefs WHERE path = :path LIMIT 1")
    suspend fun getFolderPref(path: String): FolderPrefEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFolderPref(pref: FolderPrefEntity)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_entries ORDER BY createdAt DESC")
    fun observeAllEntries(): Flow<List<VaultEntryEntity>>

    @Query("SELECT * FROM vault_entries ORDER BY createdAt DESC")
    suspend fun getAllEntriesOnce(): List<VaultEntryEntity>

    @Query("SELECT * FROM vault_entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: String): VaultEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: VaultEntryEntity)

    @Query("UPDATE vault_entries SET originalName = :newName WHERE id = :id")
    suspend fun renameEntry(id: String, newName: String)

    @Query("UPDATE vault_entries SET vaultAlbum = :album WHERE id = :id")
    suspend fun moveEntryToAlbum(id: String, album: String)

    @Query("DELETE FROM vault_entries WHERE id = :id")
    suspend fun deleteEntryById(id: String)

    @Query("DELETE FROM vault_entries")
    suspend fun deleteAllEntries()
}
