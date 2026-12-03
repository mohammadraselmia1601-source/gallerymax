package com.example.feature.vault

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.VaultEntryEntity
import com.example.core.preferences.AppPreferencesRepository
import com.example.core.preferences.AppSettings
import com.example.core.security.VaultManager
import com.example.core.storage.MediaItem
import com.example.core.storage.MediaStoreRepository
import com.example.core.storage.MediaType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class VaultFilter { ALL, PHOTOS, VIDEOS, FILES }

data class VaultUiState(
    val isUnlocked: Boolean = false,
    val entries: List<VaultEntryEntity> = emptyList(),
    val filteredEntries: List<VaultEntryEntity> = emptyList(),
    val activeFilter: VaultFilter = VaultFilter.ALL,
    val activeAlbumFilter: String? = null,
    val albums: List<String> = emptyList(),
    val statusMessage: String? = null,
    val isBusy: Boolean = false,
    val activePreviewFile: Pair<VaultEntryEntity, File>? = null
)

class VaultViewModel(
    private val context: Context,
    private val vaultManager: VaultManager,
    private val preferencesRepo: AppPreferencesRepository,
    private val mediaRepo: MediaStoreRepository
) : ViewModel() {

    private val _isUnlocked = MutableStateFlow(false)
    private val _filter = MutableStateFlow(VaultFilter.ALL)
    private val _albumFilter = MutableStateFlow<String?>(null)
    private val _status = MutableStateFlow<String?>(null)
    private val _isBusy = MutableStateFlow(false)
    private val _previewFile = MutableStateFlow<Pair<VaultEntryEntity, File>?>(null)

    private var autoLockJob: Job? = null

    val settings: StateFlow<AppSettings> = preferencesRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val uiState: StateFlow<VaultUiState> = combine(
        _isUnlocked,
        vaultManager.entriesFlow,
        _filter,
        _albumFilter,
        _status,
        _isBusy,
        _previewFile
    ) { values ->
        val unlocked = values[0] as Boolean
        @Suppress("UNCHECKED_CAST")
        val entries = if (unlocked) values[1] as List<VaultEntryEntity> else emptyList()
        val filter = values[2] as VaultFilter
        val albumFilter = values[3] as String?
        val status = values[4] as String?
        val busy = values[5] as Boolean
        @Suppress("UNCHECKED_CAST")
        val preview = values[6] as Pair<VaultEntryEntity, File>?

        val byType = when (filter) {
            VaultFilter.ALL -> entries
            VaultFilter.PHOTOS -> entries.filter { it.originalMimeType.startsWith("image/") }
            VaultFilter.VIDEOS -> entries.filter { it.originalMimeType.startsWith("video/") }
            VaultFilter.FILES -> entries.filter {
                !it.originalMimeType.startsWith("image/") && !it.originalMimeType.startsWith("video/")
            }
        }
        val byAlbum = if (albumFilter != null) byType.filter { it.vaultAlbum == albumFilter } else byType
        val albums = entries.map { it.vaultAlbum }.distinct().sorted()

        VaultUiState(
            isUnlocked = unlocked,
            entries = entries,
            filteredEntries = byAlbum,
            activeFilter = filter,
            activeAlbumFilter = albumFilter,
            albums = albums,
            statusMessage = status,
            isBusy = busy,
            activePreviewFile = preview
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultUiState())

    fun unlock() {
        _isUnlocked.value = true
        resetAutoLockTimer()
    }

    fun lockNow() {
        autoLockJob?.cancel()
        _isUnlocked.value = false
        _previewFile.value = null
        vaultManager.clearTempDecryptedCache()
    }

    fun onVaultScreenLeft() {
        if (settings.value.lockImmediatelyOnLeave) {
            lockNow()
        } else {
            resetAutoLockTimer()
        }
    }

    fun resetAutoLockTimer() {
        autoLockJob?.cancel()
        val timeoutSec = settings.value.vaultAutoLockSeconds
        if (!_isUnlocked.value || timeoutSec <= 0) return
        autoLockJob = viewModelScope.launch {
            delay(timeoutSec * 1000L)
            lockNow()
        }
    }

    fun setFilter(filter: VaultFilter) {
        _filter.value = filter
        resetAutoLockTimer()
    }

    fun setAlbumFilter(album: String?) {
        _albumFilter.value = album
        resetAutoLockTimer()
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            var count = 0
            for (uri in uris) {
                val res = vaultManager.lockFromUri(uri, context.contentResolver.getType(uri))
                if (res.isSuccess) count++
            }
            _isBusy.value = false
            _status.value = "Encrypted $count item(s) into RM VAULT"
            resetAutoLockTimer()
        }
    }

    fun openEntry(entry: VaultEntryEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = vaultManager.decryptToTempFile(entry)
            _isBusy.value = false
            res.fold(
                onSuccess = { file -> _previewFile.value = entry to file },
                onFailure = { err -> _status.value = "Decrypt failed: ${err.message}" }
            )
            resetAutoLockTimer()
        }
    }

    fun closePreview() {
        _previewFile.value = null
        vaultManager.clearTempDecryptedCache()
        resetAutoLockTimer()
    }

    suspend fun loadThumbnailBytes(entry: VaultEntryEntity): ByteArray? {
        if (!_isUnlocked.value) return null
        return vaultManager.decryptThumbnailBytes(entry)
    }

    fun renameEntry(id: String, newName: String) {
        viewModelScope.launch {
            vaultManager.renameEntry(id, newName.trim())
            _status.value = "Renamed item"
            resetAutoLockTimer()
        }
    }

    fun moveToAlbum(id: String, album: String) {
        viewModelScope.launch {
            vaultManager.moveEntryToAlbum(id, album.trim().ifEmpty { "Default" })
            _status.value = "Moved to album '$album'"
            resetAutoLockTimer()
        }
    }

    fun restoreEntry(entry: VaultEntryEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            val fallback = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "RM Vault Restored"
            )
            val res = vaultManager.restoreEntry(entry, fallback)
            _isBusy.value = false
            res.fold(
                onSuccess = { file ->
                    mediaRepo.scanFile(file.absolutePath)
                    _status.value = "Restored to ${file.absolutePath}"
                    if (_previewFile.value?.first?.id == entry.id) _previewFile.value = null
                },
                onFailure = { err ->
                    _status.value = "Restore failed: ${err.message}"
                }
            )
            resetAutoLockTimer()
        }
    }

    fun deleteEntryPermanently(entry: VaultEntryEntity) {
        viewModelScope.launch {
            vaultManager.deletePermanently(entry)
            if (_previewFile.value?.first?.id == entry.id) _previewFile.value = null
            _status.value = "Permanently deleted '${entry.originalName}'"
            resetAutoLockTimer()
        }
    }

    fun exportEncryptedBackup(passphrase: String) {
        if (passphrase.length < 6) {
            _status.value = "Use a passphrase of at least 6 characters"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                .apply { mkdirs() }
            val outFile = File(dir, "RM_Vault_Backup_${System.currentTimeMillis()}.rmvault")
            val res = vaultManager.exportEncryptedBackup(outFile, passphrase.toCharArray())
            _isBusy.value = false
            _status.value = res.fold(
                onSuccess = { count -> "Exported $count encrypted items to ${outFile.name}" },
                onFailure = { err -> "Backup failed: ${err.message}" }
            )
            resetAutoLockTimer()
        }
    }

    fun restoreEncryptedBackup(uri: Uri, passphrase: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = vaultManager.importEncryptedBackup(uri, passphrase.toCharArray())
            _isBusy.value = false
            _status.value = res.fold(
                onSuccess = { count -> "Restored $count encrypted items into RM VAULT" },
                onFailure = { err -> "Backup restore failed: ${err.message}" }
            )
            resetAutoLockTimer()
        }
    }

    fun clearStatus() {
        _status.value = null
    }

    fun toTempMediaItem(entry: VaultEntryEntity, file: File): MediaItem {
        val isVideo = entry.originalMimeType.startsWith("video/")
        return MediaItem(
            id = entry.id.hashCode().toLong(),
            uri = Uri.fromFile(file),
            name = entry.originalName,
            path = file.absolutePath,
            relativePath = "",
            bucketId = "vault",
            bucketName = "RM VAULT",
            mimeType = entry.originalMimeType,
            sizeBytes = entry.originalSize,
            dateTakenMs = entry.createdAt,
            dateModifiedSec = entry.modifiedAt / 1000L,
            width = entry.width,
            height = entry.height,
            durationMs = entry.durationMs,
            type = if (isVideo) MediaType.VIDEO else MediaType.IMAGE
        )
    }
}
