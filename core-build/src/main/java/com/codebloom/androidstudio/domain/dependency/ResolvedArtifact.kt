package com.codebloom.androidstudio.domain.dependency

import java.io.File

/**
 * artifact
 */
data class ResolvedArtifact(
    val request: DependencyRequest,
    val type: ArtifactType,
    val file: File,  // jar aar
    val pomFile: File?,  // pom (
    val sha1: String,
    val sizeBytes: Long,
    val transitiveDeps: List<DependencyRequest> = emptyList(),
    val depth: Int = 0,
    val fromCache: Boolean = false
) {
    val key: String get() = request.key
    val coordinate: String get() = request.coordinate
    val groupId: String get() = request.groupId
    val artifactId: String get() = request.artifactId
    val version: String get() = request.version
}
