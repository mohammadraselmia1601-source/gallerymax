package com.example.feature.filemanager

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.BookmarkEntity
import com.example.core.database.FolderPrefEntity
import com.example.core.database.SearchAndFilesDao
import com.example.core.preferences.AppPreferencesRepository
import com.example.core.preferences.AppSettings
import com.example.core.preferences.ConflictPolicy
import com.example.core.preferences.FileViewMode
import com.example.core.preferences.SortField
import com.example.core.security.VaultManager
import com.example.core.storage.ClipboardAction
import com.example.core.storage.FileClipboard
import com.example.core.storage.FileHashes
import com.example.core.storage.FileNode
import com.example.core.storage.FileOperationProgress
import com.example.core.storage.FileSystemRepository
import com.example.core.storage.FileTab
import com.example.core.storage.HashUtils
import com.example.core.storage.StorageVolumeInfo
import com.example.feature.archive.ArchiveCreateOptions
import com.example.feature.archive.ArchiveEngine
import com.example.feature.archive.ArchiveInspection
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class FileManagerUiState(
    val isHomeView: Boolean = true,
    val activeCategoryTitle: String? = null,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val tabs: List<FileTab> = emptyList(),
    val activeTabIndex: Int = 0,
    val entries: List<FileNode> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: FileClipboard? = null,
    val viewMode: FileViewMode = FileViewMode.LIST,
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val activeOperation: FileOperationProgress? = null,
    val activeArchiveInspection: ArchiveInspection? = null,
    val activeArchivePassword: String? = null,
    val folderSizePreview: Pair<Long, Int>? = null,
    val fileHashesPreview: FileHashes? = null
) {
    val currentTab: FileTab? get() = tabs.getOrNull(activeTabIndex)
}

class FileManagerViewModel(
    private val context: Context,
    private val fsRepo: FileSystemRepository,
    private val archiveEngine: ArchiveEngine,
    private val dao: SearchAndFilesDao,
    private val preferencesRepo: AppPreferencesRepository,
    private val vaultManager: VaultManager
) : ViewModel() {

    private val _state = MutableStateFlow(FileManagerUiState())
    val uiState: StateFlow<FileManagerUiState> = _state.asStateFlow()

    val settings: StateFlow<AppSettings> = preferencesRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private var activeOperationJob: Job? = null

    init {
        viewModelScope.launch {
            combine(preferencesRepo.settingsFlow, dao.observeBookmarks()) { prefs, bookmarks ->
                prefs to bookmarks
            }.collect { (prefs, bookmarks) ->
                val volumes = fsRepo.getStorageVolumes(prefs.safTreeUris)
                _state.update { cur ->
                    val initializedTabs = if (cur.tabs.isEmpty()) {
                        val root = prefs.defaultFileLocation.ifBlank { fsRepo.getPrimaryStoragePath() }
                        listOf(
                            FileTab(
                                id = UUID.randomUUID().toString(),
                                title = "Internal",
                                currentPath = root,
                                sortField = prefs.defaultSortField,
                                sortAscending = prefs.defaultSortAscending
                            )
                        )
                    } else cur.tabs
                    cur.copy(
                        volumes = volumes,
                        bookmarks = bookmarks,
                        tabs = initializedTabs,
                        showHiddenFiles = prefs.showHiddenFiles,
                        viewMode = if (cur.isHomeView) prefs.defaultFileViewMode else cur.viewMode
                    )
                }
            }
        }
    }

    fun hasAllFilesAccess(): Boolean = fsRepo.hasAllFilesAccess()

    fun refreshVolumes() {
        val volumes = fsRepo.getStorageVolumes(settings.value.safTreeUris)
        _state.update { it.copy(volumes = volumes) }
    }

    fun goHome() {
        _state.update {
            it.copy(
                isHomeView = true,
                activeCategoryTitle = null,
                selectedPaths = emptySet(),
                errorMessage = null
            )
        }
    }

    fun openPath(path: String, safUri: Uri? = null, newTab: Boolean = false) {
        viewModelScope.launch {
            val prefs = dao.getFolderPref(path)
            val s = settings.value
            val sortField = prefs?.sortField?.let { runCatching { SortField.valueOf(it) }.getOrNull() } ?: s.defaultSortField
            val ascending = prefs?.ascending ?: s.defaultSortAscending
            val viewMode = prefs?.viewMode?.let { runCatching { FileViewMode.valueOf(it) }.getOrNull() } ?: s.defaultFileViewMode

            _state.update { cur ->
                val tabs = cur.tabs.toMutableList()
                val title = if (safUri != null) "SAF Folder" else File(path).name.ifBlank { "Storage" }
                val targetIndex = if (newTab || tabs.isEmpty()) {
                    tabs.add(
                        FileTab(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            currentPath = path,
                            safTreeUri = safUri,
                            sortField = sortField,
                            sortAscending = ascending
                        )
                    )
                    tabs.lastIndex
                } else {
                    val existing = tabs[cur.activeTabIndex]
                    val nextHistory = if (existing.currentPath != path && cur.activeCategoryTitle == null && !cur.isHomeView) {
                        existing.history + existing.currentPath
                    } else existing.history
                    tabs[cur.activeTabIndex] = existing.copy(
                        title = title,
                        currentPath = path,
                        safTreeUri = safUri,
                        history = nextHistory,
                        sortField = sortField,
                        sortAscending = ascending
                    )
                    cur.activeTabIndex
                }
                cur.copy(
                    isHomeView = false,
                    activeCategoryTitle = null,
                    tabs = tabs,
                    activeTabIndex = targetIndex,
                    selectedPaths = emptySet(),
                    viewMode = viewMode,
                    sortField = sortField,
                    sortAscending = ascending
                )
            }
            loadCurrentTab()
        }
    }

    fun openCategory(categoryKey: String, title: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isHomeView = false,
                    activeCategoryTitle = title,
                    selectedPaths = emptySet(),
                    isLoading = true,
                    errorMessage = null
                )
            }
            val nodes = fsRepo.queryCategoryFiles(categoryKey, _state.value.showHiddenFiles)
            val sorted = fsRepo.sortFileNodes(nodes, _state.value.sortField, _state.value.sortAscending)
            _state.update { it.copy(entries = sorted, isLoading = false) }
        }
    }

    fun openQuickLocation(locationKey: String) {
        val path = when (locationKey) {
            "INTERNAL" -> fsRepo.getPrimaryStoragePath()
            "DOWNLOADS" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            "DOCUMENTS" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).absolutePath
            "DCIM" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).absolutePath
            "PICTURES" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).absolutePath
            "MOVIES" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).absolutePath
            "MUSIC" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath
            "RINGTONES" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES).absolutePath
            "NOTIFICATIONS" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_NOTIFICATIONS).absolutePath
            "ALARMS" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_ALARMS).absolutePath
            "ANDROID" -> File(fsRepo.getPrimaryStoragePath(), "Android").absolutePath
            else -> null
        }
        if (path != null) {
            File(path).mkdirs()
            openPath(path)
        } else {
            val title = locationKey.lowercase().replaceFirstChar { it.uppercase() }
            openCategory(locationKey, title)
        }
    }

    fun switchTab(index: Int) {
        if (index !in _state.value.tabs.indices) return
        val tab = _state.value.tabs[index]
        _state.update {
            it.copy(
                isHomeView = false,
                activeCategoryTitle = null,
                activeTabIndex = index,
                selectedPaths = emptySet(),
                sortField = tab.sortField,
                sortAscending = tab.sortAscending
            )
        }
        loadCurrentTab()
    }

    fun closeTab(index: Int) {
        val tabs = _state.value.tabs.toMutableList()
        if (tabs.size <= 1) {
            goHome()
            return
        }
        tabs.removeAt(index)
        val nextIdx = _state.value.activeTabIndex.coerceAtMost(tabs.lastIndex)
        _state.update { it.copy(tabs = tabs, activeTabIndex = nextIdx, selectedPaths = emptySet()) }
        loadCurrentTab()
    }

    fun navigateUp(): Boolean {
        val cur = _state.value
        if (cur.selectedPaths.isNotEmpty()) {
            clearSelection()
            return true
        }
        if (cur.isHomeView) return false
        if (cur.activeCategoryTitle != null) {
            goHome()
            return true
        }
        val tab = cur.currentTab ?: run { goHome(); return true }
        if (tab.history.isNotEmpty()) {
            val prev = tab.history.last()
            val updated = tab.copy(
                currentPath = prev,
                title = File(prev).name.ifBlank { "Storage" },
                history = tab.history.dropLast(1)
            )
            val tabs = cur.tabs.toMutableList().apply { set(cur.activeTabIndex, updated) }
            _state.update { it.copy(tabs = tabs, selectedPaths = emptySet()) }
            loadCurrentTab()
            return true
        }
        val parent = File(tab.currentPath).parentFile
        val root = File(fsRepo.getPrimaryStoragePath())
        return if (tab.safTreeUri == null && parent != null && tab.currentPath != root.absolutePath && parent.canRead()) {
            openPath(parent.absolutePath)
            true
        } else {
            goHome()
            true
        }
    }

    fun reloadCurrentDirectory() {
        val cat = _state.value.activeCategoryTitle
        if (cat != null) {
            openCategory(cat.uppercase(), cat)
        } else if (!_state.value.isHomeView) {
            loadCurrentTab()
        }
    }

    private fun loadCurrentTab() {
        val cur = _state.value
        val tab = cur.currentTab ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val res = if (tab.safTreeUri != null) {
                fsRepo.listSafDirectory(tab.safTreeUri, cur.showHiddenFiles, cur.sortField, cur.sortAscending)
            } else {
                fsRepo.listDirectory(tab.currentPath, cur.showHiddenFiles, cur.sortField, cur.sortAscending)
            }
            res.fold(
                onSuccess = { list -> _state.update { it.copy(entries = list, isLoading = false, errorMessage = null) } },
                onFailure = { err -> _state.update { it.copy(entries = emptyList(), isLoading = false, errorMessage = err.message) } }
            )
        }
    }

    fun addSafTreeUri(uri: Uri) {
        viewModelScope.launch {
            preferencesRepo.addSafTreeUri(uri.toString())
            openPath(uri.toString(), safUri = uri)
        }
    }

    fun toggleSelection(path: String) {
        _state.update { cur ->
            val next = if (path in cur.selectedPaths) cur.selectedPaths - path else cur.selectedPaths + path
            cur.copy(selectedPaths = next)
        }
    }

    fun selectAll() {
        _state.update { cur -> cur.copy(selectedPaths = cur.entries.map { it.path }.toSet()) }
    }

    fun invertSelection() {
        _state.update { cur ->
            val all = cur.entries.map { it.path }.toSet()
            cur.copy(selectedPaths = all - cur.selectedPaths)
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedPaths = emptySet()) }
    }

    fun setViewMode(mode: FileViewMode) {
        _state.update { it.copy(viewMode = mode) }
        val tab = _state.value.currentTab ?: return
        viewModelScope.launch {
            dao.saveFolderPref(
                FolderPrefEntity(
                    path = tab.currentPath,
                    viewMode = mode.name,
                    sortField = _state.value.sortField.name,
                    ascending = _state.value.sortAscending
                )
            )
        }
    }

    fun setSort(field: SortField, ascending: Boolean) {
        _state.update { cur ->
            val sorted = fsRepo.sortFileNodes(cur.entries, field, ascending)
            cur.copy(sortField = field, sortAscending = ascending, entries = sorted)
        }
        val tab = _state.value.currentTab ?: return
        viewModelScope.launch {
            dao.saveFolderPref(
                FolderPrefEntity(
                    path = tab.currentPath,
                    viewMode = _state.value.viewMode.name,
                    sortField = field.name,
                    ascending = ascending
                )
            )
        }
    }

    fun toggleHiddenFiles() {
        val next = !_state.value.showHiddenFiles
        viewModelScope.launch {
            preferencesRepo.setShowHiddenFiles(next)
            _state.update { it.copy(showHiddenFiles = next) }
            reloadCurrentDirectory()
        }
    }

    fun stageClipboard(nodes: List<FileNode>, action: ClipboardAction) {
        _state.update {
            it.copy(
                clipboard = FileClipboard(nodes, action),
                selectedPaths = emptySet(),
                statusMessage = "${nodes.size} item(s) ready to ${if (action == ClipboardAction.COPY) "copy" else "move"}"
            )
        }
    }

    fun clearClipboard() {
        _state.update { it.copy(clipboard = null) }
    }

    fun pasteClipboard(conflictPolicyOverride: ConflictPolicy? = null) {
        val clip = _state.value.clipboard ?: return
        val destPath = _state.value.currentTab?.currentPath ?: return
        if (_state.value.currentTab?.safTreeUri != null) {
            _state.update { it.copy(statusMessage = "Paste directly into standard filesystem folders; SAF write uses system picker.") }
            return
        }
        val policy = conflictPolicyOverride ?: settings.value.conflictPolicy
        activeOperationJob?.cancel()
        activeOperationJob = viewModelScope.launch {
            val res = fsRepo.copyOrMove(
                sources = clip.files,
                destinationDirPath = destPath,
                move = clip.action == ClipboardAction.CUT,
                conflictPolicy = policy
            ) { progress ->
                _state.update { it.copy(activeOperation = progress) }
            }
            _state.update {
                it.copy(
                    activeOperation = null,
                    clipboard = if (clip.action == ClipboardAction.CUT && res.isSuccess) null else clip,
                    statusMessage = res.fold(
                        onSuccess = { count -> "Completed operation on $count item(s)" },
                        onFailure = { err -> "Failed: ${err.message}" }
                    )
                )
            }
            reloadCurrentDirectory()
        }
    }

    fun cancelActiveOperation() {
        activeOperationJob?.cancel()
        _state.update { it.copy(activeOperation = null, statusMessage = "Operation cancelled") }
    }

    fun createFolder(name: String) {
        val path = _state.value.currentTab?.currentPath ?: return
        viewModelScope.launch {
            val res = fsRepo.createFolder(path, name)
            _state.update {
                it.copy(statusMessage = res.fold(onSuccess = { "Created folder '$name'" }, onFailure = { err -> err.message }))
            }
            reloadCurrentDirectory()
        }
    }

    fun createFile(name: String) {
        val path = _state.value.currentTab?.currentPath ?: return
        viewModelScope.launch {
            val res = fsRepo.createEmptyFile(path, name)
            _state.update {
                it.copy(statusMessage = res.fold(onSuccess = { "Created file '$name'" }, onFailure = { err -> err.message }))
            }
            reloadCurrentDirectory()
        }
    }

    fun renameNode(node: FileNode, newName: String) {
        viewModelScope.launch {
            val res = fsRepo.rename(node, newName)
            _state.update {
                it.copy(statusMessage = res.fold(onSuccess = { "Renamed to '$newName'" }, onFailure = { err -> err.message }))
            }
            reloadCurrentDirectory()
        }
    }

    fun duplicateNode(node: FileNode) {
        viewModelScope.launch {
            val res = fsRepo.duplicate(node)
            _state.update {
                it.copy(statusMessage = res.fold(onSuccess = { f -> "Duplicated: ${f.name}" }, onFailure = { err -> err.message }))
            }
            reloadCurrentDirectory()
        }
    }

    fun deleteNodes(nodes: List<FileNode>) {
        viewModelScope.launch {
            val res = fsRepo.deleteNodes(nodes)
            _state.update {
                it.copy(
                    selectedPaths = emptySet(),
                    statusMessage = res.fold(onSuccess = { c -> "Deleted $c item(s)" }, onFailure = { err -> err.message })
                )
            }
            reloadCurrentDirectory()
        }
    }

    fun batchRename(nodes: List<FileNode>, prefix: String, replaceFrom: String, replaceTo: String, startIndex: Int) {
        viewModelScope.launch {
            var count = 0
            nodes.forEachIndexed { idx, node ->
                val baseName = node.name.substringBeforeLast('.')
                val ext = if (!node.isDirectory && node.name.contains('.')) ".${node.name.substringAfterLast('.')}" else ""
                val replaced = if (replaceFrom.isNotEmpty()) baseName.replace(replaceFrom, replaceTo) else baseName
                val newName = if (prefix.isNotEmpty()) "${prefix}${startIndex + idx}$ext" else "$replaced$ext"
                if (newName != node.name && fsRepo.rename(node, newName).isSuccess) count++
            }
            _state.update { it.copy(selectedPaths = emptySet(), statusMessage = "Renamed $count item(s)") }
            reloadCurrentDirectory()
        }
    }

    fun toggleBookmark(node: FileNode) {
        viewModelScope.launch {
            val exists = _state.value.bookmarks.any { it.path == node.path }
            if (exists) {
                dao.removeBookmarkByPath(node.path)
                _state.update { it.copy(statusMessage = "Removed bookmark") }
            } else {
                dao.insertBookmark(BookmarkEntity(name = node.name, path = node.path, isSafUri = node.isSafDocument))
                _state.update { it.copy(statusMessage = "Added '${node.name}' to Bookmarks") }
            }
        }
    }

    fun lockNodesToVault(nodes: List<FileNode>) {
        viewModelScope.launch {
            var locked = 0
            for (node in nodes) {
                val file = File(node.path)
                if (!file.exists()) continue
                if (file.isDirectory) {
                    val res = vaultManager.lockFolder(file, removeOriginalAfterVerify = true)
                    locked += res.succeeded
                } else {
                    val res = vaultManager.lockFile(file, node.mimeType, removeOriginalAfterVerify = true)
                    if (res.isSuccess) locked++
                }
            }
            _state.update {
                it.copy(
                    selectedPaths = emptySet(),
                    statusMessage = "Locked $locked item(s) in RM VAULT"
                )
            }
            reloadCurrentDirectory()
        }
    }

    fun loadFolderSize(path: String) {
        _state.update { it.copy(folderSizePreview = null) }
        viewModelScope.launch {
            val res = runCatching { fsRepo.calculateFolderSize(path) }.getOrNull()
            _state.update { it.copy(folderSizePreview = res) }
        }
    }

    fun loadFileHashes(path: String) {
        _state.update { it.copy(fileHashesPreview = null) }
        viewModelScope.launch {
            val file = File(path)
            if (file.exists() && file.isFile) {
                val hashes = runCatching { HashUtils.computeHashes(file) }.getOrNull()
                _state.update { it.copy(fileHashesPreview = hashes) }
            }
        }
    }

    fun inspectArchive(file: File, password: String? = null) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val res = archiveEngine.inspectArchive(file, password)
            res.fold(
                onSuccess = { inspection ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            activeArchiveInspection = inspection,
                            activeArchivePassword = password
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(isLoading = false, statusMessage = "Archive error: ${err.message}")
                    }
                }
            )
        }
    }

    fun closeArchiveBrowser() {
        _state.update { it.copy(activeArchiveInspection = null, activeArchivePassword = null) }
    }

    fun extractArchive(
        archiveFile: File,
        destDir: File,
        password: String?,
        selectedPaths: Set<String>? = null
    ) {
        activeOperationJob?.cancel()
        activeOperationJob = viewModelScope.launch {
            val res = archiveEngine.extractArchive(archiveFile, destDir, password, selectedPaths) { p ->
                _state.update { it.copy(activeOperation = p) }
            }
            _state.update {
                it.copy(
                    activeOperation = null,
                    statusMessage = res.fold(
                        onSuccess = { c -> "Extracted $c item(s) to ${destDir.name}" },
                        onFailure = { err -> "Extraction failed: ${err.message}" }
                    )
                )
            }
            reloadCurrentDirectory()
        }
    }

    fun createArchive(sources: List<File>, destDir: File, options: ArchiveCreateOptions) {
        activeOperationJob?.cancel()
        activeOperationJob = viewModelScope.launch {
            val res = archiveEngine.createArchive(sources, destDir, options) { p ->
                _state.update { it.copy(activeOperation = p) }
            }
            _state.update {
                it.copy(
                    activeOperation = null,
                    selectedPaths = emptySet(),
                    statusMessage = res.fold(
                        onSuccess = { out -> "Created ${out.name}" },
                        onFailure = { err -> "Compression failed: ${err.message}" }
                    )
                )
            }
            reloadCurrentDirectory()
        }
    }

    suspend fun previewArchiveEntryBytes(archiveFile: File, entryPath: String, password: String?): Result<ByteArray> =
        archiveEngine.previewEntryBytes(archiveFile, entryPath, password)

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }
}
