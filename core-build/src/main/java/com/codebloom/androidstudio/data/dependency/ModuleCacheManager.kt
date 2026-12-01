package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import java.io.File

/**
 * ModuleCacheManager — disk cache for .module (Gradle Metadata) files.
 *
 * Solves: PomParser.tryFetchModule() hits network for EVERY dependency on
 * EVERY build. Most Maven Central artifacts have no .module at all.
 *
 * Strategy:
 * - Positive cache: valid .module file stored on disk → zero network next time
 * - Negative cache: 404 marker stored → skip network for known-missing artifacts
 * - Cache is keyed by group:artifact:version (URL-independent)
 * - TTL: negative cache expires after 7 days (in case repo adds .module later)
 * - Positive cache never expires (immutable by Maven convention)
 */
class ModuleCacheManager(private val cacheRoot: File) {

    companion object {
        private const val NEGATIVE_TTL_MS = 7L * 24 * 3600 * 1000
    }

    private fun keyDir(req: DependencyRequest): File =
        File(cacheRoot, "${req.groupId.replace('.', '/')}/${req.artifactId}/${req.version}")

    private fun moduleFile(req: DependencyRequest): File =
        File(keyDir(req), "${req.artifactId}-${req.version}.module")

    private fun negativeMarker(req: DependencyRequest): File =
        File(keyDir(req), ".no-module")

    /** Return cached .module JSON or null */
    fun get(req: DependencyRequest): String? {
        val f = moduleFile(req)
        if (!f.exists() || f.length() == 0L) return null
        return try { f.readText() } catch (e: Exception) {
            FileLogger.logError("ModuleCache read fail", e); null
        }
    }

    /** Store positive hit */
    fun put(req: DependencyRequest, json: String) {
        try {
            val f = moduleFile(req)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, "${f.name}.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
        } catch (e: Exception) { FileLogger.logError("ModuleCache.put", e) }
    }

    /** Is artifact known to have no .module? */
    fun isKnownMissing(req: DependencyRequest): Boolean {
        val f = negativeMarker(req)
        if (!f.exists()) return false
        return try {
            val age = System.currentTimeMillis() - f.lastModified()
            if (age > NEGATIVE_TTL_MS) { f.delete(); false }
            else true
        } catch (_: Exception) { false }
    }

    /** Mark artifact as having no .module */
    fun markMissing(req: DependencyRequest) {
        try {
            val f = negativeMarker(req)
            f.parentFile?.mkdirs()
            f.writeText(System.currentTimeMillis().toString())
        } catch (_: Exception) { }
    }

    fun clear(): Int = try {
        val n = if (cacheRoot.exists()) cacheRoot.walkTopDown().count { it.isFile } else 0
        if (cacheRoot.exists()) cacheRoot.deleteRecursively()
        cacheRoot.mkdirs(); n
    } catch (_: Exception) { 0 }
}
