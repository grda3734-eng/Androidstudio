package com.codebloom.androidstudio.toolchain


import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.ZipFile

/**
 * Extracts android.jar from assets to filesDir.
 *
 * FIX-BUG17: doc-comment now matches code.
 * Policy:
 *  - MAX_SUPPORTED_SDK = 36 (aligned with app/build.gradle.kts compileSdk).
 *  - Requests above 36 are clamped down to 36.
 *  - Fallback order: requested → 36 → 35 → 34 → 33 (higher-to-lower).
 *    Using a higher android.jar is safe for compile time (aapt2 link clamps
 *    to targetSdk); lower SDKs are excluded because they'd lack newer APIs.
 *  - Integrity check: ZIP archive is actually opened and enumerated.
 *  - Corrupt files are deleted before trying the next candidate.
 */
class AndroidJarExtractor(private val context: Context) {

    companion object {
        private const val MIN_JAR_SIZE = 20_000_000L
        private const val MAX_SUPPORTED_SDK = 36
        private const val MIN_SUPPORTED_SDK = 21
    }

    fun extract(sdkVersion: Int): File {
        // FIX-BUG17: use coerceIn for both bounds, and log when fallback
        // SDK differs from the requested one (previously silent).
        val requested = sdkVersion.coerceIn(MIN_SUPPORTED_SDK, MAX_SUPPORTED_SDK)

        val candidates = (listOf(requested) + listOf(36, 35, 34, 33))
            .distinct()
            .filter { it in MIN_SUPPORTED_SDK..MAX_SUPPORTED_SDK }

        // ═══ PHASE 1: check already-extracted valid jars ═══
        for (sdk in candidates) {
            val existing = File(context.filesDir, "sdk/android-$sdk/android.jar")
            if (isValidJar(existing)) return existing
            if (existing.exists()) {
                try { existing.delete() } catch (_: Exception) { }
            }
        }

        // ═══ PHASE 2: extract from assets ═══
        for (sdk in candidates) {
            val out = File(context.filesDir, "sdk/android-$sdk/android.jar")
            if (tryExtract(sdk, out)) {
                if (sdk != requested) {
                    FileLogger.log(
                        "AndroidJarExtractor: requested SDK $requested, " +
                        "using SDK $sdk (fallback)")
                }
                return out
            }
        }

        throw IllegalStateException(
            "No valid android.jar found.\n" +
            "Tried SDKs: ${candidates.joinToString()}\n" +
            "Make sure assets/sdk/android-XX/android.jar exist and are valid."
        )
    }

    private fun tryExtract(sdk: Int, out: File): Boolean {
        val assetPaths = listOf(
            "sdk/android-$sdk/android.jar",
            "sdk/platforms/android-$sdk/android.jar"
        )

        for (assetPath in assetPaths) {
            try {
                out.parentFile?.mkdirs()
                if (out.exists()) out.delete()

                context.assets.open(assetPath).use { input ->
                    out.outputStream().use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }

                if (isValidJar(out)) {
                    out.setReadable(true, false)
                    return true
                } else {
                    try { out.delete() } catch (_: Exception) { }
                }
            } catch (e: Exception) {
                try { out.delete() } catch (_: Exception) { }
                continue
            }
        }
        return false
    }

    /**
     * Valid = exists + big enough + can be opened as a real ZIP archive.
     */
    private fun isValidJar(file: File): Boolean {
        if (!file.exists()) return false
        if (file.length() < MIN_JAR_SIZE) return false
        return try {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var count = 0
                while (entries.hasMoreElements()) {
                    entries.nextElement()
                    count++
                    if (count > 5) break
                }
                count > 0
            }
        } catch (e: Throwable) {
            false
        }
    }
}
