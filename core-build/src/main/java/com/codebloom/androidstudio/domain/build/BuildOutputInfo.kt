package com.codebloom.androidstudio.domain.build


import com.codebloom.androidstudio.domain.model.BuildVariant
import java.io.File

/**
 * اطلاعات APK خروجی + mapping file (فقط release).
 */
data class BuildOutputInfo(
    val apkFile: File,
    val apkSizeBytes: Long,
    val variant: BuildVariant,
    val mappingFile: File? = null,
    val durationMs: Long = 0L
) {
    val apkFileName: String get() = apkFile.name
    val isRelease: Boolean get() = variant == BuildVariant.RELEASE
    val hasMapping: Boolean get() = mappingFile?.exists() == true

    fun prettySize(): String = when {
        apkSizeBytes < 1024 -> "$apkSizeBytes B"
        apkSizeBytes < 1024 * 1024 ->
            String.format(java.util.Locale.US, "%.1f KB", apkSizeBytes / 1024.0)
        else ->
            String.format(java.util.Locale.US, "%.2f MB", apkSizeBytes / (1024.0 * 1024))
    }

    fun prettyDuration(): String {
        val s = durationMs / 1000
        return if (s < 60) "${s}s" else "${s / 60}m ${s % 60}s"
    }
}
