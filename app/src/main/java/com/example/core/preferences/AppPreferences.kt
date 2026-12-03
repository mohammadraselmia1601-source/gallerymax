package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "rm_gallery_prefs")

enum class AppMode { GALLERY, FILES }
enum class StartupMode { GALLERY, FILES, REMEMBER_LAST }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class DensityMode { COMFORTABLE, COMPACT }
enum class TimelineGrouping { DAY, MONTH, YEAR }
enum class FileViewMode { LIST, DETAILS, SMALL_GRID, MEDIUM_GRID, LARGE_GRID }
enum class SortField { NAME, SIZE, DATE_MODIFIED, TYPE, EXTENSION }
enum class ConflictPolicy { ASK, REPLACE, SKIP, RENAME, KEEP_BOTH }

data class AppSettings(
    val startupMode: StartupMode = StartupMode.REMEMBER_LAST,
    val lastMode: AppMode = AppMode.GALLERY,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val densityMode: DensityMode = DensityMode.COMFORTABLE,
    val animationsEnabled: Boolean = true,
    val galleryGridColumns: Int = 3,
    val timelineGrouping: TimelineGrouping = TimelineGrouping.DAY,
    val albumViewGrid: Boolean = true,
    val albumSortByCount: Boolean = false,
    val videoAutoplay: Boolean = false,
    val highQualityThumbnails: Boolean = true,
    val defaultFileLocation: String = "",
    val showHiddenFiles: Boolean = false,
    val showFileExtensions: Boolean = true,
    val defaultFileViewMode: FileViewMode = FileViewMode.LIST,
    val defaultSortField: SortField = SortField.NAME,
    val defaultSortAscending: Boolean = true,
    val confirmBeforeDelete: Boolean = true,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.ASK,
    val defaultArchiveFormat: String = "ZIP",
    val defaultCompressionLevel: String = "NORMAL",
    val preserveArchiveStructure: Boolean = true,
    val vaultEnabled: Boolean = true,
    val showVaultInMainUi: Boolean = false,
    val biometricEnabled: Boolean = true,
    val deviceCredentialFallback: Boolean = true,
    val vaultAutoLockSeconds: Int = 60,
    val lockImmediatelyOnLeave: Boolean = false,
    val hideRecentsPreview: Boolean = false,
    val safTreeUris: Set<String> = emptySet()
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val STARTUP_MODE = stringPreferencesKey("startup_mode")
        val LAST_MODE = stringPreferencesKey("last_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val DENSITY_MODE = stringPreferencesKey("density_mode")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val GALLERY_GRID_COLS = intPreferencesKey("gallery_grid_cols")
        val TIMELINE_GROUPING = stringPreferencesKey("timeline_grouping")
        val ALBUM_VIEW_GRID = booleanPreferencesKey("album_view_grid")
        val ALBUM_SORT_COUNT = booleanPreferencesKey("album_sort_count")
        val VIDEO_AUTOPLAY = booleanPreferencesKey("video_autoplay")
        val HIGH_QUALITY_THUMBS = booleanPreferencesKey("high_quality_thumbs")
        val DEFAULT_FILE_LOCATION = stringPreferencesKey("default_file_location")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val SHOW_FILE_EXTENSIONS = booleanPreferencesKey("show_file_extensions")
        val DEFAULT_FILE_VIEW = stringPreferencesKey("default_file_view")
        val DEFAULT_SORT_FIELD = stringPreferencesKey("default_sort_field")
        val DEFAULT_SORT_ASC = booleanPreferencesKey("default_sort_asc")
        val CONFIRM_BEFORE_DELETE = booleanPreferencesKey("confirm_before_delete")
        val CONFLICT_POLICY = stringPreferencesKey("conflict_policy")
        val DEFAULT_ARCHIVE_FORMAT = stringPreferencesKey("default_archive_format")
        val DEFAULT_COMPRESSION = stringPreferencesKey("default_compression")
        val PRESERVE_ARCHIVE_STRUCT = booleanPreferencesKey("preserve_archive_struct")
        val VAULT_ENABLED = booleanPreferencesKey("vault_enabled")
        val SHOW_VAULT_IN_MAIN_UI = booleanPreferencesKey("show_vault_in_main_ui")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val DEVICE_CREDENTIAL = booleanPreferencesKey("device_credential")
        val VAULT_AUTO_LOCK_SEC = intPreferencesKey("vault_auto_lock_sec")
        val LOCK_IMMEDIATE = booleanPreferencesKey("lock_immediate")
        val HIDE_RECENTS = booleanPreferencesKey("hide_recents")
        val SAF_TREE_URIS = stringSetPreferencesKey("saf_tree_uris")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            startupMode = enumOrDefault(prefs[Keys.STARTUP_MODE], StartupMode.REMEMBER_LAST),
            lastMode = enumOrDefault(prefs[Keys.LAST_MODE], AppMode.GALLERY),
            themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.SYSTEM),
            accentPreset = AccentPreset.fromKey(prefs[Keys.ACCENT_COLOR] ?: "cyan"),
            densityMode = enumOrDefault(prefs[Keys.DENSITY_MODE], DensityMode.COMFORTABLE),
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
            galleryGridColumns = (prefs[Keys.GALLERY_GRID_COLS] ?: 3).coerceIn(2, 5),
            timelineGrouping = enumOrDefault(prefs[Keys.TIMELINE_GROUPING], TimelineGrouping.DAY),
            albumViewGrid = prefs[Keys.ALBUM_VIEW_GRID] ?: true,
            albumSortByCount = prefs[Keys.ALBUM_SORT_COUNT] ?: false,
            videoAutoplay = prefs[Keys.VIDEO_AUTOPLAY] ?: false,
            highQualityThumbnails = prefs[Keys.HIGH_QUALITY_THUMBS] ?: true,
            defaultFileLocation = prefs[Keys.DEFAULT_FILE_LOCATION] ?: "",
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
            showFileExtensions = prefs[Keys.SHOW_FILE_EXTENSIONS] ?: true,
            defaultFileViewMode = enumOrDefault(prefs[Keys.DEFAULT_FILE_VIEW], FileViewMode.LIST),
            defaultSortField = enumOrDefault(prefs[Keys.DEFAULT_SORT_FIELD], SortField.NAME),
            defaultSortAscending = prefs[Keys.DEFAULT_SORT_ASC] ?: true,
            confirmBeforeDelete = prefs[Keys.CONFIRM_BEFORE_DELETE] ?: true,
            conflictPolicy = enumOrDefault(prefs[Keys.CONFLICT_POLICY], ConflictPolicy.ASK),
            defaultArchiveFormat = prefs[Keys.DEFAULT_ARCHIVE_FORMAT] ?: "ZIP",
            defaultCompressionLevel = prefs[Keys.DEFAULT_COMPRESSION] ?: "NORMAL",
            preserveArchiveStructure = prefs[Keys.PRESERVE_ARCHIVE_STRUCT] ?: true,
            vaultEnabled = prefs[Keys.VAULT_ENABLED] ?: true,
            showVaultInMainUi = prefs[Keys.SHOW_VAULT_IN_MAIN_UI] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: true,
            deviceCredentialFallback = prefs[Keys.DEVICE_CREDENTIAL] ?: true,
            vaultAutoLockSeconds = prefs[Keys.VAULT_AUTO_LOCK_SEC] ?: 60,
            lockImmediatelyOnLeave = prefs[Keys.LOCK_IMMEDIATE] ?: false,
            hideRecentsPreview = prefs[Keys.HIDE_RECENTS] ?: false,
            safTreeUris = prefs[Keys.SAF_TREE_URIS] ?: emptySet()
        )
    }

    suspend fun setLastMode(mode: AppMode) {
        context.dataStore.edit { it[Keys.LAST_MODE] = mode.name }
    }

    suspend fun setStartupMode(mode: StartupMode) {
        context.dataStore.edit { it[Keys.STARTUP_MODE] = mode.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.dataStore.edit { it[Keys.ACCENT_COLOR] = preset.key }
    }

    suspend fun setDensityMode(mode: DensityMode) {
        context.dataStore.edit { it[Keys.DENSITY_MODE] = mode.name }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ANIMATIONS_ENABLED] = enabled }
    }

    suspend fun setGalleryGridColumns(cols: Int) {
        context.dataStore.edit { it[Keys.GALLERY_GRID_COLS] = cols.coerceIn(2, 5) }
    }

    suspend fun setTimelineGrouping(grouping: TimelineGrouping) {
        context.dataStore.edit { it[Keys.TIMELINE_GROUPING] = grouping.name }
    }

    suspend fun setAlbumViewGrid(grid: Boolean) {
        context.dataStore.edit { it[Keys.ALBUM_VIEW_GRID] = grid }
    }

    suspend fun setAlbumSortByCount(byCount: Boolean) {
        context.dataStore.edit { it[Keys.ALBUM_SORT_COUNT] = byCount }
    }

    suspend fun setVideoAutoplay(autoplay: Boolean) {
        context.dataStore.edit { it[Keys.VIDEO_AUTOPLAY] = autoplay }
    }

    suspend fun setHighQualityThumbnails(hq: Boolean) {
        context.dataStore.edit { it[Keys.HIGH_QUALITY_THUMBS] = hq }
    }

    suspend fun setDefaultFileLocation(path: String) {
        context.dataStore.edit { it[Keys.DEFAULT_FILE_LOCATION] = path }
    }

    suspend fun setShowHiddenFiles(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_HIDDEN_FILES] = show }
    }

    suspend fun setShowFileExtensions(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_FILE_EXTENSIONS] = show }
    }

    suspend fun setDefaultFileViewMode(mode: FileViewMode) {
        context.dataStore.edit { it[Keys.DEFAULT_FILE_VIEW] = mode.name }
    }

    suspend fun setDefaultSort(field: SortField, ascending: Boolean) {
        context.dataStore.edit {
            it[Keys.DEFAULT_SORT_FIELD] = field.name
            it[Keys.DEFAULT_SORT_ASC] = ascending
        }
    }

    suspend fun setConfirmBeforeDelete(confirm: Boolean) {
        context.dataStore.edit { it[Keys.CONFIRM_BEFORE_DELETE] = confirm }
    }

    suspend fun setConflictPolicy(policy: ConflictPolicy) {
        context.dataStore.edit { it[Keys.CONFLICT_POLICY] = policy.name }
    }

    suspend fun setArchiveDefaults(format: String, compression: String, preserveStructure: Boolean) {
        context.dataStore.edit {
            it[Keys.DEFAULT_ARCHIVE_FORMAT] = format
            it[Keys.DEFAULT_COMPRESSION] = compression
            it[Keys.PRESERVE_ARCHIVE_STRUCT] = preserveStructure
        }
    }

    suspend fun setVaultSecurity(
        vaultEnabled: Boolean? = null,
        showVaultInMainUi: Boolean? = null,
        biometricEnabled: Boolean? = null,
        deviceCredentialFallback: Boolean? = null,
        autoLockSeconds: Int? = null,
        lockImmediate: Boolean? = null,
        hideRecents: Boolean? = null
    ) {
        context.dataStore.edit { prefs ->
            vaultEnabled?.let { prefs[Keys.VAULT_ENABLED] = it }
            showVaultInMainUi?.let { prefs[Keys.SHOW_VAULT_IN_MAIN_UI] = it }
            biometricEnabled?.let { prefs[Keys.BIOMETRIC_ENABLED] = it }
            deviceCredentialFallback?.let { prefs[Keys.DEVICE_CREDENTIAL] = it }
            autoLockSeconds?.let { prefs[Keys.VAULT_AUTO_LOCK_SEC] = it }
            lockImmediate?.let { prefs[Keys.LOCK_IMMEDIATE] = it }
            hideRecents?.let { prefs[Keys.HIDE_RECENTS] = it }
        }
    }

    suspend fun addSafTreeUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SAF_TREE_URIS] ?: emptySet()
            prefs[Keys.SAF_TREE_URIS] = current + uriString
        }
    }

    suspend fun removeSafTreeUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SAF_TREE_URIS] ?: emptySet()
            prefs[Keys.SAF_TREE_URIS] = current - uriString
        }
    }

    suspend fun exportSettingsJson(): String {
        var json = "{}"
        context.dataStore.edit { prefs ->
            val map = prefs.asMap().entries.joinToString(",") { (k, v) ->
                val escapedKey = k.name.replace("\"", "\\\"")
                val valueStr = when (v) {
                    is Boolean, is Int, is Long -> v.toString()
                    is Set<*> -> "[" + v.joinToString(",") { "\"${it.toString().replace("\"", "\\\"")}\"" } + "]"
                    else -> "\"${v.toString().replace("\"", "\\\"")}\""
                }
                "\"$escapedKey\":$valueStr"
            }
            json = "{$map}"
        }
        return json
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
