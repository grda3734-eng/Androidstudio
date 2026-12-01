package com.codebloom.androidstudio.domain.usecase


import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * ProjectsDirCleaner — removes stray files/folders from the projects root.
 *
 * Safety:
 *   - Only touches entries directly inside `projectsDir` (non-recursive).
 *   - Preserves valid projects (directories with `.ide/project.json`).
 *   - Preserves special dirs: `.trash`, `exports`, `.import_temp_*`, any `.`-prefixed.
 *   - Stray entries are moved to `.trash` first, then cleaned by DeletionExecutor.
 *
 * Use case:
 *   A user manually copies a video into `AndroidStudioProjects/`. The IDE
 *   should not keep that file around forever — it isn't a project.
 */
object ProjectsDirCleaner {

    private val SPECIAL_DIR_NAMES = setOf("exports", ".trash")

    data class Report(
        val strayFiles: List<String>,
        val strayDirs: List<String>,
        val totalRemoved: Int
    )

    fun clean(projectsDir: File): Report {
        val strayFiles = mutableListOf<String>()
        val strayDirs = mutableListOf<String>()
        var removed = 0

        if (!projectsDir.exists() || !projectsDir.isDirectory) {
            return Report(emptyList(), emptyList(), 0)
        }

        val trashRoot = File(projectsDir, TrashManager.TRASH_DIR).apply { mkdirs() }

        projectsDir.listFiles()?.forEach { child ->
            if (isValidProject(child) || isSpecialEntry(child)) return@forEach

            val target = File(
                trashRoot,
                "stray_${sanitize(child.name)}_${System.currentTimeMillis()}"
            )
            val moved = try {
                if (child.renameTo(target)) true
                else try { child.deleteRecursively() } catch (_: Exception) { false }
            } catch (_: Exception) { false }

            if (moved) {
                removed++
                if (child.isDirectory) strayDirs.add(child.name) else strayFiles.add(child.name)
                // Fire-and-forget delete (no toast for stray cleanup)
                DeletionExecutor.submit(
                    projectName = child.name,
                    trashDir = target,
                    showToast = false
                )
            } else {
                FileLogger.log("ProjectsDirCleaner: failed to remove ${child.name}")
            }
        }

        if (removed > 0) {
            FileLogger.log("ProjectsDirCleaner: removed $removed stray entries " +
                "(files=$strayFiles dirs=$strayDirs)")
        }
        return Report(strayFiles, strayDirs, removed)
    }

    private fun isValidProject(file: File): Boolean {
        if (!file.isDirectory) return false
        return File(file, ".ide/project.json").exists()
    }

    private fun isSpecialEntry(file: File): Boolean {
        if (!file.isDirectory) return false
        val name = file.name
        return when {
            name in SPECIAL_DIR_NAMES -> true
            name.startsWith(".import_temp_") -> true
            name.startsWith(".") -> true
            else -> false
        }
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40)
}
