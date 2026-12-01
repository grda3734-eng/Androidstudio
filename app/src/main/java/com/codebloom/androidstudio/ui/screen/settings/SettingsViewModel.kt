package com.codebloom.androidstudio.ui.screen.settings


import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.toolchain.ReleaseKeystoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsState(
    val isLoading: Boolean = true,
    val themeMode: Int = 0,
    val keystoreStatus: ReleaseKeystoreManager.Status? = null,
    val keystoreError: String? = null,
    val cacheSizeBytes: Long = 0L,
    val cacheArtifactCount: Int = 0,
    val snackbarMessage: String? = null
)

class SettingsViewModel : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsState(themeMode = ServiceLocator.settingsRepository.themeMode)
    )
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private val keystoreManager: ReleaseKeystoreManager by lazy {
        ReleaseKeystoreManager(ServiceLocator.context())
    }

    init { refreshAll() }

    fun refreshAll() {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    themeMode = ServiceLocator.settingsRepository.themeMode
                )
            }
            val keystoreResult = withContext(Dispatchers.IO) {
                try { Result.success(keystoreManager.checkStatus()) }
                catch (e: Exception) {
                    Result.failure<ReleaseKeystoreManager.Status>(e)
                }
            }
            val cacheInfo = withContext(Dispatchers.IO) {
                try {
                    val cache = ServiceLocator.dependencyCache
                    cache.sizeBytes() to cache.count()
                } catch (_: Exception) { 0L to 0 }
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    keystoreStatus = keystoreResult.getOrNull(),
                    keystoreError = keystoreResult.exceptionOrNull()?.message,
                    cacheSizeBytes = cacheInfo.first,
                    cacheArtifactCount = cacheInfo.second
                )
            }
        }
    }

    fun setThemeMode(mode: Int) {
        ServiceLocator.settingsRepository.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun refreshKeystore() {
        keystoreManager.clearCache()
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val status = withContext(Dispatchers.IO) {
                try { keystoreManager.checkStatus(forceRefresh = true) }
                catch (_: Exception) { null }
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    keystoreStatus = status,
                    keystoreError = null
                )
            }
        }
    }

    fun saveCustomKeystoreCredentials(alias: String, password: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try { keystoreManager.saveCustom(alias, password) }
                catch (_: Exception) { false }
            }
            _state.update {
                it.copy(snackbarMessage = if (ok) "Credentials saved" else "Failed to save credentials")
            }
            if (ok) refreshKeystore()
        }
    }

    fun clearCustomKeystoreCredentials() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try { keystoreManager.clearCustom() }
                catch (_: Exception) { false }
            }
            _state.update {
                it.copy(snackbarMessage = if (ok) "Credentials cleared" else "Failed to clear credentials")
            }
            if (ok) refreshKeystore()
        }
    }

    fun clearDependencyCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try { ServiceLocator.dependencyCache.clearAll() } catch (_: Exception) { }
            }
            _state.update {
                it.copy(
                    cacheSizeBytes = 0L,
                    cacheArtifactCount = 0,
                    snackbarMessage = "Dependency cache cleared"
                )
            }
        }
    }

    fun instructions(): String = keystoreManager.instructions()

    fun consumeSnackbar() = _state.update { it.copy(snackbarMessage = null) }
}
