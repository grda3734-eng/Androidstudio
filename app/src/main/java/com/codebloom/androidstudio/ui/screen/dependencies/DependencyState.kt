package com.codebloom.androidstudio.ui.screen.dependencies

import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.Repository
import com.codebloom.androidstudio.domain.dependency.ResolvedArtifact

/**
 * UI (dependency +
 */
data class DependencyRow(
    val request: DependencyRequest,
    val resolved: ResolvedArtifact? = null,
    val isRoot: Boolean = true,
    val transitive: List<DependencyRequest> = emptyList()
) {
    val coordinate: String get() = request.coordinate
    val key: String get() = request.key
    val isCached: Boolean get() = resolved?.fromCache == true
    val exists: Boolean get() = resolved != null
    val sizeBytes: Long get() = resolved?.sizeBytes ?: 0L
}

/**
 * state Dependencies
 */
data class DependencyUiState(
    val isLoading: Boolean = true,
    val projectName: String = "",
    val projectPath: String = "",

    // ─── Repositories ───
    val repositories: List<Repository> = emptyList(),
    val showAddRepoDialog: Boolean = false,
    val showRepoManager: Boolean = false,

    // ─── Libraries ───
    val roots: List<DependencyRequest> = emptyList(),
    val rows: List<DependencyRow> = emptyList(),
    val showAddLibDialog: Boolean = false,

    // ─── Download state ───
    val isDownloading: Boolean = false,
    val downloadPhase: String = "",
    val downloadCurrent: Int = 0,
    val downloadTotal: Int = 0,

    // ─── Feedback ───
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val removingKey: String? = null
)
