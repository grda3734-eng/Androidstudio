package com.codebloom.androidstudio.domain.usecase.export

import android.content.Context
import android.os.Environment
import com.codebloom.androidstudio.common.ext.projectsDir
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExportProjectUseCase(private val context: Context) {

    suspend operator fun invoke(project: Project, options: ExportOptions): Result<File> = withContext(Dispatchers.IO) {
        try {
            val projectDir = File(project.path)
            if (!projectDir.exists()) return@withContext Result.failure(Exception("Project not found"))

            // FIX-API29: use projectsDir (handles Android 10 app-specific storage)
            val exportDir = File(context.projectsDir, "exports")
            if (!exportDir.exists()) exportDir.mkdirs()

            val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val ext = if (options.format == ExportFormat.GRADLE_PROJECT) "zip" else "caproj"
            val outFile = File(exportDir, "${safeName}.${ext}")

            // ZipOutputStream
            if (outFile.exists()) outFile.delete()

            ZipOutputStream(outFile.outputStream().buffered()).use { zos ->
                // 1.
                projectDir.walkTopDown().forEach { file ->
                    if (!file.isFile) return@forEach
                    val relPath = file.absolutePath.removePrefix(projectDir.absolutePath).removePrefix(File.separator).replace('\\', '/')

                    if (relPath.startsWith("build/") || relPath.startsWith(".gradle/") || relPath.startsWith(".git/")) return@forEach
                    // Gradle`.ide`)
                    if (options.format == ExportFormat.GRADLE_PROJECT && relPath.startsWith(".ide/")) return@forEach

                    zos.putNextEntry(ZipEntry(relPath))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                // 2.
                if (options.format == ExportFormat.GRADLE_PROJECT) {
                    addStringToZip(zos, "settings.gradle.kts", GradleGenerator.generateSettingsGradle(project))
                    addStringToZip(zos, "gradle.properties", GradleGenerator.generateGradleProperties())
                    addStringToZip(zos, "build.gradle.kts", "// Root build file\nplugins {\n    id(\"com.android.application\") version \"8.2.0\" apply false\n}")
                    addStringToZip(zos, "app/build.gradle.kts", GradleGenerator.generateBuildGradle(project))
                    addStringToZip(zos, "app/proguard-rules.pro", "# Add project specific ProGuard rules here.")
                } else {
                    val meta = JSONObject().apply {
                        put("author", options.author)
                        put("description", options.description)
                        put("exportedAt", System.currentTimeMillis())
                        put("ideVersion", "1.0")
                    }
                    addStringToZip(zos, "export_meta.json", meta.toString(2))
                }

                // 3.
                if (options.bundleDependencies) {
                    val cacheDir = File(context.filesDir, "deps-cache")
                    if (cacheDir.exists()) {
                        cacheDir.walkTopDown().forEach { file ->
                            if (!file.isFile) return@forEach
                            val relPath = "deps-cache/" + file.absolutePath.removePrefix(cacheDir.absolutePath).removePrefix(File.separator).replace('\\', '/')
                            zos.putNextEntry(ZipEntry(relPath))
                            file.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            }

            FileLogger.log("Exported successfully: ${outFile.absolutePath}")
            Result.success(outFile)
        } catch (e: Exception) {
            FileLogger.logError("Export failed", e)
            Result.failure(e)
        }
    }

    private fun addStringToZip(zos: ZipOutputStream, path: String, content: String) {
        zos.putNextEntry(ZipEntry(path))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }
}
