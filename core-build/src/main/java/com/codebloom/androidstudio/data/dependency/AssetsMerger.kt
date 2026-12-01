package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * assets AAR+ app
 * App wins on conflict.
 */
object AssetsMerger {
    data class Result(val mergedDir: File, val count: Int, val conflicts: List<String>)

    fun merge(
        appAssets: File?,
        aars: List<AarExtractor.ExtractedAar>,
        outputDir: File
    ): Result {
        if (outputDir.exists()) outputDir.deleteRecursively()
        outputDir.mkdirs()

        val conflicts = mutableListOf<String>()
        var count = 0

        // AAR
        for (aar in aars) {
            val src = aar.assetsDir ?: continue
            if (!src.exists()) continue
            try { count += copyDir(src, outputDir, conflicts, override = false) }
            catch (e: Exception) {
                FileLogger.logError("Assets merge failed for ${aar.key}", e)
            }
        }
        // app (override)
        if (appAssets != null && appAssets.exists()) {
            try { count += copyDir(appAssets, outputDir, conflicts, override = true) }
            catch (e: Exception) { FileLogger.logError("App assets merge failed", e) }
        }

        return Result(outputDir, count, conflicts)
    }

    private fun copyDir(
        src: File, dst: File, conflicts: MutableList<String>, override: Boolean
    ): Int {
        var count = 0
        src.walkTopDown().forEach { f ->
            if (!f.isFile) return@forEach
            val rel = f.absolutePath.removePrefix(src.absolutePath).removePrefix("/")
            val target = File(dst, rel)
            if (target.exists()) {
                if (override) {
                    target.delete()
                    target.parentFile?.mkdirs()
                    f.copyTo(target, overwrite = true)
                    conflicts.add("$rel (app overrides)")
                } else conflicts.add("$rel (kept first)")
            } else {
                target.parentFile?.mkdirs()
                f.copyTo(target, overwrite = true)
            }
            count++
        }
        return count
    }
}
