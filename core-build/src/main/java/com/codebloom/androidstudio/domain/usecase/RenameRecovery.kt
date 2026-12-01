package com.codebloom.androidstudio.domain.usecase

import android.content.Context
import com.codebloom.androidstudio.common.ext.projectsDir
import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * Recovery rename
 * App.onCreate()
 * marker → rename
 * ═══ ═══
 * 1. backup + projectDir → projectDir backup restore
 * 2. backup + projectDir → backup restore
 * 3. backup + projectDir → marker
 * 4. → marker
 */
object RenameRecovery {

    data class Result(
        val recovered: List<String>,
        val failed: List<String>,
        val cleanedUp: List<String>
    )

    fun runIfNeeded(context: Context): Result {
        val projectsRoot = try { context.projectsDir } catch (_: Exception) { null }
            ?: return Result(emptyList(), emptyList(), emptyList())

        val markers = RenameOperationMarker.findAll(projectsRoot)
        if (markers.isEmpty()) return Result(emptyList(), emptyList(), emptyList())

        val recovered = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val cleanedUp = mutableListOf<String>()

        for (marker in markers) {
            val snapshot = RenameOperationMarker.read(marker)
            if (snapshot == null) {
                try { marker.delete() } catch (_: Exception) { }
                continue
            }

            try {
                val outcome = recoverOne(snapshot)
                when (outcome) {
                    RecoverOutcome.Restored -> recovered.add(snapshot.projectName)
                    RecoverOutcome.SuccessfulLeftover -> cleanedUp.add(snapshot.projectName)
                    RecoverOutcome.NothingToDo -> { /* silent */ }
                }
                FileLogger.log("Recovery[$outcome]: ${snapshot.projectName}")
            } catch (e: Exception) {
                failed.add(snapshot.projectName)
                FileLogger.logError("Recovery FAILED for ${snapshot.projectName}", e)
            }

            try { marker.delete() } catch (_: Exception) { }
        }

        return Result(recovered, failed, cleanedUp)
    }

    private enum class RecoverOutcome {
        Restored,  // backup
        SuccessfulLeftover,  // marker
        NothingToDo  //
    }

    private fun recoverOne(snapshot: RenameOperationMarker.Snapshot): RecoverOutcome {
        val projectDir = File(snapshot.projectPath)
        val backupDir = File(snapshot.backupPath)
        // FIX-04: clean orphan renamed folder
        snapshot.newDirPath?.takeIf { it.isNotBlank() }?.let { p ->
            val orphan = File(p)
            if (orphan.exists() && orphan != projectDir && orphan != backupDir) {
                try { orphan.deleteRecursively() } catch (_: Exception) { }
            }
        }

        // ─── backup ───
        if (backupDir.exists() && backupDir.isDirectory) {
            // working copy
            if (projectDir.exists()) {
                projectDir.deleteRecursively()
            }

            if (backupDir.renameTo(projectDir)) {
                return RecoverOutcome.Restored
            }

            // Fallback: copy + delete
            backupDir.copyRecursively(projectDir, overwrite = true)
            backupDir.deleteRecursively()
            return RecoverOutcome.Restored
        }

        // ─── backup projectDir ───
        // marker.delete()
        if (projectDir.exists() && projectDir.isDirectory) {
            return RecoverOutcome.SuccessfulLeftover
        }

        // ─── ───
        return RecoverOutcome.NothingToDo
    }
}
