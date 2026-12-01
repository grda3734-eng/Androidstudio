package com.codebloom.androidstudio.domain.usecase

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.data.repository.ProjectRepository
import com.codebloom.androidstudio.data.repository.SessionRepository
import com.codebloom.androidstudio.domain.model.JavaVersion
import com.codebloom.androidstudio.domain.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Project Settings" — v3 (marker-aware)
 * ═══ ═══
 * 1. Marker file BEFORE → kill recovery startup
 * 2. Backup swap (rename + copy) → fail backup
 * 3. Backup deterministic (timestamp) → recovery
 * 4. heavy dirs backup →
 * 5. marker.clear() → recovery
 * ═══ ═══
 * write marker → rename to backup → copy working → → repo.save
 *   → clear marker → delete backup
 * ═══ marker rename═══
 * rename marker.write projectDir marker
 * → recovery marker
 */
class UpdateProjectSettingsUseCase(
    private val context: Context,
    private val repo: ProjectRepository,
    private val sessionRepo: SessionRepository
) {

    private val BACKUP_SKIP_DIRS = setOf(
        "build", ".gradle", ".git", ".svn", ".hg", ".ide", ".kotlin", "captures", ".cxx",
        "node_modules", ".cxx", ".externalNativeBuild"
    )

    companion object {
        private const val BACKUP_SUFFIX = ".backup"
    }

    sealed class Result {
        data class Success(
            val updated: Project,
            val report: PackageRenamer.Report?
        ) : Result()
        data class Failure(val message: String) : Result()
    }

    suspend operator fun invoke(
        project: Project,
        newName: String,
        newPackage: String,
        newMinSdk: Int,
        newTargetSdk: Int,
        newVersionCode: Int,
        newVersionName: String,
        newJavaVersion: JavaVersion = JavaVersion.DEFAULT,
        newViewBinding: Boolean = false
    ): Result = withContext(Dispatchers.IO) {

        // ─── 1. Validation ───
        val trimmedName = newName.trim()
        val trimmedPkg = newPackage.trim()

        if (trimmedName.isBlank())
            return@withContext Result.Failure("Project name cannot be empty")
        if (trimmedName.length > 60)
            return@withContext Result.Failure("Project name too long (max 60)")
        if (!PackageRenamer.isValidPackage(trimmedPkg))
            return@withContext Result.Failure("Invalid package name")
        if (newMinSdk > newTargetSdk)
            return@withContext Result.Failure("Min SDK > Target SDK")
        if (newMinSdk < 21 || newTargetSdk > 34)
            return@withContext Result.Failure("SDK out of range (21-34)")

        val trimmedVersionName = newVersionName.trim()
        if (newVersionCode < 1)
            return@withContext Result.Failure("Version Code must be at least 1")
        if (newVersionCode > 2_100_000_000)
            return@withContext Result.Failure("Version Code too large (max 2,100,000,000)")
        if (trimmedVersionName.isBlank())
            return@withContext Result.Failure("Version Name cannot be empty")
        if (trimmedVersionName.length > 100)
            return@withContext Result.Failure("Version Name too long (max 100 chars)")

        val projectDir = File(project.path)
        if (!projectDir.exists() || !projectDir.isDirectory)
            return@withContext Result.Failure("Project folder not found")

        val nameChanged = trimmedName != project.name
        val pkgChanged = trimmedPkg != project.packageName
        val sdkChanged = newMinSdk != project.minSdk || newTargetSdk != project.targetSdk
        val javaChanged = newJavaVersion.name != project.javaVersion
        val versionChanged = newVersionCode != project.versionCode ||
                            trimmedVersionName != project.versionName
        val featureChanged = newViewBinding != project.viewBindingEnabled

        if (!nameChanged && !pkgChanged && !sdkChanged && !javaChanged &&
            !versionChanged && !featureChanged)
            return@withContext Result.Success(project, null)

        // ─── 2. Backup setup ───
        val parent = projectDir.parentFile
            ?: return@withContext Result.Failure("Project has no parent folder")

        val backupDir = File(parent, "${projectDir.name}$BACKUP_SUFFIX")

        // backup →
        if (backupDir.exists()) {
            return@withContext Result.Failure(
                "Backup folder already exists: ${backupDir.name}\n" +
                "Restart the app to auto-recover, or delete it manually."
            )
        }

        // ─── 3. Write marker BEFORE any change ───
        // FIX-BUG10: if the marker write fails, abort — proceeding without
        // a recovery marker means a process kill mid-rename leaves the
        // project in a corrupted state that RenameRecovery cannot fix.
        if (!RenameOperationMarker.write(
                projectDir = projectDir,
                backupDir = backupDir,
                oldPkg = project.packageName,
                newPkg = trimmedPkg
            )) {
            return@withContext Result.Failure(
                "Cannot write recovery marker. Storage may be full or read-only. " +
                "Aborting to protect your project."
            )
        }

        // ─── 4. Swap: projectDir → backupDir ───
        if (!projectDir.renameTo(backupDir)) {
            RenameOperationMarker.clear(projectDir)
            return@withContext Result.Failure(
                "Cannot create backup (rename failed). " +
                "Make sure no build is running and storage is not full."
            )
        }

        // ─── 5. Working copy: backupDir → projectDir ───
        try {
            copySkippingHeavy(backupDir, projectDir)
        } catch (e: Exception) {
            try { backupDir.renameTo(projectDir) } catch (_: Exception) { }
            RenameOperationMarker.clear(projectDir)
            return@withContext Result.Failure(
                "Backup copy failed: ${e.message ?: "unknown"}"
            )
        }

        var orphanDir: java.io.File? = null  // FIX-02
        // ─── 6. Apply changes ───
        try {
            var renameReport: PackageRenamer.Report? = null

            if (pkgChanged) {
                val result = PackageRenamer.rename(
                    projectDir = projectDir,
                    oldPackage = project.packageName,
                    newPackage = trimmedPkg
                )
                if (result.isFailure) {
                    throw IllegalStateException(
                        "Package rename failed: ${result.exceptionOrNull()?.message}"
                    )
                }
                renameReport = result.getOrNull()
            }

            if (nameChanged) {
                StringsXmlEditor.updateAppName(projectDir, trimmedName)
            }

            // ─── 7. Persist project.json ───
            var updated = project.copy(
                name = trimmedName,
                packageName = trimmedPkg,
                minSdk = newMinSdk,
                targetSdk = newTargetSdk,
                javaVersion = newJavaVersion.name,
                versionCode = newVersionCode,
                versionName = trimmedVersionName,
                viewBindingEnabled = newViewBinding,
                updatedAt = System.currentTimeMillis()
            )

            // ─── 7b. Rename physical folder if name changed ───
            var finalDir = projectDir
            if (nameChanged) {
                val parentDir = projectDir.parentFile
                    ?: throw IllegalStateException("Project has no parent folder")
                val newDir = File(parentDir, trimmedName)
                if (newDir.exists()) {
                    throw IllegalStateException("Folder already exists: " + trimmedName)
                }
                orphanDir = newDir  // FIX-02: set AFTER existence check
                if (!projectDir.renameTo(newDir)) {
                    projectDir.copyRecursively(newDir, overwrite = false)
                    if (!projectDir.deleteRecursively()) {
                        throw IllegalStateException("Renamed copy but could not delete original")
                    }
                }
                updated = updated.copy(path = newDir.absolutePath)
                finalDir = newDir
            }

            // ─── Persist project.json at final location ───
            repo.save(updated)

            // ─── 8. SUCCESS — clear marker first (important!) ───
            // FIX-BUG7: the marker was created for the ORIGINAL project dir
            // name (before any rename). projectDir retains that original
            // name even though the directory at projectDir.path no longer
            // exists (it was moved to backupDir, then working copy, then
            // maybe finalDir). We must call clear(projectDir), not
            // clear(finalDir), or the marker file is left on disk.
            RenameOperationMarker.clear(projectDir)

            // ─── 9. Cleanup backup + smart-clean state ───
            try {
                File(finalDir, ".ide/smart-clean.state").delete()
            } catch (_: Exception) { }
            try { backupDir.deleteRecursively() } catch (_: Exception) { }

            Result.Success(updated, renameReport)
        } catch (e: Exception) {
            // ─── Rollback ───
            val failMsg = e.message ?: "Unknown error"
            FileLogger.logError("Rename failed, rolling back", e)
            try {
                orphanDir?.takeIf { it.exists() && it != projectDir && it != backupDir }?.deleteRecursively()
            } catch (_: Exception) { }

            try {
                if (projectDir.exists()) projectDir.deleteRecursively()
                if (!backupDir.renameTo(projectDir)) {
                    return@withContext Result.Failure(
                        "Rollback rename failed! Your data is safe in: " +
                        "${backupDir.absolutePath}\nOriginal error: $failMsg"
                    )
                }
                RenameOperationMarker.clear(projectDir)
            } catch (rollbackErr: Exception) {
                // Backup —
                return@withContext Result.Failure(
                    "Rollback failed: ${rollbackErr.message}\n" +
                    "Backup: ${backupDir.absolutePath}\n" +
                    "Original error: $failMsg"
                )
            }

            Result.Failure(failMsg)
        }
    }

    private fun copySkippingHeavy(src: File, dst: File) {
        if (!dst.exists()) dst.mkdirs()

        src.listFiles()?.forEach { file ->
            if (file.isDirectory && file.name in BACKUP_SKIP_DIRS) return@forEach
            val target = File(dst, file.name)
            if (file.isDirectory) {
                copySkippingHeavy(file, target)
            } else {
                file.copyTo(target, overwrite = true)
            }
        }
    }
}
