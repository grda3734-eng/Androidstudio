package com.codebloom.androidstudio.ui.screen.projectsettings


import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.model.JavaVersion
import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.domain.usecase.UpdateProjectSettingsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProjectSettingsViewModel : ViewModel() {

    companion object {
        // FIX-SETTINGS-FAST: in-memory cache so navigating back-and-forth
        // to Settings doesn't hit disk on every loadProject().
        private val projectCache = java.util.concurrent.ConcurrentHashMap<String, Project>()

        /**
         * FIX-BUG22: invalidate the settings cache after a project is deleted
         * so a recreated project with the same path doesn't inherit stale
         * settings from the deleted one.
         */
        fun invalidateCacheFor(projectPath: String) {
            if (projectPath.isNotBlank()) projectCache.remove(projectPath)
        }
    }

    private val _state = MutableStateFlow(ProjectSettingsState())
    val state: StateFlow<ProjectSettingsState> = _state.asStateFlow()

    private val updateUseCase: UpdateProjectSettingsUseCase by lazy {
        UpdateProjectSettingsUseCase(
            ServiceLocator.context(),
            ServiceLocator.projectRepository,
            ServiceLocator.sessionRepository
        )
    }

    fun loadProject(projectPath: String) {
        if (projectPath.isBlank()) return

        // FIX-SETTINGS-FAST: try the in-memory cache first — this makes
        // the navigation transition smooth by avoiding disk I/O, and
        // also prevents the "Editor → Settings" animation from being
        // interrupted by an empty isLoading state.
        projectCache[projectPath]?.let { cached ->
            populateFromProject(cached)
            return
        }

        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null)
            val project = withContext(Dispatchers.IO) {
                ServiceLocator.projectRepository.loadAll()
                    .find { it.path == projectPath }
            }
            if (project == null) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = "Project not found"
                )
                return@launch
            }
            projectCache[projectPath] = project
            populateFromProject(project)
        }
    }

    private fun populateFromProject(project: Project) {
        _state.value = ProjectSettingsState(
            isLoading = false,
            project = project,
            name = project.name,
            packageName = project.packageName,
            versionCode = project.versionCode,
            versionName = project.versionName,
            minSdk = project.minSdk,
            targetSdk = project.targetSdk,
            originalName = project.name,
            originalPackage = project.packageName,
            originalVersionCode = project.versionCode,
            originalVersionName = project.versionName,
            originalMinSdk = project.minSdk,
            originalTargetSdk = project.targetSdk,
            javaVersion = JavaVersion.fromString(project.javaVersion),
            originalJavaVersion = JavaVersion.fromString(project.javaVersion),
            viewBindingEnabled = project.viewBindingEnabled,
            originalViewBinding = project.viewBindingEnabled
        )
    }

    fun onNameChange(s: String) = _state.update { it.copy(name = s, error = null) }
    fun onPackageChange(s: String) = _state.update { it.copy(packageName = s, error = null) }
    fun onVersionCodeChange(v: Int) = _state.update { it.copy(versionCode = v, error = null) }
    fun onVersionNameChange(s: String) = _state.update { it.copy(versionName = s, error = null) }
    fun onMinSdkChange(v: Int) = _state.update { it.copy(minSdk = v, error = null) }
    fun onTargetSdkChange(v: Int) = _state.update { it.copy(targetSdk = v, error = null) }
    fun onJavaVersionChange(v: JavaVersion) = _state.update { it.copy(javaVersion = v, error = null) }
    fun onViewBindingChange(v: Boolean) = _state.update { it.copy(viewBindingEnabled = v, error = null) }

    fun save() {
        val s = _state.value
        val project = s.project ?: return
        if (s.isSaving) return
        if (!s.hasChanges) {
            _state.update { it.copy(saveSuccess = true) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, error = null, saveSuccess = false) }
            // FIX-BUG2: reload project from disk to capture latest dependencies
            // (they may have been added/removed in the Dependencies tab).
            val freshProject = try {
                withContext(Dispatchers.IO) {
                    ServiceLocator.projectRepository.loadAll()
                        .find { it.path == project.path }
                } ?: project
            } catch (_: Exception) { project }
            val result = updateUseCase(
                project = freshProject,
                newName = s.name.trim(),
                newPackage = s.packageName.trim(),
                newMinSdk = s.minSdk,
                newTargetSdk = s.targetSdk,
                newJavaVersion = s.javaVersion,
                newVersionCode = s.versionCode,
                newVersionName = s.versionName.trim(),
                newViewBinding = s.viewBindingEnabled
            )
            when (result) {
                is UpdateProjectSettingsUseCase.Result.Success -> {
                    // FIX-SETTINGS-CACHE: invalidate so next visit reads fresh
                    projectCache.remove(project.path)
                    if (result.updated.path != project.path) {
                        projectCache.remove(result.updated.path)
                    }
                    _state.update {
                        it.copy(
                            isSaving = false,
                            saveSuccess = true,
                            project = result.updated,
                            originalName = result.updated.name,
                            originalPackage = result.updated.packageName,
                            originalVersionCode = result.updated.versionCode,
                            originalVersionName = result.updated.versionName,
                            originalMinSdk = result.updated.minSdk,
                            originalTargetSdk = result.updated.targetSdk,
                            originalJavaVersion = JavaVersion.fromString(result.updated.javaVersion),
                            originalViewBinding = result.updated.viewBindingEnabled,
                            wasPackageChanged = it.willChangePackage,
                            lastReport = result.report
                        )
                    }
                }
                is UpdateProjectSettingsUseCase.Result.Failure -> {
                    _state.update { it.copy(isSaving = false, error = result.message) }
                }
            }
        }
    }

    fun consumeSuccess() = _state.update { it.copy(saveSuccess = false, lastReport = null) }
    fun consumeError() = _state.update { it.copy(error = null) }
}
