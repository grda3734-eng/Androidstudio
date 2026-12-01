package com.codebloom.androidstudio.ui.screen.dashboard


import com.codebloom.androidstudio.domain.model.Project

data class DashboardState(
    val buildRecords: List<com.codebloom.androidstudio.data.repository.BuildRecord> = emptyList(),
    val isLoading: Boolean = true,
    val projects: List<Project> = emptyList(),
    val error: String? = null,
    val projectToDelete: Project? = null,
    val deletingProjectIds: Set<String> = emptySet(),
    val shareInProgressId: String? = null,
    val shareError: String? = null,  // FIX23: transient error
    val searchQuery: String = ""
) {
    /** Filtered view — instant, no reload needed. */
    val filteredProjects: List<Project>
        get() = if (searchQuery.isBlank()) projects
                else projects.filter { p ->
                    p.name.contains(searchQuery, ignoreCase = true) ||
                    p.packageName.contains(searchQuery, ignoreCase = true)
                }

    /** True when the query is set and no project matched. */
    val isSearchEmpty: Boolean
        get() = searchQuery.isNotBlank() && filteredProjects.isEmpty()
}
