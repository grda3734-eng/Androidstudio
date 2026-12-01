package com.codebloom.androidstudio.domain.build.cache

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

object CacheHealth {
    data class Issue(val path: String, val reason: String, val dir: File)
    data class Report(val issues: List<Issue>, val totalEntries: Int, val healthyEntries: Int) {
        val hasIssues: Boolean get() = issues.isNotEmpty()
    }

    fun check(rootDir: File): Report {
        val issues = mutableListOf<Issue>()
        var total = 0; var healthy = 0
        if (!rootDir.exists() || !rootDir.isDirectory) return Report(emptyList(), 0, 0)
        try {
            rootDir.listFiles()?.forEach { cat ->
                if (!cat.isDirectory) return@forEach
                cat.listFiles()?.forEach { entry ->
                    if (!entry.isDirectory) return@forEach
                    if (entry.name.startsWith(".tmp-")) {
                        issues.add(Issue(entry.absolutePath, "incomplete write", entry))
                        return@forEach
                    }
                    total++
                    if (!File(entry, ".complete").exists() || !File(entry, ".schema").exists()) {
                        issues.add(Issue(entry.absolutePath, "missing markers", entry))
                        return@forEach
                    }
                    val payloadOk = entry.listFiles()?.any { f ->
                        !f.name.startsWith(".") && f.isFile && f.length() > 0
                    } ?: false
                    if (!payloadOk) {
                        issues.add(Issue(entry.absolutePath, "empty payload", entry))
                        return@forEach
                    }
                    healthy++
                }
            }
        } catch (e: Exception) { FileLogger.logError("CacheHealth.check", e) }
        return Report(issues, total, healthy)
    }

    fun heal(report: Report): Int {
        var removed = 0
        report.issues.forEach { i ->
            try {
                if (i.dir.deleteRecursively()) {
                    removed++; FileLogger.log("CacheHealth: removed ${i.path} (${i.reason})")
                }
            } catch (e: Exception) { FileLogger.logError("CacheHealth.heal", e) }
        }
        if (removed > 0) FileLogger.log("CacheHealth: healed $removed/${report.issues.size}")
        return removed
    }

    fun clearAll(rootDir: File): Boolean = try {
        if (rootDir.exists()) rootDir.deleteRecursively()
        rootDir.mkdirs(); true
    } catch (e: Exception) { FileLogger.logError("CacheHealth.clearAll", e); false }

    fun sizeBytes(rootDir: File): Long = try {
        if (!rootDir.exists()) 0L
        else rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Exception) { 0L }

    fun entryCount(rootDir: File): Int = try {
        if (!rootDir.exists()) 0
        else rootDir.listFiles()?.filter { it.isDirectory }?.sumOf { c ->
            c.listFiles()?.count { it.isDirectory && !it.name.startsWith(".tmp-") } ?: 0
        } ?: 0
    } catch (_: Exception) { 0 }
}
