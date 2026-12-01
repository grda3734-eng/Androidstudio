package com.codebloom.androidstudio.ui.screen.editor

// ═══════════════════════════════════════════════════════════════
//  Build & Problem Models
//
//  These models are shared between :app (UI) and :core-build
//  (services, exporters). They live in :core-build to break
//  the circular dependency that used to exist when they were
//  defined alongside UI state.
//
//  Package name is kept identical to the original location so
//  existing imports in :app continue to work unchanged.
// ═══════════════════════════════════════════════════════════════

enum class LogLevel { INFO, SUCCESS, WARNING, ERROR }

data class LogEntry(
    val time: String,
    val level: LogLevel,
    val message: String
)

enum class ProblemSeverity { ERROR, WARNING, INFO }

data class ProblemItem(
    val file: String,
    val line: Int,
    val column: Int,
    val message: String,
    val severity: ProblemSeverity = ProblemSeverity.ERROR
)

enum class BuildPhase {
    IDLE, PREPARING, COMPILING_RES, COMPILING_JAVA,
    DEXING, PACKAGING, ALIGNING, SIGNING, DONE, FAILED, CANCELLED
}

enum class StepStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED,
    SKIPPED
}

data class BuildStep(
    val index: Int,
    val total: Int,
    val name: String,
    val status: StepStatus = StepStatus.PENDING,
    val durationMs: Long = 0,
    val message: String = ""
)
