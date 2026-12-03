package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.Coil
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import com.example.core.AppContainer
import com.example.core.preferences.AppMode
import com.example.core.preferences.AppSettings
import com.example.core.preferences.StartupMode
import com.example.core.preferences.ThemeMode
import com.example.core.storage.MediaItem
import com.example.core.storage.MediaType
import com.example.feature.analyzer.StorageAnalyzerScreen
import com.example.feature.filemanager.FileManagerScreen
import com.example.feature.filemanager.FileManagerViewModel
import com.example.feature.gallery.AlbumsScreen
import com.example.feature.gallery.GalleryPhotosScreen
import com.example.feature.gallery.GalleryViewModel
import com.example.feature.media.MediaViewerScreen
import com.example.feature.media.PhotoEditorScreen
import com.example.feature.media.VideoPlayerScreen
import com.example.feature.search.SearchScreen
import com.example.feature.search.SearchViewModel
import com.example.feature.settings.SettingsScreen
import com.example.feature.vault.VaultScreen
import com.example.feature.vault.VaultViewModel
import com.example.ui.theme.RMGalleryTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class GalleryTab(val label: String) {
    PHOTOS("Photos"),
    ALBUMS("Albums"),
    SEARCH("Search"),
    PRIVATE("Private")
}

class MainActivity : FragmentActivity() {

    private lateinit var container: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = AppContainer(applicationContext)

        // Configure Coil with VideoFrameDecoder and GIF support
        val imageLoader = ImageLoader.Builder(applicationContext)
            .components {
                add(VideoFrameDecoder.Factory())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .crossfade(true)
            .build()
        Coil.setImageLoader(imageLoader)

        setContent {
            val settings by container.preferencesRepo.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            RMGalleryTheme(
                darkTheme = darkTheme,
                accentPreset = settings.accentPreset
            ) {
                RmGalleryRoot(
                    container = container,
                    settings = settings,
                    onUpdateSecureWindow = { secure ->
                        if (secure) {
                            window.setFlags(
                                WindowManager.LayoutParams.FLAG_SECURE,
                                WindowManager.LayoutParams.FLAG_SECURE
                            )
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun RmGalleryRoot(
    container: AppContainer,
    settings: AppSettings,
    onUpdateSecureWindow: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val galleryVm: GalleryViewModel = viewModel(factory = simpleFactory { container.createGalleryViewModel() })
    val fileVm: FileManagerViewModel = viewModel(factory = simpleFactory { container.createFileManagerViewModel() })
    val vaultVm: VaultViewModel = viewModel(factory = simpleFactory { container.createVaultViewModel() })
    val searchVm: SearchViewModel = viewModel(factory = simpleFactory { container.createSearchViewModel() })

    val galleryState by galleryVm.uiState.collectAsStateWithLifecycle()
    val fileState by fileVm.uiState.collectAsStateWithLifecycle()
    val vaultState by vaultVm.uiState.collectAsStateWithLifecycle()

    var showSplash by remember { mutableStateOf(true) }
    var modeInitialized by rememberSaveable { mutableStateOf(false) }
    var activeMode by rememberSaveable { mutableStateOf(AppMode.GALLERY) }
    var activeGalleryTab by rememberSaveable { mutableStateOf(GalleryTab.PHOTOS) }

    var viewerContext by remember { mutableStateOf<Pair<List<MediaItem>, Int>?>(null) }
    var editorTarget by remember { mutableStateOf<MediaItem?>(null) }
    var videoPlayerTarget by remember { mutableStateOf<MediaItem?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showVaultOverlay by rememberSaveable { mutableStateOf(false) }
    var showStorageAnalyzer by rememberSaveable { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    var hasMediaPermission by remember { mutableStateOf(checkMediaPermissions(context)) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasMediaPermission = checkMediaPermissions(context)
        if (hasMediaPermission) galleryVm.refresh()
    }

    // Apply startup mode preference once
    LaunchedEffect(settings.startupMode, settings.lastMode) {
        if (!modeInitialized) {
            activeMode = when (settings.startupMode) {
                StartupMode.GALLERY -> AppMode.GALLERY
                StartupMode.FILES -> AppMode.FILES
                StartupMode.REMEMBER_LAST -> settings.lastMode
            }
            modeInitialized = true
        }
    }

    LaunchedEffect(Unit) {
        delay(450)
        showSplash = false
        if (!hasMediaPermission) {
            permLauncher.launch(requiredMediaPermissions())
        }
    }

    val showVaultTabInMainBar = settings.vaultEnabled && settings.showVaultInMainUi

    LaunchedEffect(showVaultTabInMainBar) {
        if (!showVaultTabInMainBar && activeGalleryTab == GalleryTab.PRIVATE) {
            activeGalleryTab = GalleryTab.PHOTOS
        }
    }

    // Only apply FLAG_SECURE when explicitly opted into in Settings AND Vault is actively unlocked
    LaunchedEffect(vaultState.isUnlocked, settings.hideRecentsPreview) {
        onUpdateSecureWindow(settings.hideRecentsPreview && vaultState.isUnlocked)
    }

    // Surface status snackbars cleanly
    LaunchedEffect(galleryState.statusMessage) {
        galleryState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            galleryVm.clearStatusMessage()
        }
    }
    LaunchedEffect(fileState.statusMessage) {
        fileState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            fileVm.clearStatusMessage()
        }
    }
    LaunchedEffect(vaultState.statusMessage) {
        vaultState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            vaultVm.clearStatus()
        }
    }

    fun switchMode(newMode: AppMode) {
        activeMode = newMode
        scope.launch { container.preferencesRepo.setLastMode(newMode) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "RM GALLERY",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = {
                                    activeMode = AppMode.GALLERY
                                    activeGalleryTab = GalleryTab.SEARCH
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }

                            Spacer(Modifier.width(4.dp))

                            // Compact [Gallery ⇄ Files] Mode Switch at Top-Right
                            ModeSwitchPill(
                                activeMode = activeMode,
                                onSelectMode = { switchMode(it) }
                            )

                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                                }
                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Storage Analyzer") },
                                        leadingIcon = { Icon(Icons.Default.Analytics, contentDescription = null) },
                                        onClick = {
                                            showMoreMenu = false
                                            showStorageAnalyzer = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Settings") },
                                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                        onClick = {
                                            showMoreMenu = false
                                            showSettings = true
                                        }
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            },
            bottomBar = {
                if (activeMode == AppMode.GALLERY) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        val visibleTabs = GalleryTab.entries.filter {
                            it != GalleryTab.PRIVATE || showVaultTabInMainBar
                        }
                        visibleTabs.forEach { tab ->
                            val selected = activeGalleryTab == tab
                            val icon = when (tab) {
                                GalleryTab.PHOTOS -> if (selected) Icons.Filled.PhotoLibrary else Icons.Outlined.PhotoLibrary
                                GalleryTab.ALBUMS -> if (selected) Icons.Filled.PhotoAlbum else Icons.Outlined.PhotoAlbum
                                GalleryTab.SEARCH -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
                                GalleryTab.PRIVATE -> if (selected) Icons.Filled.Lock else Icons.Outlined.Lock
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeGalleryTab = tab },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(
                        if (activeMode == AppMode.FILES) Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        else Modifier
                    )
            ) {
                AnimatedContent(
                    targetState = activeMode,
                    transitionSpec = {
                        if (settings.animationsEnabled) fadeIn() togetherWith fadeOut()
                        else fadeIn(initialAlpha = 1f) togetherWith fadeOut(targetAlpha = 1f)
                    },
                    label = "mode_switch"
                ) { mode ->
                    when (mode) {
                        AppMode.GALLERY -> {
                            when (activeGalleryTab) {
                                GalleryTab.PHOTOS -> GalleryPhotosScreen(
                                    viewModel = galleryVm,
                                    hasMediaPermission = hasMediaPermission,
                                    onRequestMediaPermission = { permLauncher.launch(requiredMediaPermissions()) },
                                    onOpenMedia = { media, list ->
                                        val idx = list.indexOfFirst { it.id == media.id }.coerceAtLeast(0)
                                        viewerContext = list to idx
                                    },
                                    onNavigateToFilesSaf = { switchMode(AppMode.FILES) }
                                )
                                GalleryTab.ALBUMS -> AlbumsScreen(
                                    viewModel = galleryVm,
                                    onAlbumOpened = { album ->
                                        galleryVm.openAlbum(album.bucketId)
                                        activeGalleryTab = GalleryTab.PHOTOS
                                    }
                                )
                                GalleryTab.SEARCH -> SearchScreen(
                                    viewModel = searchVm,
                                    onOpenMedia = { media, list ->
                                        val idx = list.indexOfFirst { it.id == media.id }.coerceAtLeast(0)
                                        viewerContext = list to idx
                                    },
                                    onOpenFileFolder = { node ->
                                        switchMode(AppMode.FILES)
                                        val targetPath = if (node.isDirectory) node.path else java.io.File(node.path).parent ?: node.path
                                        fileVm.openPath(targetPath)
                                    }
                                )
                                GalleryTab.PRIVATE -> VaultScreen(viewModel = vaultVm)
                            }
                        }
                        AppMode.FILES -> FileManagerScreen(
                            viewModel = fileVm,
                            onOpenVault = { showVaultOverlay = true },
                            onOpenStorageAnalyzer = { showStorageAnalyzer = true }
                        )
                    }
                }
            }
        }

        // Full-Screen Overlays (Viewer, Photo Editor, ExoPlayer, Settings, Storage Analyzer)
        viewerContext?.let { (list, idx) ->
            MediaViewerScreen(
                items = list,
                initialIndex = idx,
                favoriteIds = galleryState.favoriteIds,
                mediaRepo = container.mediaStoreRepo,
                onClose = { viewerContext = null },
                onToggleFavorite = { galleryVm.toggleFavorite(it) },
                onDelete = { galleryVm.requestDelete(listOf(it)) },
                onOpenEditor = { editorTarget = it },
                onOpenVideoPlayer = { videoPlayerTarget = it },
                onLockToVault = { item ->
                    galleryVm.clearSelection()
                    galleryVm.toggleSelection(item.id)
                    galleryVm.lockSelectedToVault()
                },
                onMoveOrCopy = { item, folder, isMove ->
                    galleryVm.clearSelection()
                    galleryVm.toggleSelection(item.id)
                    galleryVm.moveOrCopySelectedToFolder(folder, isMove)
                }
            )
        }

        editorTarget?.let { target ->
            PhotoEditorScreen(
                mediaItem = target,
                onClose = { editorTarget = null },
                onSaved = {
                    editorTarget = null
                    galleryVm.refresh()
                }
            )
        }

        videoPlayerTarget?.let { target ->
            VideoPlayerScreen(
                mediaItem = target,
                isFavorite = target.id in galleryState.favoriteIds,
                autoplay = settings.videoAutoplay || true,
                onClose = { videoPlayerTarget = null },
                onToggleFavorite = { galleryVm.toggleFavorite(target) },
                onDelete = { galleryVm.requestDelete(listOf(target)) }
            )
        }

        if (showStorageAnalyzer) {
            StorageAnalyzerScreen(
                analyzerRepo = container.storageAnalyzerRepo,
                fsRepo = container.fileSystemRepo,
                onClose = { showStorageAnalyzer = false }
            )
        }

        if (showSettings) {
            SettingsScreen(
                preferencesRepo = container.preferencesRepo,
                vaultManager = container.vaultManager,
                onOpenVault = {
                    showVaultOverlay = true
                },
                onClose = { showSettings = false }
            )
        }

        if (showVaultOverlay) {
            VaultScreen(
                viewModel = vaultVm,
                onClose = { showVaultOverlay = false }
            )
        }

        // Branded RM GALLERY Splash Screen
        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF101B2D)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(id = R.drawable.rm_gallery_icon_1796294164677),
                        contentDescription = "RM GALLERY",
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(24.dp))
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "RM GALLERY",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "by RM",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSwitchPill(
    activeMode: AppMode,
    onSelectMode: (AppMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.testTag("mode_switch_pill")
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AppMode.entries.forEach { mode ->
                val selected = activeMode == mode
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelectMode(mode) }
                        .testTag("mode_${mode.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (mode == AppMode.GALLERY) Icons.Default.PhotoLibrary else Icons.Default.Folder,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (mode == AppMode.GALLERY) "Gallery" else "Files",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun requiredMediaPermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun checkMediaPermissions(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val img = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        val vid = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        val visualPartial = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        } else false
        img || vid || visualPartial
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}

private inline fun <reified VM : ViewModel> simpleFactory(crossinline creator: () -> VM): ViewModelProvider.Factory {
    return object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = creator() as T
    }
}
