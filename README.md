# RM GALLERY

**Developer:** RM  
**Category:** Productivity / Tools / Photography  
**Architecture:** Offline-first Android utility built with Kotlin, Jetpack Compose, Material 3, Room, DataStore, MediaStore, SAF, Media3 ExoPlayer, Android Keystore, and BiometricPrompt.

## Core Modules & Capabilities

1. **Photo & Video Gallery**
   - Real `MediaStore` indexing with `ContentObserver` auto-refresh
   - Chronological timeline grouped by Day, Month, or Year with configurable grid density (2–5 columns)
   - Auto-discovered folder albums + virtual custom albums (distinct from filesystem moves), album hiding, biometric album locking, and custom covers
   - Full-screen media viewer with pinch/double-tap zoom, swipe-down dismiss, EXIF & GPS inspector, privacy metadata stripping on share, and wallpaper setter
   - Built-in photo editor (rotate, flip, aspect crop, brightness, contrast, exposure, saturation, warmth, highlights, shadows, sharpness, blur, filters, drawing, text overlay, undo/redo, save as copy or replace)
   - Media3 ExoPlayer video player with playback speed, brightness/volume gestures, resume position memory, subtitle toggle, orientation control, and Picture-in-Picture

2. **File Manager**
   - Multi-tab browsing with breadcrumb navigation and per-folder view/sort preferences
   - Real filesystem & Storage Access Framework (`OpenDocumentTree`) support for Internal Storage, SD cards, USB drives, and scoped folders
   - Copy, cut, paste, duplicate, rename, batch rename, delete, conflict resolution, folder size calculation, and MD5/SHA-1/SHA-256 hashing
   - Built-in Text Viewer/Editor, `PdfRenderer` PDF Viewer, and `PackageManager` APK Inspector

3. **Archive Manager**
   - **ZIP / CBZ**: Read, Browse, Extract (including AES-256 & ZipCrypto), Create (Store/Fast/Normal/Maximum, password AES-256, split volumes)
   - **7Z**: Read, Browse, Extract (password supported), Create (LZMA2/Copy)
   - **TAR / TAR.GZ / TAR.BZ2 / TAR.XZ**: Read, Browse, Extract, Create
   - **GZIP / BZIP2 / XZ**: Single-stream Decompress & Browse
   - **RAR / CBR**: Read, Browse, Extract (RAR4 via Junrar; RAR5 creation unsupported)
   - Canonical path traversal (Zip Slip) and extraction size bomb protections

4. **RM VAULT**
   - Hardware-backed Android Keystore master key + per-file 256-bit DEK with chunked **AES-256-GCM** streaming encryption
   - Real `BiometricPrompt` (Fingerprint, Face, and Device Credential fallback)
   - Encrypted private photo viewer & Media3 video playback, auto-lock timer, `FLAG_SECURE` recent-app hiding, `.nomedia` isolation, and passphrase-encrypted `.rmvault` backup/restore

5. **Universal Search & Storage Analyzer**
   - Cancellable unified search across MediaStore and Filesystem (excluding RM VAULT)
   - Graphical category breakdown, large file finder, empty folder cleanup, and exact SHA-256 duplicate file finder

## Building

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```
