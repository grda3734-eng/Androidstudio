package com.codebloom.androidstudio.toolchain.d8

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * DesugarConfig — desugaring
 * ═══ ═══
 * jar spec `assets/desugar/`
 * build`filesDir/desugar/`
 * (D8 asset stream)
 * ═══ filesDir═══
 * - assets APK
 * -
 * ═══ spec ═══
 * JSON D8 JAR assets
 */
object DesugarConfig {

    private const val ASSET_DIR = "desugar"
    private const val RUNTIME_JAR_ASSET = "$ASSET_DIR/desugar_jdk_libs_nio.jar"
    private const val SPEC_JSON_ASSET = "$ASSET_DIR/desugar_jdk_libs_nio.json"

    private const val LOCAL_DIR = "desugar"
    private const val RUNTIME_JAR_LOCAL = "$LOCAL_DIR/desugar_jdk_libs_nio.jar"
    private const val SPEC_JSON_LOCAL = "$LOCAL_DIR/desugar_jdk_libs_nio.json"

    private const val MIN_JAR_SIZE = 100_000L  // JAR 100KB

    /**
     */
    data class Files(
        val runtimeJar: File,
        val specJson: File
    ) {
        val isValid: Boolean
            get() = runtimeJar.exists() && runtimeJar.length() > MIN_JAR_SIZE &&
                    specJson.exists() && specJson.length() > 0
    }

    /**
     * extract from assets if needed)
     * @return Files null assets
     */
    fun prepare(context: Context): Files? {
        return try {
            val localDir = File(context.filesDir, LOCAL_DIR).apply { mkdirs() }
            val runtimeJar = File(context.filesDir, RUNTIME_JAR_LOCAL)
            val specJson = File(context.filesDir, SPEC_JSON_LOCAL)

            val jarOk = ensureExtracted(context, RUNTIME_JAR_ASSET, runtimeJar, MIN_JAR_SIZE)
            val specOk = ensureExtracted(context, SPEC_JSON_ASSET, specJson, 10L)

            if (!jarOk || !specOk) {
                FileLogger.log("DesugarConfig: extraction failed (jar=$jarOk, spec=$specOk)")
                return null
            }

            val files = Files(runtimeJar, specJson)
            if (!files.isValid) {
                FileLogger.log("DesugarConfig: files invalid after extraction")
                return null
            }

            FileLogger.log(
                "DesugarConfig ready: jar=${runtimeJar.length()}B, spec=${specJson.length()}B"
            )
            files
        } catch (e: Exception) {
            FileLogger.logError("DesugarConfig.prepare failed", e)
            null
        }
    }

    /**
     * asset — idempotent
     * asset
     */
    private fun ensureExtracted(
        context: Context,
        assetPath: String,
        target: File,
        minSize: Long
    ): Boolean {
        return try {
            val versionFile = File(target.parentFile, "${target.name}.version")
            val currentVersion = try {
                val pm = context.packageManager
                val pi = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(
                        context.packageName,
                        android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, 0)
                }
                "${pi.longVersionCode}"
            } catch (_: Exception) { "?" }

            val cachedVersion = try {
                if (versionFile.exists()) versionFile.readText().trim() else null
            } catch (_: Exception) { null }

            val assetSize = try {
                context.assets.openFd(assetPath).use { it.length }
            } catch (_: Exception) { -1L }

            val targetValid = target.exists() && target.length() >= minSize
            val sizeMatches = assetSize <= 0 || target.length() == assetSize
            val versionMatches = cachedVersion == currentVersion

            // Fix #10: version-aware cache invalidation
            if (targetValid && sizeMatches && versionMatches) {
                FileLogger.log("DesugarConfig: ${target.name} already extracted (v$currentVersion)")
                return true
            }

            if (target.exists()) target.delete()
            target.parentFile?.mkdirs()

            context.assets.open(assetPath).use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 8192)
                    output.flush()
                }
            }

            if (target.length() < minSize) {
                FileLogger.log("DesugarConfig: ${target.name} too small (${target.length()})")
                return false
            }

            try { versionFile.writeText(currentVersion) } catch (_: Exception) { }
            FileLogger.log("DesugarConfig: extracted ${target.name} v$currentVersion")
            true
        } catch (e: Exception) {
            FileLogger.logError("DesugarConfig.ensureExtracted failed", e)
            false
        }
    }

    /**
     * desugar assets
     */
    fun isAvailable(context: Context): Boolean = try {
        val list = context.assets.list(ASSET_DIR) ?: emptyArray()
        list.any { it == "desugar_jdk_libs_nio.jar" } &&
            list.any { it == "desugar_jdk_libs_nio.json" }
    } catch (_: Exception) {
        false
    }

    /**
     * cache rebuild
     */
    fun clearCache(context: Context) {
        try {
            File(context.filesDir, LOCAL_DIR).deleteRecursively()
            FileLogger.log("DesugarConfig: cache cleared")
        } catch (_: Exception) { }
    }

    /**
     * debug
     */
    fun describe(context: Context): String = buildString {
        appendLine("DesugarConfig Status:")
        appendLine("  Available in assets: ${isAvailable(context)}")
        val localJar = File(context.filesDir, RUNTIME_JAR_LOCAL)
        val localSpec = File(context.filesDir, SPEC_JSON_LOCAL)
        appendLine("  Local JAR: ${if (localJar.exists()) "${localJar.length()}B" else "MISSING"}")
        appendLine("  Local spec: ${if (localSpec.exists()) "${localSpec.length()}B" else "MISSING"}")
    }
}
