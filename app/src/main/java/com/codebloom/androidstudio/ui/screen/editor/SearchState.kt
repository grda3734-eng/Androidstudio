package com.codebloom.androidstudio.ui.screen.editor


data class SearchState(
    val isOpen: Boolean = false,
    val query: String = "",
    val replacement: String = "",
    val showReplace: Boolean = false,
    val caseSensitive: Boolean = false,
    val matchCount: Int = 0,
    val currentMatch: Int = -1
) {
    val hasQuery: Boolean get() = query.isNotEmpty()
    val canNavigate: Boolean get() = matchCount > 0
    val currentDisplay: String
        get() = if (matchCount == 0 || currentMatch < 0) "0/$matchCount" else "${currentMatch + 1}/$matchCount"
}
