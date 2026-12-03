package com.example.feature.media

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.storage.FormatUtils
import com.example.core.storage.MediaExifInfo
import com.example.core.storage.MediaItem
import com.example.core.storage.MediaStoreRepository
import com.example.core.storage.MediaType
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    items: List<MediaItem>,
    initialIndex: Int,
    favoriteIds: Set<Long>,
    mediaRepo: MediaStoreRepository,
    onClose: () -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onDelete: (MediaItem) -> Unit,
    onOpenEditor: (MediaItem) -> Unit,
    onOpenVideoPlayer: (MediaItem) -> Unit,
    onLockToVault: (MediaItem) -> Unit,
    onMoveOrCopy: (MediaItem, String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeItems = items.ifEmpty { return }
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, safeItems.lastIndex),
        pageCount = { safeItems.size }
    )
    val currentItem = safeItems[pagerState.currentPage.coerceIn(0, safeItems.lastIndex)]

    var showControls by remember { mutableStateOf(true) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveCopyDialog by remember { mutableStateOf<Boolean?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var exifInfo by remember { mutableStateOf(MediaExifInfo()) }
    var rotationDeg by remember(currentItem.id) { mutableFloatStateOf(0f) }
    var flipX by remember(currentItem.id) { mutableStateOf(false) }

    BackHandler { onClose() }

    LaunchedEffect(currentItem.id, showDetailsSheet) {
        if (showDetailsSheet) {
            exifInfo = mediaRepo.readExif(currentItem)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = safeItems[page]
            var scale by remember(item.id) { mutableFloatStateOf(1f) }
            var offsetX by remember(item.id) { mutableFloatStateOf(0f) }
            var offsetY by remember(item.id) { mutableFloatStateOf(0f) }
            var dismissOffsetY by remember(item.id) { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, dismissOffsetY.roundToInt()) }
                    .pointerInput(item.id) {
                        detectTapGestures(
                            onTap = { showControls = !showControls },
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(item.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (item.type == MediaType.IMAGE) {
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                if (newScale == 1f && zoom == 1f && pan.y > 14f && kotlin.math.abs(pan.x) < 20f) {
                                    dismissOffsetY += pan.y
                                    if (dismissOffsetY > 220f) {
                                        onClose()
                                    }
                                } else {
                                    dismissOffsetY = 0f
                                    scale = newScale
                                    if (scale > 1f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.uri)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (item.id == currentItem.id) {
                                scaleX = scale * (if (flipX) -1f else 1f)
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                                rotationZ = rotationDeg
                            }
                        }
                )

                if (item.type == MediaType.VIDEO) {
                    IconButton(
                        onClick = { onOpenVideoPlayer(item) },
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleFilled,
                            contentDescription = "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(64.dp)
                        )
                    }
                }
            }
        }

        // Top Bar
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close viewer", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentItem.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = FormatUtils.formatDateTime(currentItem.effectiveDateMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
                IconButton(onClick = { showDetailsSheet = true }) {
                    Icon(Icons.Default.Info, contentDescription = "Details", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More actions", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Move to Folder") },
                            onClick = {
                                showMoreMenu = false
                                showMoveCopyDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy to Folder") },
                            onClick = {
                                showMoreMenu = false
                                showMoveCopyDialog = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = {
                                showMoreMenu = false
                                showRenameDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Lock in RM VAULT") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onLockToVault(currentItem)
                                onClose()
                            }
                        )
                        if (currentItem.type == MediaType.IMAGE) {
                            DropdownMenuItem(
                                text = { Text("Set as Wallpaper") },
                                leadingIcon = { Icon(Icons.Default.Wallpaper, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        val ok = setAsWallpaper(context, currentItem.uri)
                                        Toast.makeText(
                                            context,
                                            if (ok) "Wallpaper updated" else "Unable to set wallpaper",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Open With Another App") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(currentItem.uri, currentItem.mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Open with"))
                            }
                        )
                    }
                }
            }
        }

        // Bottom Toolbar
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isFav = currentItem.id in favoriteIds
                ViewerBarAction(
                    icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    label = "Favorite",
                    tint = if (isFav) Color(0xFFFB7185) else Color.White,
                    onClick = { onToggleFavorite(currentItem) }
                )
                if (currentItem.type == MediaType.IMAGE) {
                    ViewerBarAction(
                        icon = Icons.Default.RotateRight,
                        label = "Rotate",
                        onClick = { rotationDeg = (rotationDeg + 90f) % 360f }
                    )
                    ViewerBarAction(
                        icon = Icons.Default.Flip,
                        label = "Flip",
                        onClick = { flipX = !flipX }
                    )
                    ViewerBarAction(
                        icon = Icons.Default.Edit,
                        label = "Edit",
                        onClick = { onOpenEditor(currentItem) }
                    )
                }
                ViewerBarAction(
                    icon = Icons.Default.Share,
                    label = "Share",
                    onClick = { showShareDialog = true }
                )
                ViewerBarAction(
                    icon = Icons.Default.Delete,
                    label = "Delete",
                    tint = Color(0xFFFCA5A5),
                    onClick = { showDeleteConfirm = true }
                )
            }
        }
    }

    if (showDetailsSheet) {
        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Media Information", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                DetailRow("Filename", currentItem.name)
                DetailRow("Size", FormatUtils.formatFileSize(currentItem.sizeBytes))
                if (currentItem.width > 0 && currentItem.height > 0) {
                    DetailRow("Resolution", "${currentItem.width} × ${currentItem.height}")
                }
                DetailRow("MIME Type", currentItem.mimeType)
                if (currentItem.durationMs > 0) {
                    DetailRow("Duration", FormatUtils.formatDuration(currentItem.durationMs))
                }
                DetailRow("Captured", exifInfo.dateOriginal ?: FormatUtils.formatDateTime(currentItem.dateTakenMs))
                DetailRow("Modified", FormatUtils.formatDateTime(currentItem.dateModifiedSec * 1000L))
                if (currentItem.path.isNotBlank()) {
                    DetailRow("Path", currentItem.path, mono = true)
                }

                if (currentItem.type == MediaType.IMAGE) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Text("EXIF & Camera", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    DetailRow("Camera", listOfNotNull(exifInfo.cameraMake, exifInfo.cameraModel).joinToString(" ").ifBlank { "Unavailable" })
                    exifInfo.aperture?.let { DetailRow("Aperture", it) }
                    exifInfo.shutterSpeed?.let { DetailRow("Shutter", it) }
                    exifInfo.iso?.let { DetailRow("ISO", it) }
                    exifInfo.focalLength?.let { DetailRow("Focal Length", it) }
                    if (exifInfo.latitude != null && exifInfo.longitude != null) {
                        DetailRow("GPS Location", String.format("%.5f, %.5f", exifInfo.latitude, exifInfo.longitude), mono = true)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showShareDialog) {
        var stripMetadata by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share Media") },
            text = {
                Column {
                    if (currentItem.type == MediaType.IMAGE) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { stripMetadata = !stripMetadata }
                        ) {
                            Checkbox(checked = stripMetadata, onCheckedChange = { stripMetadata = it })
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Strip private EXIF & GPS location metadata before sharing",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        Text("Share '${currentItem.name}' using Android Share Sheet?")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showShareDialog = false
                    scope.launch {
                        val shareUri = if (stripMetadata && currentItem.type == MediaType.IMAGE) {
                            createStrippedShareCopy(context, currentItem.uri, currentItem.name) ?: currentItem.uri
                        } else {
                            currentItem.uri
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = currentItem.mimeType
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share ${currentItem.name}"))
                    }
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = { showShareDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(currentItem.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Media") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New filename") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRenameDialog = false
                        scope.launch {
                            val res = mediaRepo.renameMedia(currentItem, newName.trim())
                            Toast.makeText(
                                context,
                                res.fold(onSuccess = { "Renamed" }, onFailure = { it.message ?: "Rename failed" }),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    showMoveCopyDialog?.let { isMove ->
        var targetFolder by remember { mutableStateOf("RM Gallery") }
        AlertDialog(
            onDismissRequest = { showMoveCopyDialog = null },
            title = { Text(if (isMove) "Move to Folder" else "Copy to Folder") },
            text = {
                OutlinedTextField(
                    value = targetFolder,
                    onValueChange = { targetFolder = it },
                    label = { Text("Album folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    showMoveCopyDialog = null
                    onMoveOrCopy(currentItem, targetFolder.trim().ifEmpty { "RM Gallery" }, isMove)
                }) { Text(if (isMove) "Move" else "Copy") }
            },
            dismissButton = {
                TextButton(onClick = { showMoveCopyDialog = null }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete '${currentItem.name}'?") },
            text = { Text("This permanently deletes this media file from storage.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete(currentItem)
                    onClose()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ViewerBarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) JetBrainsMonoFamily else FontFamily.Default,
            modifier = Modifier.weight(1f)
        )
    }
}

private suspend fun setAsWallpaper(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            WallpaperManager.getInstance(context).setStream(stream)
        }
        true
    }.getOrDefault(false)
}

private suspend fun createStrippedShareCopy(context: Context, uri: Uri, originalName: String): Uri? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return@withContext null
            val outDir = File(context.cacheDir, "share_clean").apply { mkdirs() }
            val cleanFile = File(outDir, "clean_${System.currentTimeMillis()}_${originalName.substringBeforeLast('.')}.jpg")
            FileOutputStream(cleanFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, fos)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cleanFile)
        }.getOrNull()
    }
