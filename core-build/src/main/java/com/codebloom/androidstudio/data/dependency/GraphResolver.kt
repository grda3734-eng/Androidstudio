package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GraphResolver(
    private val pomParser: PomParser,
    private val metadataParser: MavenMetadataParser,
    private val fetcher: HttpFetcher,
    private val repos: RepositoryManager
) {
    companion object {
        private const val MAX_DEPTH = 200
        private const val MAX_NODES = 5000
    }

    enum class ConflictStrategy { HIGHEST_WINS, NEAREST_FIRST }

    data class GraphNode(
        val request: DependencyRequest,
        val packaging: ArtifactType,
        val depth: Int,
        val requestedBy: MutableList<String> = mutableListOf(),
        // FIX-06: direct children from POM (for transitiveDeps)
        val directDeps: List<DependencyRequest> = emptyList()
    )

    data class Graph(
        val nodes: List<GraphNode>,
        val conflicts: List<VersionConflict>,
        val warnings: List<String>,
        val dynamicResolutions: Map<String, String>
    ) {
        val totalNodes: Int get() = nodes.size
    }

    interface Listener {
        fun onPhase(phase: String)
        fun onProgress(current: Int, total: Int, item: String)
        fun onLog(level: String, message: String)
        fun onConflict(conflict: VersionConflict)
    }
    object NoOpListener : Listener {
        override fun onPhase(phase: String) {}
        override fun onProgress(current: Int, total: Int, item: String) {}
        override fun onLog(level: String, message: String) {}
        override fun onConflict(conflict: VersionConflict) {}
    }

    suspend fun resolveGraph(
        roots: List<DependencyRequest>,
        strategy: ConflictStrategy = ConflictStrategy.HIGHEST_WINS,
        listener: Listener = NoOpListener
    ): Graph = withContext(Dispatchers.IO) {
        listener.onPhase("Building dependency graph...")
        val warnings = mutableListOf<String>()
        val conflicts = mutableListOf<VersionConflict>()
        val dynamicRes = mutableMapOf<String, String>()

        // ═══ PASS 1: track highest version per classifierKey ═══
        val maxVersions = mutableMapOf<String, String>()
        val pomCache = mutableMapOf<String, List<DependencyRequest>>()
        val queue1 = ArrayDeque<DependencyRequest>()
        val allRequests = mutableListOf<DependencyRequest>()
        roots.forEach { queue1.add(resolveDynamic(it, dynamicRes)) }

        var processed1 = 0
        while (queue1.isNotEmpty() && processed1 < MAX_NODES * 3) {
            val req = queue1.removeFirst()
            processed1++
            allRequests.add(req)
            val ck = req.classifierKey
            val current = maxVersions[ck]
            when (strategy) {
                ConflictStrategy.HIGHEST_WINS -> {
                    if (current != null && VersionRangeResolver.compare(req.version, current) <= 0) continue
                }
                ConflictStrategy.NEAREST_FIRST -> {
                    if (current != null) continue
                }
            }
            val previousMax = maxVersions.put(ck, req.version)  // FIX-14
            if (previousMax != null && previousMax != req.version) {
                val oldKey = "${req.groupId}:${req.artifactId}:$previousMax:${req.classifier ?: ""}"
                pomCache.remove(oldKey)
            }

            val pomKey = "${req.groupId}:${req.artifactId}:${req.version}:${req.classifier ?: ""}"
            val deps = pomCache.getOrPut(pomKey) {
                pomParser.resolvePom(req)?.dependencies ?: emptyList()
            }
            deps.filter { !isExcluded(it, req.exclusions) }.forEach { child ->
                val c = child.copy(exclusions = child.exclusions + req.exclusions)
                queue1.add(resolveDynamic(c, dynamicRes))
            }
        }

        applyRichConstraints(maxVersions, allRequests)
        listener.onPhase("Resolved versions for ${maxVersions.size} artifacts")

        // ═══ PASS 2: build graph with locked versions ═══
        // FIX-BUG14: track parent key so DependencyInsight can trace paths
        val nodesByKey = mutableMapOf<String, GraphNode>()
        val queue2 = ArrayDeque<Triple<DependencyRequest, Int, String?>>()
        roots.forEach {
            queue2.add(Triple(applyMaxVersion(resolveDynamic(it, dynamicRes), maxVersions), 0, null))
        }

        var processed2 = 0
        while (queue2.isNotEmpty()) {
            if (processed2 >= MAX_NODES) {
                warnings.add("Node limit reached ($MAX_NODES)")
                break
            }
            val (reqRaw, depth, parentKey) = queue2.removeFirst()
            if (depth > MAX_DEPTH) { warnings.add("Depth limit: ${reqRaw.coordinate}"); continue }
            if (reqRaw.optional) continue

            val req = applyMaxVersion(reqRaw, maxVersions)
            val ck = req.classifierKey
            if (nodesByKey.containsKey(ck)) {
                // FIX-BUG14: record the PARENT, not ourselves
                val existing = nodesByKey[ck]
                if (parentKey != null && parentKey != req.key &&
                    existing?.requestedBy?.contains(parentKey) != true) {
                    existing?.requestedBy?.add(parentKey)
                }
                continue
            }
            processed2++
            listener.onProgress(processed2, processed2 + queue2.size, req.coordinate)

            val parsed = pomParser.resolvePom(req)
            if (parsed == null) {
                warnings.add("POM not found: ${req.coordinate}")
                listener.onLog("WARNING", "POM not found: ${req.coordinate}")
                continue
            }
            val node = GraphNode(req, parsed.packaging, depth,
                directDeps = parsed.dependencies)
            // FIX-BUG14: first record its parent (if any)
            if (parentKey != null) node.requestedBy.add(parentKey)
            nodesByKey[ck] = node
            listener.onLog("SUCCESS", "✓ ${req.coordinate} (${parsed.packaging})")

            parsed.dependencies.filter { !isExcluded(it, req.exclusions) }.forEach { child ->
                val c = child.copy(exclusions = child.exclusions + req.exclusions)
                queue2.add(Triple(applyMaxVersion(c, maxVersions), depth + 1, req.key))
            }
        }

        // Report conflicts for all nodes (not just roots)
        val reportedKeys = conflicts.map { it.artifactKey }.toHashSet()
        for (node in nodesByKey.values) {
            val req = node.request
            val max = maxVersions[req.classifierKey] ?: continue
            if (max != req.version && reportedKeys.add(req.key)) {
                val c = VersionConflict(req.key, req.version, max, "highest-wins")
                conflicts.add(c)
                listener.onConflict(c)
            }
        }
        // conflict
        for (req in roots) {
            val max = maxVersions[req.classifierKey]
            if (max != null && max != req.version) {
                conflicts.add(VersionConflict(req.key, req.version, max, "highest-wins"))
                listener.onConflict(conflicts.last())
            }
        }

        // Capability consolidation: remove duplicate libraries
        val capResult = try {
            CapabilityResolver.analyze(nodesByKey.values.toList())
        } catch (e: Exception) {
            FileLogger.logError("CapabilityResolver failed", e)
            null
        }
        if (capResult != null && capResult.removed.isNotEmpty()) {
            // FIX-56-CLASSIFIER-KEY: nodesByKey is keyed by classifierKey
            // (group:artifact:classifier), but .key returns group:artifact.
            // For artifacts with a classifier (netty-native, etc.) the
            // mismatch caused dedup to silently fail. Use classifierKey.
            val removedKeys = capResult.removed.map { it.classifierKey }.toSet()
            val prunedMap = nodesByKey.filterKeys { it !in removedKeys }
            nodesByKey.clear()
            nodesByKey.putAll(prunedMap)
            conflicts.addAll(capResult.conflicts)
            listener.onLog("INFO",
                "Capability: removed " + capResult.removed.size + " duplicate(s)")
        }
        listener.onPhase("Graph resolved: ${nodesByKey.size} nodes")
        Graph(nodesByKey.values.sortedBy { it.depth }, conflicts, warnings, dynamicRes)
    }

    private fun applyMaxVersion(req: DependencyRequest, maxV: Map<String, String>): DependencyRequest {
        val v = maxV[req.classifierKey] ?: return req
        return if (v == req.version) req else req.copy(version = v)
    }

    private suspend fun resolveDynamic(
        req: DependencyRequest, cache: MutableMap<String, String>
    ): DependencyRequest {
        if (!VersionRangeResolver.isDynamic(req.version)) return req
        val cacheKey = "${req.classifierKey}:${req.version}"
        cache[cacheKey]?.let { return req.copy(version = it) }
        val rel = "${req.groupId.replace('.', '/')}/${req.artifactId}/maven-metadata.xml"
        val urls = repos.active().map { "${it.url}$rel" }
        val r = fetcher.fetchBytesFromAny(urls)
        if (!r.success || r.data == null) {
            FileLogger.log("Metadata not found: $rel")
            return req
        }
        val meta = metadataParser.parse(r.data.toString(Charsets.UTF_8)) ?: return req
        val resolved = VersionRangeResolver.resolve(
            req.version, meta.versions, meta.latest, meta.release
        ) ?: return req
        cache[cacheKey] = resolved
        return req.copy(version = resolved)
    }

    private fun isExcluded(dep: DependencyRequest, exclusions: List<Pair<String, String>>): Boolean {
        for ((eg, ea) in exclusions) {
            val g = eg == "*" || eg == dep.groupId
            val a = ea == "*" || ea == dep.artifactId
            if (g && a) return true
        }
        return false
    }

    /**
     * strictly/prefer RichVersionConstraint PASS 1
     * strictly prefer version
     */
    private fun applyRichConstraints(
        versions: MutableMap<String, String>,
        requests: List<DependencyRequest>
    ) {
        for (r in requests) {
            val ck = r.classifierKey
            if (!r.strictly.isNullOrBlank()) {
                versions[ck] = r.strictly
                FileLogger.log("RichConstraint[strictly]: $ck -> ${r.strictly}")
            }
        }
        for (r in requests) {
            val ck = r.classifierKey
            if (ck !in versions && !r.prefer.isNullOrBlank()) {
                versions[ck] = r.prefer
                FileLogger.log("RichConstraint[prefer]: $ck -> ${r.prefer}")
            }
        }
    }
}
