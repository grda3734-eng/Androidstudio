package com.codebloom.androidstudio.domain.usecase

import java.io.File
import java.util.Properties

/**
 * Marker Package Rename
 * - rename kill
 * marker
 *  `<projectsDir>/.<projectName>.rename-in-progress`
 * (rename
 */
internal object RenameOperationMarker {

    private const val SUFFIX = ".rename-in-progress"

    data class Snapshot(
        val projectPath: String,
        val projectName: String,
        val newDirPath: String?,  // FIX-04
        val backupPath: String,
        val oldPackage: String,
        val newPackage: String,
        val startedAt: Long
    )

    /**
     * Write marker BEFORE any filesystem change.
     * @return true on success, false on any I/O error.
     *
     * FIX-BUG10: the previous implementation swallowed every failure with a
     * top-level try/catch, so the caller (UpdateProjectSettingsUseCase) kept
     * renaming/backup-ing even when the recovery marker was never written.
     * If the process was killed mid-rename, RenameRecovery had no marker to
     * recover from — the project stayed in the backup/半-working state.
     * We now return a Boolean so the caller can abort cleanly.
     */
    fun write(
        projectDir: File,
        backupDir: File,
        oldPkg: String,
        newPkg: String,
        newDirPath: String? = null  // FIX-04
    ): Boolean {
        return try {
            val marker = markerFileFor(projectDir)
            val props = Properties().apply {
                setProperty("projectPath", projectDir.absolutePath)
                setProperty("projectName", projectDir.name)
                setProperty("backupPath", backupDir.absolutePath)
                setProperty("newDirPath", newDirPath ?: "")
                setProperty("oldPackage", oldPkg)
                setProperty("newPackage", newPkg)
                setProperty("startedAt", System.currentTimeMillis().toString())
            }
            marker.outputStream().use { props.store(it, "Package rename in progress") }
            true
        } catch (e: Exception) {
            com.codebloom.androidstudio.common.logger.FileLogger.logError(
                "RenameOperationMarker.write failed — aborting rename", e
            )
            false
        }
    }

    /** Remove marker (after success or rollback). */
    fun clear(projectDir: File) {
        try { markerFileFor(projectDir).delete() } catch (_: Exception) { }
    }

    /** Read the contents of a marker. */
    fun read(marker: File): Snapshot? {
        return try {
            if (!marker.exists()) return null
            val props = Properties()
            marker.inputStream().use { props.load(it) }
            val projectPath = props.getProperty("projectPath") ?: return null
            Snapshot(
                projectPath = projectPath,
                projectName = props.getProperty("projectName") ?: "",
                newDirPath = props.getProperty("newDirPath")?.takeIf { it.isNotBlank() },
                backupPath = props.getProperty("backupPath") ?: "",
                oldPackage = props.getProperty("oldPackage") ?: "",
                newPackage = props.getProperty("newPackage") ?: "",
                startedAt = props.getProperty("startedAt")?.toLongOrNull() ?: 0L
            )
        } catch (_: Exception) { null }
    }

    /** All markers in the projects root. */
    fun findAll(projectsRoot: File): List<File> {
        return try {
            projectsRoot.listFiles()
                ?.filter { it.isFile && it.name.startsWith(".") && it.name.endsWith(SUFFIX) }
                ?: emptyList()
        } catch (_: Exception) { emptyList() }
    }

    private fun markerFileFor(projectDir: File): File {
        val parent = projectDir.parentFile ?: projectDir
        return File(parent, ".${projectDir.name}$SUFFIX")
    }
}
