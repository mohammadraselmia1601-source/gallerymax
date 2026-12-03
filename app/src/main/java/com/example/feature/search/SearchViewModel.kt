package com.example.feature.search

import android.content.Context
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.GalleryDao
import com.example.core.database.SearchAndFilesDao
import com.example.core.database.SearchHistoryEntity
import com.example.core.storage.FileCategory
import com.example.core.storage.FileNode
import com.example.core.storage.FileSystemRepository
import com.example.core.storage.MediaItem
import com.example.core.storage.MediaStoreRepository
import com.example.core.storage.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class SearchFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    DOCUMENTS("Documents"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
    APK("APK"),
    FOLDERS("Folders"),
    FAVORITES("Favorites"),
    RECENT("Recent (7d)"),
    LARGE("Large (>25MB)")
}

data class SearchUiState(
    val query: String = "",
    val activeFilter: SearchFilter = SearchFilter.ALL,
    val mediaResults: List<MediaItem> = emptyList(),
    val fileResults: List<FileNode> = emptyList(),
    val history: List<SearchHistoryEntity> = emptyList(),
    val isSearching: Boolean = false
)

class SearchViewModel(
    private val context: Context,
    private val mediaRepo: MediaStoreRepository,
    private val fsRepo: FileSystemRepository,
    private val galleryDao: GalleryDao,
    private val searchDao: SearchAndFilesDao
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _filter = MutableStateFlow(SearchFilter.ALL)
    private val _mediaResults = MutableStateFlow<List<MediaItem>>(emptyList())
    private val _fileResults = MutableStateFlow<List<FileNode>>(emptyList())
    private val _isSearching = MutableStateFlow(false)

    private var searchJob: Job? = null

    val uiState: StateFlow<SearchUiState> = combine(
        _query,
        _filter,
        _mediaResults,
        _fileResults,
        searchDao.observeSearchHistory(),
        _isSearching
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        SearchUiState(
            query = values[0] as String,
            activeFilter = values[1] as SearchFilter,
            mediaResults = values[2] as List<MediaItem>,
            fileResults = values[3] as List<FileNode>,
            history = values[4] as List<SearchHistoryEntity>,
            isSearching = values[5] as Boolean
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SearchUiState())

    fun updateQuery(q: String) {
        _query.value = q
        executeSearch(recordHistory = false)
    }

    fun submitQuery(q: String) {
        _query.value = q
        executeSearch(recordHistory = q.isNotBlank())
    }

    fun setFilter(filter: SearchFilter) {
        _filter.value = filter
        executeSearch(recordHistory = false)
    }

    fun clearHistory() {
        viewModelScope.launch { searchDao.clearSearchHistory() }
    }

    fun deleteHistoryItem(q: String) {
        viewModelScope.launch { searchDao.deleteSearchQuery(q) }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _isSearching.value = false
    }

    private fun executeSearch(recordHistory: Boolean) {
        val q = _query.value.trim()
        val filter = _filter.value
        searchJob?.cancel()

        if (q.isEmpty() && filter == SearchFilter.ALL) {
            _mediaResults.value = emptyList()
            _fileResults.value = emptyList()
            _isSearching.value = false
            return
        }

        searchJob = viewModelScope.launch {
            _isSearching.value = true
            if (recordHistory) {
                searchDao.insertSearchHistory(SearchHistoryEntity(query = q))
            }

            val allMedia = mediaRepo.queryAllMedia()
            val nowMs = System.currentTimeMillis()
            val sevenDaysMs = 7L * 24 * 60 * 60 * 1000
            val favIds = mutableSetOf<Long>()
            // Filter media
            val matchedMedia = when (filter) {
                SearchFilter.PHOTOS -> allMedia.filter { it.type == MediaType.IMAGE }
                SearchFilter.VIDEOS -> allMedia.filter { it.type == MediaType.VIDEO }
                SearchFilter.RECENT -> allMedia.filter { nowMs - it.effectiveDateMs <= sevenDaysMs }
                SearchFilter.LARGE -> allMedia.filter { it.sizeBytes >= 25L * 1024 * 1024 }
                SearchFilter.ALL, SearchFilter.FAVORITES -> allMedia
                else -> emptyList()
            }.filter { item ->
                val matchesQ = q.isEmpty() || item.name.contains(q, true) || item.bucketName.contains(q, true)
                val matchesFav = filter != SearchFilter.FAVORITES || galleryDao.isFavorite(item.id)
                matchesQ && matchesFav
            }.take(200)

            // Search real filesystem (excluding app private RM VAULT storage!)
            val matchedFiles = withContext(Dispatchers.IO) {
                if (filter == SearchFilter.PHOTOS || filter == SearchFilter.VIDEOS || filter == SearchFilter.FAVORITES) {
                    return@withContext emptyList()
                }
                val out = mutableListOf<FileNode>()
                val root = Environment.getExternalStorageDirectory()
                if (root.exists() && root.canRead()) {
                    root.walkTopDown()
                        .maxDepth(5)
                        .onEnter { dir ->
                            dir.name != "Android" && !dir.name.startsWith(".")
                        }
                        .forEach { file ->
                            if (out.size >= 150) return@forEach
                            val node = fsRepo.fileToNode(file)
                            val matchesQ = q.isEmpty() || node.name.contains(q, true)
                            val matchesFilter = when (filter) {
                                SearchFilter.ALL -> true
                                SearchFilter.DOCUMENTS -> node.category == FileCategory.DOCUMENT || node.category == FileCategory.TEXT
                                SearchFilter.AUDIO -> node.category == FileCategory.AUDIO
                                SearchFilter.ARCHIVES -> node.category == FileCategory.ARCHIVE
                                SearchFilter.APK -> node.category == FileCategory.APK
                                SearchFilter.FOLDERS -> node.isDirectory
                                SearchFilter.RECENT -> nowMs - node.lastModifiedMs <= sevenDaysMs
                                SearchFilter.LARGE -> !node.isDirectory && node.sizeBytes >= 25L * 1024 * 1024
                                else -> false
                            }
                            if (matchesQ && matchesFilter) {
                                out.add(node)
                            }
                        }
                }
                out
            }

            _mediaResults.value = matchedMedia
            _fileResults.value = matchedFiles
            _isSearching.value = false
        }
    }
}
