package com.codebloom.androidstudio.ui.screen.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.common.util.ShareHelper
import com.codebloom.androidstudio.data.repository.ProjectRepository
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.domain.usecase.ZipProjectUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class DashboardViewModel(
    private val repo: ProjectRepository = ServiceLocator.projectRepository
) : ViewModel() {

    // [PERF-STATE-FLOW] Initialize from repo's StateFlow (SSOT).
    // If App.onCreate already populated, we skip the initial loading flash.
    private val _state = MutableStateFlow(
        DashboardState(
            isLoading = repo.projects.value.isEmpty(),
            projects = repo.projects.value
        )
    )
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    init {
        // [PERF-STATE-FLOW] Bind to repo.projects — single source of truth.
        // Every save/delete/refresh on ProjectRepository updates this collector.
        viewModelScope.launch {
            repo.projects.collect { projects ->
                _state.update {
                    it.copy(
                        // Don't overwrite a running loadProjects' spinner
                        isLoading = if (projects.isNotEmpty()) false else it.isLoading,
                        projects = projects,
                        // Only clear error once we actually have data
                        error = if (projects.isNotEmpty()) null else it.error
                    )
                }
            }
        }
        viewModelScope.launch {
            try {
                ServiceLocator.buildHistoryRepository.records.collect { records ->
                    _state.update { it.copy(buildRecords = records) }
                }
            } catch (_: Exception) { }
        }
    }

    private val zipUseCase = ZipProjectUseCase(ServiceLocator.context())

    // FIX-UX: flash Editor
    @Volatile private var lastLoadTime = 0L
    private val MIN_RELOAD_INTERVAL_MS = 2000L

    /**
     * loadAll()
     * StateFlow emit
     */
    /**
     * FIX-UX: silent = true → LoadingIndicator
     * debounce
     */
    fun loadProjects(silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (silent && now - lastLoadTime < MIN_RELOAD_INTERVAL_MS) return
        lastLoadTime = now
        viewModelScope.launch {
            val showLoader = !silent || _state.value.projects.isEmpty()
            if (showLoader) {
                _state.update { it.copy(isLoading = true, error = null, shareError = null) }
            } else {
                _state.update { it.copy(error = null, shareError = null) }
            }
            try {
                val records = try {
                    ServiceLocator.buildHistoryRepository.records.value
                } catch (_: Exception) { emptyList() }
                _state.update { it.copy(buildRecords = records) }
                // [PERF-STATE-FLOW] Use refresh() so SSOT + StateFlow stay in sync
                withContext(Dispatchers.IO) { repo.refresh() }
                val list = repo.projects.value
                _state.update {
                    it.copy(
                        isLoading = false,
                        projects = list,
                        error = null
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to load projects"
                    )
                }
            }
        }
    }

    /** [PERF-STATE-FLOW] Explicit disk refresh (rare — after external changes) */
    fun refreshFromDisk() {
        viewModelScope.launch(Dispatchers.IO) {
            try { repo.refresh() } catch (_: Exception) { }
        }
    }

    fun askDelete(project: Project) {
        _state.update { it.copy(projectToDelete = project) }
    }

    fun cancelDelete() {
        _state.update { it.copy(projectToDelete = null) }
    }

    fun confirmDelete() {
        val project = _state.value.projectToDelete ?: return
        if (project.id in _state.value.deletingProjectIds) return

        // Immediately mark as deleting so the dialog transforms to a spinner
        // (user gets instant feedback within ~1 frame).
        _state.update { it.copy(deletingProjectIds = it.deletingProjectIds + project.id) }

        viewModelScope.launch {
            // Phase 1: atomic rename to .trash (~50 ms)
            val trashDir = withContext(Dispatchers.IO) {
                com.codebloom.androidstudio.domain.usecase.TrashManager
                    .moveToTrash(java.io.File(project.path))
            }
            if (trashDir == null) {
                _state.update {
                    it.copy(
                        deletingProjectIds = it.deletingProjectIds - project.id,
                        projectToDelete = null
                    )
                }
                try {
                    android.widget.Toast.makeText(
                        ServiceLocator.context(),
                        "Failed to delete \"${project.name}\"",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } catch (_: Exception) { }
                return@launch
            }

            // [PERF-STATE-FLOW] Sync SSOT instead of local filter (avoids StateFlow vs local flicker)
            withContext(Dispatchers.IO) {
                try { repo.refresh() } catch (_: Exception) { }
            }

            // FIX-BUG22: invalidate settings cache for the deleted project
            try {
                com.codebloom.androidstudio.ui.screen.projectsettings
                    .ProjectSettingsViewModel.invalidateCacheFor(project.path)
            } catch (_: Exception) { }

            // Phase 3: app-wide background cleanup (survives ViewModel destruction)
            com.codebloom.androidstudio.domain.usecase.DeletionExecutor.submit(
                projectName = project.name,
                trashDir = trashDir
            ) {
                _state.update {
                    it.copy(
                        deletingProjectIds = it.deletingProjectIds - project.id,
                        projectToDelete = if (it.projectToDelete?.id == project.id) null else it.projectToDelete
                    )
                }
            }
        }
    }

    /** NEW: pure in-memory search — instant, no reload. */
    fun setSearchQuery(q: String) {
        _state.update { it.copy(searchQuery = q) }
    }

    fun clearShareError() = _state.update {
        if (it.shareError != null) it.copy(shareError = null) else it
    }

    fun shareProject(context: Context, project: Project) {
        if (_state.value.shareInProgressId != null) return
        viewModelScope.launch {
            _state.update { it.copy(shareInProgressId = project.id) }
            try {
                val zip = withContext(Dispatchers.IO) { zipUseCase(project) }
                ShareHelper.shareFile(
                    context = context,
                    file = zip,
                    mimeType = "application/zip",
                    chooserTitle = "Share Project: ${project.name}"
                )
            } catch (e: Exception) {
                // FIX23: use shareError (transient) not error (breaks main UI)
                _state.update {
                    it.copy(shareError = e.message ?: "Share failed")
                }
            } finally {
                _state.update { it.copy(shareInProgressId = null) }
            }
        }
    }
}
