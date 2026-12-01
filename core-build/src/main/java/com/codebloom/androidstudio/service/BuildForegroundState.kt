package com.codebloom.androidstudio.service

import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.ui.screen.editor.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * BuildService EditorViewModel
 * - Ring buffer logs (2000) problems (500) → OOM
 * - `update{}` `_state.value =`
 * - `releaseFor(projectPath)`
 * - UI
 */
object BuildForegroundState {

    private const val MAX_LOGS = 2000
    private const val MAX_PROBLEMS = 500
    private const val MAX_STEPS = 64

    private val timeFmtTL: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
    private val timeFmt: SimpleDateFormat get() = timeFmtTL.get()!!  // FIX-07

    data class BuildRunState(
        val isRunning: Boolean = false,
        val projectPath: String = "",
        val projectName: String = "",
        val packageName: String = "",
        val variant: BuildVariant = BuildVariant.DEBUG,
        val progress: Float = 0f,
        val phase: BuildPhase = BuildPhase.IDLE,
        val stepLabel: String = "",
        val steps: List<BuildStep> = emptyList(),
        val logs: List<LogEntry> = emptyList(),
        val problems: List<ProblemItem> = emptyList(),
        val apkPath: String? = null,
        val error: String? = null,
        val startedAt: Long = 0L,
        val finishedAt: Long = 0L
    ) {
        val elapsedMs: Long
            get() = if (startedAt == 0L) 0L
            else (if (finishedAt > 0) finishedAt else System.currentTimeMillis()) - startedAt
    }

    private val _state = MutableStateFlow(BuildRunState())
    val state: StateFlow<BuildRunState> = _state.asStateFlow()

    fun start(projectPath: String, projectName: String, packageName: String, variant: BuildVariant = BuildVariant.DEBUG) {
        _state.value = BuildRunState(
            isRunning = true,
            projectPath = projectPath,
            projectName = projectName,
            packageName = packageName,
            variant = variant,
            phase = BuildPhase.PREPARING,
            stepLabel = "Preparing...",
            startedAt = System.currentTimeMillis()
        )
    }

    /** WARNING: Always use this method — not _state.value = directly */
    fun update(transform: (BuildRunState) -> BuildRunState) {
        _state.update(transform)
    }

    fun appendLog(level: LogLevel, message: String) {
        val now = timeFmt.format(Date())
        val lines = if (message.isBlank()) listOf("") else message.split("\n")
        val newEntries = lines.map { LogEntry(now, level, it) }

        _state.update { current ->
            val combined = current.logs + newEntries
            val trimmed = if (combined.size > MAX_LOGS) {
                combined.takeLast(MAX_LOGS)
            } else combined
            current.copy(logs = trimmed)
        }
    }

    fun appendProblems(newProblems: List<ProblemItem>) {
        if (newProblems.isEmpty()) return
        _state.update { current ->
            val existing = current.problems.toHashSet()
            val filtered = newProblems.filter { existing.add(it) }
            if (filtered.isEmpty()) return@update current

            val combined = current.problems + filtered
            val trimmed = if (combined.size > MAX_PROBLEMS) {
                combined.takeLast(MAX_PROBLEMS)
            } else combined
            current.copy(problems = trimmed)
        }
    }

    fun updateSteps(transform: (List<BuildStep>) -> List<BuildStep>) {
        _state.update { current ->
            current.copy(steps = transform(current.steps).take(MAX_STEPS))
        }
    }

    fun finish(success: Boolean, apkPath: String?, error: String?) {
        _state.update {
            it.copy(
                isRunning = false,
                apkPath = apkPath,
                error = error,
                phase = if (success) BuildPhase.DONE else BuildPhase.FAILED,
                finishedAt = System.currentTimeMillis()
            )
        }
    }

    fun clear() {
        _state.value = BuildRunState()
    }

    fun current(): BuildRunState = _state.value

    // FIX-BUG24: document the lock design choice.
    // `consumeLock` is a singleton-level monitor (private val inside object).
    // It guarantees atomic read-and-clear of `apkPath`/`error` fields so
    // concurrent consumeResult() callers cannot both observe the same result.
    // AtomicReference alone would require a CAS loop updating two fields
    // together; synchronized is simpler and equivalent here.
    /** One-shot result consumption (for auto-install) */
    private val consumeLock = Any()

    fun consumeResult(): BuildRunState? = synchronized(consumeLock) {
        // FIX-04: atomic consume — prevents double-install race
        val current = _state.value
        if (current.apkPath == null && current.error == null) return null
        _state.value = current.copy(apkPath = null, error = null, finishedAt = 0L)
        current
    }

    /** Free memory when project closes and no build is running */
    fun releaseFor(projectPath: String) {
        val current = _state.value
        if (current.projectPath == projectPath && !current.isRunning) {
            clear()
        }
    }
}
