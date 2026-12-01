package com.codebloom.androidstudio.ui.screen.dependencies

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.data.dependency.RepositoryManager
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.ResolvedArtifact
import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.service.DependencyDownloadService
import com.codebloom.androidstudio.service.DependencyForegroundState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DependencyViewModel : ViewModel() {

    private val _state = MutableStateFlow(DependencyUiState())
    val state: StateFlow<DependencyUiState> = _state.asStateFlow()

    private val repoManager: RepositoryManager get() = ServiceLocator.repositoryManager

    init {
        // observer download
        viewModelScope.launch {
            DependencyForegroundState.state.collect { s ->
                // FIX-BUG10: ignore state from a different project
                val cur = _state.value.projectPath
                if (s.projectPath.isNotBlank() && cur.isNotBlank() && s.projectPath != cur) {
                    return@collect
                }
                _state.update {
                    it.copy(
                        isDownloading = s.isRunning,
                        downloadPhase = s.phase,
                        downloadCurrent = s.current,
                        downloadTotal = s.total
                    )
                }
                if (!s.isRunning && s.resultSuccess != null) {
                    val success = s.resultSuccess == true
                    val count = s.resolvedCount
                    val err = s.error
                    DependencyForegroundState.consumeResult()
                    if (success) {
                        _state.update { it.copy(successMessage = "✓ $count artifact(s) cached") }
                        refreshResolved()
                    } else {
                        _state.update { it.copy(errorMessage = err ?: "Download failed") }
                    }
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Load
    // ═══════════════════════════════════════════════════════════

    // FIX-BUG07: track the last fully-loaded project path. Using
    // roots.isNotEmpty() as the guard was wrong — projects with ZERO
    // dependencies would re-trigger load() every time the tab is entered,
    // causing unnecessary disk I/O and a spinner flash.
    @Volatile private var loadedPath: String? = null

    fun load(projectPath: String) {
        val current = _state.value
        if (current.projectPath == projectPath &&
            loadedPath == projectPath &&
            !current.isLoading) {
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, projectPath = projectPath) }

            val project = withContext(Dispatchers.IO) {
                ServiceLocator.projectRepository.loadAll().find { it.path == projectPath }
            }

            if (project == null) {
                _state.update { it.copy(isLoading = false, errorMessage = "Project not found") }
                return@launch
            }

            loadedPath = projectPath  // FIX-BUG07: mark as loaded (even if roots is empty)
            _state.update {
                it.copy(
                    isLoading = false,
                    projectName = project.name,
                    roots = project.dependencies,
                    repositories = repoManager.all()
                )
            }
            refreshResolved()
        }
    }

    /**
     * rootcache
     */
    private fun refreshResolved() {
        viewModelScope.launch(Dispatchers.IO) {
            val cache = ServiceLocator.dependencyCache
            val rows = _state.value.roots.map { root ->
                val jarFile = cache.getArtifactFile(root, ArtifactType.JAR)
                val aarFile = cache.getArtifactFile(root, ArtifactType.AAR)
                val resolved = when {
                    aarFile != null -> ResolvedArtifact(
                        request = root,
                        type = ArtifactType.AAR,
                        file = aarFile, pomFile = null, sha1 = "",
                        sizeBytes = aarFile.length(), fromCache = true
                    )
                    jarFile != null -> ResolvedArtifact(
                        request = root,
                        type = ArtifactType.JAR,
                        file = jarFile, pomFile = null, sha1 = "",
                        sizeBytes = jarFile.length(), fromCache = true
                    )
                    else -> null
                }
                DependencyRow(request = root, resolved = resolved, isRoot = true)
            }
            withContext(Dispatchers.Main) {
                _state.update { it.copy(rows = rows) }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Add Library
    // ═══════════════════════════════════════════════════════════

    fun showAddLibDialog() = _state.update { it.copy(showAddLibDialog = true) }
    fun hideAddLibDialog() = _state.update { it.copy(showAddLibDialog = false) }

    /**
     * library.
     */
    fun addLibrary(coordinate: String): Boolean {
        val req = DependencyRequest.parse(coordinate)
        if (req == null) {
            _state.update { it.copy(errorMessage = "Invalid coordinate. Use: group:artifact:version") }
            return false
        }
        if (_state.value.roots.any { it.key == req.key }) {
            _state.update { it.copy(errorMessage = "Already added: ${req.key}") }
            return false
        }

        viewModelScope.launch {
            // FIX27: save error handling — dialog closes regardless
            val project = try { getProject() } catch (_: Exception) { null }
            if (project == null) {
                _state.update {
                    it.copy(showAddLibDialog = false, errorMessage = "Project not found")
                }
                return@launch
            }
            val updated = _state.value.roots + req
            val newProject = project.copy(
                dependencies = updated,
                updatedAt = System.currentTimeMillis()
            )
            val saveOk = try {
                withContext(Dispatchers.IO) {
                    ServiceLocator.projectRepository.save(newProject)
                }
                true
            } catch (e: Exception) {
                _state.update {
                    it.copy(showAddLibDialog = false,
                        errorMessage = "Failed to save: ${e.message}")
                }
                false
            }
            if (!saveOk) return@launch

            // FIX-BUG25: invalidate ProjectSettings cache after save so
            // the Settings tab shows the new dependencies list.
            try {
                com.codebloom.androidstudio.ui.screen.projectsettings
                    .ProjectSettingsViewModel.invalidateCacheFor(_state.value.projectPath)
            } catch (_: Exception) { }

            // FIX-BUG13: invalidate graph cache — the last resolved graph
            // is now stale, and DependenciesScreen's InsightDialog would
            // otherwise keep showing the previous dependency tree until
            // the next build.
            try {
                com.codebloom.androidstudio.data.dependency.DependencyGraphCache
                    .invalidate(_state.value.projectPath)
            } catch (_: Exception) { }
            _state.update {
                it.copy(
                    roots = updated,
                    showAddLibDialog = false,
                    successMessage = "Added ${req.coordinate}"
                )
            }
            refreshResolved()
            startDownload(listOf(req.coordinate))
        }
        return true
    }

    // ═══════════════════════════════════════════════════════════
    //  Remove Library
    // ═══════════════════════════════════════════════════════════

    fun removeLibrary(key: String) {
        val current = _state.value.roots
        val updated = current.filter { it.key != key }
        if (updated.size == current.size) return

        _state.update { it.copy(removingKey = key) }

        viewModelScope.launch {
            // FIX-63-REMOVE-LIB-FINALLY: ensure removingKey is ALWAYS cleared.
            // Previously, early return from getProject()==null left the UI
            // stuck with a spinner forever (removingKey != null, no way to
            // dismiss). Wrapped in try/catch to also clear on any I/O failure.
            try {
                val project = getProject()
                if (project == null) {
                    _state.update {
                        it.copy(removingKey = null, errorMessage = "Project not found")
                    }
                    return@launch
                }
                val newProject = project.copy(
                    dependencies = updated,
                    updatedAt = System.currentTimeMillis()
                )
                withContext(Dispatchers.IO) {
                    ServiceLocator.projectRepository.save(newProject)
                }
                _state.update {
                    it.copy(
                        roots = updated,
                        removingKey = null,
                        successMessage = "Removed"
                    )
                }
                // FIX-BUG25: invalidate ProjectSettings cache
                try {
                    com.codebloom.androidstudio.ui.screen.projectsettings
                        .ProjectSettingsViewModel.invalidateCacheFor(_state.value.projectPath)
                } catch (_: Exception) { }
                // FIX-BUG13: invalidate graph cache
                try {
                    com.codebloom.androidstudio.data.dependency.DependencyGraphCache
                        .invalidate(_state.value.projectPath)
                } catch (_: Exception) { }
                refreshResolved()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        removingKey = null,
                        errorMessage = "Remove failed: ${e.message}"
                    )
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Repositories
    // ═══════════════════════════════════════════════════════════

    fun toggleRepoManager() = _state.update { it.copy(showRepoManager = !it.showRepoManager) }

    fun showAddRepoDialog() = _state.update { it.copy(showAddRepoDialog = true) }
    fun hideAddRepoDialog() = _state.update { it.copy(showAddRepoDialog = false) }

    fun addRepository(name: String, url: String) {
        if (name.isBlank() || url.isBlank()) {
            _state.update { it.copy(errorMessage = "Name and URL required") }
            return
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _state.update { it.copy(errorMessage = "URL must start with http:// or https://") }
            return
        }
        val repo = repoManager.addCustom(name, url)
        _state.update {
            it.copy(
                repositories = repoManager.all(),
                showAddRepoDialog = false,
                successMessage = "Added: ${repo.name}"
            )
        }
    }

    fun removeRepository(id: String) {
        if (!repoManager.remove(id)) {
            _state.update { it.copy(errorMessage = "Cannot remove default repository") }
            return
        }
        _state.update { it.copy(repositories = repoManager.all()) }
    }

    fun setRepoEnabled(id: String, enabled: Boolean) {
        repoManager.setEnabled(id, enabled)
        _state.update { it.copy(repositories = repoManager.all()) }
    }

    fun moveRepoUp(id: String) {
        repoManager.moveUp(id)
        _state.update { it.copy(repositories = repoManager.all()) }
    }

    fun moveRepoDown(id: String) {
        repoManager.moveDown(id)
        _state.update { it.copy(repositories = repoManager.all()) }
    }

    fun resetReposToDefaults() {
        repoManager.resetToDefaults()
        _state.update { it.copy(repositories = repoManager.all()) }
    }

    // ═══════════════════════════════════════════════════════════
    //  Download
    // ═══════════════════════════════════════════════════════════

    fun startDownload(coordinates: List<String>) {
        val path = _state.value.projectPath
        if (path.isBlank() || coordinates.isEmpty()) return
        DependencyDownloadService.start(ServiceLocator.context(), path, coordinates)
    }

    fun cancelDownload() {
        DependencyDownloadService.cancel(ServiceLocator.context())
    }

    fun downloadAll() {
        val coords = _state.value.roots.map { it.coordinate }
        startDownload(coords)
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ServiceLocator.dependencyCache.clearAll()
            }
            _state.update { it.copy(successMessage = "Cache cleared") }
            refreshResolved()
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Feedback
    // ═══════════════════════════════════════════════════════════

    fun consumeMessages() = _state.update { it.copy(errorMessage = null, successMessage = null) }

    // FIX-FEATURE6-FORCE-EXCL: apply forced version via DependencyRequest.strictly.
    fun forceVersion(key: String, forcedVersion: String) {
        val v = forcedVersion.trim()
        if (v.isBlank()) return
        val updated = _state.value.roots.map { req ->
            if (req.key == key) req.copy(strictly = v) else req
        }
        saveRootsAsync(updated, "Pinned $key → $v")
    }

    fun clearForcedVersion(key: String) {
        val updated = _state.value.roots.map { req ->
            if (req.key == key) req.copy(strictly = null) else req
        }
        saveRootsAsync(updated, "Cleared pin: $key")
    }

    fun addExclusion(key: String, group: String, artifact: String) {
        val g = group.trim(); val a = artifact.trim()
        if (g.isBlank() || a.isBlank()) return
        val updated = _state.value.roots.map { req ->
            if (req.key == key) req.copy(exclusions = req.exclusions + (g to a)) else req
        }
        saveRootsAsync(updated, "Excluded $g:$a from $key")
    }

    private fun saveRootsAsync(updated: List<DependencyRequest>, okMsg: String) {
        viewModelScope.launch {
            val project = try { getProject() } catch (_: Exception) { null }
            if (project == null) {
                _state.update { it.copy(errorMessage = "Project not found") }; return@launch
            }
            val newProject = project.copy(
                dependencies = updated,
                updatedAt = System.currentTimeMillis()
            )
            try {
                withContext(Dispatchers.IO) {
                    ServiceLocator.projectRepository.save(newProject)
                }
                _state.update { it.copy(roots = updated, successMessage = okMsg) }
                // FIX-BUG25: invalidate ProjectSettings cache after save
                try {
                    com.codebloom.androidstudio.ui.screen.projectsettings
                        .ProjectSettingsViewModel.invalidateCacheFor(_state.value.projectPath)
                } catch (_: Exception) { }
                // FIX-BUG13: invalidate graph cache
                try {
                    com.codebloom.androidstudio.data.dependency.DependencyGraphCache
                        .invalidate(_state.value.projectPath)
                } catch (_: Exception) { }
                refreshResolved()
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = "Save failed: ${e.message}") }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════════

    private suspend fun getProject(): Project? = withContext(Dispatchers.IO) {
        ServiceLocator.projectRepository.loadAll().find { it.path == _state.value.projectPath }
    }
}
