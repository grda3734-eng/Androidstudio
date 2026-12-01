package com.codebloom.androidstudio.ui.screen.editor.codeeditor.syntax

import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import java.io.File

object IdeLanguageFactory {
    fun forFile(file: File?): Language {
        val ext = file?.extension?.lowercase() ?: return EmptyLanguage()
        return when (ext) {
            "java" -> CLikeSyntaxLanguage(CLikeDialect.JAVA)
            "kt", "kts", "gradle" -> CLikeSyntaxLanguage(CLikeDialect.KOTLIN)
            "js", "mjs", "cjs", "jsx", "ts", "tsx" -> CLikeSyntaxLanguage(CLikeDialect.JAVASCRIPT)
            "xml", "xsd", "xsl", "xslt", "svg" -> XmlSyntaxLanguage(isHtml = false)
            "html", "htm" -> XmlSyntaxLanguage(isHtml = true)
            "json", "caproj" -> JsonSyntaxLanguage()
            "properties", "pro", "proguard", "cfg", "ini", "toml" -> PropertiesSyntaxLanguage()
            else -> EmptyLanguage()
        }
    }
}

class JsonSyntaxLanguage : EmptyLanguage() {
    private val manager = JsonAnalyzeManager()
    override fun getAnalyzeManager(): AnalyzeManager = manager
    override fun useTab(): Boolean = false
    override fun destroy() {
        manager.destroy()
        super.destroy()
    }
}

private class JsonAnalyzeManager : SimpleAnalyzeManager<Unit>() {
    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val styles = Styles()
        val colors = MappedSpans.Builder()
        val blocks = ArrayList<CodeBlock>()
        val stack = ArrayList<Pair<Int, Int>>(64)

        val len = text.length
        var lineIndex = 0
        var lineStart = 0

        val styleKey = TextStyle.makeStyle(EditorSyntaxColors.JSON_KEY)
        val styleString = TextStyle.makeStyle(EditorSyntaxColors.LITERAL)
        val styleEscape = TextStyle.makeStyle(EditorSyntaxColors.ESCAPE)
        val styleNumber = TextStyle.makeStyle(EditorSyntaxColors.NUMBER)
        val styleConstant = TextStyle.makeStyle(EditorSyntaxColors.CONSTANT)
        val stylePunct = TextStyle.makeStyle(EditorSyntaxColors.PUNCTUATION)
        val styleNormal = TextStyle.makeStyle(EditorSyntaxColors.TEXT_NORMAL)

        while (lineStart <= len) {
            if ((lineIndex and 63) == 0 && delegate.isCancelled) return Styles()
            var nlIdx = lineStart
            while (nlIdx < len && text[nlIdx] != '\n') nlIdx++
            val lineEnd = if (nlIdx > lineStart && text[nlIdx - 1] == '\r') nlIdx - 1 else nlIdx
            val lineLen = lineEnd - lineStart

            if (lineLen > 0) {
                var i = 0
                fun ch(col: Int): Char = text[lineStart + col]
                fun emit(col: Int, s: Long) {
                    if (col in 0 until lineLen) colors.addIfNeeded(lineIndex, col, s)
                }

                while (i < lineLen) {
                    val c = ch(i)
                    if (c.isWhitespace()) {
                        emit(i, styleNormal)
                        while (i < lineLen && ch(i).isWhitespace()) i++
                        continue
                    }
                    if (c == '"') {
                        val strStart = i
                        i++
                        while (i < lineLen) {
                            val sc = ch(i)
                            if (sc == '\\' && i + 1 < lineLen) {
                                i += 2
                                continue
                            }
                            if (sc == '"') {
                                i++
                                break
                            }
                            i++
                        }
                        var peek = i
                        while (peek < lineLen && ch(peek).isWhitespace()) peek++
                        val isKey = peek < lineLen && ch(peek) == ':'
                        val baseStyle = if (isKey) styleKey else styleString
                        emit(strStart, baseStyle)
                        var k = strStart + 1
                        while (k < i - 1) {
                            if (ch(k) == '\\' && k + 1 < i) {
                                emit(k, styleEscape)
                                k += 2
                                if (k < i) emit(k, baseStyle)
                                continue
                            }
                            k++
                        }
                        continue
                    }
                    if (c.isDigit() || (c == '-' && i + 1 < lineLen && ch(i + 1).isDigit())) {
                        emit(i, styleNumber)
                        i++
                        while (i < lineLen && (ch(i).isDigit() || ch(i) in ".eE+-")) i++
                        continue
                    }
                    if (c.isLetter()) {
                        val start = i
                        while (i < lineLen && ch(i).isLetter()) i++
                        val w = text.substring(lineStart + start, lineStart + i)
                        emit(start, if (w == "true" || w == "false" || w == "null") styleConstant else styleNormal)
                        continue
                    }
                    if (c == '{' || c == '[') {
                        if (stack.size < 512) stack.add(lineIndex to i)
                        emit(i, stylePunct)
                        i++
                        continue
                    }
                    if (c == '}' || c == ']') {
                        if (stack.isNotEmpty()) {
                            val (sl, sc) = stack.removeAt(stack.lastIndex)
                            if (lineIndex > sl) {
                                blocks.add(CodeBlock().apply {
                                    startLine = sl
                                    startColumn = sc
                                    endLine = lineIndex
                                    endColumn = i
                                })
                            }
                        }
                        emit(i, stylePunct)
                        i++
                        continue
                    }
                    emit(i, if (c in ":,") stylePunct else styleNormal)
                    i++
                }
            }
            if (nlIdx >= len) break
            lineIndex++
            lineStart = nlIdx + 1
        }

        colors.determine(lineIndex)
        colors.addNormalIfNull()
        styles.spans = colors.build()
        if (blocks.isNotEmpty()) {
            blocks.sortWith(compareBy<CodeBlock> { it.startLine }.thenBy { it.startColumn })
            styles.blocks = blocks
        }
        return styles
    }
}

class PropertiesSyntaxLanguage : EmptyLanguage() {
    private val manager = PropertiesAnalyzeManager()
    override fun getAnalyzeManager(): AnalyzeManager = manager
    override fun useTab(): Boolean = false
    override fun destroy() {
        manager.destroy()
        super.destroy()
    }
}

private class PropertiesAnalyzeManager : SimpleAnalyzeManager<Unit>() {
    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val styles = Styles()
        val colors = MappedSpans.Builder()
        val len = text.length
        var lineIndex = 0
        var lineStart = 0

        val styleComment = TextStyle.makeStyle(EditorSyntaxColors.COMMENT, 0, false, true, false, false)
        val styleKey = TextStyle.makeStyle(EditorSyntaxColors.XML_ATTR_NAME)
        val styleDirective = TextStyle.makeStyle(EditorSyntaxColors.KEYWORD, 0, true, false, false, false)
        val styleValue = TextStyle.makeStyle(EditorSyntaxColors.LITERAL)
        val styleOp = TextStyle.makeStyle(EditorSyntaxColors.OPERATOR)
        val styleNormal = TextStyle.makeStyle(EditorSyntaxColors.TEXT_NORMAL)

        while (lineStart <= len) {
            if ((lineIndex and 63) == 0 && delegate.isCancelled) return Styles()
            var nlIdx = lineStart
            while (nlIdx < len && text[nlIdx] != '\n') nlIdx++
            val lineEnd = if (nlIdx > lineStart && text[nlIdx - 1] == '\r') nlIdx - 1 else nlIdx
            val lineLen = lineEnd - lineStart

            if (lineLen > 0) {
                var i = 0
                fun ch(col: Int): Char = text[lineStart + col]
                while (i < lineLen && ch(i).isWhitespace()) i++
                if (i < lineLen) {
                    val first = ch(i)
                    when {
                        first == '#' || first == '!' || first == ';' -> {
                            colors.addIfNeeded(lineIndex, 0, styleComment)
                        }
                        first == '-' -> {
                            colors.addIfNeeded(lineIndex, i, styleDirective)
                            var end = i + 1
                            while (end < lineLen && !ch(end).isWhitespace()) end++
                            if (end < lineLen) colors.addIfNeeded(lineIndex, end, styleNormal)
                        }
                        else -> {
                            var sep = -1
                            var p = i
                            while (p < lineLen) {
                                if (ch(p) == '=' || ch(p) == ':') {
                                    sep = p
                                    break
                                }
                                p++
                            }
                            if (sep > i) {
                                colors.addIfNeeded(lineIndex, i, styleKey)
                                colors.addIfNeeded(lineIndex, sep, styleOp)
                                if (sep + 1 < lineLen) {
                                    colors.addIfNeeded(lineIndex, sep + 1, styleValue)
                                }
                            } else {
                                colors.addIfNeeded(lineIndex, i, styleNormal)
                            }
                        }
                    }
                }
            }
            if (nlIdx >= len) break
            lineIndex++
            lineStart = nlIdx + 1
        }

        colors.determine(lineIndex)
        colors.addNormalIfNull()
        styles.spans = colors.build()
        return styles
    }
}
