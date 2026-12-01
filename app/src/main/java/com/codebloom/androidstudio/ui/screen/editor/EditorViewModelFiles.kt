package com.codebloom.androidstudio.ui.screen.editor

import com.codebloom.androidstudio.data.repository.ProjectSession
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.model.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ═══════════════════════════════════════════════════════
//  Load project + File tree
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.loadProject(path: String) {
    if (path.isBlank()) return
    val root = File(path)
    if (!root.exists() || !root.isDirectory) {
        _state.value = _state.value.copy(errorMessage = "Invalid path: $path")
        return
    }

    // ═══ Invalidate previous project cache ═══
    val prevPath = _state.value.projectPath
    if (prevPath.isNotBlank() && prevPath != path) {
        TreeCache.invalidate(prevPath)
    }

    // FIX-NAME-FLASH: set projectName synchronously so the top bar never
    // shows the "Editor" placeholder while the file tree is being built.
    // FIX-UX-LOADING: also set isLoadingProject = true and clear any
    // previous project's file state so we don't briefly show the wrong
    // content (or the "No file is open" empty state) during the transition.
    _state.update {
        it.copy(
            projectPath = path,
            projectName = root.name,
            expandedPaths = emptySet(),
            errorMessage = null,
            isLoadingProject = true,
            currentFile = null,
            currentContent = "",
            editorContentVersion = it.editorContentVersion + 1,
            openFiles = emptyList(),
            activeFilePath = null,
            hasUnsavedChanges = false,
            dirtyFiles = emptySet()
        )
    }

    scope.launch {
        try {
            val cached = TreeCache.get(path)
            val nodes = cached ?: withContext(Dispatchers.IO) {
                listOf(FileNode.build(root)).also { TreeCache.put(path, it) }
            }
            // Guard: user may have navigated away before tree finished loading
            _state.update { current ->
                if (current.projectPath != path) current
                else current.copy(rootNodes = nodes)
            }
            tryRestoreSession(path)
            startFileTreeWatcher()
        } finally {
            // FIX-UX-LOADING: always clear the loading flag so the empty
            // state can appear if the user truly has no open tabs. Guard
            // against a newer project taking over.
            _state.update { current ->
                if (current.projectPath != path) current
                else current.copy(isLoadingProject = false)
            }
        }
    }
}

internal fun EditorViewModel.startFileTreeWatcher() {
    refreshJob?.cancel()
    refreshJob = scope.launch {
        while (isActive) {
            delay(5_000)   // P1-FIX: 1.5s → 5s to reduce battery drain
            // [PERF-WATCHER-FG]
            // Walking the file tree while the app is backgrounded wastes battery.
            // AppState is maintained by ActivityLifecycleCallbacks in App.kt.
            if (!com.codebloom.androidstudio.AppState.isForeground) continue
            checkForChanges()
        }
    }
}

internal suspend fun EditorViewModel.checkForChanges() {
    val path = _state.value.projectPath
    if (path.isBlank()) return
    val hash = withContext(Dispatchers.IO) {
        try {
            // P1-FIX: prune traversal (not just results). filterNot only
            // skips matching entries but still enters heavy directories
            // (build/, .gradle/, .git/, .idea/) causing slow scans.
            val heavyDirs = setOf(
                "build", ".gradle", ".git", ".idea", ".ide",
                ".kotlin", "node_modules", "captures"
            )
            File(path).walkTopDown()
                .onEnter { dir ->
                    dir.absolutePath == path || (
                        dir.name !in heavyDirs && !dir.name.startsWith(".")
                    )
                }
                .maxDepth(12)
                .asSequence()
                .filter { it.isFile }
                .take(5000)
                .map { "${it.absolutePath}:${it.lastModified()}" }
                .joinToString("|").hashCode()
        } catch (e: Exception) { 0 }
    }
    if (hash != lastTreeHash && lastTreeHash != 0) refreshFileTree()
    lastTreeHash = hash
}

internal fun EditorViewModel.refreshFileTree() {
    scope.launch {
        val path = _state.value.projectPath
        if (path.isBlank()) return@launch
        val root = File(path)
        val nodes = withContext(Dispatchers.IO) { listOf(FileNode.build(root)) }
        TreeCache.put(path, nodes)
        _state.value = _state.value.copy(rootNodes = nodes)
    }
}

internal fun EditorViewModel.toggleFolder(node: FileNode) {
    if (!node.isDirectory) { openFile(node.file); return }
    val c = _state.value.expandedPaths
    _state.value = _state.value.copy(
        expandedPaths = if (node.path in c) c - node.path else c + node.path
    )
}

internal fun EditorViewModel.expandAll() {
    // P1-FIX:
    // async Dispatchers.Defaultmain
    // thread /
    // snapshot rootNodes (walk
    val snapshot = _state.value.rootNodes
    scope.launch(Dispatchers.Default) {
        val all = mutableSetOf<String>()
        fun walk(nodes: List<FileNode>) {
            for (n in nodes) if (n.isDirectory) { all.add(n.path); walk(n.children) }
        }
        walk(snapshot)
        withContext(Dispatchers.Main) {
            _state.update { it.copy(expandedPaths = all) }
        }
    }
}

internal fun EditorViewModel.collapseAll() {
    _state.update { it.copy(expandedPaths = emptySet()) }
}

internal fun EditorViewModel.toggleFileTree() {
    val opening = !_state.value.showFileTree
    _state.update { current ->
        current.copy(
            showFileTree = opening,
            search = if (opening) current.search.copy(isOpen = false) else current.search,
            showConsole = if (opening) false else current.showConsole
        )
    }
}

internal fun EditorViewModel.toggleConsole() {
    val opening = !_state.value.showConsole
    _state.update { current ->
        current.copy(
            showConsole = opening,
            search = if (opening) current.search.copy(isOpen = false) else current.search,
            showFileTree = if (opening) false else current.showFileTree
        )
    }
}

internal fun EditorViewModel.setConsoleTab(i: Int) {
    _state.update { it.copy(consoleTab = i) }
}

// ═══════════════════════════════════════════════════════
//  Tabs: open / select / close / update
// ═══════════════════════════════════════════════════════

private fun EditorViewModel.readTextBounded(file: File): String = try {
    if (file.canRead() && file.length() < 2_000_000) file.readText()
    else "// File too large"
} catch (e: Exception) {
    "// Error: ${e.message}"
}

private fun EditorViewModel.launchTabContentLoad(file: File, targetPath: String) {
    val gen = ++tabLoadGeneration
    tabLoadJob?.cancel()
    tabLoadJob = scope.launch {
        val content = withContext(Dispatchers.IO) { readTextBounded(file) }
        if (tabLoadGeneration != gen) return@launch
        _state.update { current ->
            if (current.activeFilePath != targetPath) current
            else current.copy(
                openFiles = current.openFiles.map {
                    if (it.path == targetPath) it.copy(content = content) else it
                },
                currentFile = file,
                currentContent = content,
                editorContentVersion = current.editorContentVersion + 1
            )
        }
        saveSession()
    }
}

internal fun EditorViewModel.openFile(file: File) {
    if (file.isDirectory || !file.exists()) return
    val path = file.absolutePath

    if (_state.value.showFileTree) {
        _state.update { it.copy(showFileTree = false) }
    }

    val existing = _state.value.openFiles.find { it.path == path }
    if (existing != null) {
        if (existing.content.isEmpty() && !existing.isDirty && file.length() > 0) {
            tabLoadJob?.cancel()
            val gen = ++tabLoadGeneration
            tabLoadJob = scope.launch {
                val content = withContext(Dispatchers.IO) { readTextBounded(file) }
                if (tabLoadGeneration != gen) return@launch
                _state.update { current ->
                    current.copy(
                        openFiles = current.openFiles.map {
                            if (it.path == path) it.copy(content = content) else it
                        },
                        activeFilePath = path,
                        currentFile = file,
                        currentContent = content,
                        editorContentVersion = current.editorContentVersion + 1,
                        hasUnsavedChanges = false
                    )
                }
                saveSession()
            }
            return
        }
        tabLoadJob?.cancel()
        tabLoadGeneration++
        _state.update { current ->
            val live = current.openFiles.find { it.path == path } ?: existing
            current.copy(
                activeFilePath = path,
                currentFile = file,
                currentContent = live.content,
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = live.isDirty
            )
        }
        saveSession()
        return
    }

    tabLoadJob?.cancel()
    val gen = ++tabLoadGeneration
    tabLoadJob = scope.launch {
        val content = withContext(Dispatchers.IO) { readTextBounded(file) }
        if (tabLoadGeneration != gen) return@launch
        _state.update { current ->
            val alreadyAdded = current.openFiles.any { it.path == path }
            val nextOpen = if (alreadyAdded) {
                current.openFiles.map { if (it.path == path) it.copy(content = content) else it }
            } else {
                current.openFiles + OpenFile(path, file.name, content)
            }
            current.copy(
                openFiles = nextOpen,
                activeFilePath = path,
                currentFile = file,
                currentContent = content,
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = false
            )
        }
        saveSession()
    }
}

internal fun EditorViewModel.selectTab(file: OpenFile) {
    val snapshot = _state.value
    val live = snapshot.openFiles.find { it.path == file.path } ?: return
    val f = File(live.path)
    val needsLazyLoad = live.content.isEmpty() && !live.isDirty && f.exists() && f.length() > 0L

    if (snapshot.activeFilePath == live.path && !needsLazyLoad) {
        return
    }

    if (needsLazyLoad) {
        _state.update { current ->
            current.copy(
                activeFilePath = live.path,
                currentFile = f,
                currentContent = "",
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = false
            )
        }
        launchTabContentLoad(f, live.path)
    } else {
        tabLoadJob?.cancel()
        tabLoadGeneration++
        _state.update { current ->
            val currentLive = current.openFiles.find { it.path == live.path } ?: live
            current.copy(
                activeFilePath = currentLive.path,
                currentFile = f,
                currentContent = currentLive.content,
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = currentLive.isDirty
            )
        }
        saveSession()
    }
}

internal fun EditorViewModel.closeTab(file: OpenFile) {
    val snapshot = _state.value
    val closedIdx = snapshot.openFiles.indexOfFirst { it.path == file.path }
    if (closedIdx < 0) return

    val liveClosing = snapshot.openFiles[closedIdx]
    if (liveClosing.isDirty) {
        val pathToSave = liveClosing.path
        val contentToSave = liveClosing.content
        scope.launch(Dispatchers.IO) {
            try { File(pathToSave).writeText(contentToSave) } catch (_: Exception) { }
        }
    }

    val wasActive = snapshot.activeFilePath == liveClosing.path
    val newList = snapshot.openFiles.filterNot { it.path == liveClosing.path }
    val nextDirty = snapshot.dirtyFiles - liveClosing.path

    if (newList.isEmpty()) {
        tabLoadJob?.cancel()
        tabLoadGeneration++
        _state.update { current ->
            current.copy(
                openFiles = emptyList(),
                activeFilePath = null,
                currentFile = null,
                currentContent = "",
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = false,
                dirtyFiles = emptySet()
            )
        }
        saveSession()
        return
    }

    if (!wasActive) {
        _state.update { current ->
            val currentRemaining = current.openFiles.filterNot { it.path == liveClosing.path }
            current.copy(
                openFiles = currentRemaining,
                dirtyFiles = current.dirtyFiles - liveClosing.path
            )
        }
        saveSession()
        return
    }

    val nextIdx = closedIdx.coerceAtMost(newList.lastIndex)
    val nextActive = newList[nextIdx]
    val nextFile = File(nextActive.path)
    val needsLazyLoad = nextActive.content.isEmpty() && !nextActive.isDirty &&
        nextFile.exists() && nextFile.length() > 0L

    if (needsLazyLoad) {
        _state.update { current ->
            val currentRemaining = current.openFiles.filterNot { it.path == liveClosing.path }
            current.copy(
                openFiles = currentRemaining,
                activeFilePath = nextActive.path,
                currentFile = nextFile,
                currentContent = "",
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = false,
                dirtyFiles = nextDirty
            )
        }
        launchTabContentLoad(nextFile, nextActive.path)
    } else {
        tabLoadJob?.cancel()
        tabLoadGeneration++
        _state.update { current ->
            val currentRemaining = current.openFiles.filterNot { it.path == liveClosing.path }
            val liveTarget = currentRemaining.find { it.path == nextActive.path } ?: nextActive
            current.copy(
                openFiles = currentRemaining,
                activeFilePath = liveTarget.path,
                currentFile = File(liveTarget.path),
                currentContent = liveTarget.content,
                editorContentVersion = current.editorContentVersion + 1,
                hasUnsavedChanges = liveTarget.isDirty,
                dirtyFiles = current.dirtyFiles - liveClosing.path
            )
        }
        saveSession()
    }
}

internal fun EditorViewModel.updateContent(v: String) {
    _state.update { current ->
        val path = current.activeFilePath ?: return@update current
        current.copy(
            openFiles = current.openFiles.map {
                if (it.path == path) it.copy(content = v, isDirty = true) else it
            },
            currentContent = v,
            hasUnsavedChanges = true,
            dirtyFiles = current.dirtyFiles + path
        )
    }
    scheduleAutoSave()
}

// ═══════════════════════════════════════════════════════
//  Save operations
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.scheduleAutoSave() {
    if (!autoSavePending.compareAndSet(false, true)) return
    autoSaveJob = scope.launch {
        delay(2000)
        autoSavePending.set(false)
        performAutoSave()
    }
}

internal suspend fun EditorViewModel.performAutoSave() {
    val path = _state.value.activeFilePath ?: return
    val snapshot = _state.value.openFiles.find { it.path == path } ?: return
    if (!snapshot.isDirty) return
    val savedContent = snapshot.content
    try {
        withContext(Dispatchers.IO) {
            val f = File(path)
            if (f.canWrite()) f.writeText(savedContent)
        }
        withContext(Dispatchers.Main) {
            _state.update { current ->
                val live = current.openFiles.find { it.path == path }
                if (live == null || live.content != savedContent) {
                    current
                } else {
                    val newList = current.openFiles.map {
                        if (it.path == path) it.copy(isDirty = false) else it
                    }
                    val isActive = current.activeFilePath == path
                    current.copy(
                        openFiles = newList,
                        hasUnsavedChanges = if (isActive) false else current.hasUnsavedChanges,
                        dirtyFiles = current.dirtyFiles - path
                    )
                }
            }
            appendLog(LogLevel.SUCCESS, "Auto-saved: " + snapshot.name)
        }
    } catch (e: Exception) {
        withContext(Dispatchers.Main) {
            appendLog(LogLevel.WARNING, "Auto-save error: " + e.message)
        }
    }
}

internal fun EditorViewModel.saveCurrentFile() {
    val path = _state.value.activeFilePath ?: return
    val snapshot = _state.value.openFiles.find { it.path == path } ?: return
    val savedContent = snapshot.content
    autoSaveJob?.cancel()
    scope.launch(Dispatchers.IO) {
        try {
            File(path).writeText(savedContent)
            withContext(Dispatchers.Main) {
                _state.update { current ->
                    val live = current.openFiles.find { it.path == path }
                    if (live == null || live.content != savedContent) {
                        current
                    } else {
                        val newList = current.openFiles.map {
                            if (it.path == path) it.copy(isDirty = false) else it
                        }
                        val isActive = current.activeFilePath == path
                        current.copy(
                            openFiles = newList,
                            hasUnsavedChanges = if (isActive) false else current.hasUnsavedChanges,
                            dirtyFiles = current.dirtyFiles - path
                        )
                    }
                }
                appendLog(LogLevel.SUCCESS, "Saved: " + snapshot.name)
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { appendLog(LogLevel.ERROR, "Error: " + e.message) }
        }
    }
}

internal fun EditorViewModel.saveAllAndExit(onComplete: () -> Unit) {
    scope.launch {
        autoSaveJob?.cancel()
        val dirty = _state.value.openFiles.filter { it.isDirty }

        // FIX-BACK-ANIM: move ALL File I/O off the main thread.
        // Previously File.readText() ran inside `_state.update {}` on the
        // main dispatcher for each dirty file — with 10+ dirty files the
        // back transition was delayed 200-500 ms, making it appear as if
        // no animation occurred at all.
        val savedPaths: Set<String> = withContext(Dispatchers.IO) {
            dirty.mapNotNull { f ->
                try {
                    val file = File(f.path)
                    file.parentFile?.mkdirs()
                    if (file.canWrite()) file.writeText(f.content)
                    if (file.exists() && file.readText() == f.content) f.path else null
                } catch (_: Exception) { null }
            }.toSet()
        }

        _state.update { current ->
            val cleaned = current.openFiles.map {
                if (it.path in savedPaths) it.copy(isDirty = false) else it
            }
            val stillDirty = cleaned.filter { it.isDirty }.map { it.path }.toSet()
            current.copy(
                openFiles = cleaned,
                hasUnsavedChanges = stillDirty.isNotEmpty(),
                dirtyFiles = stillDirty
            )
        }

        withContext(Dispatchers.Main) {
            if (!_state.value.isBuilding) {
                com.codebloom.androidstudio.service.BuildForegroundState.clear()
            }
            TreeCache.invalidate(_state.value.projectPath)
            onComplete()
        }
    }
}

// [FEATURE-DISCARD-EXIT]
internal fun EditorViewModel.discardAllAndExit(onComplete: () -> Unit) {
    _state.update {
        it.copy(
            openFiles = emptyList(),
            activeFilePath = null,
            currentFile = null,
            currentContent = "",
            editorContentVersion = it.editorContentVersion + 1,
            hasUnsavedChanges = false,
            dirtyFiles = emptySet()
        )
    }
    if (!_state.value.isBuilding) {
        com.codebloom.androidstudio.service.BuildForegroundState.clear()
    }
    TreeCache.invalidate(_state.value.projectPath)
    onComplete()
}

internal suspend fun EditorViewModel.saveAllBeforeBuild() {
    autoSaveJob?.cancel()
    val dirty = _state.value.openFiles.filter { it.isDirty }
    if (dirty.isEmpty()) return

    var failedCount = 0
    for (f in dirty) {
        val ok = try {
            withContext(Dispatchers.IO) {
                val file = File(f.path)
                file.parentFile?.mkdirs()
                file.writeText(f.content)
                file.exists()
            }
        } catch (e: Exception) {
            appendLog(LogLevel.ERROR, "Save failed: ${f.name} - ${e.message}")
            false
        }
        if (!ok) failedCount++
    }

    if (failedCount > 0) {
        appendLog(LogLevel.WARNING, "${failedCount} file(s) failed to save - build may use stale content")
    }

    val savedPaths = dirty.filter { f ->
        try { File(f.path).readText() == f.content } catch (_: Exception) { false }
    }.map { it.path }.toSet()

    val cleaned = _state.value.openFiles.map {
        if (it.path in savedPaths) it.copy(isDirty = false) else it
    }
    _state.value = _state.value.copy(
        openFiles = cleaned,
        hasUnsavedChanges = cleaned.any { it.isDirty },
        dirtyFiles = cleaned.filter { it.isDirty }.map { it.path }.toSet()
    )
}

// ═══════════════════════════════════════════════════════
//  Session persistence
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.saveSession() {
    val path = _state.value.projectPath
    if (path.isBlank()) return
    try {
        val session = ProjectSession(
            openFiles = _state.value.openFiles.map { it.path },
            activeFile = _state.value.activeFilePath
        )
        ServiceLocator.sessionRepository.save(path, session)
    } catch (e: Exception) { /* silent */ }
}

internal suspend fun EditorViewModel.tryRestoreSession(projectPath: String): Boolean {
    return try {
        val session = ServiceLocator.sessionRepository.load(projectPath)
        if (session.openFiles.isEmpty()) return false

        val valid = session.openFiles
            .map { File(it) }
            .filter { it.exists() && it.isFile }

        if (valid.isEmpty()) return false

        val restoredFiles = valid.map { file ->
            OpenFile(
                path = file.absolutePath,
                name = file.name,
                content = "",
                isDirty = false
            )
        }

        val activePath = session.activeFile
            ?.takeIf { p -> valid.any { it.absolutePath == p } }
            ?: valid.first().absolutePath

        val activeFile = restoredFiles.find { it.path == activePath }
            ?: restoredFiles.first()

        val activeContent = withContext(Dispatchers.IO) {
            try {
                val f = File(activeFile.path)
                if (f.canRead() && f.length() < 2_000_000) f.readText()
                else "// File too large"
            } catch (e: Exception) { "// Error: ${e.message}" }
        }

        _state.value = _state.value.copy(
            openFiles = restoredFiles.map {
                if (it.path == activeFile.path)
                    it.copy(content = activeContent)
                else it
            },
            activeFilePath = activeFile.path,
            currentFile = File(activeFile.path),
            currentContent = activeContent,
            editorContentVersion = _state.value.editorContentVersion + 1,
            hasUnsavedChanges = false,
            dirtyFiles = emptySet()
        )
        true
    } catch (e: Exception) {
        false
    }
}
