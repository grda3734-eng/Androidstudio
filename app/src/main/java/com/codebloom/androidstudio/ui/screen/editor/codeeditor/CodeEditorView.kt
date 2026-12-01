package com.codebloom.androidstudio.ui.screen.editor.codeeditor

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codebloom.androidstudio.common.fonts.FontManager
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.ui.screen.editor.JumpRequest
import com.codebloom.androidstudio.ui.screen.editor.codeeditor.syntax.EditorSyntaxColors
import com.codebloom.androidstudio.ui.screen.editor.codeeditor.syntax.IdeLanguageFactory
import com.codebloom.androidstudio.ui.theme.AppThemeColors
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import java.io.File

@Composable
fun CodeEditorView(
    file: File?,
    content: String,
    contentVersion: Long = 0L,
    onContentChange: (String) -> Unit,
    onUndoRedoChanged: (Boolean, Boolean) -> Unit = { _, _ -> },
    pendingJump: JumpRequest? = null,
    onJumpHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = AppThemeColors.dark

    val fontId by ServiceLocator.settingsRepository.codeFontIdFlow.collectAsStateWithLifecycle()
    val fontSize by ServiceLocator.settingsRepository.codeFontSizeFlow.collectAsStateWithLifecycle()

    var editor by remember { mutableStateOf<CodeEditor?>(null) }
    var lastLoadedPath by remember { mutableStateOf<String?>(null) }
    var lastLoadedVersion by remember { mutableStateOf(-1L) }
    var pendingProgrammaticUpdate by remember { mutableStateOf(false) }

    val currentOnContentChange by rememberUpdatedState(onContentChange)
    val currentOnUndoRedoChanged by rememberUpdatedState(onUndoRedoChanged)
    val currentOnJumpHandled by rememberUpdatedState(onJumpHandled)

    val bgColor = if (isDark) Color(0xFF1A1B1E) else Color(0xFFFFFFFF)

    Box(modifier = modifier.background(bgColor)) {
        AndroidView(
            factory = { ctx ->
                IdeCodeEditor(ctx).apply {
                    typefaceText = resolveTypeface(ctx, fontId)
                    setTextSize(fontSize.toFloat())
                    colorScheme = EditorSyntaxColors.buildColorScheme(isDark)
                    setLineSpacing(2f, 1.12f)
                    setHighlightCurrentLine(true)
                    setCursorBlinkPeriod(500)
                    setTabWidth(4)
                    isEditable = true
                    setLineNumberEnabled(true)
                    editor = this
                }
            },
            update = { ed ->
                val path = file?.absolutePath
                val pathChanged = path != null && path != lastLoadedPath
                val versionChanged = path != null && contentVersion != lastLoadedVersion

                if (pathChanged || versionChanged) {
                    if (pathChanged) {
                        setLanguage(ed, file)
                    }

                    val existingText = try { ed.text.toString() } catch (_: Throwable) { null }
                    if (pathChanged || existingText != content) {
                        pendingProgrammaticUpdate = true
                        try {
                            ed.setText(content)
                            ed.requestLayout()
                            ed.invalidate()
                        } catch (_: Exception) {
                        } finally {
                            pendingProgrammaticUpdate = false
                        }
                    }

                    lastLoadedPath = path
                    lastLoadedVersion = contentVersion
                    try {
                        currentOnUndoRedoChanged(ed.canUndo(), ed.canRedo())
                    } catch (_: Throwable) { }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }

    // React to theme change
    LaunchedEffect(editor, isDark) {
        val ed = editor ?: return@LaunchedEffect
        try { ed.colorScheme = EditorSyntaxColors.buildColorScheme(isDark) } catch (_: Throwable) { }
    }

    // React to font change
    LaunchedEffect(editor, fontId) {
        val ed = editor ?: return@LaunchedEffect
        try { ed.typefaceText = resolveTypeface(context, fontId) } catch (_: Throwable) { }
    }

    // React to size change
    LaunchedEffect(editor, fontSize) {
        val ed = editor ?: return@LaunchedEffect
        try { ed.setTextSize(fontSize.toFloat()) } catch (_: Throwable) { }
    }

    // Subscribe to text edits and guarantee clean teardown
    DisposableEffect(editor) {
        val ed = editor
        if (ed == null) {
            onDispose { }
        } else {
            EditorInstanceHolder.set(ed)
            val subscription = ed.subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                if (pendingProgrammaticUpdate) {
                    pendingProgrammaticUpdate = false
                    return@subscribeEvent
                }
                try { currentOnContentChange(ed.text.toString()) } catch (_: Exception) { }
                try {
                    currentOnUndoRedoChanged(ed.canUndo(), ed.canRedo())
                } catch (_: Throwable) { }
            }
            pendingProgrammaticUpdate = false

            onDispose {
                try { subscription.unsubscribe() } catch (_: Exception) { }
                if (EditorInstanceHolder.get() === ed) {
                    EditorInstanceHolder.clear()
                }
                try { ed.release() } catch (_: Throwable) { }
            }
        }
    }

    LaunchedEffect(pendingJump, editor, file, contentVersion) {
        val jump = pendingJump ?: return@LaunchedEffect
        val ed = editor ?: return@LaunchedEffect
        if (file?.absolutePath != jump.filePath) return@LaunchedEffect

        kotlinx.coroutines.delay(160)
        try { performJump(ed, jump.line, jump.column, jump.length) } catch (_: Exception) { }
        currentOnJumpHandled()
    }
}

private fun resolveTypeface(context: android.content.Context, fontId: String): Typeface {
    if (fontId == "system") return Typeface.MONOSPACE
    return FontManager.getTypeface(context, fontId) ?: Typeface.MONOSPACE
}

private fun setLanguage(editor: CodeEditor, file: File?) {
    try {
        editor.setEditorLanguage(IdeLanguageFactory.forFile(file))
    } catch (_: Throwable) { }
}

private fun performJump(editor: CodeEditor, line: Int, column: Int, length: Int = 0) {
    val targetLine = (line - 1).coerceAtLeast(0)
    val targetCol = column.coerceAtLeast(0)

    if (length > 0) {
        try {
            editor.setSelectionRegion(
                targetLine, targetCol,
                targetLine, targetCol + length
            )
            editor.ensureSelectionVisible()
            return
        } catch (_: Throwable) { }
    }

    try {
        editor.setSelection(targetLine, targetCol)
        editor.ensureSelectionVisible()
        return
    } catch (_: Throwable) { }

    try {
        val m = editor.javaClass.getMethod("jumpToLine", Int::class.javaPrimitiveType)
        m.invoke(editor, targetLine)
        return
    } catch (_: Exception) { }

    try {
        val m = editor.javaClass.getMethod(
            "setSelectionAround",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        )
        m.invoke(editor, targetLine, targetCol)
    } catch (_: Exception) { }
}
