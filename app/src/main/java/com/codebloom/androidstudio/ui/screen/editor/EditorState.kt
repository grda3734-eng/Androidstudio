package com.codebloom.androidstudio.ui.screen.editor

import com.codebloom.androidstudio.domain.model.FileNode
import com.codebloom.androidstudio.ui.screen.editor.component.FileAction
import java.io.File

// ═══════════════════════════════════════════════════════════════
//  UI-Specific Editor State
//
//  Build/Problem models (LogLevel, LogEntry, ProblemItem, BuildStep,
//  BuildPhase, StepStatus, ProblemSeverity) moved to :core-build
//  → see BuildModels.kt in :core-build (same package).
//
//  Everything below references those models from the same package,
//  so no explicit import is needed at the Kotlin source level.
// ═══════════════════════════════════════════════════════════════

data class OpenFile(
    val path: String,
    val name: String,
    val content: String,
    val isDirty: Boolean = false
)

data class JumpRequest(
    val filePath: String,
    val line: Int,
    val column: Int,
    val length: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

data class FileActionRequest(
    val action: FileAction,
    val node: FileNode
)

data class EditorState(
    val projectPath: String = "",
    val projectName: String = "",
    val rootNodes: List<FileNode> = emptyList(),
    val expandedPaths: Set<String> = emptySet(),

    val openFiles: List<OpenFile> = emptyList(),
    val activeFilePath: String? = null,

    val currentFile: File? = null,
    val currentContent: String = "",
    // Monotonic counter bumped on every programmatic content load/replace
    // so CodeEditorView never skips lazy-loaded content for the same path.
    val editorContentVersion: Long = 0L,
    val hasUnsavedChanges: Boolean = false,
    val dirtyFiles: Set<String> = emptySet(),

    // FIX-UX-LOADING: true while the project tree is being built and the
    // previous session is being restored. Prevents the brief "No file is
    // open" flash before tabs are restored.
    val isLoadingProject: Boolean = false,

    val showFileTree: Boolean = false,
    val showConsole: Boolean = false,
    val consoleTab: Int = 0,

    val isBuilding: Boolean = false,
    val buildPhase: BuildPhase = BuildPhase.IDLE,
    val buildProgress: Float = 0f,
    val buildStepLabel: String = "",
    val buildSteps: List<BuildStep> = emptyList(),
    val showBuildDialog: Boolean = false,
    val buildLog: List<LogEntry> = emptyList(),
    val problems: List<ProblemItem> = emptyList(),

    val pendingJump: JumpRequest? = null,
    val apkPath: String? = null,
    val errorMessage: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val fileAction: FileActionRequest? = null,
    val search: SearchState = SearchState(),
    // FIX-FEATURE8-CONFLICT-DIALOG: conflicts detected pre-build; awaiting user decision
)
