package com.codebloom.androidstudio.data.dependency


import com.codebloom.androidstudio.domain.dependency.VersionRangeResolver

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.VersionConflict

/**
 * CapabilityResolver - declarative rules for known capability groups.
 *
 * A "capability" is a logical feature that can be provided by multiple
 * artifacts. For example, kotlin-stdlib-jdk7 and kotlin-stdlib both
 * provide the "kotlin-stdlib" capability. Keeping both creates duplicate
 * classes -> D8 crash.
 *
 * Gradle handles this via "capabilities" feature. We do it with
 * hardcoded declarative rules.
 *
 * To add a new rule, append a CapabilityGroup below.
 */
object CapabilityResolver {

    data class CapabilityGroup(
        val id: String,
        val members: List<String>,
        val winnerPriority: Map<String, Int>,
        val minVersionForConsolidation: Map<String, String> = emptyMap()
    )

    // =============================================================
    //  RULES
    // =============================================================

    private val groups: List<CapabilityGroup> = listOf(
        // Kotlin stdlib family - 1.8.0 merged jdk7/jdk8 into main
        CapabilityGroup(
            id = "kotlin-stdlib",
            members = listOf(
                "org.jetbrains.kotlin:kotlin-stdlib",
                "org.jetbrains.kotlin:kotlin-stdlib-jdk7",
                "org.jetbrains.kotlin:kotlin-stdlib-jdk8",
                "org.jetbrains.kotlin:kotlin-stdlib-common"
            ),
            winnerPriority = mapOf(
                "org.jetbrains.kotlin:kotlin-stdlib" to 100,
                "org.jetbrains.kotlin:kotlin-stdlib-jdk8" to 50,
                "org.jetbrains.kotlin:kotlin-stdlib-jdk7" to 40,
                "org.jetbrains.kotlin:kotlin-stdlib-common" to 10
            ),
            minVersionForConsolidation = mapOf(
                "org.jetbrains.kotlin:kotlin-stdlib" to "1.8.0"
            )
        ),

        // Guava - guava and guava-android have same classes
        CapabilityGroup(
            id = "guava",
            members = listOf(
                "com.google.guava:guava",
                "com.google.guava:guava-android",
                "com.google.guava:listenablefuture"
            ),
            winnerPriority = mapOf(
                "com.google.guava:guava" to 100,
                "com.google.guava:guava-android" to 90,
                "com.google.guava:listenablefuture" to 10
            )
        ),

        // Coroutines - core/android/core-jvm provide overlapping APIs
        CapabilityGroup(
            id = "kotlinx-coroutines",
            members = listOf(
                "org.jetbrains.kotlinx:kotlinx-coroutines-core",
                "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm",
                "org.jetbrains.kotlinx:kotlinx-coroutines-android"
            ),
            winnerPriority = mapOf(
                // Android variant wins on Android
                "org.jetbrains.kotlinx:kotlinx-coroutines-android" to 100,
                "org.jetbrains.kotlinx:kotlinx-coroutines-core" to 80,
                "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm" to 70
            )
        )
    )

    // =============================================================

    // Dynamic capabilities registered at runtime (from .module files, plugins, etc.)
    private val dynamicGroups = java.util.concurrent.CopyOnWriteArrayList<CapabilityGroup>()

    fun registerDynamic(group: CapabilityGroup) {
        if (dynamicGroups.none { it.id == group.id }) {
            dynamicGroups.add(group)
            FileLogger.log("Capability: registered dynamic group " + group.id)
        }
    }

    fun listGroups(): List<CapabilityGroup> = groups + dynamicGroups.toList()

    data class Result(
        val removed: List<DependencyRequest>,
        val conflicts: List<VersionConflict>,
        val appliedGroups: List<String>
    )

    /**
     * Analyze graph nodes and return ones to remove.
     */
    fun analyze(nodes: List<GraphResolver.GraphNode>): Result {
        val removed = mutableListOf<DependencyRequest>()
        val conflicts = mutableListOf<VersionConflict>()
        val applied = mutableListOf<String>()

        // FIX-08: classifierKey (unique per classifier) not key
        val byKey = nodes.associateBy { it.request.classifierKey }

        for (group in listGroups()) {
            // Find all nodes present in this group
            val present = group.members.mapNotNull { byKey[it] }
            if (present.size <= 1) continue

            // Check version threshold
            if (!passesThreshold(group, present)) continue

            // Pick winner
            val winner = present.maxWithOrNull { a, b ->
                val pa = group.winnerPriority[a.request.key] ?: 0
                val pb = group.winnerPriority[b.request.key] ?: 0
                val cmp = pa.compareTo(pb)
                if (cmp != 0) cmp
                else VersionRangeResolver.compare(
                    a.request.version, b.request.version
                )
            } ?: continue

            // Remove all losers
            for (node in present) {
                if (node.request.key == winner.request.key) continue
                removed.add(node.request)
                conflicts.add(VersionConflict(
                    artifactKey = node.request.key,
                    requestedVersion = node.request.version,
                    selectedVersion = winner.request.key + ":" + winner.request.version,
                    winnerReason = "capability:" + group.id
                ))
            }

            applied.add(group.id)
            FileLogger.log(
                "CapabilityResolver [" + group.id + "]: kept " +
                winner.request.key + ":" + winner.request.version +
                ", removed " + (present.size - 1) + " duplicate(s)"
            )
        }

        return Result(removed, conflicts, applied)
    }

    // =============================================================

    private fun passesThreshold(
        group: CapabilityGroup,
        present: List<GraphResolver.GraphNode>
    ): Boolean {
        for ((key, minVer) in group.minVersionForConsolidation) {
            val node = present.firstOrNull { it.request.key == key } ?: continue
            val cmp = VersionRangeResolver.compare(node.request.version, minVer)
            if (cmp >= 0) return true
        }
        // No threshold defined -> always consolidate
        return group.minVersionForConsolidation.isEmpty()
    }
}
