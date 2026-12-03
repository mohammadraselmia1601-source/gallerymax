package com.example.feature.analyzer

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.storage.FileCategory
import com.example.core.storage.FileSystemRepository
import com.example.core.storage.FormatUtils
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AnalyzerTab(val label: String) {
    OVERVIEW("Overview"),
    LARGE("Large Files"),
    DUPLICATES("Duplicates"),
    EMPTY("Empty Folders")
}

@Composable
fun StorageAnalyzerScreen(
    analyzerRepo: StorageAnalyzerRepository,
    fsRepo: FileSystemRepository,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanPath by remember { mutableStateOf(Environment.getExternalStorageDirectory().absolutePath) }
    var report by remember { mutableStateOf<StorageAnalysisReport?>(null) }
    var isScanning by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(AnalyzerTab.OVERVIEW) }
    var selectedDuplicatePaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteDupConfirm by remember { mutableStateOf(false) }
    var showDirDialog by remember { mutableStateOf(false) }

    BackHandler { onClose() }

    fun runScan() {
        isScanning = true
        selectedDuplicatePaths = emptySet()
        scope.launch {
            report = analyzerRepo.analyzeDirectory(File(scanPath), includeDuplicates = true)
            isScanning = false
        }
    }

    LaunchedEffect(Unit) { runScan() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Storage Analyzer", style = MaterialTheme.typography.titleMedium)
                Text(scanPath, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { showDirDialog = true }) { Text("Folder") }
            IconButton(onClick = { runScan() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Rescan")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnalyzerTab.entries.forEach { tab ->
                val active = activeTab == tab
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { activeTab = tab }
                ) {
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (isScanning || report == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Scanning files & computing SHA-256 duplicates…")
                }
            }
        } else {
            val r = report!!
            when (activeTab) {
                AnalyzerTab.OVERVIEW -> {
                    val segments = listOf(
                        Triple("Images", r.imagesBytes, Color(0xFF38BDF8)),
                        Triple("Videos", r.videosBytes, Color(0xFFF59E0B)),
                        Triple("Audio", r.audioBytes, Color(0xFFEC4899)),
                        Triple("Documents", r.documentsBytes, Color(0xFF10B981)),
                        Triple("Archives", r.archivesBytes, Color(0xFF8B5CF6)),
                        Triple("APK", r.apkBytes, Color(0xFFEF4444)),
                        Triple("Other", r.otherBytes, Color(0xFF64748B))
                    )
                    val totalMeasured = segments.sumOf { it.second }.coerceAtLeast(1L)

                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                        item {
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Storage Overview", style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "${FormatUtils.formatFileSize(r.usedStorageBytes)} used of ${FormatUtils.formatFileSize(r.totalStorageBytes)} (${FormatUtils.formatFileSize(r.freeStorageBytes)} free)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    // Graphical stacked bar
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(16.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    ) {
                                        segments.forEach { (_, bytes, color) ->
                                            val weight = (bytes.toFloat() / totalMeasured.toFloat()).coerceAtLeast(0f)
                                            if (weight > 0.01f) {
                                                Box(modifier = Modifier.weight(weight).fillMaxHeight().background(color))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        items(segments) { (label, bytes, color) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(color))
                                Spacer(Modifier.width(12.dp))
                                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(FormatUtils.formatFileSize(bytes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                        }

                        item {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            Text(
                                "Summary: ${r.largeFiles.size} large files • ${r.duplicateGroups.size} duplicate groups • ${r.emptyFolders.size} empty folders",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                AnalyzerTab.LARGE -> {
                    LazyColumn(contentPadding = PaddingValues(12.dp), modifier = Modifier.weight(1f)) {
                        items(r.largeFiles, key = { it.path }) { node ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(node.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(node.path, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(FormatUtils.formatFileSize(node.sizeBytes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                AnalyzerTab.DUPLICATES -> {
                    Column(modifier = Modifier.weight(1f)) {
                        if (selectedDuplicatePaths.isNotEmpty()) {
                            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${selectedDuplicatePaths.size} duplicate copies selected")
                                    Button(onClick = { showDeleteDupConfirm = true }) { Text("Delete Selected") }
                                }
                            }
                        }
                        if (r.duplicateGroups.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No exact SHA-256 duplicates found")
                            }
                        } else {
                            LazyColumn(contentPadding = PaddingValues(12.dp), modifier = Modifier.weight(1f)) {
                                items(r.duplicateGroups, key = { it.sha256 }) { grp ->
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                "${grp.files.size} identical copies • ${FormatUtils.formatFileSize(grp.fileSizeBytes)} each",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                "SHA-256: ${grp.sha256.take(16)}…",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFamily,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            grp.files.forEachIndexed { idx, fileNode ->
                                                val checked = fileNode.path in selectedDuplicatePaths
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            selectedDuplicatePaths = if (checked) selectedDuplicatePaths - fileNode.path else selectedDuplicatePaths + fileNode.path
                                                        }
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Checkbox(
                                                        checked = checked,
                                                        onCheckedChange = {
                                                            selectedDuplicatePaths = if (checked) selectedDuplicatePaths - fileNode.path else selectedDuplicatePaths + fileNode.path
                                                        }
                                                    )
                                                    if (fileNode.category == FileCategory.IMAGE) {
                                                        AsyncImage(
                                                            model = ImageRequest.Builder(context).data(File(fileNode.path)).size(96).build(),
                                                            contentDescription = fileNode.name,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp))
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(fileNode.name + if (idx == 0) " (Original)" else "", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(fileNode.path, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                AnalyzerTab.EMPTY -> {
                    LazyColumn(contentPadding = PaddingValues(12.dp), modifier = Modifier.weight(1f)) {
                        items(r.emptyFolders, key = { it.absolutePath }) { dir ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(dir.absolutePath, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        dir.delete()
                                        withContext(Dispatchers.Main) { runScan() }
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete empty folder", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDupConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteDupConfirm = false },
            title = { Text("Delete ${selectedDuplicatePaths.size} duplicate file(s)?") },
            text = { Text("Selected duplicate copies will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDupConfirm = false
                    val targets = report?.duplicateGroups?.flatMap { it.files }?.filter { it.path in selectedDuplicatePaths }.orEmpty()
                    scope.launch {
                        fsRepo.deleteNodes(targets)
                        runScan()
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDupConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showDirDialog) {
        var pathInput by remember { mutableStateOf(scanPath) }
        AlertDialog(
            onDismissRequest = { showDirDialog = false },
            title = { Text("Scan Directory") },
            text = {
                OutlinedTextField(value = pathInput, onValueChange = { pathInput = it }, label = { Text("Directory path") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = { scanPath = pathInput.trim(); showDirDialog = false; runScan() }) { Text("Scan") }
            },
            dismissButton = { TextButton(onClick = { showDirDialog = false }) { Text("Cancel") } }
        )
    }
}
