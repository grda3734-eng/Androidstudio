package com.codebloom.androidstudio.ui.screen.settings.storage


import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.common.fonts.FontManager
import com.codebloom.androidstudio.di.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class StorageViewModel : ViewModel() {

    private val _state = MutableStateFlow(StorageState())
    val state: StateFlow<StorageState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            val projectInfos = withContext(Dispatchers.IO) {
                try {
                    val projects = ServiceLocator.projectRepository.loadAll()
                    projects.map { project ->
                        computeProjectInfo(project.name, project.path)
                    }.sortedByDescending { it.sizeBytes }
                } catch (e: Exception) {
                    emptyList()
                }
            }

            val (cacheSize, cacheCount) = withContext(Dispatchers.IO) {
                try {
                    val cache = ServiceLocator.dependencyCache
                    cache.sizeBytes() to cache.count()
                } catch (_: Exception) { 0L to 0 }
            }

            val fontCount = withContext(Dispatchers.IO) {
                try { FontManager.downloadedCount(ServiceLocator.context()) }
                catch (_: Exception) { 0 }
            }
            val fontSize = withContext(Dispatchers.IO) {
                try { FontManager.downloadedTotalBytes(ServiceLocator.context()) }
                catch (_: Exception) { 0L }
            }

            _state.update {
                it.copy(
                    isLoading = false,
                    projects = projectInfos,
                    cacheSizeBytes = cacheSize,
                    cacheArtifactCount = cacheCount,
                    fontsSizeBytes = fontSize,
                    fontsCount = fontCount
                )
            }
        }
    }

    private fun computeProjectInfo(name: String, path: String): ProjectStorageInfo {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) {
            return ProjectStorageInfo(name, path, 0L, 0, exists = false)
        }
        var totalSize = 0L
        var fileCount = 0
        try {
            dir.walkTopDown().forEach { f ->
                if (f.isFile) {
                    totalSize += f.length()
                    fileCount++
                }
            }
        } catch (_: Exception) { }
        return ProjectStorageInfo(
            name = name,
            path = path,
            sizeBytes = totalSize,
            fileCount = fileCount,
            exists = true
        )
    }

    fun clearDependencyCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try { ServiceLocator.dependencyCache.clearAll() } catch (_: Exception) { }
            }
            _state.update { it.copy(snackbarMessage = "✓ Dependency cache cleared") }
            refresh()
        }
    }

    fun clearFonts() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val context = ServiceLocator.context()
                    FontManager.FONTS.forEach { spec ->
                        if (spec.url != null) FontManager.delete(context, spec.id)
                    }
                } catch (_: Exception) { }
            }
            // Reset selection to system
            ServiceLocator.settingsRepository.codeFontId = "system"
            _state.update { it.copy(snackbarMessage = "✓ Fonts cleared") }
            refresh()
        }
    }

    fun consumeSnackbar() = _state.update { it.copy(snackbarMessage = null) }
}
