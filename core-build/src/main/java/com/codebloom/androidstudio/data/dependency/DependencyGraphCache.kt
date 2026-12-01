package com.codebloom.androidstudio.data.dependency

/**
 * FIX-FEATURE7-INSIGHT: in-memory cache of the last resolved graph per project.
 * Populated by BuildPipelineV2 after resolve; consumed by Dependencies UI to
 * show "why is this version selected?" without re-fetching POMs.
 */
object DependencyGraphCache {
    private val graphs = java.util.concurrent.ConcurrentHashMap<String, GraphResolver.Graph>()

    fun put(projectPath: String, graph: GraphResolver.Graph) {
        if (projectPath.isNotBlank()) graphs[projectPath] = graph
    }

    fun get(projectPath: String): GraphResolver.Graph? = graphs[projectPath]

    fun invalidate(projectPath: String) {
        if (projectPath.isNotBlank()) graphs.remove(projectPath)
    }
}
