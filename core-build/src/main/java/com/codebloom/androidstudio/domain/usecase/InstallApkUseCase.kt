package com.codebloom.androidstudio.domain.usecase


import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

class InstallApkUseCase(private val context: Context) {
    operator fun invoke(apk: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apk
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) { }
    }
}
