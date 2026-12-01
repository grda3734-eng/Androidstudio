package com.codebloom.androidstudio.domain.usecase


import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * TrashManager — safe, resilient project deletion.
 *
 * Flow:
 *   1) moveToTrash(projectDir)  -> atomic rename to .trash/<name>_<ts>  (~50 ms)
 *   2) progressiveDelete(trash) -> iterative delete of the trash folder  (~40 s)
 *   3) cleanupStaleTrash(root)  -> at app startup, remove orphan trash   (~instant per folder)
 *
 * Why rename-first?
 *   - Rename on the same volume is atomic (POSIX), so the project "disappears"
 *     instantly from the normal location.
 *   - If the app is killed mid-cleanup, no partial state remains in the
 *     projects directory. The startup cleanup wipes the trash folder.
 *   - This makes the user-facing operation feel instant while the actual
 *     byte-level cleanup happens in the background.
 */
object TrashManager {

    const val TRASH_DIR = ".trash"
    private const val STALE_AGE_MS = 60_000L  // consider >1 min stale at startup

    /**
     * Rename [projectDir] into `<parent>/.trash/<name>_<timestamp>`.
     * @return the trash location on success, null if rename failed.
     */
    fun moveToTrash(projectDir: File): File? {
        if (!projectDir.exists() || !projectDir.isDirectory) {
            FileLogger.log("TrashManager: project dir missing: ${projectDir.absolutePath}")
            return null
        }
        val parent = projectDir.parentFile ?: return null
        val trashRoot = File(parent, TRASH_DIR).apply { mkdirs() }

        val timestamp = System.currentTimeMillis()
        val safeName = projectDir.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(trashRoot, "${safeName}_$timestamp")

        return try {
            if (projectDir.renameTo(target)) {
                FileLogger.log("TrashManager: moved '${projectDir.name}' -> '${target.name}'")
                target
            } else {
                FileLogger.log("TrashManager: rename failed for '${projectDir.name}'")
                null
            }
        } catch (e: Exception) {
            FileLogger.logError("TrashManager.moveToTrash failed", e)
            null
        }
    }

    /**
     * Delete every file inside [dir], tolerating failures.
     * Returns number of files removed.
     */
    fun progressiveDelete(dir: File): Int {
        if (!dir.exists()) return 0
        var count = 0
        try {
            dir.walkBottomUp()
                .onFail { f, e ->
                    FileLogger.log("TrashManager: skip ${f.name}: ${e.message}")
                }
                .forEach { f ->
                    try {
                        if (f.delete()) count++
                    } catch (_: Exception) { }
                }
        } catch (e: Exception) {
            FileLogger.logError("TrashManager.progressiveDelete failed", e)
        }
        return count
    }

    /**
     * Startup cleanup: remove trash folders older than STALE_AGE_MS.
     * Called from App.onCreate() on a background dispatcher.
     */
    fun cleanupStaleTrash(projectsDir: File) {
        try {
            val trashRoot = File(projectsDir, TRASH_DIR)
            if (!trashRoot.exists() || !trashRoot.isDirectory) return

            val cutoff = System.currentTimeMillis() - STALE_AGE_MS
            var cleaned = 0
            trashRoot.listFiles()?.forEach { entry ->
                if (!entry.isDirectory) {
                    // also delete stale files
                    if (entry.lastModified() < cutoff) {
                        if (entry.delete()) cleaned++
                    }
                    return@forEach
                }
                if (entry.lastModified() < cutoff) {
                    try {
                        progressiveDelete(entry)
                        cleaned++
                    } catch (_: Exception) { }
                }
            }
            if (cleaned > 0) {
                FileLogger.log("TrashManager: cleaned $cleaned stale trash entries")
            }
        } catch (e: Exception) {
            FileLogger.logError("TrashManager.cleanupStaleTrash failed", e)
        }
    }
}
