package com.example.feature.vault

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.database.VaultEntryEntity
import com.example.core.security.BiometricAuthHelper
import com.example.core.security.BiometricAvailability
import com.example.core.storage.FormatUtils
import com.example.feature.media.VideoPlayerScreen
import java.io.File

@Composable
fun VaultScreen(
    viewModel: VaultViewModel,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var authError by remember { mutableStateOf<String?>(null) }
    var showImportMenu by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<VaultEntryEntity?>(null) }
    var renameTarget by remember { mutableStateOf<VaultEntryEntity?>(null) }
    var albumTarget by remember { mutableStateOf<VaultEntryEntity?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<VaultEntryEntity?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestoreBackupDialog by remember { mutableStateOf<Uri?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        viewModel.importUris(uris)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.importUris(uris)
    }

    val backupPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) showRestoreBackupDialog = uri
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.onVaultScreenLeft()
        }
    }

    fun requestBiometricAuth(reason: String, onVerified: () -> Unit) {
        val activity = context as? FragmentActivity
        val avail = BiometricAuthHelper.checkAvailability(context, settings.deviceCredentialFallback)
        if (activity == null) {
            authError = "Unable to access host activity for authentication."
            return
        }
        if (avail is BiometricAvailability.Unavailable) {
            authError = avail.reason
            return
        }
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = "RM VAULT",
            subtitle = reason,
            useBiometric = settings.biometricEnabled,
            allowDeviceCredential = settings.deviceCredentialFallback,
            onSuccess = onVerified,
            onError = { authError = it }
        )
    }

    if (onClose != null) {
        BackHandler(enabled = state.activePreviewFile == null) {
            onClose()
        }
    }

    if (!settings.vaultEnabled) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .then(if (onClose != null) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                .padding(24.dp)
        ) {
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Text(
                "RM VAULT is currently disabled in Settings > Security.",
                modifier = Modifier.align(Alignment.Center)
            )
        }
        return
    }

    if (!state.isUnlocked) {
        val availability = remember(settings.deviceCredentialFallback) {
            BiometricAuthHelper.checkAvailability(context, settings.deviceCredentialFallback)
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .then(if (onClose != null) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                .padding(24.dp)
        ) {
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().align(Alignment.Center)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "RM VAULT",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("RM VAULT", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Files are encrypted locally with AES-256-GCM and protected by the Android Keystore.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(18.dp))
                    if (availability is BiometricAvailability.Unavailable) {
                        Text(
                            availability.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Button(
                        onClick = {
                            requestBiometricAuth("Authenticate to unlock RM VAULT") {
                                viewModel.unlock()
                            }
                        },
                        enabled = availability !is BiometricAvailability.Unavailable,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unlock_vault_button")
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (availability) {
                                BiometricAvailability.DeviceCredentialOnly -> "Unlock with Device PIN / Password"
                                else -> "Unlock with Biometrics"
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { backupPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Restore Encrypted Backup")
                    }
                }
            }
        }
    } else {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            floatingActionButton = {
                Box {
                    FloatingActionButton(
                        onClick = { showImportMenu = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add to RM VAULT")
                    }
                    DropdownMenu(expanded = showImportMenu, onDismissRequest = { showImportMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Import Photos & Videos") },
                            onClick = {
                                showImportMenu = false
                                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Import Documents / Files") },
                            onClick = {
                                showImportMenu = false
                                filePicker.launch(arrayOf("*/*"))
                            }
                        )
                    }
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
                        .then(if (onClose != null) Modifier.statusBarsPadding() else Modifier)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onClose != null) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        Column {
                            Text("RM VAULT", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${state.entries.size} encrypted items",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row {
                        IconButton(onClick = { showBackupDialog = true }) {
                            Icon(Icons.Default.Backup, contentDescription = "Encrypted backup")
                        }
                        IconButton(onClick = { viewModel.lockNow() }) {
                            Icon(Icons.Default.Lock, contentDescription = "Lock vault", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                // Filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VaultFilter.entries.forEach { f ->
                        val active = state.activeFilter == f
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.setFilter(f) }
                        ) {
                            Text(
                                text = f.name.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (state.albums.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val allSelected = state.activeAlbumFilter == null
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (allSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { viewModel.setAlbumFilter(null) }
                        ) {
                            Text("All Albums", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        state.albums.forEach { alb ->
                            val sel = state.activeAlbumFilter == alb
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { viewModel.setAlbumFilter(alb) }
                            ) {
                                Text(alb, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                if (state.isBusy) {
                    Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }

                if (state.filteredEntries.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            Text("Vault is empty", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Lock photos, videos, or folders from Gallery, File Manager, or tap + to encrypt.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(state.filteredEntries, key = { it.id }) { entry ->
                            VaultEntryTile(
                                entry = entry,
                                viewModel = viewModel,
                                onClick = { viewModel.openEntry(entry) },
                                onLongClick = { actionTarget = entry }
                            )
                        }
                    }
                }
            }
        }
    }

    // Full-screen private media viewer
    state.activePreviewFile?.let { (entry, tempFile) ->
        if (entry.originalMimeType.startsWith("video/")) {
            VideoPlayerScreen(
                mediaItem = viewModel.toTempMediaItem(entry, tempFile),
                isFavorite = false,
                autoplay = true,
                onClose = { viewModel.closePreview() },
                onToggleFavorite = {},
                onDelete = {
                    requestBiometricAuth("Confirm permanent deletion") {
                        viewModel.deleteEntryPermanently(entry)
                    }
                }
            )
        } else {
            VaultPrivatePhotoViewer(
                entry = entry,
                decryptedFile = tempFile,
                onClose = { viewModel.closePreview() },
                onRestore = {
                    requestBiometricAuth("Authenticate to restore '${entry.originalName}'") {
                        viewModel.restoreEntry(entry)
                    }
                },
                onDelete = { deleteConfirmTarget = entry }
            )
        }
    }

    actionTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(entry.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(
                        "${FormatUtils.formatFileSize(entry.originalSize)} • Album: ${entry.vaultAlbum}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { actionTarget = null; viewModel.openEntry(entry) }) { Text("Open / View") }
                    TextButton(onClick = { actionTarget = null; renameTarget = entry }) { Text("Rename") }
                    TextButton(onClick = { actionTarget = null; albumTarget = entry }) { Text("Move to Vault Album") }
                    TextButton(onClick = {
                        actionTarget = null
                        requestBiometricAuth("Authenticate to restore file") {
                            viewModel.restoreEntry(entry)
                        }
                    }) { Text("Restore to Original Location") }
                    TextButton(onClick = { actionTarget = null; deleteConfirmTarget = entry }) {
                        Text("Permanently Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionTarget = null }) { Text("Close") } }
        )
    }

    renameTarget?.let { entry ->
        var name by remember { mutableStateOf(entry.originalName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Private Item") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = { viewModel.renameEntry(entry.id, name); renameTarget = null }, enabled = name.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    albumTarget?.let { entry ->
        var alb by remember { mutableStateOf(entry.vaultAlbum) }
        AlertDialog(
            onDismissRequest = { albumTarget = null },
            title = { Text("Move to Vault Album") },
            text = { OutlinedTextField(value = alb, onValueChange = { alb = it }, singleLine = true, label = { Text("Album name") }) },
            confirmButton = {
                Button(onClick = { viewModel.moveToAlbum(entry.id, alb); albumTarget = null }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { albumTarget = null }) { Text("Cancel") } }
        )
    }

    deleteConfirmTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("Permanently Delete?") },
            text = { Text("'${entry.originalName}' will be permanently erased from RM VAULT and cannot be recovered.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirmTarget = null
                    requestBiometricAuth("Confirm permanent deletion") {
                        viewModel.deleteEntryPermanently(entry)
                    }
                }) { Text("Delete Forever", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmTarget = null }) { Text("Cancel") } }
        )
    }

    if (showBackupDialog) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Encrypted Vault Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Creates an encrypted .rmvault archive in Downloads. Your Android Keystore key is never exported; file keys are re-wrapped with this passphrase.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { Text("Backup passphrase (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showBackupDialog = false
                    viewModel.exportEncryptedBackup(pw)
                }, enabled = pw.length >= 6) { Text("Export Backup") }
            },
            dismissButton = { TextButton(onClick = { showBackupDialog = false }) { Text("Cancel") } }
        )
    }

    showRestoreBackupDialog?.let { uri ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRestoreBackupDialog = null },
            title = { Text("Restore Encrypted Backup") },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    label = { Text("Backup passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRestoreBackupDialog = null
                    viewModel.restoreEncryptedBackup(uri, pw)
                }, enabled = pw.isNotEmpty()) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { showRestoreBackupDialog = null }) { Text("Cancel") } }
        )
    }

    authError?.let { err ->
        AlertDialog(
            onDismissRequest = { authError = null },
            title = { Text("Authentication Notice") },
            text = { Text(err) },
            confirmButton = { TextButton(onClick = { authError = null }) { Text("OK") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultEntryTile(
    entry: VaultEntryEntity,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var thumbBytes by remember(entry.id) { mutableStateOf<ByteArray?>(null) }
    val isImage = entry.originalMimeType.startsWith("image/")
    val isVideo = entry.originalMimeType.startsWith("video/")

    LaunchedEffect(entry.id) {
        if (isImage) {
            thumbBytes = viewModel.loadThumbnailBytes(entry)
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        if (thumbBytes != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(thumbBytes).size(300).build(),
                contentDescription = entry.originalName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(8.dp)
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Default.PlayArrow else Icons.Default.Description,
                    contentDescription = entry.originalName,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    entry.originalName,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VaultPrivatePhotoViewer(
    entry: VaultEntryEntity,
    decryptedFile: File,
    onClose: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(decryptedFile).build(),
            contentDescription = entry.originalName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f })
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                    }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .statusBarsPadding()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close", tint = Color.White)
            }
            Text(entry.originalName, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onRestore) {
                Icon(Icons.Default.Restore, contentDescription = "Restore", tint = Color.White)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteForever, contentDescription = "Delete permanently", tint = Color(0xFFFCA5A5))
            }
        }
    }
}
