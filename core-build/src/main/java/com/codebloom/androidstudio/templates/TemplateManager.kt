package com.codebloom.androidstudio.templates

import android.content.Context
import android.content.res.AssetManager
import java.io.File

/**
 * templateassets/templates
 */
object TemplateManager {

    const val TEMPLATE_JAVA_EMPTY = "java_empty"

    // FIX-62-BINARY-SAFE: extensions that must be copied as raw bytes.
    // Treating them as UTF-8 text corrupts PNG / WEBP / fonts / any binary
    // asset during template copy — e.g. the default launcher icon would
    // come out broken after every project creation.
    private val BINARY_EXTENSIONS = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "svgz",
        "mp3", "mp4", "wav", "ogg", "m4a", "aac", "flac",
        "avi", "mov", "mkv", "webm", "3gp",
        "ttf", "otf", "woff", "woff2", "eot",
        "jar", "aar", "apk", "aab", "zip", "rar", "7z",
        "tar", "gz", "bz2", "xz",
        "so", "a", "o", "dylib", "dll", "exe",
        "dex", "class",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "db", "sqlite", "realm", "hprof"
    )

    private fun isBinaryFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in BINARY_EXTENSIONS
    }

    /** List of available templates */
    fun listTemplates(context: Context): List<String> {
        return try {
            context.assets.list("templates")?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * assets variable replacement
     * @param assetPath asset ("templates/java_empty/res")
     * @param destDir
     * @param replacements ${KEY} → value
     */
    /**
     * Recursively copy asset dir → destDir.
     * @return failure count (>=0). -1 = assetPath not found.
     */
    fun copyAssetDir(
        assets: AssetManager,
        assetPath: String,
        destDir: File,
        replacements: Map<String, String>
    ): Int {
        val children = try {
            assets.list(assetPath)
        } catch (e: Exception) {
            return -1
        } ?: return -1

        var failures = 0

        if (children.isEmpty()) {
            // Could be file OR empty dir
            try {
                assets.open(assetPath).close()
                if (!copyAssetFile(assets, assetPath, destDir, replacements)) failures++
            } catch (_: Exception) {
                if (!destDir.exists()) destDir.mkdirs()
            }
            return failures
        }

        if (!destDir.exists()) destDir.mkdirs()

        for (child in children) {
            val childAsset = "$assetPath/$child"
            val childDest = File(destDir, child)
            val subChildren = try {
                assets.list(childAsset) ?: emptyArray()
            } catch (e: Exception) {
                emptyArray()
            }

            if (subChildren.isEmpty()) {
                if (!copyAssetFile(assets, childAsset, childDest, replacements)) failures++
            } else {
                val sub = copyAssetDir(assets, childAsset, childDest, replacements)
                if (sub < 0) failures++ else failures += sub
            }
        }
        return failures
    }

    /**
     * assets variable replacement
     * @param assetPath assets
     * @param destFile
     * @param replacements ${KEY} → value
     */
    /**
     * Copy a single asset file → disk with variable substitution.
     * @return true if the file was written successfully, false otherwise.
     */
    fun copyAssetFile(
        assets: AssetManager,
        assetPath: String,
        destFile: File,
        replacements: Map<String, String>
    ): Boolean {
        return try {
            destFile.parentFile?.mkdirs()

            // Binary files: copy as raw bytes (no substitution)
            if (isBinaryFileName(destFile.name)) {
                assets.open(assetPath).use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output, bufferSize = 8192)
                    }
                }
                return true
            }

            // Text file: read, substitute variables, write atomically
            var content = assets.open(assetPath).bufferedReader().use { it.readText() }
            for ((key, value) in replacements) {
                content = content.replace("\${$key}", value)
            }

            // Atomic write via staging file next to target
            val staging = File(destFile.parentFile, "${destFile.name}.writing")
            try {
                staging.writeText(content)
                if (!staging.renameTo(destFile)) {
                    staging.copyTo(destFile, overwrite = true)
                    staging.delete()
                }
            } finally {
                if (staging.exists()) {
                    try { staging.delete() } catch (_: Exception) { }
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
