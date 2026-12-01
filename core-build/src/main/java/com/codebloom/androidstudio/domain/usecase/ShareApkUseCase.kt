package com.codebloom.androidstudio.domain.usecase


import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

class ShareApkUseCase(private val context: Context) {
    operator fun invoke(apk: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apk
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            context.startActivity(Intent.createChooser(intent, "Share APK"))
        } catch (e: Exception) { }
    }
}
