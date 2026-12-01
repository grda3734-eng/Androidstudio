package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.domain.build.cache.ContentHasher
import com.codebloom.androidstudio.domain.dependency.Repository
import com.codebloom.androidstudio.domain.model.Project

object GraphCacheKey {
    const val SCHEMA = "graph-schema-v3"
    const val POM_PARSER = "pom-parser-v7"
    const val METADATA_PARSER = "metadata-v2"

    fun compute(
        project: Project,
        repos: List<Repository>,
        conflictStrategy: String = "HIGHEST_WINS"  // FIX-BUG06
    ): String {
        val deps = project.dependencies
            .sortedBy { it.classifierKey }
            .joinToString("\n") { d ->
                listOf(
                    d.coordinate,
                    "strictly=${d.strictly ?: ""}",
                    "prefer=${d.prefer ?: ""}",
                    "reject=${d.reject.sorted().joinToString(",")}",
                    "exclusions=${d.exclusions.sortedBy { it.first + ":" + it.second }.joinToString(";") { "${it.first}:${it.second}" }}",
                    "scope=${d.scope.name}",
                    "optional=${d.optional}"
                ).joinToString("|")
            }
        val reposPart = repos.sortedBy { it.priority }
            .joinToString("\n") { "${it.priority}|${it.url}|${it.enabled}" }
        return ContentHasher.composite(
            SCHEMA, POM_PARSER, METADATA_PARSER, deps, reposPart,
            "minSdk=${project.minSdk}",
            // FIX-BUG06: strategy MUST be part of the cache key. Without it,
            // switching between HIGHEST_WINS and NEAREST_FIRST in Settings
            // silently reuses the stale graph from the previous strategy.
            "strategy=$conflictStrategy"
        )
    }
}
