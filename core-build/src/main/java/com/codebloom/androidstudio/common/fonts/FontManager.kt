package com.codebloom.androidstudio.common.fonts

import android.content.Context
import android.graphics.Typeface
import com.codebloom.androidstudio.common.logger.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * FontManager —
 * ─── ───
 * (JetBrains Mono, Fira Code, ...). APK
 * jsDelivr filesDir/fonts/
 * ─── ───
 *  filesDir/fonts/<file-name>.ttf
 * ─── ───
 * SettingsRepository.codeFontId —
 * EditorViewModel CodeEditorView
 */
object FontManager {

    data class FontSpec(
        val id: String,
        val displayName: String,
        val description: String,
        val url: String?,
        val fileName: String?,
        val approxSizeKb: Int = 0
    )

    /** Available fonts. The first is system (always available). */
    val FONTS: List<FontSpec> = listOf(
        FontSpec(
            id = "system",
            displayName = "System Monospace",
            description = "Pre-installed Android default",
            url = null,
            fileName = null,
            approxSizeKb = 0
        ),
        FontSpec(
            id = "jetbrains_mono",
            displayName = "JetBrains Mono",
            description = "Designed for developers · ligatures",
            url = "https://cdn.jsdelivr.net/gh/JetBrains/JetBrainsMono@v2.304/fonts/ttf/JetBrainsMono-Regular.ttf",
            fileName = "JetBrainsMono-Regular.ttf",
            approxSizeKb = 150
        ),
        FontSpec(
            id = "fira_code",
            displayName = "Fira Code",
            description = "Monospaced · programming ligatures",
            url = "https://cdn.jsdelivr.net/gh/tonsky/FiraCode@6.2/distr/ttf/FiraCode-Regular.ttf",
            fileName = "FiraCode-Regular.ttf",
            approxSizeKb = 180
        ),
        FontSpec(
            id = "source_code_pro",
            displayName = "Source Code Pro",
            description = "Adobe · highly readable",
            url = "https://cdn.jsdelivr.net/gh/adobe-fonts/source-code-pro@release/TTF/SourceCodePro-Regular.ttf",
            fileName = "SourceCodePro-Regular.ttf",
            approxSizeKb = 120
        )
    )

    private const val MIN_FONT_SIZE = 10_000L

    fun findById(id: String): FontSpec? = FONTS.find { it.id == id } ?: FONTS.firstOrNull()

    /**
     * FIX-OFFLINE: assets bundled APK)
     */
    fun isBundledInAssets(context: Context, id: String): Boolean {
        val spec = findById(id) ?: return false
        if (spec.url == null) return false
        val name = spec.fileName ?: return false
        return try {
            context.assets.list("fonts")?.any { it == name } == true
        } catch (_: Exception) { false }
    }

    private fun fontsDir(context: Context): File =
        File(context.filesDir, "fonts").apply { mkdirs() }

    fun fontFile(context: Context, id: String): File? {
        val spec = findById(id) ?: return null
        val name = spec.fileName ?: return null
        return File(fontsDir(context), name)
    }

    fun isDownloaded(context: Context, id: String): Boolean {
        val spec = findById(id) ?: return false
        if (spec.url == null) return true
        val f = fontFile(context, id)
        if (f != null && f.exists() && f.length() > MIN_FONT_SIZE) return true
        return isBundledInAssets(context, id)
    }

    /**
     * FIX-OFFLINE: bundled assets filesDir
     */
    private fun extractFromAssets(context: Context, id: String): File? {
        val spec = findById(id) ?: return null
        if (spec.url == null) return null
        val name = spec.fileName ?: return null
        val target = fontFile(context, id) ?: return null
        if (target.exists() && target.length() > MIN_FONT_SIZE) return target
        return try {
            target.parentFile?.mkdirs()
            context.assets.open("fonts/" + name).use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 16384)
                    output.flush()
                }
            }
            if (target.length() > MIN_FONT_SIZE) {
                FileLogger.log("FontManager: extracted bundled font " + id + " (" + target.length() + "B)")
                target
            } else { target.delete(); null }
        } catch (e: Exception) {
            FileLogger.logError("FontManager: extract from assets failed for " + id, e)
            null
        }
    }

    fun getTypeface(context: Context, id: String): Typeface? {
        val spec = findById(id) ?: return null
        if (spec.url == null) return null
        var file = fontFile(context, id)
        if (file == null || !file.exists() || file.length() < MIN_FONT_SIZE) {
            file = extractFromAssets(context, id) ?: return null
        }
        if (!file.exists() || file.length() < MIN_FONT_SIZE) return null
        return try {
            Typeface.createFromFile(file)
        } catch (e: Exception) {
            FileLogger.logError("FontManager: load failed for $id", e)
            null
        }
    }

    /** Typeface for use in Compose Text or Sora Editor. */
    fun getTypefaceOrSystem(context: Context, id: String): Typeface =
        getTypeface(context, id) ?: Typeface.MONOSPACE

    suspend fun download(context: Context, id: String): Result<File> =
        withContext(Dispatchers.IO) {
            val spec = findById(id) ?: return@withContext Result.failure(
                IllegalArgumentException("Unknown font: $id")
            )
            val url = spec.url ?: return@withContext Result.failure(
                IllegalArgumentException("System font — no download needed")
            )
            val target = fontFile(context, id) ?: return@withContext Result.failure(
                IllegalStateException("Invalid font spec: $id")
            )

            if (target.exists() && target.length() > MIN_FONT_SIZE) {
                return@withContext Result.success(target)
            }

            extractFromAssets(context, id)?.let { extracted ->
                FileLogger.log("FontManager: extracted " + id + " from bundled assets")
                return@withContext Result.success(extracted)
            }

            try {
                FileLogger.log("FontManager: downloading $id from $url")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "AndroidStudioIDE/1.0")
                    setRequestProperty("Accept", "*/*")
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    return@withContext Result.failure(
                        IllegalStateException("HTTP $code while downloading $id")
                    )
                }
                val tmp = File(target.parentFile, "${target.name}.tmp")
                if (tmp.exists()) tmp.delete()
                try {
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 16384)
                            output.flush()
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                if (tmp.length() < MIN_FONT_SIZE) {
                    tmp.delete()
                    return@withContext Result.failure(
                        IllegalStateException("Downloaded file too small — likely 404 HTML")
                    )
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                FileLogger.log("FontManager: downloaded $id (${target.length()}B)")
                Result.success(target)
            } catch (e: Exception) {
                FileLogger.logError("FontManager.download failed: $id", e)
                Result.failure(e)
            }
        }

    fun delete(context: Context, id: String): Boolean {
        val spec = findById(id) ?: return false
        if (spec.url == null) return false
        val f = fontFile(context, id) ?: return false
        return try { f.delete() } catch (_: Exception) { false }
    }

    fun downloadedTotalBytes(context: Context): Long = try {
        fontsDir(context).listFiles()?.sumOf { it.length() } ?: 0L
    } catch (_: Exception) { 0L }

    fun downloadedCount(context: Context): Int = try {
        fontsDir(context).listFiles()?.count { it.isFile && it.length() > MIN_FONT_SIZE } ?: 0
    } catch (_: Exception) { 0 }
}
