package com.codebloom.androidstudio.ui.screen.editor.codeeditor

import android.content.Context
import android.util.AttributeSet
import io.github.rosemoe.sora.widget.CodeEditor
import kotlin.math.max

/**
 * Custom CodeEditor subclass that adds comfortable bottom scroll padding
 * ("scroll past end") so the last lines of long files are never stuck
 * at the bottom edge of the screen or hidden behind toolbars/keyboards.
 */
class IdeCodeEditor @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : CodeEditor(context, attrs, defStyleAttr) {

    override fun getScrollMaxY(): Int {
        val baseMax = super.getScrollMaxY()
        val viewHeight = height
        if (viewHeight <= 0) return baseMax

        val lineH = rowHeight.coerceAtLeast(1)
        // Allow scrolling past the last line by ~45% of viewport height,
        // while keeping at least ~3 lines visible at the top.
        val extraPadding = max(0, (viewHeight * 0.45f).toInt() - lineH * 3)
        val totalContentHeight = lineCount * lineH
        return max(baseMax, (totalContentHeight - viewHeight + extraPadding).coerceAtLeast(0))
    }
}
