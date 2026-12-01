package com.codebloom.androidstudio.domain.build.incremental

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.toolchain.d8.D8CompilerV2
import com.codebloom.androidstudio.toolchain.d8.DesugarConfig
import java.io.File

/**
 * IncrementalDexCompiler v3 — UNIFIED.
 *
 * به جای کامپایل جداگانه‌ی هر کتابخانه (که باعث تولید ۵۰+ فایل dex می‌شد)،
 * همه‌ی class files و library jars رو یک‌جا به D8 می‌فرستیم.
 * D8 خودش multidex رو با کمترین تعداد فایل مدیریت می‌کنه.
 */
class IncrementalDexCompiler(
    @Suppress("UNUSED_PARAMETER") private val libraryCacheDir: File
) {
    data class Result(
        val success: Boolean,
        val output: String,
        val finalDexFiles: List<File>,
        val mappingFile: File?,
        val stats: Stats
    )

    data class Stats(
        val libraryDexHits: Int = 0,
        val libraryDexMisses: Int = 0,
        val appDexCount: Int = 0,
        val totalDurationMs: Long = 0,
        val releaseMode: Boolean = false
    )

    fun compile(
        appClassFiles: List<File>,
        libraryJars: List<File>,
        libraryClassesJars: List<File>,
        outputDir: File,
        androidJar: File,
        minApi: Int = 24,
        proguardRules: File? = null,
        extraRules: List<File> = emptyList(),
        releaseMode: Boolean = false,
        mappingOutput: File? = null,
        desugarConfig: DesugarConfig.Files? = null,
        // FIX-BUG08: PROVIDED-scope jars must be on D8/R8's classpath so
        // their types can be resolved during dexing — they are NOT dexed
        // (they'll be missing at runtime, which is the PROVIDED contract).
        classpathJars: List<File> = emptyList()
    ): Result {
        val start = System.currentTimeMillis()
        outputDir.mkdirs()

        // Clean old dex files
        try {
            outputDir.listFiles()?.filter {
                it.isFile && it.name.matches(Regex("classes\\d*\\.dex"))
            }?.forEach { it.delete() }
        } catch (_: Exception) { }

        return try {
            val r = D8CompilerV2().compile(
                classFiles = appClassFiles,
                libraryJars = libraryJars,
                libraryClassesJars = libraryClassesJars,
                outputDir = outputDir,
                androidJar = androidJar,
                minApi = minApi,
                proguardRules = proguardRules,
                extraRules = extraRules,
                releaseMode = releaseMode,
                mappingOutput = mappingOutput,
                desugarConfig = desugarConfig,
                classpathJars = classpathJars  // FIX-BUG08
            )

            val dur = System.currentTimeMillis() - start
            if (r.success) {
                FileLogger.log("UnifiedDex: ${r.dexFiles.size} file(s) produced in ${dur}ms")
                Result(
                    success = true,
                    output = "UnifiedDex: ${r.dexFiles.size} file(s)",
                    finalDexFiles = r.dexFiles,
                    mappingFile = r.mappingFile,
                    stats = Stats(
                        appDexCount = r.dexFiles.size,
                        totalDurationMs = dur,
                        releaseMode = releaseMode
                    )
                )
            } else {
                Result(
                    success = false,
                    output = "D8 failed: ${r.output.take(1500)}",
                    finalDexFiles = emptyList(),
                    mappingFile = null,
                    stats = Stats(totalDurationMs = dur, releaseMode = releaseMode)
                )
            }
        } catch (e: Throwable) {
            Result(
                success = false,
                output = "D8 exception: ${e.message}",
                finalDexFiles = emptyList(),
                mappingFile = null,
                stats = Stats(totalDurationMs = System.currentTimeMillis() - start)
            )
        }
    }
}
