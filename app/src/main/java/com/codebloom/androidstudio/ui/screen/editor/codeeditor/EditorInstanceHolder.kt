package com.codebloom.androidstudio.ui.screen.editor.codeeditor


import io.github.rosemoe.sora.widget.CodeEditor
import java.lang.ref.WeakReference

/**
 * FIX-14: hold active CodeEditor via WeakReference to avoid memory leak.
 */
object EditorInstanceHolder {

    @Volatile
    private var current: WeakReference<CodeEditor>? = null

    fun set(editor: CodeEditor?) {
        current = if (editor == null) null else WeakReference(editor)
    }

    fun get(): CodeEditor? = current?.get()

    fun clear() {
        current = null
    }
}
