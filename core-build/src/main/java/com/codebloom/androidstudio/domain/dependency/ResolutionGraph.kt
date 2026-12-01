package com.codebloom.androidstudio.domain.dependency

import java.io.File

/**
 * resolution
 */
data class ResolutionGraph(
    val roots: List<DependencyRequest>,
    val artifacts: List<ResolvedArtifact>,
    val conflicts: List<VersionConflict> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val totalArtifacts: Int get() = artifacts.size
    val jars: List<File> get() = artifacts.filter { it.type == ArtifactType.JAR }.map { it.file }
    val aars: List<File> get() = artifacts.filter { it.type == ArtifactType.AAR }.map { it.file }

    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("totalArtifacts", totalArtifacts)
        put("jars", jars.size)
        put("aars", aars.size)
        put("conflicts", conflicts.size)
        put("warnings", warnings.size)
    }
}
