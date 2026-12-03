package com.example.core.storage

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

data class ApkInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val permissions: List<String>,
    val fileSizeBytes: Long
)

object ApkInspector {
    @Suppress("DEPRECATION")
    fun inspect(context: Context, apkFile: File): ApkInfo? {
        if (!apkFile.exists()) return null
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS
        val pkgInfo: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        }
        pkgInfo ?: return null
        pkgInfo.applicationInfo?.sourceDir = apkFile.absolutePath
        pkgInfo.applicationInfo?.publicSourceDir = apkFile.absolutePath
        val appLabel = pkgInfo.applicationInfo?.loadLabel(pm)?.toString() ?: apkFile.nameWithoutExtension
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else pkgInfo.versionCode.toLong()
        return ApkInfo(
            appName = appLabel,
            packageName = pkgInfo.packageName ?: "unknown",
            versionName = pkgInfo.versionName ?: "1.0",
            versionCode = verCode,
            minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) pkgInfo.applicationInfo?.minSdkVersion else null,
            targetSdk = pkgInfo.applicationInfo?.targetSdkVersion,
            permissions = pkgInfo.requestedPermissions?.toList() ?: emptyList(),
            fileSizeBytes = apkFile.length()
        )
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openUnknownAppSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun launchSystemApkInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
