package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object ApkShareHelper {
    fun shareInstalledApk(context: Context): Result<Unit> {
        return try {
            val sourcePath = context.applicationInfo.publicSourceDir ?: context.applicationInfo.sourceDir
            val sourceFile = File(sourcePath)
            require(sourceFile.exists()) { "Installed APK file not found" }

            val shareDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            val targetFile = File(shareDir, "WYO_Connect.apk")
            sourceFile.copyTo(targetFile, overwrite = true)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "WYO Connect Offline Messenger APK")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "WYO Connect APK — Offline Bluetooth, Wi-Fi Direct & Encrypted Family Messaging"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share WYO_Connect.apk Offline")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
