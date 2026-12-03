package com.example.feature.filemanager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.preferences.FileViewMode
import com.example.core.preferences.SortField
import com.example.core.storage.ClipboardAction
import com.example.core.storage.FileCategory
import com.example.core.storage.FileNode
import com.example.core.storage.FormatUtils
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@Composable
fun FileManagerScreen(
    viewModel: FileManagerViewModel,
    onOpenVault: () -> Unit,
    onOpenStorageAnalyzer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var contextMenuTarget by remember { mutableStateOf<FileNode?>(null) }
    var propertiesTarget by remember { mutableStateOf<FileNode?>(null) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }
    var showCreateDialog by remember { mutableStateOf<Boolean?>(null) } // true=folder, false=file
    var showCreateMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf<List<FileNode>?>(null) }
    var showCompressDialog by remember { mutableStateOf<List<FileNode>?>(null) }
    var showBatchRenameDialog by remember { mutableStateOf<List<FileNode>?>(null) }
    var activeTextFile by remember { mutableStateOf<File?>(null) }
    var activePdfFile by remember { mutableStateOf<File?>(null) }
    var activeApkFile by remember { mutableStateOf<File?>(null) }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.addSafTreeUri(uri)
        }
    }

    BackHandler(enabled = !state.isHomeView || state.selectedPaths.isNotEmpty()) {
        viewModel.navigateUp()
    }

    fun openFileNode(node: FileNode) {
        if (node.isDirectory) {
            viewModel.openPath(node.path, safUri = if (node.isSafDocument) node.uri else null)
            return
        }
        val file = File(node.path)
        when (node.category) {
            FileCategory.ARCHIVE -> {
                if (file.exists()) viewModel.inspectArchive(file)
            }
            FileCategory.TEXT, FileCategory.CODE -> {
                if (file.exists()) activeTextFile = file
            }
            FileCategory.APK -> {
                if (file.exists()) activeApkFile = file
            }
            FileCategory.DOCUMENT -> {
                if (node.extension == "pdf" && file.exists()) {
                    activePdfFile = file
                } else {
                    openExternally(context, node)
                }
            }
            else -> openExternally(context, node)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (!state.isHomeView && state.activeCategoryTitle == null && state.currentTab?.safTreeUri == null) {
                Box {
                    FloatingActionButton(
                        onClick = { showCreateMenu = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("file_create_fab")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Create file or folder")
                    }
                    DropdownMenu(expanded = showCreateMenu, onDismissRequest = { showCreateMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("New Folder") },
                            leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                            onClick = { showCreateMenu = false; showCreateDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("New File") },
                            leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                            onClick = { showCreateMenu = false; showCreateDialog = false }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Permission / All Files Access notice on Home if restricted
            if (!viewModel.hasAllFilesAccess()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Scoped Storage Mode", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Enable All Files Access for full directory operations, or mount folders via SAF.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }
                        }) { Text("Grant") }
                        TextButton(onClick = { safLauncher.launch(null) }) { Text("SAF") }
                    }
                }
            }

            if (state.isHomeView) {
                FileManagerHomeContent(
                    state = state,
                    showVaultCard = settings.vaultEnabled && settings.showVaultInMainUi,
                    onOpenVolume = { vol -> viewModel.openPath(vol.path, safUri = vol.safUri) },
                    onMountSaf = { safLauncher.launch(null) },
                    onOpenLocation = { key -> viewModel.openQuickLocation(key) },
                    onOpenBookmark = { bm -> viewModel.openPath(bm.path, safUri = if (bm.isSafUri) Uri.parse(bm.path) else null) },
                    onOpenVault = onOpenVault,
                    onOpenStorageAnalyzer = onOpenStorageAnalyzer
                )
            } else {
                // Multi-Tab Strip
                if (state.tabs.size > 1 || state.activeCategoryTitle == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.goHome() }
                        ) {
                            Text("Home", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                        state.tabs.forEachIndexed { idx, tab ->
                            val active = idx == state.activeTabIndex && state.activeCategoryTitle == null
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.switchTab(idx) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    Text(
                                        tab.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (state.tabs.size > 1) {
                                        IconButton(onClick = { viewModel.closeTab(idx) }, modifier = Modifier.size(20.dp)) {
                                            Icon(Icons.Default.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Breadcrumbs + Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up")
                    }
                    if (state.activeCategoryTitle != null) {
                        Text(
                            state.activeCategoryTitle!!,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        val path = state.currentTab?.currentPath ?: ""
                        val segments = path.split('/').filter { it.isNotEmpty() }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            segments.forEachIndexed { idx, seg ->
                                Text(
                                    text = if (idx == 0) seg else " / $seg",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (idx == segments.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clickable {
                                        if (state.currentTab?.safTreeUri == null) {
                                            val target = "/" + segments.take(idx + 1).joinToString("/")
                                            viewModel.openPath(target)
                                        }
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = { viewModel.toggleHiddenFiles() }) {
                        Icon(
                            if (state.showHiddenFiles) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Toggle hidden files",
                            tint = if (state.showHiddenFiles) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort files")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortField.entries.forEach { field ->
                                DropdownMenuItem(
                                    text = { Text("${field.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }} (${if (state.sortField == field && state.sortAscending) "Asc" else "Desc"})") },
                                    onClick = {
                                        val nextAsc = if (state.sortField == field) !state.sortAscending else true
                                        viewModel.setSort(field, nextAsc)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { showViewMenu = true }) {
                            Icon(Icons.Default.GridView, contentDescription = "View mode")
                        }
                        DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                            FileViewMode.entries.forEach { vm ->
                                DropdownMenuItem(
                                    text = { Text(vm.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }) },
                                    onClick = {
                                        viewModel.setViewMode(vm)
                                        showViewMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Multi-select header or clipboard paste bar
                AnimatedVisibility(visible = state.selectedPaths.isNotEmpty()) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { viewModel.clearSelection() }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear selection")
                            }
                            Text("${state.selectedPaths.size} selected", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.selectAll() }) {
                                Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                            }
                            TextButton(onClick = { viewModel.invertSelection() }) { Text("Invert") }
                        }
                    }
                }

                AnimatedVisibility(visible = state.clipboard != null && state.activeCategoryTitle == null) {
                    val clip = state.clipboard
                    if (clip != null) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "${clip.files.size} item(s) on clipboard (${clip.action.name})",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.pasteClipboard() }) { Text("Paste Here") }
                                IconButton(onClick = { viewModel.clearClipboard() }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear clipboard")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                // File List / Grid
                if (state.errorMessage != null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(state.errorMessage!!, color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(onClick = { safLauncher.launch(null) }) {
                                Text("Select Folder via SAF")
                            }
                        }
                    }
                } else if (state.entries.isEmpty() && !state.isLoading) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Text("Folder is empty", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    val isSelecting = state.selectedPaths.isNotEmpty()
                    when (state.viewMode) {
                        FileViewMode.LIST, FileViewMode.DETAILS -> {
                            LazyColumn(modifier = Modifier.weight(1f)) {
                                items(state.entries, key = { it.path }) { node ->
                                    FileListRow(
                                        node = node,
                                        showDetails = state.viewMode == FileViewMode.DETAILS,
                                        showExtensions = settings.showFileExtensions,
                                        isSelected = node.path in state.selectedPaths,
                                        onClick = {
                                            if (isSelecting) viewModel.toggleSelection(node.path)
                                            else openFileNode(node)
                                        },
                                        onLongClick = { contextMenuTarget = node },
                                        onMoreClick = { contextMenuTarget = node }
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                        FileViewMode.SMALL_GRID, FileViewMode.MEDIUM_GRID, FileViewMode.LARGE_GRID -> {
                            val cols = when (state.viewMode) {
                                FileViewMode.SMALL_GRID -> 4
                                FileViewMode.MEDIUM_GRID -> 3
                                else -> 2
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(cols),
                                contentPadding = PaddingValues(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(state.entries, key = { it.path }) { node ->
                                    FileGridCard(
                                        node = node,
                                        showExtensions = settings.showFileExtensions,
                                        isSelected = node.path in state.selectedPaths,
                                        onClick = {
                                            if (isSelecting) viewModel.toggleSelection(node.path)
                                            else openFileNode(node)
                                        },
                                        onLongClick = { contextMenuTarget = node }
                                    )
                                }
                            }
                        }
                    }
                }

                // Multi-select bottom action bar
                AnimatedVisibility(visible = state.selectedPaths.isNotEmpty()) {
                    val selectedNodes = state.entries.filter { it.path in state.selectedPaths }
                    Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextButton(onClick = { viewModel.stageClipboard(selectedNodes, ClipboardAction.COPY) }) { Text("Copy") }
                            TextButton(onClick = { viewModel.stageClipboard(selectedNodes, ClipboardAction.CUT) }) { Text("Cut") }
                            TextButton(onClick = { showCompressDialog = selectedNodes }) { Text("Compress") }
                            if (selectedNodes.size > 1) {
                                TextButton(onClick = { showBatchRenameDialog = selectedNodes }) { Text("Batch Rename") }
                            }
                            TextButton(onClick = { viewModel.lockNodesToVault(selectedNodes) }) { Text("Lock") }
                            TextButton(onClick = { showDeleteConfirm = selectedNodes }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    // Active progress dialog for copy/move/extract/compress
    state.activeOperation?.let { prog ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(prog.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(prog.currentFile, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (prog.isIndeterminate) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { prog.fraction }, modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        "${prog.processedItems}/${prog.totalItems} • ${FormatUtils.formatFileSize(prog.processedBytes)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.cancelActiveOperation() }) { Text("Cancel") }
            }
        )
    }

    // Archive Browser Overlay
    state.activeArchiveInspection?.let { inspection ->
        ArchiveBrowserScreen(
            inspection = inspection,
            currentPassword = state.activeArchivePassword,
            onClose = { viewModel.closeArchiveBrowser() },
            onExtractHere = { sel, pw ->
                val dest = inspection.archiveFile.parentFile ?: File(context.filesDir, "extracted")
                viewModel.extractArchive(inspection.archiveFile, dest, pw, sel)
                viewModel.closeArchiveBrowser()
            },
            onExtractToNewFolder = { sel, pw ->
                val parent = inspection.archiveFile.parentFile ?: File(context.filesDir, "extracted")
                val dest = File(parent, inspection.archiveFile.nameWithoutExtension)
                viewModel.extractArchive(inspection.archiveFile, dest, pw, sel)
                viewModel.closeArchiveBrowser()
            },
            onExtractToCustomPath = { path, sel, pw ->
                viewModel.extractArchive(inspection.archiveFile, File(path), pw, sel)
                viewModel.closeArchiveBrowser()
            },
            onUnlockWithPassword = { pw -> viewModel.inspectArchive(inspection.archiveFile, pw) },
            onPreviewEntry = { entry, pw ->
                viewModel.previewArchiveEntryBytes(inspection.archiveFile, entry.path, pw)
            }
        )
    }

    // Context Menu Dialog
    contextMenuTarget?.let { node ->
        val isBookmarked = state.bookmarks.any { it.path == node.path }
        AlertDialog(
            onDismissRequest = { contextMenuTarget = null },
            title = { Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ContextRow("Open") { contextMenuTarget = null; openFileNode(node) }
                    if (node.isDirectory) {
                        ContextRow("Open in New Tab") {
                            contextMenuTarget = null
                            viewModel.openPath(node.path, safUri = if (node.isSafDocument) node.uri else null, newTab = true)
                        }
                    } else {
                        ContextRow("Open With…") { contextMenuTarget = null; openExternally(context, node) }
                        ContextRow("Share") { contextMenuTarget = null; shareFile(context, node) }
                    }
                    ContextRow("Select / Multi-Select") {
                        contextMenuTarget = null
                        viewModel.toggleSelection(node.path)
                    }
                    ContextRow("Copy") { contextMenuTarget = null; viewModel.stageClipboard(listOf(node), ClipboardAction.COPY) }
                    ContextRow("Cut") { contextMenuTarget = null; viewModel.stageClipboard(listOf(node), ClipboardAction.CUT) }
                    if (!node.isSafDocument) {
                        ContextRow("Duplicate") { contextMenuTarget = null; viewModel.duplicateNode(node) }
                    }
                    ContextRow("Rename") { contextMenuTarget = null; renameTarget = node }
                    if (node.category == FileCategory.ARCHIVE) {
                        ContextRow("Extract Here") {
                            contextMenuTarget = null
                            val f = File(node.path)
                            viewModel.extractArchive(f, f.parentFile ?: File(context.filesDir, "ext"), null)
                        }
                    }
                    if (!node.isSafDocument) {
                        ContextRow("Compress…") { contextMenuTarget = null; showCompressDialog = listOf(node) }
                    }
                    ContextRow(if (isBookmarked) "Remove Bookmark" else "Add to Bookmarks") {
                        contextMenuTarget = null
                        viewModel.toggleBookmark(node)
                    }
                    ContextRow("Copy Path") {
                        contextMenuTarget = null
                        copyToClipboard(context, "Path", node.path)
                    }
                    if (!node.isSafDocument) {
                        ContextRow(if (node.isDirectory) "Lock Folder in RM VAULT" else "Lock in RM VAULT") {
                            contextMenuTarget = null
                            viewModel.lockNodesToVault(listOf(node))
                        }
                    }
                    ContextRow("Properties") {
                        contextMenuTarget = null
                        propertiesTarget = node
                        if (node.isDirectory) viewModel.loadFolderSize(node.path)
                        else viewModel.loadFileHashes(node.path)
                    }
                    ContextRow("Delete", destructive = true) {
                        contextMenuTarget = null
                        showDeleteConfirm = listOf(node)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { contextMenuTarget = null }) { Text("Close") } }
        )
    }

    // Properties Dialog (including real MD5 / SHA-1 / SHA-256 and Folder Size)
    propertiesTarget?.let { node ->
        AlertDialog(
            onDismissRequest = { propertiesTarget = null },
            title = { Text("Properties") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Name: ${node.name}", fontWeight = FontWeight.SemiBold)
                    Text("Path: ${node.path}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                    Text("Modified: ${FormatUtils.formatDateTime(node.lastModifiedMs)}")
                    if (node.isDirectory) {
                        val sizePair = state.folderSizePreview
                        Text(
                            if (sizePair != null) "Calculated Size: ${FormatUtils.formatFileSize(sizePair.first)} (${sizePair.second} files)"
                            else "Calculating folder size…"
                        )
                    } else {
                        Text("Size: ${FormatUtils.formatFileSize(node.sizeBytes)} (${node.sizeBytes} bytes)")
                        Text("MIME: ${node.mimeType}")
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        val hashes = state.fileHashesPreview
                        if (hashes == null) {
                            Text("Computing MD5 / SHA-1 / SHA-256…", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text("MD5:", style = MaterialTheme.typography.labelSmall)
                            Text(hashes.md5, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                            Text("SHA-1:", style = MaterialTheme.typography.labelSmall)
                            Text(hashes.sha1, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                            Text("SHA-256:", style = MaterialTheme.typography.labelSmall)
                            Text(hashes.sha256, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { propertiesTarget = null }) { Text("OK") } }
        )
    }

    renameTarget?.let { node ->
        var text by remember { mutableStateOf(node.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text("Name") })
            },
            confirmButton = {
                Button(onClick = { viewModel.renameNode(node, text); renameTarget = null }, enabled = text.isNotBlank()) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    showCreateDialog?.let { isFolder ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = null },
            title = { Text(if (isFolder) "New Folder" else "New File") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isFolder) viewModel.createFolder(name) else viewModel.createFile(name)
                        showCreateDialog = null
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = null }) { Text("Cancel") } }
        )
    }

    showDeleteConfirm?.let { targets ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = null },
            title = { Text("Delete ${targets.size} item(s)?") },
            text = { Text("Selected files/folders will be permanently removed.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteNodes(targets); showDeleteConfirm = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = null }) { Text("Cancel") } }
        )
    }

    showCompressDialog?.let { targets ->
        CreateArchiveDialog(
            sources = targets,
            defaultFormat = settings.defaultArchiveFormat,
            onDismiss = { showCompressDialog = null },
            onCreate = { opts ->
                val destDir = File(state.currentTab?.currentPath ?: context.filesDir.absolutePath)
                viewModel.createArchive(targets.map { File(it.path) }, destDir, opts)
                showCompressDialog = null
            }
        )
    }

    showBatchRenameDialog?.let { targets ->
        var prefix by remember { mutableStateOf("File_") }
        var startIdx by remember { mutableStateOf("1") }
        var replaceFrom by remember { mutableStateOf("") }
        var replaceTo by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBatchRenameDialog = null },
            title = { Text("Batch Rename (${targets.size} items)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Numbered prefix (leave blank to replace)") }, singleLine = true)
                    OutlinedTextField(value = startIdx, onValueChange = { startIdx = it.filter { ch -> ch.isDigit() } }, label = { Text("Start number") }, singleLine = true)
                    OutlinedTextField(value = replaceFrom, onValueChange = { replaceFrom = it }, label = { Text("Find text") }, singleLine = true)
                    OutlinedTextField(value = replaceTo, onValueChange = { replaceTo = it }, label = { Text("Replace with") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.batchRename(targets, prefix, replaceFrom, replaceTo, startIdx.toIntOrNull() ?: 1)
                    showBatchRenameDialog = null
                }) { Text("Rename All") }
            },
            dismissButton = { TextButton(onClick = { showBatchRenameDialog = null }) { Text("Cancel") } }
        )
    }

    activeTextFile?.let { f ->
        TextViewerEditorScreen(file = f, onClose = { activeTextFile = null; viewModel.reloadCurrentDirectory() })
    }
    activePdfFile?.let { f ->
        PdfViewerScreen(file = f, onClose = { activePdfFile = null })
    }
    activeApkFile?.let { f ->
        ApkInspectorDialog(file = f, onDismiss = { activeApkFile = null })
    }
}

@Composable
private fun FileManagerHomeContent(
    state: FileManagerUiState,
    showVaultCard: Boolean,
    onOpenVolume: (com.example.core.storage.StorageVolumeInfo) -> Unit,
    onMountSaf: () -> Unit,
    onOpenLocation: (String) -> Unit,
    onOpenBookmark: (com.example.core.database.BookmarkEntity) -> Unit,
    onOpenVault: () -> Unit,
    onOpenStorageAnalyzer: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().testTag("file_manager_home")
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Storage Volumes", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = onOpenStorageAnalyzer) { Text("Analyzer") }
                    TextButton(onClick = onMountSaf) { Text("+ SAF Folder") }
                }
            }
        }

        items(state.volumes, key = { it.id }) { vol ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpenVolume(vol) }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (vol.isPrimary) Icons.Default.PhoneAndroid else Icons.Default.SdStorage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vol.label, style = MaterialTheme.typography.titleSmall)
                            if (vol.totalBytes > 0) {
                                Text(
                                    "${FormatUtils.formatFileSize(vol.freeBytes)} free of ${FormatUtils.formatFileSize(vol.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text("Mounted Storage Access Framework folder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (vol.totalBytes > 0) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { vol.usedRatio },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }
        }

        item {
            Text("Categories & Quick Locations", style = MaterialTheme.typography.titleMedium)
        }

        item {
            val quickItems = listOf(
                Triple("RECENT", "Recent", Icons.Default.History),
                Triple("DOWNLOADS", "Downloads", Icons.Default.Download),
                Triple("DOCUMENTS", "Documents", Icons.Default.Description),
                Triple("IMAGES", "Images", Icons.Default.Image),
                Triple("VIDEOS", "Videos", Icons.Default.VideoFile),
                Triple("AUDIO", "Audio", Icons.Default.AudioFile),
                Triple("ARCHIVES", "Archives", Icons.Default.Archive),
                Triple("APK", "APK", Icons.Default.Android),
                Triple("DCIM", "DCIM", Icons.Default.Folder),
                Triple("PICTURES", "Pictures", Icons.Default.Image),
                Triple("MOVIES", "Movies", Icons.Default.VideoFile),
                Triple("MUSIC", "Music", Icons.Default.MusicNote),
                Triple("ANDROID", "Android", Icons.Default.Folder),
                Triple("RINGTONES", "Ringtones", Icons.Default.MusicNote),
                Triple("NOTIFICATIONS", "Notifications", Icons.Default.MusicNote),
                Triple("ALARMS", "Alarms", Icons.Default.MusicNote)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quickItems.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (key, title, icon) ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { onOpenLocation(key) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showVaultCard) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(onClick = onOpenVault)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("RM VAULT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Encrypted private files & folders", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (state.bookmarks.isNotEmpty()) {
            item { Text("Bookmarks", style = MaterialTheme.typography.titleMedium) }
            items(state.bookmarks, key = { it.id }) { bm ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { onOpenBookmark(bm) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(bm.name, style = MaterialTheme.typography.titleSmall)
                            Text(bm.path, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    node: FileNode,
    showDetails: Boolean,
    showExtensions: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val displayName = if (showExtensions || node.isDirectory) node.name else node.name.substringBeforeLast('.')
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileNodeThumbnail(node = node, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = if (node.isDirectory) {
                "${node.childCount} items • ${FormatUtils.formatShortDate(node.lastModifiedMs)}"
            } else {
                "${FormatUtils.formatFileSize(node.sizeBytes)} • ${FormatUtils.formatShortDate(node.lastModifiedMs)}"
            }
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (showDetails) {
                Text(
                    "${if (node.isReadable) "R" else "-"}${if (node.isWritable) "W" else "-"} • ${node.mimeType}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onMoreClick) {
            Icon(Icons.Default.MoreVert, contentDescription = "File options")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    node: FileNode,
    showExtensions: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val displayName = if (showExtensions || node.isDirectory) node.name else node.name.substringBeforeLast('.')
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp)
    ) {
        FileNodeThumbnail(node = node, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(6.dp))
        Text(displayName, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FileNodeThumbnail(node: FileNode, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (node.category == FileCategory.IMAGE || node.category == FileCategory.VIDEO) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(node.uri ?: File(node.path))
                .size(160)
                .build(),
            contentDescription = node.name,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(8.dp))
        )
    } else {
        val (icon, tint) = when (node.category) {
            FileCategory.FOLDER -> Icons.Default.Folder to MaterialTheme.colorScheme.primary
            FileCategory.ARCHIVE -> Icons.Default.Archive to Color(0xFFF59E0B)
            FileCategory.APK -> Icons.Default.Android to Color(0xFF10B981)
            FileCategory.AUDIO -> Icons.Default.AudioFile to Color(0xFFEC4899)
            FileCategory.DOCUMENT -> Icons.Default.PictureAsPdf to Color(0xFFEF4444)
            FileCategory.CODE -> Icons.Default.Code to Color(0xFF6366F1)
            FileCategory.TEXT -> Icons.Default.Description to MaterialTheme.colorScheme.onSurfaceVariant
            else -> Icons.Default.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint)
        }
    }
}

@Composable
private fun ContextRow(label: String, destructive: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun openExternally(context: Context, node: FileNode) {
    runCatching {
        val uri = node.uri?.takeIf { node.isSafDocument || it.scheme == "content" }
            ?: FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(node.path))
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, node.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open ${node.name}"))
    }.onFailure {
        Toast.makeText(context, "No compatible app found to open ${node.name}", Toast.LENGTH_SHORT).show()
    }
}

private fun shareFile(context: Context, node: FileNode) {
    runCatching {
        val uri = node.uri?.takeIf { node.isSafDocument || it.scheme == "content" }
            ?: FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(node.path))
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = node.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${node.name}"))
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}
