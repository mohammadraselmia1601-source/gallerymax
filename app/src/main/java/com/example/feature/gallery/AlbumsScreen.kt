package com.example.feature.gallery

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoAlbum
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.security.BiometricAuthHelper
import com.example.core.security.BiometricAvailability
import com.example.core.storage.FormatUtils
import com.example.core.storage.MediaAlbum

@Composable
fun AlbumsScreen(
    viewModel: GalleryViewModel,
    onAlbumOpened: (MediaAlbum) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameAlbumTarget by remember { mutableStateOf<MediaAlbum?>(null) }
    var menuAlbum by remember { mutableStateOf<MediaAlbum?>(null) }
    var coverTargetAlbum by remember { mutableStateOf<MediaAlbum?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val target = coverTargetAlbum
        if (uri != null && target != null) {
            viewModel.setAlbumCover(target, uri)
        }
        coverTargetAlbum = null
    }

    fun openAlbumWithLockCheck(album: MediaAlbum) {
        if (album.isLocked && album.bucketId in state.lockedBucketIds) {
            val activity = context as? FragmentActivity
            val avail = BiometricAuthHelper.checkAvailability(context, settings.deviceCredentialFallback)
            if (activity != null && avail !is BiometricAvailability.Unavailable) {
                BiometricAuthHelper.authenticate(
                    activity = activity,
                    title = "Unlock ${album.name}",
                    subtitle = "Authenticate to view locked album",
                    useBiometric = settings.biometricEnabled,
                    allowDeviceCredential = settings.deviceCredentialFallback,
                    onSuccess = {
                        viewModel.markBucketUnlocked(album.bucketId)
                        onAlbumOpened(album)
                    },
                    onError = { authError = it }
                )
            } else {
                authError = (avail as? BiometricAvailability.Unavailable)?.reason
                    ?: "Biometric authentication unavailable."
            }
        } else {
            onAlbumOpened(album)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("create_album_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create virtual album")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${state.albums.size} albums",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.toggleShowHiddenAlbums() }) {
                        Icon(
                            imageVector = if (state.showHiddenAlbums) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Toggle hidden albums",
                            tint = if (state.showHiddenAlbums) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.toggleAlbumSort() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort albums",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.toggleAlbumViewMode() }) {
                        Icon(
                            imageVector = if (settings.albumViewGrid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = "Switch album layout",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            if (state.albums.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.PhotoAlbum,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("No albums available", style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else if (settings.albumViewGrid) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.albums, key = { it.bucketId }) { album ->
                        AlbumGridCard(
                            album = album,
                            isCurrentlyLocked = album.isLocked && album.bucketId in state.lockedBucketIds,
                            onClick = { openAlbumWithLockCheck(album) },
                            onLongClick = { menuAlbum = album }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.albums, key = { it.bucketId }) { album ->
                        AlbumListRow(
                            album = album,
                            isCurrentlyLocked = album.isLocked && album.bucketId in state.lockedBucketIds,
                            onClick = { openAlbumWithLockCheck(album) },
                            onMoreClick = { menuAlbum = album }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Virtual Album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Virtual albums organize photos without moving files on disk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Album name") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createCustomAlbum(name)
                        showCreateDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    menuAlbum?.let { album ->
        AlertDialog(
            onDismissRequest = { menuAlbum = null },
            title = { Text(album.name) },
            text = {
                Column {
                    AlbumActionRow(
                        label = if (album.isFavorite) "Remove from Favorites" else "Favorite Album",
                        onClick = {
                            viewModel.toggleAlbumFavorite(album)
                            menuAlbum = null
                        }
                    )
                    AlbumActionRow(
                        label = if (album.isHidden) "Unhide Album" else "Hide Album",
                        onClick = {
                            viewModel.toggleAlbumHidden(album)
                            menuAlbum = null
                        }
                    )
                    if (album.bucketId != "__favorites__") {
                        AlbumActionRow(
                            label = if (album.isLocked) "Remove Album Lock" else "Lock Album (Biometric)",
                            onClick = {
                                viewModel.toggleAlbumLocked(album)
                                menuAlbum = null
                            }
                        )
                        AlbumActionRow(
                            label = "Change Album Cover",
                            onClick = {
                                coverTargetAlbum = album
                                menuAlbum = null
                                coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                    }
                    if (album.customAlbumId != null) {
                        AlbumActionRow(
                            label = "Rename Virtual Album",
                            onClick = {
                                renameAlbumTarget = album
                                menuAlbum = null
                            }
                        )
                        AlbumActionRow(
                            label = "Delete Virtual Album",
                            isDestructive = true,
                            onClick = {
                                viewModel.deleteCustomAlbum(album.customAlbumId)
                                menuAlbum = null
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuAlbum = null }) { Text("Close") }
            }
        )
    }

    renameAlbumTarget?.let { target ->
        var updated by remember { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameAlbumTarget = null },
            title = { Text("Rename Album") },
            text = {
                OutlinedTextField(
                    value = updated,
                    onValueChange = { updated = it },
                    label = { Text("Album name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        target.customAlbumId?.let { viewModel.renameCustomAlbum(it, updated) }
                        renameAlbumTarget = null
                    },
                    enabled = updated.isNotBlank()
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameAlbumTarget = null }) { Text("Cancel") }
            }
        )
    }

    authError?.let { err ->
        AlertDialog(
            onDismissRequest = { authError = null },
            title = { Text("Authentication Required") },
            text = { Text(err) },
            confirmButton = { TextButton(onClick = { authError = null }) { Text("OK") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumGridCard(
    album: MediaAlbum,
    isCurrentlyLocked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.05f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrentlyLocked) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Locked", style = MaterialTheme.typography.labelMedium)
                }
            } else if (album.coverUri != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(album.coverUri)
                        .size(400)
                        .crossfade(true)
                        .build(),
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Default.PhotoAlbum,
                    contentDescription = album.name,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
            }

            if (album.isFavorite) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = "Favorite album",
                    tint = Color(0xFFFB7185),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(18.dp)
                )
            }

            if (album.isCustom) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Virtual",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${album.mediaCount} items • ${FormatUtils.formatFileSize(album.totalSizeBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun AlbumListRow(
    album: MediaAlbum,
    isCurrentlyLocked: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrentlyLocked) {
                Icon(Icons.Default.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.primary)
            } else if (album.coverUri != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(album.coverUri).size(160).build(),
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.PhotoAlbum, contentDescription = null)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (album.isCustom) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "• Virtual",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = "${album.mediaCount} items • ${FormatUtils.formatFileSize(album.totalSizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onMoreClick) {
            Icon(Icons.Default.MoreVert, contentDescription = "Album options")
        }
    }
}

@Composable
private fun AlbumActionRow(
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
