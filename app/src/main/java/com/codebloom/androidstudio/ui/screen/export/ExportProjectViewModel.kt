package com.codebloom.androidstudio.ui.screen.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.domain.usecase.export.ExportOptions
import com.codebloom.androidstudio.domain.usecase.export.ExportProjectUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ExportProjectViewModel : ViewModel() {

    private val _state = MutableStateFlow(ExportProjectState())
    val state: StateFlow<ExportProjectState> = _state.asStateFlow()

    private val exportUseCase = ExportProjectUseCase(ServiceLocator.context())
    private var currentProject: Project? = null

    fun loadProject(projectPath: String) {
        viewModelScope.launch {
            val project = withContext(Dispatchers.IO) {
                ServiceLocator.projectRepository.loadAll().find { it.path == projectPath }
            }
            currentProject = project
        }
    }

    fun setFormat(format: com.codebloom.androidstudio.domain.usecase.export.ExportFormat) {
        _state.update { it.copy(format = format) }
    }

    fun setAuthor(author: String) = _state.update { it.copy(author = author) }
    fun setDescription(desc: String) = _state.update { it.copy(description = desc) }
    fun setBundleDeps(bundle: Boolean) = _state.update { it.copy(bundleDependencies = bundle) }

    fun startExport() {
        // FIX-BUG21: report an error instead of silently returning when
        // the project hasn't been loaded yet (fast-tap race).
        val project = currentProject
        if (project == null) {
            _state.update { it.copy(error = "Project not loaded — please retry in a moment") }
            return
        }
        if (_state.value.isExporting) return

        viewModelScope.launch {
            _state.update { it.copy(isExporting = true, error = null) }
            val options = ExportOptions(
                format = _state.value.format,
                author = _state.value.author,
                description = _state.value.description,
                bundleDependencies = _state.value.bundleDependencies
            )
            val result = exportUseCase(project, options)
            result.fold(
                onSuccess = { file ->
                    _state.update { it.copy(isExporting = false, exportedFile = file) }
                },
                onFailure = { e ->
                    _state.update { it.copy(isExporting = false, error = e.message ?: "Export failed") }
                }
            )
        }
    }

    fun reset() {
        _state.value = ExportProjectState()
    }
}
