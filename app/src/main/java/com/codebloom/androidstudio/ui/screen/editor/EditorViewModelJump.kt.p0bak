package com.codebloom.androidstudio.ui.screen.editor


import com.codebloom.androidstudio.ui.screen.editor.codeeditor.EditorInstanceHolder
import com.codebloom.androidstudio.ui.screen.editor.problems.AutoFixSuggester
import kotlinx.coroutines.flow.update
import java.io.File

// ═══════════════════════════════════════════════════════
//  Undo / Redo
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.onUndoRedoChanged(canUndo: Boolean, canRedo: Boolean) {
    if (_state.value.canUndo == canUndo && _state.value.canRedo == canRedo) return
    _state.update { it.copy(canUndo = canUndo, canRedo = canRedo) }
}

internal fun EditorViewModel.undo() {
    val ed = EditorInstanceHolder.get() ?: return
    try {
        ed.undo()
        _state.update { it.copy(canUndo = ed.canUndo(), canRedo = ed.canRedo()) }
    } catch (_: Throwable) { }
}

internal fun EditorViewModel.redo() {
    val ed = EditorInstanceHolder.get() ?: return
    try {
        ed.redo()
        _state.update { it.copy(canUndo = ed.canUndo(), canRedo = ed.canRedo()) }
    } catch (_: Throwable) { }
}

// ═══════════════════════════════════════════════════════
//  Error Jump (from Problems tab)
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.jumpToProblem(problem: ProblemItem) {
    if (problem.file.isBlank()) return
    val target = resolveProblemFile(problem.file) ?: return
    if (!target.exists()) return
    openFile(target)
    _state.value = _state.value.copy(
        pendingJump = JumpRequest(
            filePath = target.absolutePath,
            line = problem.line.coerceAtLeast(1),
            column = problem.column.coerceAtLeast(0)
        )
    )
    // Auto-Fix suggestions
    try {
        val suggestions = AutoFixSuggester.suggest(problem, File(_state.value.projectPath))
        suggestions.forEach { s ->
            appendLog(LogLevel.INFO, "💡 ${s.title}: ${s.description}")
        }
    } catch (_: Exception) { }
}

internal fun EditorViewModel.clearPendingJump() {
    _state.value = _state.value.copy(pendingJump = null)
}

internal fun EditorViewModel.resolveProblemFile(path: String): File? {
    val direct = File(path)
    if (direct.exists() && direct.isFile) return direct
    val projectDir = File(_state.value.projectPath)
    if (!projectDir.exists()) return null
    val relative = File(projectDir, path)
    if (relative.exists() && relative.isFile) return relative
    val fileName = path.substringAfterLast('/')
    return projectDir.walkTopDown()
        .maxDepth(10)
        .firstOrNull { it.isFile && it.name == fileName }
}
