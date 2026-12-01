package com.codebloom.androidstudio.common.util


import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShareHelper {

    /** Copy text to clipboard */
    fun copyToClipboard(context: Context, text: String, label: String = "Console"): Boolean {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText(label, text)
            clipboard.setPrimaryClip(clip)
            true
        } catch (e: Exception) { false }
    }

    /** Create a text file and share it */
    fun shareAsFile(
        context: Context,
        text: String,
        fileNamePrefix: String = "console"
    ): Boolean {
        return try {
            val cacheDir = File(context.cacheDir, "share").apply { mkdirs() }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(cacheDir, "${fileNamePrefix}_$timestamp.txt")
            file.writeText(text)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            }

            context.startActivity(Intent.createChooser(intent, "Share Log"))
            true
        } catch (e: Exception) { false }
    }

    /** Share an existing file (ZIP, APK, ...) */
    fun shareFile(
        context: Context,
        file: File,
        mimeType: String = "application/zip",
        chooserTitle: String = "Share project"
    ): Boolean {
        return try {
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle))
            true
        } catch (e: Exception) { false }
    }
}
