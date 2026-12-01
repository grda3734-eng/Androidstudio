package com.codebloom.androidstudio.ui.screen.editor


import com.codebloom.androidstudio.data.filesystem.FileOperations
import com.codebloom.androidstudio.domain.model.FileNode
import com.codebloom.androidstudio.ui.screen.editor.component.FileAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ═══════════════════════════════════════════════════════
//  Action dispatcher
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.onFileAction(action: FileAction, node: FileNode) {
    _state.value = _state.value.copy(
        fileAction = FileActionRequest(action, node)
    )
}

internal fun EditorViewModel.cancelFileAction() {
    _state.value = _state.value.copy(fileAction = null)
}

// ═══════════════════════════════════════════════════════
//  Delete
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.confirmDelete() {
    val req = _state.value.fileAction ?: return
    if (req.action != FileAction.DELETE) return
    scope.launch {
        val result = withContext(Dispatchers.IO) {
            FileOperations.delete(req.node.file)
        }
        _state.value = _state.value.copy(fileAction = null)
        if (result.success) {
            appendLog(LogLevel.SUCCESS, "Deleted: ${req.node.name}")
            closeTabsUnder(req.node.path)
            refreshFileTree()
        } else {
            appendLog(LogLevel.ERROR, "Delete failed: ${result.error}")
        }
    }
}

// ═══════════════════════════════════════════════════════
//  Rename
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.confirmRename(newName: String) {
    val req = _state.value.fileAction ?: return
    if (req.action != FileAction.RENAME) return
    scope.launch {
        val result = withContext(Dispatchers.IO) {
            FileOperations.rename(req.node.file, newName)
        }
        _state.value = _state.value.copy(fileAction = null)
        if (result.success) {
            appendLog(LogLevel.SUCCESS, "Renamed to: $newName")
            closeTabsUnder(req.node.path)
            refreshFileTree()
        } else {
            appendLog(LogLevel.ERROR, "Rename failed: ${result.error}")
        }
    }
}

// ═══════════════════════════════════════════════════════
//  Copy
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.confirmCopy(destDir: File) {
    val req = _state.value.fileAction ?: return
    if (req.action != FileAction.COPY) return
    scope.launch {
        val result = withContext(Dispatchers.IO) {
            FileOperations.copy(req.node.file, destDir)
        }
        _state.value = _state.value.copy(fileAction = null)
        if (result.success) {
            appendLog(LogLevel.SUCCESS, "Copied: ${req.node.name} → ${destDir.name}")
            refreshFileTree()
        } else {
            appendLog(LogLevel.ERROR, "Copy failed: ${result.error}")
        }
    }
}

// ═══════════════════════════════════════════════════════
//  Move
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.confirmMove(destDir: File) {
    val req = _state.value.fileAction ?: return
    if (req.action != FileAction.MOVE) return
    scope.launch {
        val result = withContext(Dispatchers.IO) {
            FileOperations.move(req.node.file, destDir)
        }
        _state.value = _state.value.copy(fileAction = null)
        if (result.success) {
            appendLog(LogLevel.SUCCESS, "Moved: ${req.node.name} → ${destDir.name}")
            closeTabsUnder(req.node.path)
            refreshFileTree()
        } else {
            appendLog(LogLevel.ERROR, "Move failed: ${result.error}")
        }
    }
}

// ═══════════════════════════════════════════════════════
//  New File
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.confirmCreateFile(fileName: String) {
    val req = _state.value.fileAction ?: return
    if (req.action != FileAction.NEW_FILE) return

    val trimmed = fileName.trim()
    if (trimmed.isBlank()) {
        appendLog(LogLevel.WARNING, "File name cannot be empty")
        return
    }
    if (trimmed.contains('/') || trimmed.contains('\\')) {
        appendLog(LogLevel.ERROR, "File name cannot contain slashes")
        return
    }

    scope.launch {
        val target = File(req.node.file, trimmed)
        val result = withContext(Dispatchers.IO) {
            try {
                if (target.exists()) return@withContext Result.failure<File>(
                    Exception("Already exists: " + trimmed)
                )
                target.parentFile?.mkdirs()
                target.writeText("")
                Result.success(target)
            } catch (e: Exception) {
                Result.failure<File>(e)
            }
        }

        _state.value = _state.value.copy(fileAction = null)

        result.onSuccess { created ->
            appendLog(LogLevel.SUCCESS, "Created file: " + created.name)
            refreshFileTree()
            openFile(created)
        }.onFailure { err ->
            appendLog(LogLevel.ERROR, "Create file failed: " + (err.message ?: "unknown"))
        }
    }
}

// ═══════════════════════════════════════════════════════
//  New Folder
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.confirmCreateFolder(folderName: String) {
    val req = _state.value.fileAction ?: return
    if (req.action != FileAction.NEW_FOLDER) return

    val trimmed = folderName.trim()
    if (trimmed.isBlank()) {
        appendLog(LogLevel.WARNING, "Folder name cannot be empty")
        return
    }
    if (trimmed.contains('/') || trimmed.contains('\\')) {
        appendLog(LogLevel.ERROR, "Folder name cannot contain slashes")
        return
    }

    scope.launch {
        val target = File(req.node.file, trimmed)
        val result = withContext(Dispatchers.IO) {
            try {
                if (target.exists()) return@withContext Result.failure<File>(
                    Exception("Already exists: " + trimmed)
                )
                if (!target.mkdirs()) return@withContext Result.failure<File>(
                    Exception("mkdirs failed")
                )
                Result.success(target)
            } catch (e: Exception) {
                Result.failure<File>(e)
            }
        }

        _state.value = _state.value.copy(fileAction = null)

        result.onSuccess { created ->
            appendLog(LogLevel.SUCCESS, "Created folder: " + created.name)
            val expanded = _state.value.expandedPaths + req.node.path
            _state.value = _state.value.copy(expandedPaths = expanded)
            refreshFileTree()
        }.onFailure { err ->
            appendLog(LogLevel.ERROR, "Create folder failed: " + (err.message ?: "unknown"))
        }
    }
}

// ═══════════════════════════════════════════════════════
//  Helper: close tabs under a deleted/moved path
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.closeTabsUnder(path: String) {
    val remaining = _state.value.openFiles.filterNot {
        it.path == path || it.path.startsWith("$path/")
    }
    if (remaining.size == _state.value.openFiles.size) return
    val newActive = _state.value.activeFilePath?.takeIf { p ->
        remaining.any { it.path == p }
    }
    val activeFile = remaining.find { it.path == newActive }
    _state.value = _state.value.copy(
        openFiles = remaining,
        activeFilePath = newActive,
        currentFile = activeFile?.let { File(it.path) },
        currentContent = activeFile?.content ?: "",
        editorContentVersion = _state.value.editorContentVersion + 1,
        hasUnsavedChanges = activeFile?.isDirty ?: false,
        dirtyFiles = _state.value.dirtyFiles.filterNot {
            it == path || it.startsWith("$path/")
        }.toSet()
    )
}
