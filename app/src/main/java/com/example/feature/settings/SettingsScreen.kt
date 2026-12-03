package com.example.feature.settings

import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.preferences.AppPreferencesRepository
import com.example.core.preferences.ConflictPolicy
import com.example.core.preferences.DensityMode
import com.example.core.preferences.FileViewMode
import com.example.core.preferences.StartupMode
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.TimelineGrouping
import com.example.core.security.VaultManager
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(
    preferencesRepo: AppPreferencesRepository,
    vaultManager: VaultManager,
    onOpenVault: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by preferencesRepo.settingsFlow.collectAsStateWithLifecycle(initialValue = com.example.core.preferences.AppSettings())

    var showLicensesDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showArchiveMatrixDialog by remember { mutableStateOf(false) }
    var showWipeVaultConfirm by remember { mutableStateOf(false) }

    BackHandler { onClose() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            item { SectionHeader("General") }
            item {
                ChoiceRow(
                    title = "Default Startup Mode",
                    options = StartupMode.entries.map { it.name.replace('_', ' ').lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = StartupMode.entries.indexOf(settings.startupMode),
                    onSelect = { idx -> scope.launch { preferencesRepo.setStartupMode(StartupMode.entries[idx]) } }
                )
            }
            item {
                ToggleRow(
                    title = "Confirm Before Deletion",
                    subtitle = "Always ask before deleting photos or files",
                    checked = settings.confirmBeforeDelete,
                    onCheckedChange = { scope.launch { preferencesRepo.setConfirmBeforeDelete(it) } }
                )
            }
            item {
                ChoiceRow(
                    title = "File Conflict Behavior",
                    options = ConflictPolicy.entries.map { it.name.replace('_', ' ').lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = ConflictPolicy.entries.indexOf(settings.conflictPolicy),
                    onSelect = { idx -> scope.launch { preferencesRepo.setConflictPolicy(ConflictPolicy.entries[idx]) } }
                )
            }

            item { SectionHeader("Gallery") }
            item {
                ChoiceRow(
                    title = "Grid Density (Columns)",
                    options = listOf("2", "3", "4", "5"),
                    selectedIndex = (settings.galleryGridColumns - 2).coerceIn(0, 3),
                    onSelect = { idx -> scope.launch { preferencesRepo.setGalleryGridColumns(idx + 2) } }
                )
            }
            item {
                ChoiceRow(
                    title = "Timeline Grouping",
                    options = TimelineGrouping.entries.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = TimelineGrouping.entries.indexOf(settings.timelineGrouping),
                    onSelect = { idx -> scope.launch { preferencesRepo.setTimelineGrouping(TimelineGrouping.entries[idx]) } }
                )
            }
            item {
                ToggleRow(
                    title = "High-Quality Thumbnails",
                    subtitle = "Sharper previews in photo grid",
                    checked = settings.highQualityThumbnails,
                    onCheckedChange = { scope.launch { preferencesRepo.setHighQualityThumbnails(it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Video Autoplay",
                    subtitle = "Start playback immediately when opening videos",
                    checked = settings.videoAutoplay,
                    onCheckedChange = { scope.launch { preferencesRepo.setVideoAutoplay(it) } }
                )
            }

            item { SectionHeader("File Manager") }
            item {
                ToggleRow(
                    title = "Show Hidden Files",
                    subtitle = "Display dotfiles and hidden directories",
                    checked = settings.showHiddenFiles,
                    onCheckedChange = { scope.launch { preferencesRepo.setShowHiddenFiles(it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Show File Extensions",
                    subtitle = "Display .jpg, .zip, .apk extensions",
                    checked = settings.showFileExtensions,
                    onCheckedChange = { scope.launch { preferencesRepo.setShowFileExtensions(it) } }
                )
            }
            item {
                ChoiceRow(
                    title = "Default File View",
                    options = FileViewMode.entries.map { it.name.replace('_', ' ').lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = FileViewMode.entries.indexOf(settings.defaultFileViewMode),
                    onSelect = { idx -> scope.launch { preferencesRepo.setDefaultFileViewMode(FileViewMode.entries[idx]) } }
                )
            }

            item { SectionHeader("Archive") }
            item {
                ChoiceRow(
                    title = "Default Archive Format",
                    options = listOf("ZIP", "7Z", "TAR.GZ"),
                    selectedIndex = listOf("ZIP", "7Z", "TAR.GZ").indexOf(settings.defaultArchiveFormat).coerceAtLeast(0),
                    onSelect = { idx ->
                        val fmt = listOf("ZIP", "7Z", "TAR.GZ")[idx]
                        scope.launch { preferencesRepo.setArchiveDefaults(fmt, settings.defaultCompressionLevel, settings.preserveArchiveStructure) }
                    }
                )
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { showArchiveMatrixDialog = true }
                ) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Supported Archive Formats", style = MaterialTheme.typography.titleSmall)
                            Text("View read, write, browse & extract matrix", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("View", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            item { SectionHeader("Security & RM VAULT") }
            if (settings.vaultEnabled) {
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("Open RM VAULT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("Access encrypted private photos, videos & files", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text("Open", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            item {
                ToggleRow(
                    title = "Enable RM VAULT",
                    subtitle = "AES-256-GCM encrypted local vault",
                    checked = settings.vaultEnabled,
                    onCheckedChange = { scope.launch { preferencesRepo.setVaultSecurity(vaultEnabled = it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Show Lock Tab in Main Bar",
                    subtitle = "Display the Private Lock shortcut in Gallery & Files navigation",
                    checked = settings.showVaultInMainUi,
                    onCheckedChange = { scope.launch { preferencesRepo.setVaultSecurity(showVaultInMainUi = it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Fingerprint / Biometric Unlock",
                    subtitle = "Use hardware biometric sensor",
                    checked = settings.biometricEnabled,
                    onCheckedChange = { scope.launch { preferencesRepo.setVaultSecurity(biometricEnabled = it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Device PIN / Password Fallback",
                    subtitle = "Allow device lock credential if biometrics fail",
                    checked = settings.deviceCredentialFallback,
                    onCheckedChange = { scope.launch { preferencesRepo.setVaultSecurity(deviceCredentialFallback = it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Lock Immediately When Leaving Vault",
                    subtitle = "Clear unlocked session as soon as you switch tabs",
                    checked = settings.lockImmediatelyOnLeave,
                    onCheckedChange = { scope.launch { preferencesRepo.setVaultSecurity(lockImmediate = it) } }
                )
            }
            item {
                ToggleRow(
                    title = "Hide Recent-App Preview (FLAG_SECURE)",
                    subtitle = "Blocks screenshots & screen streaming while Vault is unlocked",
                    checked = settings.hideRecentsPreview,
                    onCheckedChange = { scope.launch { preferencesRepo.setVaultSecurity(hideRecents = it) } }
                )
            }
            item {
                val options = listOf(0, 30, 60, 300)
                val labels = listOf("Off", "30s", "1m", "5m")
                ChoiceRow(
                    title = "Auto-Lock Timeout",
                    options = labels,
                    selectedIndex = options.indexOf(settings.vaultAutoLockSeconds).coerceAtLeast(2),
                    onSelect = { idx -> scope.launch { preferencesRepo.setVaultSecurity(autoLockSeconds = options[idx]) } }
                )
            }
            item {
                Button(
                    onClick = { showWipeVaultConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Wipe RM VAULT (Destructive)")
                }
            }

            item { SectionHeader("Appearance") }
            item {
                ChoiceRow(
                    title = "Theme",
                    options = ThemeMode.entries.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = ThemeMode.entries.indexOf(settings.themeMode),
                    onSelect = { idx -> scope.launch { preferencesRepo.setThemeMode(ThemeMode.entries[idx]) } }
                )
            }
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text("Accent Color", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = settings.accentPreset == preset
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(preset.lightPrimary)
                                    .clickable { scope.launch { preferencesRepo.setAccentPreset(preset) } },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) Icon(Icons.Default.Check, contentDescription = preset.label, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            item {
                ChoiceRow(
                    title = "Layout Density",
                    options = DensityMode.entries.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                    selectedIndex = DensityMode.entries.indexOf(settings.densityMode),
                    onSelect = { idx -> scope.launch { preferencesRepo.setDensityMode(DensityMode.entries[idx]) } }
                )
            }
            item {
                ToggleRow(
                    title = "Smooth Animations",
                    subtitle = "Enable mode and screen transition animations",
                    checked = settings.animationsEnabled,
                    onCheckedChange = { scope.launch { preferencesRepo.setAnimationsEnabled(it) } }
                )
            }

            item { SectionHeader("Backup & About") }
            item {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable {
                        scope.launch {
                            val json = preferencesRepo.exportSettingsJson()
                            withContext(Dispatchers.IO) {
                                val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
                                File(dl, "RM_Gallery_Settings_${System.currentTimeMillis()}.json").writeText(json)
                            }
                            Toast.makeText(context, "Exported settings backup to Downloads", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Export Settings Backup", style = MaterialTheme.typography.titleSmall)
                        Text("Save preferences JSON to Downloads (never exports encryption keys)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("RM GALLERY", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Developer: RM • Version 1.0.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = { showPrivacyDialog = true }) { Text("Privacy Policy") }
                            TextButton(onClick = { showLicensesDialog = true }) { Text("Open-Source Licenses") }
                        }
                    }
                }
            }
        }
    }

    if (showArchiveMatrixDialog) {
        AlertDialog(
            onDismissRequest = { showArchiveMatrixDialog = false },
            title = { Text("Archive Capability Matrix") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• ZIP / CBZ: Read, Browse, Extract (AES-256 & ZipCrypto), Create, Split Volumes")
                    Text("• 7Z: Read, Browse, Extract (password supported), Create (LZMA2/Copy)")
                    Text("• TAR / TAR.GZ / TAR.BZ2 / TAR.XZ: Read, Browse, Extract, Create")
                    Text("• GZIP / BZIP2 / XZ: Single-file Decompress & Browse")
                    Text("• RAR / CBR: Read, Browse, Extract (RAR4; RAR5 proprietary creation is not supported)")
                }
            },
            confirmButton = { TextButton(onClick = { showArchiveMatrixDialog = false }) { Text("OK") } }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("RM GALLERY Privacy Policy") },
            text = {
                Text(
                    "RM GALLERY operates 100% offline with zero internet permissions, zero analytics, and zero cloud uploads. " +
                        "All photos, files, archives, and RM VAULT items remain strictly on your device. " +
                        "RM VAULT uses AES-256-GCM encryption with keys wrapped by the Android Hardware Keystore. " +
                        "Note: losing device Keystore keys (e.g., factory reset) makes vaulted files unrecoverable unless you exported an encrypted .rmvault backup."
                )
            },
            confirmButton = { TextButton(onClick = { showPrivacyDialog = false }) { Text("Close") } }
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Open-Source Libraries") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("• Jetpack Compose, Material 3, Room, DataStore, Navigation, Biometric, Media3 ExoPlayer (Apache 2.0)")
                    Text("• Coil Image Loading (Apache 2.0)")
                    Text("• Apache Commons Compress (Apache 2.0)")
                    Text("• Zip4j (Apache 2.0)")
                    Text("• Tukaani XZ for Java (Public Domain)")
                    Text("• Junrar (UnRAR Freeware License - extraction only)")
                }
            },
            confirmButton = { TextButton(onClick = { showLicensesDialog = false }) { Text("Close") } }
        )
    }

    if (showWipeVaultConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeVaultConfirm = false },
            title = { Text("Wipe Entire RM VAULT?") },
            text = {
                Text(
                    "WARNING: This permanently deletes all encrypted files and vault metadata. " +
                        "Without a valid encrypted .rmvault backup and passphrase, files cannot be recovered."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showWipeVaultConfirm = false
                    scope.launch {
                        vaultManager.wipeAllVaultData()
                        Toast.makeText(context, "RM VAULT wiped", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Wipe Everything", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showWipeVaultConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onSelect(idx) }
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}
