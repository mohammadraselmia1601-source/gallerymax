# RM GALLERY Architecture

## Layering & Package Structure

- `com.example.core.preferences` — `AppPreferencesRepository` backed by Jetpack DataStore Preferences for startup mode, theme, accent preset, density, gallery/file/archive defaults, vault lock behavior, and persisted SAF URIs.
- `com.example.core.database` — `RmDatabase` (Room + KSP) storing favorites, custom virtual albums, hidden/locked album IDs, search history, bookmarks, per-folder view/sort preferences, and `VaultEntryEntity` metadata.
- `com.example.core.storage` — `MediaStoreRepository`, `FileSystemRepository`, `HashUtils`, `ApkInspector`, `FormatUtils`, and domain models (`MediaItem`, `MediaAlbum`, `FileNode`, `StorageVolumeInfo`, `FileTab`).
- `com.example.core.security` — `VaultCryptoManager` (chunked `AES-256-GCM` with `AndroidKeystoreMasterKeyProvider`), `BiometricAuthHelper`, and `VaultManager`.
- `com.example.feature.gallery` — `GalleryViewModel`, `GalleryPhotosScreen`, `AlbumsScreen`.
- `com.example.feature.media` — `MediaViewerScreen`, `PhotoEditorScreen`, `VideoPlayerScreen`.
- `com.example.feature.filemanager` — `FileManagerViewModel`, `FileManagerScreen`, `FileManagerComponents`.
- `com.example.feature.archive` — `ArchiveEngine` (Zip4j, Apache Commons Compress, Tukaani XZ, Junrar) with canonical path-traversal checks.
- `com.example.feature.vault` — `VaultViewModel`, `VaultScreen`.
- `com.example.feature.search` — `SearchViewModel`, `SearchScreen`.
- `com.example.feature.analyzer` — `StorageAnalyzerRepository`, `StorageAnalyzerScreen`.
- `com.example.feature.settings` — `SettingsScreen`.

## Privacy & Security Boundaries

- **Zero Internet Permission:** `INTERNET` is intentionally omitted from `AndroidManifest.xml`.
- **Vault Isolation:** Encrypted `.rmv` files are stored in `context.filesDir/rm_vault_store` with `.nomedia` markers; temporary decrypted previews are placed in `context.cacheDir/rm_vault_temp` and purged on lock/close.
- **No Plaintext Key Exports:** Encrypted `.rmvault` backups re-wrap per-file DEKs using `PBKDF2WithHmacSHA256` + `AES-256-GCM` without ever exporting Android Keystore keys.
