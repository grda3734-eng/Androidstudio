package com.codebloom.androidstudio.ui.screen.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.model.FileNode
import com.codebloom.androidstudio.domain.model.flatten
import com.codebloom.androidstudio.service.BuildForegroundState
import com.codebloom.androidstudio.toolchain.installer.ApkInstallerV2
import com.codebloom.androidstudio.toolchain.installer.InstallDiagnostic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Editor ViewModel —
 */
class EditorViewModel : ViewModel() {

    internal val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()

    /** Latest InstallDiagnostic for UI display */
    private val _lastInstallDiagnostic = MutableStateFlow<InstallDiagnostic?>(null)
    val lastInstallDiagnostic: StateFlow<InstallDiagnostic?> =
        _lastInstallDiagnostic.asStateFlow()

    fun clearInstallDiagnostic() { _lastInstallDiagnostic.value = null }

    internal val scope: CoroutineScope get() = viewModelScope

    internal var refreshJob: Job? = null
    internal var autoSaveJob: Job? = null
    internal var installJob: Job? = null // FIX-11
    internal var tabLoadJob: Job? = null
    internal var tabLoadGeneration: Long = 0L
    internal var lastTreeHash: Int = 0
    internal val autoSavePending = java.util.concurrent.atomic.AtomicBoolean(false)
    internal val timeFmtTL: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
    internal val timeFmt: SimpleDateFormat get() = timeFmtTL.get()!!  // FIX-07

    // P3-FIX: pruned unused search fields (projectSearchJob, UI_* timings)
    internal var searchDebounceJob: Job? = null

    internal val SEARCH_DEBOUNCE_MS = 220L

    init {
        viewModelScope.launch {
            // NOTE: StateFlow already conflates by design — .conflate() is
            // a no-op on StateFlow and Kotlin 2.3 marks it deprecated.
            // The recompose cost during builds is addressed by making the
            // ConsolePanel read logs from a separate derived StateFlow
            // (planned optimization). For now, this is the raw collector.
            BuildForegroundState.state
                .collect { s ->
                if (_state.value.projectPath.isBlank()) return@collect
                if (s.projectPath.isNotBlank() && s.projectPath != _state.value.projectPath) {
                    return@collect
                }
                _state.value = _state.value.copy(
                    isBuilding = s.isRunning,
                    buildProgress = s.progress,
                    buildPhase = s.phase,
                    buildStepLabel = s.stepLabel,
                    buildSteps = s.steps,
                    buildLog = s.logs,
                    problems = s.problems,
                    apkPath = s.apkPath,
                    errorMessage = s.error
                )
                if (!s.isRunning && s.apkPath != null && s.packageName.isNotBlank()) {
                    val apkPath = s.apkPath!!
                    val pkgName = s.packageName
                    // FIX-FOREGROUND: skip auto-install from background.
                    // Android 10+ blocks startActivity() from background.
                    // Queue for retry when user opens the app.
                    if (!com.codebloom.androidstudio.AppState.isForeground) {
                        com.codebloom.androidstudio.AppState.pendingInstallApk = apkPath
                        com.codebloom.androidstudio.AppState.pendingInstallPkg = pkgName
                        appendLog(LogLevel.INFO,
                            "Build succeeded in background — install deferred until app is opened")
                        BuildForegroundState.consumeResult()
                        return@collect
                    }
                    startInstall(apkPath, pkgName)
                }
            }
        }
    }

    /**
     * FIX-FOREGROUND: retry any pending install when app comes to foreground.
     */
    init {
        viewModelScope.launch {
            com.codebloom.androidstudio.AppState.isForegroundFlow.collect { fg ->
                if (fg &&
                    com.codebloom.androidstudio.AppState.pendingInstallApk != null &&
                    installJob?.isActive != true
                ) {
                    val apk = com.codebloom.androidstudio.AppState.pendingInstallApk!!
                    val pkg = com.codebloom.androidstudio.AppState.pendingInstallPkg ?: return@collect
                    com.codebloom.androidstudio.AppState.pendingInstallApk = null
                    com.codebloom.androidstudio.AppState.pendingInstallPkg = null
                    startInstall(apk, pkg)
                }
            }
        }
    }

    /**
     * FIX-FOREGROUND: central install entry point — used by auto-install and retry observer.
     */
    internal fun startInstall(apkPath: String, pkgName: String) {
        val previousJob = installJob
        if (previousJob?.isActive == true) {
            appendLog(LogLevel.WARNING,
                "Previous install still active — cancelling to install newer APK")
            previousJob.cancel()
        }
        installJob = viewModelScope.launch {
            // FIX-11: join() is suspend — must run inside the new coroutine.
            // Captured previousJob is the OLD job; the new one is being assigned
            // to installJob just below, so no self-join is possible.
            try {
                if (previousJob != null && previousJob.isActive) {
                    previousJob.join()
                }
            } catch (_: Exception) { }
            BuildForegroundState.consumeResult()
            var _installer: ApkInstallerV2? = null
            try {
                val listener = object : ApkInstallerV2.Listener {
                    override suspend fun onLog(level: String, message: String) {
                        withContext(Dispatchers.Main) {
                            val lv = when (level) {
                                "SUCCESS" -> LogLevel.SUCCESS
                                "WARNING" -> LogLevel.WARNING
                                "ERROR" -> LogLevel.ERROR
                                else -> LogLevel.INFO
                            }
                            appendLog(lv, message)
                        }
                    }
                    override suspend fun onDiagnostic(d: InstallDiagnostic) {
                        withContext(Dispatchers.Main) {
                            _lastInstallDiagnostic.value = d
                            appendLog(LogLevel.INFO, "Install: ${d.title}")
                            if (!d.suggestion.isNullOrBlank()) {
                                appendLog(LogLevel.INFO, "  → ${d.suggestion}")
                            }
                        }
                    }
                }
                val inst = ApkInstallerV2(ServiceLocator.context(), listener)
                _installer = inst
                inst.installAndLaunch(apk = File(apkPath), packageName = pkgName)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    appendLog(LogLevel.ERROR, "Install error: ${e.message}")
                }
            } finally {
                try { _installer?.close() } catch (_: Exception) { }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        saveSession()
        refreshJob?.cancel()
        autoSaveJob?.cancel()
        installJob?.cancel() // FIX-11
        tabLoadJob?.cancel()
        TreeCache.invalidate(_state.value.projectPath)
        // FIX-28: clean up completed-build state so a fresh ViewModel
        // (after navigating away and back) starts without stale result.
        // releaseFor() only clears if not running — safe during active build.
        BuildForegroundState.releaseFor(_state.value.projectPath)
    }
}
