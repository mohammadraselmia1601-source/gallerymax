package com.example.core

import android.content.Context
import com.example.core.database.RmDatabase
import com.example.core.preferences.AppPreferencesRepository
import com.example.core.security.VaultCryptoManager
import com.example.core.security.VaultManager
import com.example.core.storage.FileSystemRepository
import com.example.core.storage.MediaStoreRepository
import com.example.feature.analyzer.StorageAnalyzerRepository
import com.example.feature.archive.ArchiveEngine
import com.example.feature.filemanager.FileManagerViewModel
import com.example.feature.gallery.GalleryViewModel
import com.example.feature.search.SearchViewModel
import com.example.feature.vault.VaultViewModel

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: RmDatabase by lazy { RmDatabase.getInstance(appContext) }
    val preferencesRepo: AppPreferencesRepository by lazy { AppPreferencesRepository(appContext) }
    val mediaStoreRepo: MediaStoreRepository by lazy { MediaStoreRepository(appContext) }
    val fileSystemRepo: FileSystemRepository by lazy { FileSystemRepository(appContext) }
    val vaultCryptoManager: VaultCryptoManager by lazy { VaultCryptoManager() }
    val vaultManager: VaultManager by lazy {
        VaultManager(appContext, database.vaultDao(), vaultCryptoManager)
    }
    val archiveEngine: ArchiveEngine by lazy { ArchiveEngine(appContext) }
    val storageAnalyzerRepo: StorageAnalyzerRepository by lazy {
        StorageAnalyzerRepository(appContext, fileSystemRepo)
    }

    fun createGalleryViewModel(): GalleryViewModel =
        GalleryViewModel(
            context = appContext,
            mediaRepo = mediaStoreRepo,
            galleryDao = database.galleryDao(),
            preferencesRepo = preferencesRepo,
            vaultManager = vaultManager
        )

    fun createFileManagerViewModel(): FileManagerViewModel =
        FileManagerViewModel(
            context = appContext,
            fsRepo = fileSystemRepo,
            archiveEngine = archiveEngine,
            dao = database.searchAndFilesDao(),
            preferencesRepo = preferencesRepo,
            vaultManager = vaultManager
        )

    fun createVaultViewModel(): VaultViewModel =
        VaultViewModel(
            context = appContext,
            vaultManager = vaultManager,
            preferencesRepo = preferencesRepo,
            mediaRepo = mediaStoreRepo
        )

    fun createSearchViewModel(): SearchViewModel =
        SearchViewModel(
            context = appContext,
            mediaRepo = mediaStoreRepo,
            fsRepo = fileSystemRepo,
            galleryDao = database.galleryDao(),
            searchDao = database.searchAndFilesDao()
        )
}
