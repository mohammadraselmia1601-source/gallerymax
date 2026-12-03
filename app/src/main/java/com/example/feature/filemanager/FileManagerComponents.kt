package com.example.feature.filemanager

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.storage.ApkInspector
import com.example.core.storage.FileNode
import com.example.core.storage.FormatUtils
import com.example.feature.archive.ArchiveCompressionLevel
import com.example.feature.archive.ArchiveCreateOptions
import com.example.feature.archive.ArchiveEntryInfo
import com.example.feature.archive.ArchiveInspection
import com.example.feature.archive.ArchiveOutputFormat
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ArchiveBrowserScreen(
    inspection: ArchiveInspection,
    currentPassword: String?,
    onClose: () -> Unit,
    onExtractHere: (Set<String>?, String?) -> Unit,
    onExtractToNewFolder: (Set<String>?, String?) -> Unit,
    onExtractToCustomPath: (String, Set<String>?, String?) -> Unit,
    onUnlockWithPassword: (String) -> Unit,
    onPreviewEntry: suspend (ArchiveEntryInfo, String?) -> Result<ByteArray>
) {
    val scope = rememberCoroutineScope()
    var currentSubPath by remember { mutableStateOf("") }
    var selectedEntries by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showDestPathDialog by remember { mutableStateOf(false) }
    var previewTitle by remember { mutableStateOf<String?>(null) }
    var previewText by remember { mutableStateOf<String?>(null) }
    var enteredPassword by remember { mutableStateOf(currentPassword ?: "") }

    BackHandler {
        if (currentSubPath.isNotEmpty()) {
            currentSubPath = currentSubPath.substringBeforeLast('/', "")
        } else {
            onClose()
        }
    }

    val visibleEntries = remember(inspection.entries, currentSubPath) {
        val prefix = if (currentSubPath.isEmpty()) "" else "$currentSubPath/"
        val childrenMap = LinkedHashMap<String, ArchiveEntryInfo>()
        for (entry in inspection.entries) {
            if (!entry.path.startsWith(prefix)) continue
            val remainder = entry.path.removePrefix(prefix)
            if (remainder.isEmpty()) continue
            val topSegment = remainder.substringBefore('/')
            val fullChildPath = if (prefix.isEmpty()) topSegment else "$prefix$topSegment"
            val isFolder = remainder.contains('/') || entry.isDirectory
            if (!childrenMap.containsKey(fullChildPath)) {
                childrenMap[fullChildPath] = ArchiveEntryInfo(
                    path = fullChildPath,
                    name = topSegment,
                    isDirectory = isFolder,
                    uncompressedSize = if (isFolder) 0L else entry.uncompressedSize,
                    compressedSize = if (isFolder) 0L else entry.compressedSize,
                    lastModifiedMs = entry.lastModifiedMs,
                    isEncrypted = entry.isEncrypted
                )
            }
        }
        childrenMap.values.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                if (currentSubPath.isNotEmpty()) currentSubPath = currentSubPath.substringBeforeLast('/', "")
                else onClose()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = inspection.archiveFile.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (currentSubPath.isEmpty()) "/ (${inspection.formatName})" else "/$currentSubPath",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (inspection.isEncrypted) {
                IconButton(onClick = { showPasswordDialog = true }) {
                    Icon(Icons.Default.Lock, contentDescription = "Enter archive password", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Archive stats header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${inspection.totalFiles} files • ${inspection.totalFolders} folders",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        "Ratio ${inspection.compressionRatioPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Compressed: ${FormatUtils.formatFileSize(inspection.compressedSize)}  •  Uncompressed: ${FormatUtils.formatFileSize(inspection.estimatedUncompressedSize)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Action row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sel = selectedEntries.ifEmpty { null }
            Button(onClick = { onExtractHere(sel, enteredPassword.ifBlank { null }) }) {
                Text(if (sel == null) "Extract Here" else "Extract Selected (${sel.size})")
            }
            OutlinedButton(onClick = { onExtractToNewFolder(sel, enteredPassword.ifBlank { null }) }) {
                Text("Extract to New Folder")
            }
            OutlinedButton(onClick = { showDestPathDialog = true }) {
                Text("Choose Folder…")
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(visibleEntries, key = { it.path }) { entry ->
                val isSelected = entry.path in selectedEntries
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (entry.isDirectory) {
                                currentSubPath = entry.path
                            } else {
                                scope.launch {
                                    val res = onPreviewEntry(entry, enteredPassword.ifBlank { null })
                                    res.fold(
                                        onSuccess = { bytes ->
                                            previewTitle = entry.name
                                            previewText = bytes.toString(Charsets.UTF_8).take(12_000)
                                        },
                                        onFailure = { err ->
                                            if (err.message?.contains("password", true) == true) {
                                                showPasswordDialog = true
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = {
                            selectedEntries = if (isSelected) selectedEntries - entry.path else selectedEntries + entry.path
                        }
                    )
                    Icon(
                        imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                        contentDescription = null,
                        tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!entry.isDirectory) {
                            Text(
                                "${FormatUtils.formatFileSize(entry.uncompressedSize)}${if (entry.isEncrypted) " • Encrypted" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    if (showPasswordDialog) {
        var pw by remember { mutableStateOf(enteredPassword) }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("Archive Password") },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    enteredPassword = pw
                    showPasswordDialog = false
                    onUnlockWithPassword(pw)
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { showPasswordDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDestPathDialog) {
        var dest by remember { mutableStateOf(inspection.archiveFile.parentFile?.absolutePath ?: "") }
        AlertDialog(
            onDismissRequest = { showDestPathDialog = false },
            title = { Text("Extract to Folder") },
            text = {
                OutlinedTextField(
                    value = dest,
                    onValueChange = { dest = it },
                    label = { Text("Destination path") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    showDestPathDialog = false
                    onExtractToCustomPath(dest.trim(), selectedEntries.ifEmpty { null }, enteredPassword.ifBlank { null })
                }) { Text("Extract") }
            },
            dismissButton = { TextButton(onClick = { showDestPathDialog = false }) { Text("Cancel") } }
        )
    }

    previewText?.let { content ->
        AlertDialog(
            onDismissRequest = { previewText = null },
            title = { Text(previewTitle ?: "Preview") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(content, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { previewText = null }) { Text("Close") } }
        )
    }
}

@Composable
fun CreateArchiveDialog(
    sources: List<FileNode>,
    defaultFormat: String,
    onDismiss: () -> Unit,
    onCreate: (ArchiveCreateOptions) -> Unit
) {
    val initialFormat = ArchiveOutputFormat.entries.firstOrNull { it.label == defaultFormat } ?: ArchiveOutputFormat.ZIP
    var format by remember { mutableStateOf(initialFormat) }
    var level by remember { mutableStateOf(ArchiveCompressionLevel.NORMAL) }
    var outputName by remember {
        mutableStateOf(
            if (sources.size == 1) sources.first().name.substringBeforeLast('.')
            else "Archive_${System.currentTimeMillis() / 1000}"
        )
    }
    var password by remember { mutableStateOf("") }
    var useAes by remember { mutableStateOf(true) }
    var splitMbText by remember { mutableStateOf("") }
    var preserveStructure by remember { mutableStateOf(true) }
    var includeHidden by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Archive (${sources.size} selected)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Archive name") },
                    singleLine = true
                )

                Text("Format", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArchiveOutputFormat.entries.forEach { fmt ->
                        val active = fmt == format
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { format = fmt }
                        ) {
                            Text(
                                fmt.label,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Text("Compression Level", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArchiveCompressionLevel.entries.forEach { lvl ->
                        val active = lvl == level
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { level = lvl }
                        ) {
                            Text(
                                lvl.label,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (format == ArchiveOutputFormat.ZIP) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (password.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { useAes = !useAes }
                        ) {
                            Checkbox(checked = useAes, onCheckedChange = { useAes = it })
                            Text("AES-256 encryption", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    OutlinedTextField(
                        value = splitMbText,
                        onValueChange = { splitMbText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Split volume size MB (optional)") },
                        singleLine = true
                    )
                } else {
                    Text(
                        "Password encryption and volume splitting are available for ZIP format.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { preserveStructure = !preserveStructure }
                ) {
                    Checkbox(checked = preserveStructure, onCheckedChange = { preserveStructure = it })
                    Text("Preserve directory structure", style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { includeHidden = !includeHidden }
                ) {
                    Checkbox(checked = includeHidden, onCheckedChange = { includeHidden = it })
                    Text("Include hidden files", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        ArchiveCreateOptions(
                            format = format,
                            compressionLevel = level,
                            outputName = outputName,
                            password = if (format == ArchiveOutputFormat.ZIP) password else "",
                            useAes256 = useAes,
                            splitVolumeSizeMb = if (format == ArchiveOutputFormat.ZIP) splitMbText.toIntOrNull() ?: 0 else 0,
                            preserveStructure = preserveStructure,
                            includeHiddenFiles = includeHidden
                        )
                    )
                },
                enabled = outputName.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun TextViewerEditorScreen(
    file: File,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf("") }
    var isEditing by remember { mutableStateOf(false) }
    var isTooLarge by remember { mutableStateOf(false) }

    BackHandler { onClose() }

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            if (file.length() > 512 * 1024L) {
                isTooLarge = true
                content = file.bufferedReader().use { r ->
                    val buf = CharArray(32_768)
                    val read = r.read(buf)
                    if (read > 0) String(buf, 0, read) else ""
                }
            } else {
                content = file.readText()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close")
            }
            Text(file.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!isTooLarge && file.canWrite()) {
                if (isEditing) {
                    IconButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            file.writeText(content)
                            withContext(Dispatchers.Main) {
                                isEditing = false
                                Toast.makeText(context, "Saved ${file.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) {
                        Icon(Icons.Default.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    IconButton(onClick = { isEditing = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit text")
                    }
                }
            }
        }
        if (isTooLarge) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Showing first 32 KB of large file (read-only preview).",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }
        if (isEditing) {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text(
                    text = content,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
fun PdfViewerScreen(
    file: File,
    onClose: () -> Unit
) {
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    BackHandler { onClose() }

    DisposableEffect(file.absolutePath, pageIndex) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        runCatching {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd!!)
            pageCount = renderer!!.pageCount
            if (pageCount > 0) {
                val safeIdx = pageIndex.coerceIn(0, pageCount - 1)
                renderer!!.openPage(safeIdx).use { page ->
                    val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageBitmap = bmp
                }
            }
        }.onFailure { errorMsg = it.message }

        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close PDF")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pageCount > 0) {
                    Text("Page ${pageIndex + 1} of $pageCount", style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) {
                Icon(Icons.Default.NavigateBefore, contentDescription = "Previous page")
            }
            IconButton(onClick = { if (pageIndex < pageCount - 1) pageIndex++ }, enabled = pageIndex < pageCount - 1) {
                Icon(Icons.Default.NavigateNext, contentDescription = "Next page")
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val bmp = pageBitmap
            if (errorMsg != null) {
                Text("Unable to render PDF: $errorMsg")
            } else if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF page",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp)
                )
            }
        }
    }
}

@Composable
fun ApkInspectorDialog(
    file: File,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val info = remember(file.absolutePath) { ApkInspector.inspect(context, file) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Android, contentDescription = null, tint = Color(0xFF10B981)) },
        title = { Text(info?.appName ?: file.name) },
        text = {
            if (info == null) {
                Text("Unable to parse APK package metadata.")
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Package: ${info.packageName}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                    Text("Version: ${info.versionName} (${info.versionCode})")
                    Text("Size: ${FormatUtils.formatFileSize(info.fileSizeBytes)}")
                    info.minSdk?.let { Text("Min SDK: $it • Target SDK: ${info.targetSdk ?: "-"}") }
                    Spacer(Modifier.height(4.dp))
                    Text("Permissions (${info.permissions.size}):", fontWeight = FontWeight.SemiBold)
                    if (info.permissions.isEmpty()) {
                        Text("None requested", style = MaterialTheme.typography.bodySmall)
                    } else {
                        info.permissions.take(12).forEach { perm ->
                            Text("• ${perm.substringAfterLast('.')}", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                        }
                        if (info.permissions.size > 12) {
                            Text("…and ${info.permissions.size - 12} more", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (ApkInspector.canRequestPackageInstalls(context)) {
                    ApkInspector.launchSystemApkInstaller(context, file)
                } else {
                    ApkInspector.openUnknownAppSourcesSettings(context)
                }
                onDismiss()
            }) {
                Text(if (ApkInspector.canRequestPackageInstalls(context)) "Install APK" else "Allow Unknown Apps")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
