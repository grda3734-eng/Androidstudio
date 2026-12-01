package com.codebloom.androidstudio.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DependencyDownloadService UI
 */
object DependencyForegroundState {

    private const val MAX_LOGS = 500

    // P0-FIX: ThreadLocal — SimpleDateFormat is not thread-safe
    private val timeFmtTL: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    }
    private val timeFmt: SimpleDateFormat get() = timeFmtTL.get()!!

    enum class Level { INFO, SUCCESS, WARNING, ERROR }

    data class LogLine(val time: String, val level: Level, val message: String)

    data class DepsRunState(
        val isRunning: Boolean = false,
        val projectPath: String = "",
        val phase: String = "",
        val current: Int = 0,
        val total: Int = 0,
        val currentArtifact: String = "",
        val logs: List<LogLine> = emptyList(),
        val resultSuccess: Boolean? = null,
        val resolvedCount: Int = 0,
        val fromCacheCount: Int = 0,
        val error: String? = null,
        val startedAt: Long = 0L,
        val finishedAt: Long = 0L
    ) {
        val progress: Float
            get() = if (total <= 0) 0f else current.toFloat() / total

        val elapsedMs: Long
            get() = if (startedAt == 0L) 0L
            else (if (finishedAt > 0) finishedAt else System.currentTimeMillis()) - startedAt
    }

    private val _state = MutableStateFlow(DepsRunState())
    val state: StateFlow<DepsRunState> = _state.asStateFlow()

    fun start(roots: List<String>, projectPath: String = "") {
        _state.value = DepsRunState(
            isRunning = true,
            projectPath = projectPath,
            phase = "Preparing...",
            logs = listOf(LogLine(timeFmt.format(Date()), Level.INFO,
                "Resolving ${roots.size} root dependencies...")),
            startedAt = System.currentTimeMillis()
        )
    }

    fun updatePhase(phase: String) {
        _state.update { it.copy(phase = phase) }
    }

    fun updateProgress(current: Int, total: Int, artifact: String) {
        _state.update { it.copy(current = current, total = total, currentArtifact = artifact) }
    }

    fun appendLog(level: Level, message: String) {
        val now = timeFmt.format(Date())
        val newLines = message.split("\n").map { LogLine(now, level, it) }
        _state.update { cur ->
            val combined = cur.logs + newLines
            cur.copy(logs = if (combined.size > MAX_LOGS) combined.takeLast(MAX_LOGS) else combined)
        }
    }

    fun finish(success: Boolean, resolvedCount: Int, fromCache: Int, error: String?) {
        _state.update {
            it.copy(
                isRunning = false,
                resultSuccess = success,
                resolvedCount = resolvedCount,
                fromCacheCount = fromCache,
                error = error,
                phase = if (success) "Done" else "Failed",
                finishedAt = System.currentTimeMillis()
            )
        }
    }

    fun clear() { _state.value = DepsRunState() }

    fun current(): DepsRunState = _state.value

    /** One-shot consumption for UI */
    private val consumeLock = Any()

    fun consumeResult(): DepsRunState? = synchronized(consumeLock) {
        // FIX-04: atomic consume
        val cur = _state.value
        if (cur.resultSuccess == null) return null
        _state.value = cur.copy(resultSuccess = null, error = null, finishedAt = 0L)
        cur
    }
}
