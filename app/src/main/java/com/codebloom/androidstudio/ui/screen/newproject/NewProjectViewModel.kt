package com.codebloom.androidstudio.ui.screen.newproject


import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// [PERF-REGEX-HOIST]
private val PKG_INVALID_CHARS = Regex("[^a-z0-9]")

class NewProjectViewModel : ViewModel() {

    private val _state = MutableStateFlow(NewProjectState())
    val state: StateFlow<NewProjectState> = _state.asStateFlow()

    fun onNameChange(v: String) {
        val pkg = if (v.isNotBlank())
            "com.example." + v.lowercase().replace(PKG_INVALID_CHARS, "")
        else "com.example.myapp"
        _state.value = _state.value.copy(
            name = v, packageName = pkg, error = null
        )
    }

    fun onPackageChange(v: String) {
        _state.value = _state.value.copy(packageName = v, error = null)
    }

    fun onMinSdkChange(v: Int) {
        _state.value = _state.value.copy(minSdk = v)
    }

    fun onTargetSdkChange(v: Int) {
        _state.value = _state.value.copy(targetSdk = v)
    }

    fun onTemplateChange(v: com.codebloom.androidstudio.domain.model.ProjectTemplate) {
        _state.value = _state.value.copy(template = v)
    }

    fun onJavaVersionChange(v: com.codebloom.androidstudio.domain.model.JavaVersion) {
        _state.value = _state.value.copy(javaVersion = v)
    }

    fun create() {
        val s = _state.value
        if (s.name.isBlank()) {
            _state.update { it.copy(error = "Project name cannot be empty") }
            return
        }
        if (s.minSdk > s.targetSdk) {
            _state.update { it.copy(error = "Min SDK cannot be greater than Target SDK") }
            return
        }
        if (!s.packageName.matches(Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$"))) {
            _state.update { it.copy(error = "Invalid package name") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isCreating = true, error = null, success = false, createdPath = null) }
            try {
                val project = ServiceLocator.createProjectUseCase(
                    name = s.name,
                    packageName = s.packageName,
                    minSdk = s.minSdk,
                    targetSdk = s.targetSdk
                )
                _state.update { it.copy(isCreating = false, success = true, createdPath = project.path) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isCreating = false,
                        success = false,
                        createdPath = null,
                        error = e.message ?: "Project creation failed"
                    )
                }
            }
        }
    }

    fun consumeSuccess() {
        _state.update { it.copy(success = false, createdPath = null) }
    }
}
