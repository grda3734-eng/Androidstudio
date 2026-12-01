package com.codebloom.androidstudio.ui.screen.imports

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.usecase.export.ImportProjectUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ImportProjectViewModel : ViewModel() {

    private val _state = MutableStateFlow(ImportProjectState())
    val state: StateFlow<ImportProjectState> = _state.asStateFlow()

    private val importUseCase = ImportProjectUseCase(ServiceLocator.context(), ServiceLocator.projectRepository)

    fun openSheet() = _state.update { it.copy(isSheetOpen = true, error = null) }
    
    fun closeSheet() {
        _state.value.metadata?.let { importUseCase.cancelImport(it.tempDir) }
        _state.value = ImportProjectState()
    }

    fun analyzeFile(uri: Uri, fileName: String) {
        if (_state.value.isAnalyzing) return
        viewModelScope.launch {
            _state.update { it.copy(isAnalyzing = true, error = null) }
            val result = importUseCase.analyze(uri, fileName)
            result.fold(
                onSuccess = { meta -> _state.update { it.copy(isAnalyzing = false, metadata = meta) } },
                onFailure = { e -> _state.update { it.copy(isAnalyzing = false, error = e.message ?: "Unknown error") } }
            )
        }
    }

    fun confirmImport() {
        val meta = _state.value.metadata ?: return
        if (_state.value.isImporting) return
        
        viewModelScope.launch {
            _state.update { it.copy(isImporting = true, error = null) }
            val result = importUseCase.commit(meta)
            result.fold(
                onSuccess = { dir -> _state.update { it.copy(isImporting = false, importedProjectPath = dir.absolutePath) } },
                onFailure = { e -> _state.update { it.copy(isImporting = false, error = e.message ?: "Import failed") } }
            )
        }
    }

    fun resetState() {
        _state.value = ImportProjectState()
    }
}
