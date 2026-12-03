package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FavoriteMediaEntity::class,
        CustomAlbumEntity::class,
        AlbumMediaCrossRef::class,
        HiddenAlbumEntity::class,
        LockedAlbumEntity::class,
        FavoriteAlbumEntity::class,
        AlbumCustomCoverEntity::class,
        SearchHistoryEntity::class,
        BookmarkEntity::class,
        FolderPrefEntity::class,
        VaultEntryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class RmDatabase : RoomDatabase() {
    abstract fun galleryDao(): GalleryDao
    abstract fun searchAndFilesDao(): SearchAndFilesDao
    abstract fun vaultDao(): VaultDao

    companion object {
        @Volatile
        private var INSTANCE: RmDatabase? = null

        fun getInstance(context: Context): RmDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RmDatabase::class.java,
                    "rm_gallery_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
