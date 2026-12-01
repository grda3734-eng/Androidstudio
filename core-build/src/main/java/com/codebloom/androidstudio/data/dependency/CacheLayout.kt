package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import java.security.MessageDigest

// METADATA_ORDER_FIX
class CacheLayout(private val rootDir: File) {

    companion object {
        private const val FILES_DIR = "files-2.1"
        private const val META_FILE = ".meta.json"
        private const val LOCK_FILE = ".cache-layout.lock"

        // Intra-JVM lock (FileLock does not work inside the same JVM)
        private val pathLocks = ConcurrentHashMap<String, ReentrantLock>()
        fun lockFor(path: String): ReentrantLock =
            pathLocks.computeIfAbsent(path) { ReentrantLock() }
    }

    private val filesRoot: File
        get() = File(rootDir, FILES_DIR).apply { mkdirs() }

    fun baseDir(req: DependencyRequest): File =
        File(filesRoot, "${req.groupId.replace('.', '/')}/${req.artifactId}/${req.version}")

    fun sha1Dir(req: DependencyRequest, sha1: String): File =
        File(baseDir(req), sha1.lowercase())

    fun artifactFile(
        req: DependencyRequest,
        sha1: String,
        extension: String = "jar"
    ): File = File(
        sha1Dir(req, sha1),
        "${req.artifactId}-${req.version}.$extension"
    )

    fun pomFile(req: DependencyRequest, sha1: String): File =
        File(sha1Dir(req, sha1), "${req.artifactId}-${req.version}.pom")

    fun findArtifact(req: DependencyRequest, extension: String): File? {
        val base = baseDir(req)
        if (!base.exists()) return null
        val fileName = "${req.artifactId}-${req.version}.$extension"
        return base.listFiles()
            ?.filter { it.isDirectory }
            ?.flatMap { it.listFiles()?.toList() ?: emptyList() }
            ?.firstOrNull { it.isFile && it.name == fileName && it.length() > 0 }
    }

    fun findArtifactBySha1(
        req: DependencyRequest,
        sha1: String,
        extension: String
    ): File? {
        val f = artifactFile(req, sha1, extension)
        return f.takeIf { it.exists() && it.length() > 0 }
    }

    fun storeArtifact(
        req: DependencyRequest,
        data: ByteArray,
        extension: String,
        sha1: String = computeSha1(data),
        repositoryId: String? = null
    ): File {
        val jvmLock = lockFor(req.groupId + ":" + req.artifactId + ":" + req.version + ":" + extension)
        jvmLock.lock()

        try {
            val dir = sha1Dir(req, sha1).apply { mkdirs() }
            val file = File(dir, "${req.artifactId}-${req.version}.$extension")

            // FIX-16: verify SHA1
            if (file.exists() && file.length() == data.size.toLong()) {
                val cachedSha = try { computeSha1(file.readBytes()) } catch (_: Exception) { null }
                if (cachedSha != null && cachedSha.equals(sha1, ignoreCase = true)) return file
                file.delete()
            }

            // ═══ METADATA_ORDER_FIX: meta ═══
            writeMeta(dir, req, sha1, data.size.toLong(), repositoryId)

            val tmp = File(dir, "${file.name}.tmp")
            tmp.writeBytes(data)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }

            return file
        } finally {
            jvmLock.unlock()
        }
    }

    /**
     * P2-FIX: streaming variant — accepts a source file instead of a
     * ByteArray so large artifacts (>10MB) don't blow up the heap.
     */
    fun storeArtifactFromFile(
        req: DependencyRequest,
        sourceFile: File,
        extension: String,
        expectedSha1: String? = null,
        repositoryId: String? = null
    ): File? {
        val jvmLock = lockFor(req.groupId + ":" + req.artifactId + ":" + req.version + ":" + extension)
        jvmLock.lock()
        try {
            val sha1 = computeFileSha1(sourceFile)
            if (expectedSha1 != null && !sha1.equals(expectedSha1, ignoreCase = true)) {
                return null
            }
            val dir = sha1Dir(req, sha1).apply { mkdirs() }
            val target = File(dir, "${req.artifactId}-${req.version}.$extension")

            if (target.exists() && target.length() == sourceFile.length()) {
                val cached = try { computeFileSha1(target) } catch (_: Exception) { null }
                if (cached != null && cached.equals(sha1, ignoreCase = true)) return target
                target.delete()
            }

            writeMeta(dir, req, sha1, sourceFile.length(), repositoryId)

            if (!sourceFile.renameTo(target)) {
                sourceFile.copyTo(target, overwrite = true)
                sourceFile.delete()
            }
            return target
        } finally {
            jvmLock.unlock()
        }
    }

    private fun computeFileSha1(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun writeMeta(
        dir: File,
        req: DependencyRequest,
        sha1: String,
        size: Long,
        repositoryId: String?
    ) {
        try {
            val meta = File(dir, META_FILE)
            val json = org.json.JSONObject().apply {
                put("groupId", req.groupId)
                put("artifactId", req.artifactId)
                put("version", req.version)
                put("classifier", req.classifier ?: "")
                put("type", req.type ?: "")
                put("sha1", sha1)
                put("size", size)
                put("repositoryId", repositoryId ?: "unknown")
                put("timestamp", System.currentTimeMillis())
            }
            meta.writeText(json.toString(2))
        } catch (_: Exception) { }
    }

    // FIX-24: single walk for both count & size
    data class Stats(val count: Int, val sizeBytes: Long)

    fun stats(): Stats = try {
        var c = 0; var s = 0L
        filesRoot.walkTopDown().forEach { f ->
            if (f.isFile) {
                s += f.length()
                val e = f.extension
                if (e == "jar" || e == "aar") c++
            }
        }
        Stats(c, s)
    } catch (_: Exception) { Stats(0, 0L) }

    fun countArtifacts(): Int = try {
        filesRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "jar" || it.extension == "aar") }
            .count()
    } catch (_: Exception) { 0 }

    fun sizeBytes(): Long = try {
        filesRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Exception) { 0L }

    fun evictOlderThan(days: Int) {
        val cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        try {
            filesRoot.walkTopDown()
                .filter { it.isFile && it.lastModified() < cutoff }
                .forEach { it.delete() }
            filesRoot.walkBottomUp()
                .filter { it.isDirectory && it.listFiles()?.isEmpty() == true }
                .forEach { it.delete() }
        } catch (_: Exception) { }
    }

    fun computeSha1(data: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(data).joinToString("") { "%02x".format(it) }
    }
}
