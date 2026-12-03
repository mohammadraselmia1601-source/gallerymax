package com.example.feature.gallery

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.AlbumCustomCoverEntity
import com.example.core.database.AlbumMediaCrossRef
import com.example.core.database.CustomAlbumEntity
import com.example.core.database.FavoriteAlbumEntity
import com.example.core.database.FavoriteMediaEntity
import com.example.core.database.GalleryDao
import com.example.core.database.HiddenAlbumEntity
import com.example.core.database.LockedAlbumEntity
import com.example.core.preferences.AppPreferencesRepository
import com.example.core.preferences.AppSettings
import com.example.core.preferences.TimelineGrouping
import com.example.core.security.VaultManager
import com.example.core.storage.FormatUtils
import com.example.core.storage.MediaAlbum
import com.example.core.storage.MediaItem
import com.example.core.storage.MediaStoreRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class TimelineSection(
    val header: String,
    val items: List<MediaItem>
)

data class GalleryUiState(
    val allMedia: List<MediaItem> = emptyList(),
    val visibleMedia: List<MediaItem> = emptyList(),
    val sections: List<TimelineSection> = emptyList(),
    val albums: List<MediaAlbum> = emptyList(),
    val hiddenAlbums: List<MediaAlbum> = emptyList(),
    val favoriteIds: Set<Long> = emptySet(),
    val lockedBucketIds: Set<String> = emptySet(),
    val selectedIds: Set<Long> = emptySet(),
    val activeAlbumFilter: MediaAlbum? = null,
    val showHiddenAlbums: Boolean = false,
    val isLoading: Boolean = true,
    val statusMessage: String? = null,
    val pendingDeleteIntent: PendingIntent? = null,
    val pendingDeleteItems: List<MediaItem> = emptyList()
)

class GalleryViewModel(
    private val context: Context,
    private val mediaRepo: MediaStoreRepository,
    private val galleryDao: GalleryDao,
    private val preferencesRepo: AppPreferencesRepository,
    private val vaultManager: VaultManager
) : ViewModel() {

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _activeAlbumId = MutableStateFlow<String?>(null)
    private val _showHiddenAlbums = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _pendingDelete = MutableStateFlow<Pair<PendingIntent?, List<MediaItem>>>(null to emptyList())
    private val _unlockedBuckets = MutableStateFlow<Set<String>>(emptySet())

    val settings: StateFlow<AppSettings> = preferencesRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val albumMetaFlow = combine(
        galleryDao.observeCustomAlbums(),
        galleryDao.observeAllAlbumCrossRefs(),
        galleryDao.observeHiddenAlbums(),
        galleryDao.observeLockedAlbums(),
        galleryDao.observeFavoriteAlbums(),
        galleryDao.observeCustomCovers()
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        AlbumMetaBundle(
            customAlbums = arr[0] as List<CustomAlbumEntity>,
            crossRefs = arr[1] as List<AlbumMediaCrossRef>,
            hidden = (arr[2] as List<HiddenAlbumEntity>).map { it.bucketId }.toSet(),
            locked = (arr[3] as List<LockedAlbumEntity>).map { it.bucketId }.toSet(),
            favorites = (arr[4] as List<FavoriteAlbumEntity>).map { it.bucketId }.toSet(),
            covers = (arr[5] as List<AlbumCustomCoverEntity>).associate { it.bucketId to it.coverUri }
        )
    }

    val uiState: StateFlow<GalleryUiState> = combine(
        mediaRepo.observeAllMedia(),
        galleryDao.observeFavoriteIds(),
        albumMetaFlow,
        preferencesRepo.settingsFlow,
        _selectedIds,
        _activeAlbumId,
        _showHiddenAlbums,
        _statusMessage,
        _pendingDelete,
        _unlockedBuckets
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allMedia = values[0] as List<MediaItem>
        @Suppress("UNCHECKED_CAST")
        val favIdsList = values[1] as List<Long>
        val meta = values[2] as AlbumMetaBundle
        val prefs = values[3] as AppSettings
        @Suppress("UNCHECKED_CAST")
        val selected = values[4] as Set<Long>
        val activeBucketId = values[5] as String?
        val showHidden = values[6] as Boolean
        val msg = values[7] as String?
        @Suppress("UNCHECKED_CAST")
        val pendingDel = values[8] as Pair<PendingIntent?, List<MediaItem>>
        @Suppress("UNCHECKED_CAST")
        val unlocked = values[9] as Set<String>

        val favSet = favIdsList.toSet()
        val mediaById = allMedia.associateBy { it.id }

        // Build system folder albums
        val groupedByBucket = allMedia.groupBy { it.bucketId }
        val systemAlbums = groupedByBucket.map { (bucketId, items) ->
            val first = items.first()
            val customCover = meta.covers[bucketId]?.let { Uri.parse(it) }
            MediaAlbum(
                bucketId = bucketId,
                name = first.bucketName,
                coverUri = customCover ?: first.uri,
                mediaCount = items.size,
                totalSizeBytes = items.sumOf { it.sizeBytes },
                latestTimestampMs = items.maxOfOrNull { it.effectiveDateMs } ?: 0L,
                pathHint = first.relativePath.ifBlank { File(first.path).parent ?: "" },
                isCustom = false,
                isHidden = bucketId in meta.hidden,
                isLocked = bucketId in meta.locked,
                isFavorite = bucketId in meta.favorites
            )
        }

        // Virtual Favorites album
        val favMedia = allMedia.filter { it.id in favSet }
        val favoritesAlbum = if (favMedia.isNotEmpty()) {
            MediaAlbum(
                bucketId = "__favorites__",
                name = "Favorites",
                coverUri = favMedia.first().uri,
                mediaCount = favMedia.size,
                totalSizeBytes = favMedia.sumOf { it.sizeBytes },
                latestTimestampMs = favMedia.maxOf { it.effectiveDateMs },
                pathHint = "Virtual Collection",
                isCustom = true,
                isFavorite = true
            )
        } else null

        // Custom virtual albums
        val customAlbums = meta.customAlbums.map { ca ->
            val refs = meta.crossRefs.filter { it.albumId == ca.id }
            val resolved = refs.mapNotNull { mediaById[it.mediaId] }
            val cover = ca.coverUri?.let { Uri.parse(it) } ?: resolved.firstOrNull()?.uri
            MediaAlbum(
                bucketId = "custom_${ca.id}",
                name = ca.name,
                coverUri = cover,
                mediaCount = resolved.size,
                totalSizeBytes = resolved.sumOf { it.sizeBytes },
                latestTimestampMs = resolved.maxOfOrNull { it.effectiveDateMs } ?: ca.createdAt,
                pathHint = "Virtual Album",
                isCustom = true,
                customAlbumId = ca.id,
                isHidden = ca.isHidden,
                isLocked = ca.isLocked,
                isFavorite = ca.isFavorite
            )
        }

        val allAlbumsCombined = listOfNotNull(favoritesAlbum) + customAlbums + systemAlbums
        val sortedAlbums = if (prefs.albumSortByCount) {
            allAlbumsCombined.sortedWith(
                compareByDescending<MediaAlbum> { it.isFavorite }
                    .thenByDescending { it.mediaCount }
            )
        } else {
            allAlbumsCombined.sortedWith(
                compareByDescending<MediaAlbum> { it.isFavorite }
                    .thenBy { it.name.lowercase() }
            )
        }

        val visibleAlbums = sortedAlbums.filter { !it.isHidden }
        val hiddenAlbums = sortedAlbums.filter { it.isHidden }

        val activeAlbum = activeBucketId?.let { id -> allAlbumsCombined.firstOrNull { it.bucketId == id } }

        // Timeline excludes hidden & locked (unless explicitly unlocked in active album view)
        val filteredMedia = when {
            activeAlbum != null -> {
                when {
                    activeAlbum.bucketId == "__favorites__" -> favMedia
                    activeAlbum.customAlbumId != null -> {
                        val ids = meta.crossRefs.filter { it.albumId == activeAlbum.customAlbumId }.map { it.mediaId }.toSet()
                        allMedia.filter { it.id in ids }
                    }
                    else -> allMedia.filter { it.bucketId == activeAlbum.bucketId }
                }
            }
            else -> {
                allMedia.filter { item ->
                    item.bucketId !in meta.hidden &&
                        (item.bucketId !in meta.locked || item.bucketId in unlocked)
                }
            }
        }

        val sections = groupMediaForTimeline(filteredMedia, prefs.timelineGrouping)

        GalleryUiState(
            allMedia = allMedia,
            visibleMedia = filteredMedia,
            sections = sections,
            albums = if (showHidden) sortedAlbums else visibleAlbums,
            hiddenAlbums = hiddenAlbums,
            favoriteIds = favSet,
            lockedBucketIds = meta.locked - unlocked,
            selectedIds = selected,
            activeAlbumFilter = activeAlbum,
            showHiddenAlbums = showHidden,
            isLoading = false,
            statusMessage = msg,
            pendingDeleteIntent = pendingDel.first,
            pendingDeleteItems = pendingDel.second
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GalleryUiState())

    private fun groupMediaForTimeline(
        items: List<MediaItem>,
        grouping: TimelineGrouping
    ): List<TimelineSection> {
        if (items.isEmpty()) return emptyList()
        val map = LinkedHashMap<String, MutableList<MediaItem>>()
        for (item in items) {
            val key = when (grouping) {
                TimelineGrouping.DAY -> FormatUtils.formatShortDate(item.effectiveDateMs)
                TimelineGrouping.MONTH -> FormatUtils.formatMonthYear(item.effectiveDateMs)
                TimelineGrouping.YEAR -> FormatUtils.formatYear(item.effectiveDateMs)
            }.ifBlank { "Unknown Date" }
            map.getOrPut(key) { mutableListOf() }.add(item)
        }
        return map.map { (header, list) -> TimelineSection(header, list) }
    }

    fun refresh() {
        viewModelScope.launch {
            mediaRepo.queryAllMedia()
        }
    }

    fun toggleSelection(mediaId: Long) {
        _selectedIds.value = _selectedIds.value.let { current ->
            if (mediaId in current) current - mediaId else current + mediaId
        }
    }

    fun selectAllVisible() {
        _selectedIds.value = uiState.value.visibleMedia.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun openAlbum(bucketId: String?) {
        _activeAlbumId.value = bucketId
        _selectedIds.value = emptySet()
    }

    fun markBucketUnlocked(bucketId: String) {
        _unlockedBuckets.value = _unlockedBuckets.value + bucketId
    }

    fun toggleShowHiddenAlbums() {
        _showHiddenAlbums.value = !_showHiddenAlbums.value
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            if (galleryDao.isFavorite(item.id)) {
                galleryDao.removeFavorite(item.id)
            } else {
                galleryDao.addFavorite(FavoriteMediaEntity(item.id, item.uri.toString(), item.path))
            }
        }
    }

    fun favoriteSelected() {
        val selected = uiState.value.visibleMedia.filter { it.id in _selectedIds.value }
        viewModelScope.launch {
            selected.forEach { item ->
                galleryDao.addFavorite(FavoriteMediaEntity(item.id, item.uri.toString(), item.path))
            }
            _selectedIds.value = emptySet()
            _statusMessage.value = "Added ${selected.size} item(s) to Favorites"
        }
    }

    fun requestDelete(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val pi = mediaRepo.buildDeletePendingIntent(items.map { it.uri })
        if (pi != null) {
            _pendingDelete.value = pi to items
        } else {
            viewModelScope.launch {
                val count = mediaRepo.deleteDirect(items)
                _selectedIds.value = emptySet()
                _statusMessage.value = "Deleted $count item(s)"
            }
        }
    }

    fun onPendingDeleteResult(confirmed: Boolean) {
        val items = _pendingDelete.value.second
        _pendingDelete.value = null to emptyList()
        if (confirmed) {
            _selectedIds.value = emptySet()
            _statusMessage.value = "Deleted ${items.size} item(s)"
        }
    }

    fun moveOrCopySelectedToFolder(folderName: String, move: Boolean) {
        val selected = uiState.value.visibleMedia.filter { it.id in _selectedIds.value }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val res = mediaRepo.copyOrMoveMediaToAlbumFolder(selected, folderName, move)
            _selectedIds.value = emptySet()
            _statusMessage.value = res.fold(
                onSuccess = { "${if (move) "Moved" else "Copied"} $it item(s) to $folderName" },
                onFailure = { "Operation failed: ${it.message}" }
            )
        }
    }

    fun lockSelectedToVault() {
        val selected = uiState.value.visibleMedia.filter { it.id in _selectedIds.value }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            var lockedCount = 0
            val urisToRemove = mutableListOf<Uri>()
            for (item in selected) {
                val file = if (item.path.isNotBlank()) File(item.path) else null
                val res = if (file != null && file.exists() && file.canRead()) {
                    vaultManager.lockFile(
                        sourceFile = file,
                        mimeType = item.mimeType,
                        vaultAlbum = item.bucketName,
                        removeOriginalAfterVerify = file.canWrite(),
                        width = item.width,
                        height = item.height,
                        durationMs = item.durationMs
                    )
                } else {
                    vaultManager.lockFromUri(
                        uri = item.uri,
                        mimeType = item.mimeType,
                        vaultAlbum = item.bucketName,
                        width = item.width,
                        height = item.height,
                        durationMs = item.durationMs
                    )
                }
                if (res.isSuccess) {
                    lockedCount++
                    if (file == null || !file.exists()) {
                        // Already deleted directly if writable; otherwise request MediaStore delete
                    } else if (file.exists()) {
                        urisToRemove.add(item.uri)
                    }
                }
            }
            _selectedIds.value = emptySet()
            if (urisToRemove.isNotEmpty()) {
                val pi = mediaRepo.buildDeletePendingIntent(urisToRemove)
                if (pi != null) {
                    _pendingDelete.value = pi to emptyList()
                }
            }
            _statusMessage.value = "Encrypted $lockedCount item(s) into RM VAULT"
        }
    }

    fun createCustomAlbum(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            galleryDao.insertCustomAlbum(CustomAlbumEntity(name = clean))
            _statusMessage.value = "Created virtual album '$clean'"
        }
    }

    fun addSelectedToCustomAlbum(albumId: Long) {
        val selected = uiState.value.visibleMedia.filter { it.id in _selectedIds.value }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            selected.forEach { item ->
                galleryDao.addMediaToAlbum(AlbumMediaCrossRef(albumId, item.id, item.uri.toString()))
            }
            _selectedIds.value = emptySet()
            _statusMessage.value = "Added ${selected.size} item(s) to album (virtual collection)"
        }
    }

    fun removeFromCustomAlbum(albumId: Long, mediaIds: Set<Long>) {
        viewModelScope.launch {
            mediaIds.forEach { galleryDao.removeMediaFromAlbum(albumId, it) }
            _selectedIds.value = emptySet()
            _statusMessage.value = "Removed from virtual album"
        }
    }

    fun renameCustomAlbum(albumId: Long, newName: String) {
        viewModelScope.launch {
            galleryDao.renameCustomAlbum(albumId, newName.trim())
        }
    }

    fun deleteCustomAlbum(albumId: Long) {
        viewModelScope.launch {
            galleryDao.clearAlbumMedia(albumId)
            galleryDao.deleteCustomAlbum(albumId)
            if (_activeAlbumId.value == "custom_$albumId") {
                _activeAlbumId.value = null
            }
        }
    }

    fun toggleAlbumHidden(album: MediaAlbum) {
        viewModelScope.launch {
            if (album.customAlbumId != null) {
                galleryDao.setCustomAlbumHidden(album.customAlbumId, !album.isHidden)
            } else {
                if (album.isHidden) galleryDao.unhideAlbum(album.bucketId)
                else galleryDao.hideAlbum(HiddenAlbumEntity(album.bucketId, album.name))
            }
        }
    }

    fun toggleAlbumLocked(album: MediaAlbum) {
        viewModelScope.launch {
            if (album.customAlbumId != null) {
                galleryDao.setCustomAlbumLocked(album.customAlbumId, !album.isLocked)
            } else {
                if (album.isLocked) galleryDao.unlockAlbum(album.bucketId)
                else galleryDao.lockAlbum(LockedAlbumEntity(album.bucketId, album.name))
            }
        }
    }

    fun toggleAlbumFavorite(album: MediaAlbum) {
        viewModelScope.launch {
            if (album.customAlbumId != null) {
                galleryDao.setCustomAlbumFavorite(album.customAlbumId, !album.isFavorite)
            } else {
                if (album.isFavorite) galleryDao.unfavoriteAlbum(album.bucketId)
                else galleryDao.favoriteAlbum(FavoriteAlbumEntity(album.bucketId, album.name))
            }
        }
    }

    fun setAlbumCover(album: MediaAlbum, coverUri: Uri) {
        viewModelScope.launch {
            if (album.customAlbumId != null) {
                galleryDao.updateCustomAlbumCover(album.customAlbumId, coverUri.toString())
            } else {
                galleryDao.setCustomCover(AlbumCustomCoverEntity(album.bucketId, coverUri.toString()))
            }
            _statusMessage.value = "Updated album cover"
        }
    }

    fun setGridColumns(cols: Int) {
        viewModelScope.launch { preferencesRepo.setGalleryGridColumns(cols) }
    }

    fun setTimelineGrouping(grouping: TimelineGrouping) {
        viewModelScope.launch { preferencesRepo.setTimelineGrouping(grouping) }
    }

    fun toggleAlbumViewMode() {
        viewModelScope.launch { preferencesRepo.setAlbumViewGrid(!settings.value.albumViewGrid) }
    }

    fun toggleAlbumSort() {
        viewModelScope.launch { preferencesRepo.setAlbumSortByCount(!settings.value.albumSortByCount) }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private data class AlbumMetaBundle(
        val customAlbums: List<CustomAlbumEntity>,
        val crossRefs: List<AlbumMediaCrossRef>,
        val hidden: Set<String>,
        val locked: Set<String>,
        val favorites: Set<String>,
        val covers: Map<String, String>
    )
}
