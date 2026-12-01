package com.codebloom.androidstudio.data.dependency

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import java.io.File
import java.security.MessageDigest

/**
 * DependencyCache v2 — backward compatible CacheLayout
 * API getArtifactFile, store, isCached, ...)
 * internally CacheLayout
 * <cache>/artifacts/<group>/<artifact>/<version>/<file>.jar
 * <cache>/files-2.1/<group>/<artifact>/<version>/<sha1>/<file>.jar
 * Fallback
 * layout layout
 */
class DependencyCache(private val context: Context) {

    companion object {
        private const val CACHE_DIR = "deps-cache"
        private const val LEGACY_ARTIFACTS_DIR = "artifacts"
    }

    private val root: File
        get() = File(context.filesDir, CACHE_DIR).apply { mkdirs() }

    private val layout: CacheLayout
        get() = CacheLayout(root)

    private val legacyArtifactsRoot: File
        get() = File(root, LEGACY_ARTIFACTS_DIR)

    // ═══════════════════════════════════════════════════════
    //  Query
    // ═══════════════════════════════════════════════════════

    fun artifactDir(req: DependencyRequest): File = layout.baseDir(req)

    fun getArtifactFile(req: DependencyRequest, type: ArtifactType): File? {
        val ext = extFor(type) ?: return null

        layout.findArtifact(req, ext)?.let { return it }

        val legacy = File(
            legacyArtifactsRoot,
            "${req.groupId.replace('.', '/')}/${req.artifactId}/${req.version}/" +
            "${req.artifactId}-${req.version}.$ext"
        )
        return legacy.takeIf { it.exists() && it.length() > 0 }
    }

    fun getPomFile(req: DependencyRequest): File? =
        getArtifactFile(req, ArtifactType.POM)

    fun isCached(req: DependencyRequest, type: ArtifactType): Boolean {
        val f = getArtifactFile(req, type) ?: return false
        return f.exists() && f.length() > 0
    }

    // ═══════════════════════════════════════════════════════
    //  Store
    // ═══════════════════════════════════════════════════════

    fun store(
        req: DependencyRequest,
        type: ArtifactType,
        data: ByteArray,
        expectedSha1: String? = null
    ): File? {
        return try {
            val ext = extFor(type) ?: return null
            val actualSha1 = sha1(data)

            if (expectedSha1 != null &&
                !actualSha1.equals(expectedSha1, ignoreCase = true)) {
                FileLogger.log("SHA1 mismatch for $req: " +
                    "expected=$expectedSha1 actual=$actualSha1")
                return null
            }

            layout.storeArtifact(
                req = req,
                data = data,
                extension = ext,
                sha1 = actualSha1,
                repositoryId = null
            )
        } catch (e: Exception) {
            FileLogger.logError("Cache store failed for $req", e)
            null
        }
    }

    fun storeFromFile(
        req: DependencyRequest,
        type: ArtifactType,
        source: File,
        expectedSha1: String? = null
    ): File? {
        return try {
            val bytes = source.readBytes()
            store(req, type, bytes, expectedSha1)
        } catch (e: Exception) {
            FileLogger.logError("Cache storeFromFile failed", e)
            null
        }
    }

    /**
     * P2-FIX: streaming variant — never materialises the artifact as
     * a ByteArray, keeping heap usage flat regardless of artifact size.
     */
    fun storeFromFileStreaming(
        req: DependencyRequest,
        type: ArtifactType,
        source: File,
        expectedSha1: String? = null
    ): File? {
        return try {
            val ext = extFor(type) ?: return null
            layout.storeArtifactFromFile(
                req = req,
                sourceFile = source,
                extension = ext,
                expectedSha1 = expectedSha1,
                repositoryId = null
            )
        } catch (e: Exception) {
            FileLogger.logError("Cache storeFromFileStreaming failed for $req", e)
            null
        }
    }

    // ═══════════════════════════════════════════════════════
    //  Maintenance
    // ═══════════════════════════════════════════════════════

    fun evict(req: DependencyRequest) {
        try { artifactDir(req).deleteRecursively() } catch (_: Exception) { }
    }

    fun clearAll() {
        try {
            root.deleteRecursively()
            root.mkdirs()
        } catch (_: Exception) { }
    }

    fun sizeBytes(): Long = try {
        root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Exception) { 0L }

    fun count(): Int = try {
        root.walkTopDown()
            .filter { it.isFile && (it.extension == "jar" || it.extension == "aar") }
            .count()
    } catch (_: Exception) { 0 }

    /**
     * FIX-12: enforce total cache size limit via LRU (oldest mtime first).
     * @return number of files deleted
     */
    fun enforceLimit(maxBytes: Long = 500L * 1024 * 1024): Int {
        return try {
            val files = root.walkTopDown()
                .filter { it.isFile && (it.extension == "jar" || it.extension == "aar" ||
                                        it.extension == "pom" || it.name == ".meta.json") }
                .sortedBy { it.lastModified() }
                .toList()
            var total = files.sumOf { it.length() }
            var deleted = 0
            for (f in files) {
                if (total <= maxBytes) break
                val len = f.length()
                if (f.delete()) { total -= len; deleted++ }
            }
            FileLogger.log("Cache LRU: deleted $deleted file(s), remaining $total bytes")
            deleted
        } catch (e: Exception) {
            FileLogger.logError("Cache enforceLimit failed", e); 0
        }
    }

    fun evictOlderThan(days: Int) {
        val cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        try {
            root.walkTopDown()
                .filter { it.isFile && it.lastModified() < cutoff }
                .forEach { it.delete() }
            root.walkBottomUp()
                .filter { it.isDirectory && it.listFiles()?.isEmpty() == true }
                .forEach { it.delete() }
        } catch (_: Exception) { }
    }

    fun asLayout(): CacheLayout = layout

    // ═══════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════

    private fun extFor(type: ArtifactType): String? = when (type) {
        ArtifactType.JAR -> "jar"
        ArtifactType.AAR -> "aar"
        ArtifactType.POM -> "pom"
        ArtifactType.UNKNOWN -> null
    }

    fun sha1(data: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(data).joinToString("") { "%02x".format(it) }
    }
}
