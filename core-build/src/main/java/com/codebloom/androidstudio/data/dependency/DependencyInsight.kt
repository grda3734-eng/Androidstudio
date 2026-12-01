package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.ResolvedArtifact

/**
 * DependencyInsight — `gradle :app:dependencyInsight`
 * ─── ───
 * "Why is this library added?"
 * path
 * ─── ───
 *   com.google.code.gson:gson:2.10.1 (SELECTED)
 *   \--- com.squareup.retrofit2:converter-gson:2.9.0
 *        \--- com.squareup.retrofit2:retrofit:2.9.0
 *             \--- (root: com.example:myapp:1.0)
 *   com.google.code.gson:gson:2.8.9 (rejected by conflict resolution)
 *   \--- com.example:legacy-lib:1.2.3
 *        \--- (root)
 */
object DependencyInsight {

    data class Path(
        val chain: List<DependencyRequest>,
        val isRoot: Boolean = false
    ) {
        fun pretty(): String {
            val sb = StringBuilder()
            chain.reversed().forEachIndexed { idx, req ->
                val indent = " ".repeat(idx * 5)
                val prefix = if (idx == 0) "" else "\\--- "
                sb.appendLine("$indent$prefix${req.coordinate}")
            }
            return sb.toString().trimEnd()
        }
    }

    data class Report(
        val query: String,
        val selectedVersion: String?,
        val paths: List<Path>,
        val rejected: List<RejectedEntry>,
        val notFound: Boolean
    ) {
        data class RejectedEntry(
            val version: String,
            val paths: List<Path>,
            val reason: String
        )

        fun pretty(): String {
            if (notFound) {
                return "No match for '$query' in dependency graph"
            }
            val sb = StringBuilder()
            sb.appendLine("═══════════════════════════════════════════")
            sb.appendLine("  Dependency Insight: $query")
            sb.appendLine("═══════════════════════════════════════════")
            sb.appendLine()

            if (selectedVersion != null) {
                sb.appendLine("✔ SELECTED: $query:$selectedVersion")
                sb.appendLine("  Reasons:")
                paths.forEach { p ->
                    sb.appendLine("    • requested by ${p.chain.firstOrNull()?.coordinate ?: "(root)"}")
                    sb.appendLine("      " + p.pretty().lines().joinToString("\n      "))
                }
                sb.appendLine()
            }

            if (rejected.isNotEmpty()) {
                rejected.forEach { r ->
                    sb.appendLine("✗ REJECTED: $query:${r.version}")
                    sb.appendLine("  Reason: ${r.reason}")
                    r.paths.forEach { p -> sb.appendLine("    " + p.pretty().lines().joinToString("\n    ")) }
                    sb.appendLine()
                }
            }

            return sb.toString().trimEnd()
        }
    }

    /**
     * report
     * @param nodes nodes (resolve)
     * @param roots
     * @param query partial
     */
    fun analyze(
        nodes: List<GraphResolver.GraphNode>,
        roots: List<DependencyRequest>,
        query: String
    ): Report {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            return Report(query, null, emptyList(), emptyList(), notFound = true)
        }

        // ─── nodes match ───
        val matched = nodes.filter { node ->
            val c = node.request.coordinate.lowercase()
            val key = node.request.key.lowercase()
            val artifact = node.request.artifactId.lowercase()
            val group = node.request.groupId.lowercase()

            c.contains(q) || key.contains(q) ||
            artifact.contains(q) || group.contains(q) ||
            (q.contains(":") && c.startsWith(q))
        }

        if (matched.isEmpty()) {
            return Report(query, null, emptyList(), emptyList(), notFound = true)
        }

        // ─── artifact key ───
        val byKey = matched.groupBy { it.request.key }

        // ─── key= selected ───
        // FIX-BUG13: compare with MavenVersion (numeric), not raw String
        val selectedByKey = byKey.mapValues { (_, list) ->
            list.maxWithOrNull { a, b ->
                com.codebloom.androidstudio.domain.dependency.MavenVersion.compare(
                    a.request.version, b.request.version
                )
            }!!
        }

        // ─── key ───
        val mainKey = selectedByKey.keys.first()
        val selected = selectedByKey[mainKey]!!
        val allVersions = byKey[mainKey]!!

        // ─── selected ───
        val paths = findPathsTo(nodes, roots, selected.request)

        // ─── rejected ───
        val rejected = allVersions
            .filter { it.request.version != selected.request.version }
            .map { node ->
                Report.RejectedEntry(
                    version = node.request.version,
                    paths = findPathsTo(nodes, roots, node.request),
                    reason = "higher version ${selected.request.version} selected"
                )
            }

        return Report(
            query = query,
            selectedVersion = selected.request.version,
            paths = paths,
            rejected = rejected,
            notFound = false
        )
    }

    /**
     * BFS
     */
    private fun findPathsTo(
        nodes: List<GraphResolver.GraphNode>,
        roots: List<DependencyRequest>,
        target: DependencyRequest
    ): List<Path> {
        // ─── key → ───
        // GraphNode `requestedBy`
        val targetNode = nodes.find { it.request.key == target.key }
            ?: return emptyList()

        val paths = mutableListOf<Path>()
        val visited = mutableSetOf<String>()

        fun walk(current: GraphResolver.GraphNode, chain: MutableList<DependencyRequest>) {
            if (chain.size > 30) return
            val sig = current.request.key + "|" + chain.size
            if (sig in visited) return
            visited.add(sig)

            val isRoot = roots.any { it.key == current.request.key }
            if (isRoot || current.requestedBy.isEmpty()) {
                paths.add(Path(chain.toList(), isRoot))
                return
            }

            // continuation: requestedBy
            val requestedByKeys = current.requestedBy
            if (requestedByKeys.isEmpty()) {
                paths.add(Path(chain.toList(), false))
                return
            }

            requestedByKeys.forEach { parentKey ->
                val parent = nodes.find { it.request.key == parentKey }
                if (parent != null && parent.request.key !in chain.map { it.key }) {
                    chain.add(parent.request)
                    walk(parent, chain)
                    chain.removeAt(chain.size - 1)
                }
            }
        }

        walk(targetNode, mutableListOf(target))
        return paths.ifEmpty { listOf(Path(listOf(target), false)) }
    }

    /** Fast version that works with ResolutionGraph only. */
    fun analyzeSimple(
        artifacts: List<ResolvedArtifact>,
        query: String
    ): Report {
        val q = query.trim().lowercase()
        val matched = artifacts.filter { a ->
            a.coordinate.lowercase().contains(q) ||
            a.artifactId.lowercase().contains(q) ||
            a.groupId.lowercase().contains(q)
        }
        if (matched.isEmpty()) {
            return Report(query, null, emptyList(), emptyList(), notFound = true)
        }
        // FIX-BUG13: MavenVersion-aware selection
        val selected = matched.maxWithOrNull { a, b ->
            com.codebloom.androidstudio.domain.dependency.MavenVersion.compare(a.version, b.version)
        }!!
        return Report(
            query = query,
            selectedVersion = selected.version,
            paths = listOf(Path(listOf(selected.request), false)),
            rejected = matched
                .filter { it.version != selected.version }
                .map { Report.RejectedEntry(it.version, emptyList(), "higher version selected") },
            notFound = false
        )
    }
}
