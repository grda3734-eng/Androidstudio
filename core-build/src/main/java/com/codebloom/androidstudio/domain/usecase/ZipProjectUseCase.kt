package com.codebloom.androidstudio.domain.usecase

import android.content.Context
import com.codebloom.androidstudio.domain.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * ZIP cache
 * build / .ide / .gradle / .git
 */
class ZipProjectUseCase(private val context: Context) {

    // FIX03: keep .ide/project.json (metadata), exclude only build caches
    private val excludedNames = setOf("build", ".gradle", ".git")

    suspend operator fun invoke(project: Project): File = withContext(Dispatchers.IO) {
        val src = File(project.path)
        if (!src.exists() || !src.isDirectory) {
            throw IllegalStateException("Project folder not found: ${project.path}")
        }

        val outDir = File(context.cacheDir, "shared_projects").apply { mkdirs() }
        outDir.listFiles()?.forEach { it.delete() }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = project.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val zipFile = File(outDir, "${safeName}_$stamp.zip")
        if (zipFile.exists()) zipFile.delete()

        val basePath = src.absolutePath
        val files = src.walkTopDown()
            .filter { it.isFile }
            .filterNot { isExcluded(it, basePath) }
            .toList()

        if (files.isEmpty()) throw IllegalStateException("Project is empty")

        ZipOutputStream(zipFile.outputStream().buffered()).use { zos ->
            files.forEach { f ->
                val rel = f.absolutePath
                    .removePrefix(basePath)
                    .removePrefix(File.separator)
                    .replace('\\', '/')
                zos.putNextEntry(ZipEntry(rel))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }

        if (!zipFile.exists() || zipFile.length() == 0L) {
            throw IllegalStateException("Failed to create zip")
        }
        zipFile
    }

    private fun isExcluded(file: File, basePath: String): Boolean {
        var cur: File? = file
        while (cur != null && cur.absolutePath != basePath) {
            if (cur.name in excludedNames) return true
            // FIX03: keep project.json, skip other .ide contents
            if (cur.name == ".ide" && file.name != "project.json") return true
            cur = cur.parentFile
        }
        return false
    }
}
