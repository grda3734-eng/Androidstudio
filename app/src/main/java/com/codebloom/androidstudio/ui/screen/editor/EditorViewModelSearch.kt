package com.codebloom.androidstudio.ui.screen.editor


import com.codebloom.androidstudio.ui.screen.editor.codeeditor.EditorInstanceHolder
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update

// ═══════════════════════════════════════════════════════
//  Search & Replace — File scope
// ═══════════════════════════════════════════════════════

internal fun EditorViewModel.openSearchPanel() {
    val opening = !_state.value.search.isOpen
    _state.value = _state.value.copy(
        search = _state.value.search.copy(isOpen = opening),
        showConsole = if (opening) false else _state.value.showConsole,
        showFileTree = if (opening) false else _state.value.showFileTree
    )
}

internal fun EditorViewModel.closeSearchPanel() {
    _state.update {
        it.copy(search = it.search.copy(isOpen = false))
    }
}

internal fun EditorViewModel.toggleSearchReplace() {
    _state.value = _state.value.copy(
        search = _state.value.search.copy(showReplace = !_state.value.search.showReplace)
    )
}

internal fun EditorViewModel.toggleSearchCase() {
    val s = _state.value.search
    _state.value = _state.value.copy(search = s.copy(caseSensitive = !s.caseSensitive))
    refreshSearch()
}

internal fun EditorViewModel.updateSearchQuery(q: String) {
    val current = _state.value.search
    if (current.query == q) return
    _state.value = _state.value.copy(search = current.copy(query = q, currentMatch = -1))
    // FIX-05: debounce to avoid UI freeze on large files
    searchDebounceJob?.cancel()
    searchDebounceJob = kotlinx.coroutines.CoroutineScope(scope.coroutineContext).launch {
        kotlinx.coroutines.delay(SEARCH_DEBOUNCE_MS)
        refreshSearch()
    }
}

internal fun EditorViewModel.updateSearchReplacement(r: String) {
    _state.value = _state.value.copy(search = _state.value.search.copy(replacement = r))
}

internal fun EditorViewModel.computeMatches(): List<Int> {
    val s = _state.value.search
    if (s.query.isEmpty()) return emptyList()
    val text = _state.value.currentContent
    val q = s.query
    val result = mutableListOf<Int>()
    var idx = 0
    while (idx <= text.length - q.length) {
        val found = if (s.caseSensitive) text.indexOf(q, idx)
                    else text.indexOf(q, idx, ignoreCase = true)
        if (found < 0) break
        result.add(found)
        idx = found + q.length
    }
    return result
}

internal fun EditorViewModel.refreshSearch() {
    val m = computeMatches()
    _state.update {
        it.copy(search = it.search.copy(matchCount = m.size, currentMatch = -1))
    }
}

internal fun EditorViewModel.offsetToLineCol(text: String, offset: Int): Pair<Int, Int> {
    var line = 1; var col = 0
    val end = offset.coerceIn(0, text.length)
    for (i in 0 until end) { if (text[i] == '\n') { line++; col = 0 } else col++ }
    return line to col
}

internal fun EditorViewModel.jumpToMatch(idx: Int) {
    val m = computeMatches()
    if (m.isEmpty()) return
    val si = ((idx % m.size) + m.size) % m.size
    val off = m[si]
    val (line, col) = offsetToLineCol(_state.value.currentContent, off)
    val path = _state.value.activeFilePath ?: return
    val len = _state.value.search.query.length
    _state.value = _state.value.copy(
        search = _state.value.search.copy(currentMatch = si),
        pendingJump = JumpRequest(
            filePath = path,
            line = line,
            column = col,
            length = len
        )
    )
}

internal fun EditorViewModel.findNext() {
    val s = _state.value.search
    if (s.query.isEmpty()) return
    if (s.matchCount == 0) refreshSearch()
    jumpToMatch(s.currentMatch + 1)
}

internal fun EditorViewModel.findPrevious() {
    val s = _state.value.search
    if (s.query.isEmpty()) return
    if (s.matchCount == 0) refreshSearch()
    if (s.currentMatch < 0) jumpToMatch(s.matchCount - 1)
    else jumpToMatch(s.currentMatch - 1)
}

internal fun EditorViewModel.replaceCurrent() {
    val s = _state.value.search
    if (s.query.isEmpty() || s.matchCount == 0) return
    val m = computeMatches()
    if (m.isEmpty()) return
    val idx = s.currentMatch.coerceIn(0, m.size - 1)
    val off = m[idx]
    val t = _state.value.currentContent
    val nt = t.substring(0, off) + s.replacement + t.substring(off + s.query.length)
    applyTextChange(nt)
    refreshSearch()
    jumpToMatch(idx)
}

internal fun EditorViewModel.replaceAll() {
    val s = _state.value.search
    if (s.query.isEmpty()) return
    if (s.matchCount == 0) refreshSearch()
    if (s.matchCount == 0) return
    val t = _state.value.currentContent
    val nt = if (s.caseSensitive) t.replace(s.query, s.replacement)
             else t.replace(s.query, s.replacement, ignoreCase = true)
    val c = s.matchCount
    applyTextChange(nt)
    refreshSearch()
    appendLog(LogLevel.SUCCESS, "Replaced $c occurrence(s)")
}

internal fun EditorViewModel.applyTextChange(newText: String) {
    val path = _state.value.activeFilePath ?: return
    _state.update { current ->
        val updated = current.openFiles.map {
            if (it.path == path) it.copy(content = newText, isDirty = true) else it
        }
        current.copy(
            openFiles = updated,
            currentContent = newText,
            editorContentVersion = current.editorContentVersion + 1,
            hasUnsavedChanges = true,
            dirtyFiles = current.dirtyFiles + path
        )
    }
    try {
        val ed = EditorInstanceHolder.get()
        if (ed != null) ed.post {
            try { if (ed.text.toString() != newText) ed.setText(newText) } catch (_: Exception) {}
        }
    } catch (_: Exception) {}
    saveSession()
}
