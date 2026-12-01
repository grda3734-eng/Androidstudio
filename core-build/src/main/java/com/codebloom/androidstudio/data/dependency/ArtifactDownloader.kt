package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.ResolvedArtifact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ArtifactDownloader — resolve
 */
class ArtifactDownloader(
    private val cache: DependencyCache,
    private val fetcher: HttpFetcher,
    private val repos: RepositoryManager,
    private val verification: VerificationMetadata? = null
) {

    interface Listener {
        fun onProgress(current: Int, total: Int, artifact: String)
        fun onLog(level: String, message: String)
    }

    object NoOpListener : Listener {
        override fun onProgress(current: Int, total: Int, artifact: String) {}
        override fun onLog(level: String, message: String) {}
    }

    // ═══════════════════════════════════════════════════════════
    //  Main
    // ═══════════════════════════════════════════════════════════

    /** Maximum parallel downloads. */
    private val maxParallel = 4

    suspend fun download(
        nodes: List<GraphResolver.GraphNode>,
        listener: Listener = NoOpListener
    ): List<ResolvedArtifact> = withContext(Dispatchers.IO) {

        if (nodes.isEmpty()) return@withContext emptyList()

        val total = nodes.size
        val sem = Semaphore(maxParallel)
        var current = java.util.concurrent.atomic.AtomicInteger(0)
        val results = java.util.concurrent.ConcurrentHashMap<Int, ResolvedArtifact>()
        val listenerMutex = Mutex()

        coroutineScope {
            nodes.mapIndexed { idx, node ->
                async {
                    sem.withPermit {
                        val req = node.request
                        val done = current.incrementAndGet()
                        listenerMutex.withLock {
                            listener.onProgress(done, total, req.coordinate)
                        }
                        try {
                            val artifact = downloadOne(req, node.packaging, node.depth,
                                directDeps = node.directDeps)
                            if (artifact != null) {
                                results[idx] = artifact
                                listenerMutex.withLock {
                                    listener.onLog("SUCCESS", "✓ ${req.coordinate} (${artifact.type})")
                                }
                            } else {
                                listenerMutex.withLock {
                                    listener.onLog("WARNING", "✗ Failed: ${req.coordinate}")
                                }
                            }
                        } catch (e: Exception) {
                            listenerMutex.withLock {
                                listener.onLog("ERROR", "✗ ${req.coordinate}: ${e.message}")
                            }
                            FileLogger.logError("Download failed: ${req.coordinate}", e)
                        }
                    }
                }
            }.awaitAll()
        }

        nodes.indices.mapNotNull { results[it] }
    }

    // ═══════════════════════════════════════════════════════════
    //  Single artifact
    // ═══════════════════════════════════════════════════════════

    private suspend fun downloadOne(
        req: DependencyRequest,
        packaging: ArtifactType,
        depth: Int,
        directDeps: List<DependencyRequest> = emptyList()
    ): ResolvedArtifact? {

        // cache check
        findInCache(req)?.let { return it.copy(depth = depth, transitiveDeps = directDeps) }

        // packaging
        val primaryType = when (packaging) {
            ArtifactType.AAR -> ArtifactType.AAR
            ArtifactType.JAR -> ArtifactType.JAR
            else -> ArtifactType.JAR
        }
        val primaryExt = if (primaryType == ArtifactType.AAR) "aar" else "jar"

        val primaryResult: Pair<File, String>? = downloadFile(req, primaryExt)

        // fallback: AAR JAR
        val downloaded: Pair<File, String>? = if (primaryResult != null) {
            primaryResult
        } else if (primaryType == ArtifactType.AAR) {
            downloadFile(req, "jar")
        } else {
            null
        }

        if (downloaded == null) return null

        val file = downloaded.first
        val actualExt = downloaded.second
        val actualType = if (actualExt == "aar") ArtifactType.AAR else ArtifactType.JAR
        // FIX18: streaming SHA1 — avoid OOM on large artifacts
        val sha1 = computeFileSha1(file)

        // verification (SHA-256) — FIX-BUG07: use the streaming File
        // overload so we never materialize the whole artifact into a
        // ByteArray. Large AARs (Firebase, Compose) used to OOM here.
        verification?.let { v ->
            val outcome = v.verify(req.groupId, req.artifactId, req.version, file)
            when (outcome.status) {
                VerificationMetadata.VerifyOutcome.Status.MISMATCH -> {
                    FileLogger.log("VERIFY FAIL: ${outcome.message}")
                    // FIX17: evict corrupt cache so next attempt re-downloads
                    try { cache.evict(req) } catch (_: Exception) { }
                    return null
                }
                VerificationMetadata.VerifyOutcome.Status.NEW -> {
                    // NEW = first build OR lenient-mode unseen artifact — record it.
                    v.record(
                        groupId = req.groupId,
                        artifactId = req.artifactId,
                        version = req.version,
                        file = file,
                        sha1 = sha1,
                        source = "auto-recorded"
                    )
                }
                VerificationMetadata.VerifyOutcome.Status.MISSING -> {
                    // FIX-BUG12: MISSING only comes from strict mode —
                    // reject to honor strict semantics.
                    FileLogger.log("VERIFY STRICT FAIL: ${outcome.message}")
                    try { cache.evict(req) } catch (_: Exception) { }
                    return null
                }
                else -> { /* OK */ }
            }
        }

        return ResolvedArtifact(
            request = req,
            type = actualType,
            file = file,
            pomFile = cache.getPomFile(req),
            sha1 = sha1,
            sizeBytes = file.length(),
            transitiveDeps = directDeps,  // FIX-06
            depth = depth,
            fromCache = false
        )
    }

    // ═══════════════════════════════════════════════════════════
    //  Cache lookup
    // ═══════════════════════════════════════════════════════════

    private fun findInCache(req: DependencyRequest): ResolvedArtifact? {
        cache.getArtifactFile(req, ArtifactType.AAR)?.let { f ->
            return ResolvedArtifact(
                request = req,
                type = ArtifactType.AAR,
                file = f,
                pomFile = cache.getPomFile(req),
                sha1 = computeFileSha1(f),
                sizeBytes = f.length(),
                fromCache = true
            )
        }
        cache.getArtifactFile(req, ArtifactType.JAR)?.let { f ->
            return ResolvedArtifact(
                request = req,
                type = ArtifactType.JAR,
                file = f,
                pomFile = cache.getPomFile(req),
                sha1 = computeFileSha1(f),
                sizeBytes = f.length(),
                fromCache = true
            )
        }
        return null
    }

    // Fix #8: stream-based SHA1 to avoid loading entire file into RAM
    private fun computeFileSha1(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-1")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ═══════════════════════════════════════════════════════════
    //  Network download
    // ═══════════════════════════════════════════════════════════

    private suspend fun downloadFile(
        req: DependencyRequest,
        ext: String
    ): Pair<File, String>? {
        val rel = buildString {
            append(req.groupId.replace('.', '/'))
            append('/').append(req.artifactId).append('/').append(req.version).append('/')
            append(req.artifactId).append('-').append(req.version)
            if (!req.classifier.isNullOrBlank()) append('-').append(req.classifier)
            append('.').append(ext)
        }

        val activeRepos = repos.active()
        if (activeRepos.isEmpty()) return null

        // Fix #11: SNAPSHOT timestamped resolution
        val urls = if (req.version.endsWith("-SNAPSHOT", ignoreCase = true)) {
            val snapUrl = resolveSnapshotUrl(req, ext, activeRepos)
            if (snapUrl != null) listOf(snapUrl) + activeRepos.map { "${it.url}$rel" }
            else activeRepos.map { "${it.url}$rel" }
        } else {
            activeRepos.map { "${it.url}$rel" }
        }

        for (url in urls) {
            // P2-FIX: fetch the small .sha1 first, then stream the artifact
            // to disk instead of loading the whole thing into RAM.
            val sha1Result = fetcher.fetchBytes("$url.sha1", maxRetries = 0)
            val expectedSha1 = sha1Result.data
                ?.toString(Charsets.UTF_8)
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.firstOrNull()
            val type = when (ext) {
                "aar" -> ArtifactType.AAR
                "jar" -> ArtifactType.JAR
                else -> return null
            }
            val tmpFile = File(cache.artifactDir(req), ".dl-${System.nanoTime()}.tmp")
            tmpFile.parentFile?.mkdirs()
            val result = fetcher.fetchToFile(url, tmpFile, maxRetries = 1)
            if (!result.success) {
                try { tmpFile.delete() } catch (_: Exception) { }
                continue
            }
            // FIX-BUG3-SHA1-SANITY: when no checksum is available (e.g. JitPack
            // sometimes omits .sha1), at least validate the ZIP structure
            // so we don't cache a truncated/corrupt artifact.
            if (expectedSha1.isNullOrBlank() && !isValidZipFile(tmpFile)) {
                FileLogger.log("REJECT: invalid ZIP (no SHA1 available) for " + req.coordinate)
                try { tmpFile.delete() } catch (_: Exception) { }
                continue
            }
            val stored = cache.storeFromFileStreaming(req, type, tmpFile, expectedSha1)
            try { tmpFile.delete() } catch (_: Exception) { }
            if (stored != null) return stored to ext
        }
        return null
    }

    // Fix #11: resolve timestamped SNAPSHOT URL
    private suspend fun resolveSnapshotUrl(
        req: DependencyRequest,
        ext: String,
        activeRepos: List<com.codebloom.androidstudio.domain.dependency.Repository>
    ): String? {
        val metaRel = buildString {
            append(req.groupId.replace('.', '/'))
            append('/').append(req.artifactId).append('/').append(req.version).append('/')
            append("maven-metadata.xml")
        }
        for (repo in activeRepos) {
            val metaUrl = "${repo.url}$metaRel"
            val r = fetcher.fetchBytes(metaUrl, maxRetries = 0)
            if (!r.success || r.data == null) continue
            val xml = r.data.toString(Charsets.UTF_8)
            val ts = parseSnapshotTimestamp(xml) ?: continue
            val baseVer = req.version.removeSuffix("-SNAPSHOT")
                .removeSuffix("-snapshot")
            val snapVer = "$baseVer-$ts"
            val fileName = buildString {
                append(req.artifactId).append('-').append(snapVer)
                if (!req.classifier.isNullOrBlank()) append('-').append(req.classifier)
                append('.').append(ext)
            }
            return "${repo.url}${req.groupId.replace('.', '/')}/" +
                "${req.artifactId}/${req.version}/$fileName"
        }
        return null
    }

    private fun parseSnapshotTimestamp(xml: String): String? {
        val ts = Regex("""<timestamp>([^<]+)</timestamp>""")
            .find(xml)?.groupValues?.get(1) ?: return null
        val bn = Regex("""<buildNumber>([^<]+)</buildNumber>""")
            .find(xml)?.groupValues?.get(1) ?: "1"
        return "$ts-$bn"
    }

    // FIX-BUG3-SHA1-SANITY: ZIP structural sanity check.
    private fun isValidZipFile(file: File): Boolean = try {
        if (!file.exists() || file.length() < 100) false
        else java.util.zip.ZipFile(file).use { zip -> zip.entries().hasMoreElements() }
    } catch (_: Exception) { false }
}
