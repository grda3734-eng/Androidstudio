package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.build.cache.CacheSource
import com.codebloom.androidstudio.domain.build.cache.CachedTask
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.model.Project
import java.io.File

/**
 * CachedGraphResolver — wraps GraphResolver with persistent caching.
 *
 * Flow:
 *   1. Compute deterministic key from project + repos + schema
 *   2. Try memory cache → disk cache
 *   3. On miss: run GraphResolver, publish to disk atomically
 *   4. All events logged so user sees HIT/MISS in console
 *
 * Invalidates automatically on:
 *   - Dependency add/remove/version-change/exclusions change
 *   - Repo add/remove/reorder/enable-disable
 *   - minSdk change
 *   - Schema bump (POM_PARSER / METADATA_PARSER / SCHEMA constants)
 */
class CachedGraphResolver(
    private val resolver: GraphResolver,
    private val cacheRoot: File
) {
    data class Outcome(
        val graph: GraphResolver.Graph,
        val source: CacheSource,
        val cacheKey: String
    )

    private val store = GraphCacheStore()
    private val task = CachedTask(store, cacheRoot)

    suspend fun resolve(
        project: Project,
        repos: List<com.codebloom.androidstudio.domain.dependency.Repository>,
        strategy: GraphResolver.ConflictStrategy = GraphResolver.ConflictStrategy.HIGHEST_WINS,
        listener: GraphResolver.Listener = GraphResolver.NoOpListener
    ): Outcome {
        val reposSnapshot = repos  // captured in key
        // FIX-BUG06: pass strategy to the cache key so switching strategies
        // invalidates the cached graph.
        val keyInput = GraphCacheKey.compute(project, reposSnapshot, strategy.name)

        val result = task.execute(keyInput) {
            listener.onPhase("Resolving graph (cache miss)")
            resolver.resolveGraph(project.dependencies, strategy, listener)
        }

        when (result.source) {
            CacheSource.MEMORY -> listener.onPhase("Graph from memory cache")
            CacheSource.DISK -> listener.onPhase("Graph from disk cache")
            CacheSource.FRESH -> listener.onPhase("Graph freshly resolved")
        }
        FileLogger.log(
            "CachedGraphResolver: ${result.source} key=${keyInput.take(12)} nodes=${result.value.nodes.size}"
        )
        return Outcome(result.value, result.source, keyInput)
    }

    fun invalidateAll(): Int = task.clearDisk()
    fun clearMemory() = task.clearMemory()
}
