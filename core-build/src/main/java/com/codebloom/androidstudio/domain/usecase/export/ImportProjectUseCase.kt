package com.codebloom.androidstudio.domain.usecase.export

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.codebloom.androidstudio.common.ext.projectsDir
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.data.repository.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

class ImportProjectUseCase(
    private val context: Context,
    private val repo: ProjectRepository
) {

    data class ImportMetadata(
        val projectName: String,
        val packageName: String,
        val minSdk: Int,
        val targetSdk: Int,
        val author: String,
        val description: String,
        val fileCount: Int,
        val tempDir: File,
        val originalFileName: String
    )

    /**
     */
    suspend fun analyze(uri: Uri, originalFileName: String): Result<ImportMetadata> = withContext(Dispatchers.IO) {
        try {
            // FIX-API29: use projectsDir (handles Android 10 app-specific storage)
            val projectsRoot = context.projectsDir
            if (!projectsRoot.exists()) projectsRoot.mkdirs()

            val tempDir = File(projectsRoot, ".import_temp_${System.currentTimeMillis()}")
            tempDir.mkdirs()

            var fileCount = 0

            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                ZipInputStream(inputStream.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        val targetFile = File(tempDir, name)
                        // Zip Slip
                        if (!targetFile.canonicalPath.startsWith(tempDir.canonicalPath)) {
                            throw SecurityException("Zip path traversal detected: $name")
                        }

                        if (entry.isDirectory) {
                            targetFile.mkdirs()
                        } else {
                            targetFile.parentFile?.mkdirs()
                            targetFile.outputStream().use { out -> zis.copyTo(out) }
                            fileCount++
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            val projectJsonFile = File(tempDir, ".ide/project.json")
            if (!projectJsonFile.exists()) {
                tempDir.deleteRecursively()
                return@withContext Result.failure(Exception("Invalid .caproj package: project.json not found"))
            }
            val pJson = JSONObject(projectJsonFile.readText())

            var author = ""
            var description = ""
            val metaFile = File(tempDir, "export_meta.json")
            if (metaFile.exists()) {
                val meta = JSONObject(metaFile.readText())
                author = meta.optString("author", "")
                description = meta.optString("description", "")
            }

            val metadata = ImportMetadata(
                projectName = pJson.optString("name", "Unknown"),
                packageName = pJson.optString("packageName", "unknown.package"),
                minSdk = pJson.optInt("minSdk", 21),
                targetSdk = pJson.optInt("targetSdk", 34),
                author = author,
                description = description,
                fileCount = fileCount,
                tempDir = tempDir,
                originalFileName = originalFileName
            )
            Result.success(metadata)
        } catch (e: Exception) {
            FileLogger.logError("Import analyze failed", e)
            Result.failure(e)
        }
    }

    /**
     */
    suspend fun commit(metadata: ImportMetadata): Result<File> = withContext(Dispatchers.IO) {
        try {
            // FIX-BUG6: use context.projectsDir (handles Android 10 app-specific storage)
            val projectsRoot = context.projectsDir.apply { mkdirs() }
            var finalDirName = metadata.projectName.replace(Regex("[^A-Za-z0-9_-]"), "_")
            if (finalDirName.isBlank()) finalDirName = "ImportedProject"

            var finalDir = File(projectsRoot, finalDirName)
            var counter = 1
            while (finalDir.exists()) {
                finalDir = File(projectsRoot, "${finalDirName}_$counter")
                counter++
            }

            val importedCache = File(metadata.tempDir, "deps-cache")
            if (importedCache.exists()) {
                val globalCache = File(context.filesDir, "deps-cache")
                globalCache.mkdirs()
                try {
                    // FIX-IMPORT-CACHE: overwrite = true to prevent crash
                    // when the imported project uses dependencies that are
                    // already in the global cache. Since cache paths are based
                    // on SHA-1 hashes, overwriting is safe.
                    importedCache.copyRecursively(globalCache, overwrite = true)
                } catch (e: Exception) {
                    com.codebloom.androidstudio.common.logger.FileLogger.logError("Import cache merge failed", e)
                }
                importedCache.deleteRecursively()
            }

            if (!metadata.tempDir.renameTo(finalDir)) {
                metadata.tempDir.copyRecursively(finalDir, overwrite = true)
                metadata.tempDir.deleteRecursively()
            }

            repo.refresh()

            Result.success(finalDir)
        } catch (e: Exception) {
            FileLogger.logError("Import commit failed", e)
            Result.failure(e)
        }
    }

    fun cancelImport(tempDir: File) {
        try { tempDir.deleteRecursively() } catch (_: Exception) {}
    }
}
