package com.codebloom.androidstudio.ui.screen.editor.codeeditor.syntax

import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle

/**
 * Full-featured state-machine syntax highlighter for XML, AndroidManifest,
 * layouts, values XML, SVG, and HTML (including <script> and <style> blocks).
 */
class XmlSyntaxLanguage(
    private val isHtml: Boolean = false
) : EmptyLanguage() {

    private val manager = XmlAnalyzeManager(isHtml)

    override fun getAnalyzeManager(): AnalyzeManager = manager

    override fun useTab(): Boolean = false

    override fun destroy() {
        manager.destroy()
        super.destroy()
    }
}

private class XmlAnalyzeManager(
    private val isHtml: Boolean
) : SimpleAnalyzeManager<Unit>() {

    private enum class XmlState {
        TEXT,
        COMMENT,
        CDATA,
        PROC_INSTR,
        DOCTYPE,
        TAG,
        ATTR_VALUE_DQ,
        ATTR_VALUE_SQ,
        HTML_SCRIPT,
        HTML_STYLE
    }

    private data class TagBlock(val tagName: String, val line: Int, val col: Int)

    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val styles = Styles()
        val colors = MappedSpans.Builder()
        val blocks = ArrayList<CodeBlock>()
        val tagStack = ArrayList<TagBlock>(64)

        val len = text.length
        var state = XmlState.TEXT
        var expectingTagName = false
        var currentOpenTag = ""
        var currentTagStartLine = 0
        var currentTagStartCol = 0
        var isClosingTag = false

        var lineIndex = 0
        var lineStart = 0

        val styleNormal = TextStyle.makeStyle(EditorSyntaxColors.TEXT_NORMAL)
        val styleComment = TextStyle.makeStyle(EditorSyntaxColors.COMMENT, 0, false, true, false, false)
        val styleTag = TextStyle.makeStyle(EditorSyntaxColors.XML_TAG, 0, true, false, false, false)
        val styleBracket = TextStyle.makeStyle(EditorSyntaxColors.XML_BRACKET)
        val styleAttrNs = TextStyle.makeStyle(EditorSyntaxColors.XML_ATTR_NS)
        val styleAttrName = TextStyle.makeStyle(EditorSyntaxColors.XML_ATTR_NAME)
        val styleString = TextStyle.makeStyle(EditorSyntaxColors.LITERAL)
        val styleEntity = TextStyle.makeStyle(EditorSyntaxColors.XML_ENTITY)
        val styleResRef = TextStyle.makeStyle(EditorSyntaxColors.XML_RES_REF)
        val styleCdata = TextStyle.makeStyle(EditorSyntaxColors.XML_CDATA)
        val styleProcInstr = TextStyle.makeStyle(EditorSyntaxColors.XML_PROC_INSTR)
        val styleOp = TextStyle.makeStyle(EditorSyntaxColors.OPERATOR)
        val styleNumber = TextStyle.makeStyle(EditorSyntaxColors.NUMBER)
        val styleKeyword = TextStyle.makeStyle(EditorSyntaxColors.KEYWORD, 0, true, false, false, false)
        val styleFunction = TextStyle.makeStyle(EditorSyntaxColors.FUNCTION)

        while (lineStart <= len) {
            if ((lineIndex and 63) == 0 && delegate.isCancelled) {
                return Styles()
            }

            var nlIdx = lineStart
            while (nlIdx < len && text[nlIdx] != '\n') nlIdx++
            val lineEnd = if (nlIdx > lineStart && text[nlIdx - 1] == '\r') nlIdx - 1 else nlIdx
            val lineLen = lineEnd - lineStart

            if (lineLen > 0) {
                var i = 0

                fun ch(col: Int): Char = text[lineStart + col]
                fun emit(col: Int, s: Long) {
                    if (col in 0 until lineLen) {
                        colors.addIfNeeded(lineIndex, col, s)
                    }
                }

                fun startsWithAt(col: Int, prefix: String, ignoreCase: Boolean = false): Boolean {
                    if (col + prefix.length > lineLen) return false
                    for (k in prefix.indices) {
                        val a = ch(col + k)
                        val b = prefix[k]
                        if (if (ignoreCase) a.lowercaseChar() != b.lowercaseChar() else a != b) {
                            return false
                        }
                    }
                    return true
                }

                while (i < lineLen) {
                    when (state) {
                        XmlState.COMMENT -> {
                            emit(i, styleComment)
                            val closeIdx = findSubstring(text, lineStart, lineLen, i, "-->")
                            if (closeIdx >= 0) {
                                i = closeIdx + 3
                                state = XmlState.TEXT
                            } else {
                                i = lineLen
                            }
                        }

                        XmlState.CDATA -> {
                            emit(i, styleCdata)
                            val closeIdx = findSubstring(text, lineStart, lineLen, i, "]]>")
                            if (closeIdx >= 0) {
                                emit(closeIdx, styleBracket)
                                i = closeIdx + 3
                                state = XmlState.TEXT
                            } else {
                                i = lineLen
                            }
                        }

                        XmlState.PROC_INSTR -> {
                            while (i < lineLen) {
                                val c = ch(i)
                                if (c == '?' && i + 1 < lineLen && ch(i + 1) == '>') {
                                    emit(i, styleBracket)
                                    i += 2
                                    state = XmlState.TEXT
                                    break
                                }
                                if (c == '"' || c == '\'') {
                                    val q = c
                                    emit(i, styleString)
                                    i++
                                    while (i < lineLen && ch(i) != q) i++
                                    if (i < lineLen) i++
                                    continue
                                }
                                if (c == '=') {
                                    emit(i, styleOp)
                                    i++
                                    continue
                                }
                                if (isXmlNameChar(c)) {
                                    val start = i
                                    while (i < lineLen && isXmlNameChar(ch(i))) i++
                                    emit(start, if (expectingTagName) styleProcInstr else styleAttrName)
                                    expectingTagName = false
                                    continue
                                }
                                emit(i, styleNormal)
                                i++
                            }
                        }

                        XmlState.DOCTYPE -> {
                            emit(i, styleProcInstr)
                            while (i < lineLen) {
                                if (ch(i) == '>') {
                                    emit(i, styleBracket)
                                    i++
                                    state = XmlState.TEXT
                                    break
                                }
                                i++
                            }
                        }

                        XmlState.ATTR_VALUE_DQ, XmlState.ATTR_VALUE_SQ -> {
                            val quote = if (state == XmlState.ATTR_VALUE_DQ) '"' else '\''
                            emit(i, styleString)
                            while (i < lineLen) {
                                val c = ch(i)
                                if (c == quote) {
                                    emit(i, styleString)
                                    i++
                                    state = XmlState.TAG
                                    break
                                }
                                // Android resource reference (@+id/..., @string/..., ?attr/...)
                                if ((c == '@' || c == '?') && i + 1 < lineLen &&
                                    (ch(i + 1).isLetter() || ch(i + 1) == '+')
                                ) {
                                    val refStart = i
                                    i++
                                    while (i < lineLen && !ch(i).isWhitespace() &&
                                        ch(i) != quote && ch(i) != '&'
                                    ) {
                                        i++
                                    }
                                    emit(refStart, styleResRef)
                                    if (i < lineLen && ch(i) != quote) emit(i, styleString)
                                    continue
                                }
                                // Hex color (#RGB, #ARGB, #RRGGBB, #AARRGGBB)
                                if (c == '#' && i + 1 < lineLen && isHexChar(ch(i + 1))) {
                                    val hexStart = i
                                    i++
                                    while (i < lineLen && isHexChar(ch(i))) i++
                                    emit(hexStart, styleNumber)
                                    if (i < lineLen && ch(i) != quote) emit(i, styleString)
                                    continue
                                }
                                // XML entity &amp; &#x1F;
                                if (c == '&') {
                                    val semi = findEntityEnd(text, lineStart, lineLen, i)
                                    if (semi > i) {
                                        emit(i, styleEntity)
                                        i = semi + 1
                                        if (i < lineLen && ch(i) != quote) emit(i, styleString)
                                        continue
                                    }
                                }
                                i++
                            }
                        }

                        XmlState.TAG -> {
                            val c = ch(i)
                            if (c.isWhitespace()) {
                                emit(i, styleNormal)
                                while (i < lineLen && ch(i).isWhitespace()) i++
                                continue
                            }
                            if (c == '/' && i + 1 < lineLen && ch(i + 1) == '>') {
                                emit(i, styleBracket)
                                i += 2
                                state = XmlState.TEXT
                                expectingTagName = false
                                isClosingTag = false
                                continue
                            }
                            if (c == '>') {
                                emit(i, styleBracket)
                                i++
                                val tagLower = currentOpenTag.lowercase()
                                if (!isClosingTag && currentOpenTag.isNotEmpty() &&
                                    !(isHtml && tagLower in HTML_VOID_TAGS)
                                ) {
                                    if (tagStack.size < 512) {
                                        tagStack.add(
                                            TagBlock(tagLower, currentTagStartLine, currentTagStartCol)
                                        )
                                    }
                                } else if (isClosingTag && currentOpenTag.isNotEmpty()) {
                                    for (idx in tagStack.indices.reversed()) {
                                        if (tagStack[idx].tagName == tagLower) {
                                            val open = tagStack.removeAt(idx)
                                            if (lineIndex > open.line) {
                                                blocks.add(CodeBlock().apply {
                                                    startLine = open.line
                                                    startColumn = open.col
                                                    endLine = lineIndex
                                                    endColumn = i
                                                })
                                            }
                                            break
                                        }
                                    }
                                }
                                state = when {
                                    isHtml && !isClosingTag && tagLower == "script" -> XmlState.HTML_SCRIPT
                                    isHtml && !isClosingTag && tagLower == "style" -> XmlState.HTML_STYLE
                                    else -> XmlState.TEXT
                                }
                                expectingTagName = false
                                isClosingTag = false
                                continue
                            }
                            if (c == '=') {
                                emit(i, styleOp)
                                i++
                                continue
                            }
                            if (c == '"') {
                                state = XmlState.ATTR_VALUE_DQ
                                emit(i, styleString)
                                i++
                                continue
                            }
                            if (c == '\'') {
                                state = XmlState.ATTR_VALUE_SQ
                                emit(i, styleString)
                                i++
                                continue
                            }
                            if (isXmlNameStart(c)) {
                                val start = i
                                i++
                                while (i < lineLen && isXmlNameChar(ch(i))) i++
                                if (expectingTagName) {
                                    currentOpenTag = text.substring(lineStart + start, lineStart + i)
                                    emit(start, styleTag)
                                    expectingTagName = false
                                } else {
                                    val colonIdx = text.indexOf(':', lineStart + start)
                                    val absEnd = lineStart + i
                                    if (colonIdx in (lineStart + start + 1) until absEnd) {
                                        val nsEndCol = colonIdx - lineStart + 1
                                        emit(start, styleAttrNs)
                                        emit(nsEndCol, styleAttrName)
                                    } else {
                                        emit(start, styleAttrName)
                                    }
                                }
                                continue
                            }
                            emit(i, styleNormal)
                            i++
                        }

                        XmlState.HTML_SCRIPT -> {
                            if (startsWithAt(i, "</script", ignoreCase = true)) {
                                emit(i, styleBracket)
                                i += 2
                                state = XmlState.TAG
                                expectingTagName = true
                                isClosingTag = true
                                currentOpenTag = ""
                                continue
                            }
                            i = scanEmbeddedScriptToken(
                                text, lineStart, lineLen, i,
                                ::emit, styleComment, styleString, styleNumber,
                                styleKeyword, styleFunction, styleOp, styleNormal
                            )
                        }

                        XmlState.HTML_STYLE -> {
                            if (startsWithAt(i, "</style", ignoreCase = true)) {
                                emit(i, styleBracket)
                                i += 2
                                state = XmlState.TAG
                                expectingTagName = true
                                isClosingTag = true
                                currentOpenTag = ""
                                continue
                            }
                            i = scanEmbeddedStyleToken(
                                text, lineStart, lineLen, i,
                                ::emit, styleComment, styleString, styleNumber,
                                styleAttrName, styleTag, styleOp, styleNormal
                            )
                        }

                        XmlState.TEXT -> {
                            val c = ch(i)
                            if (c == '<') {
                                when {
                                    startsWithAt(i, "<!--") -> {
                                        emit(i, styleComment)
                                        state = XmlState.COMMENT
                                        i += 4
                                    }
                                    startsWithAt(i, "<![CDATA[") -> {
                                        emit(i, styleBracket)
                                        if (i + 9 < lineLen) emit(i + 9, styleCdata)
                                        state = XmlState.CDATA
                                        i += 9
                                    }
                                    startsWithAt(i, "<?") -> {
                                        emit(i, styleBracket)
                                        state = XmlState.PROC_INSTR
                                        expectingTagName = true
                                        i += 2
                                    }
                                    startsWithAt(i, "<!", ignoreCase = true) -> {
                                        emit(i, styleBracket)
                                        state = XmlState.DOCTYPE
                                        i += 2
                                    }
                                    startsWithAt(i, "</") -> {
                                        emit(i, styleBracket)
                                        state = XmlState.TAG
                                        expectingTagName = true
                                        isClosingTag = true
                                        currentOpenTag = ""
                                        i += 2
                                    }
                                    else -> {
                                        emit(i, styleBracket)
                                        state = XmlState.TAG
                                        expectingTagName = true
                                        isClosingTag = false
                                        currentOpenTag = ""
                                        currentTagStartLine = lineIndex
                                        currentTagStartCol = i
                                        i++
                                    }
                                }
                                continue
                            }
                            if (c == '&') {
                                val semi = findEntityEnd(text, lineStart, lineLen, i)
                                if (semi > i) {
                                    emit(i, styleEntity)
                                    i = semi + 1
                                    continue
                                }
                            }
                            emit(i, styleNormal)
                            while (i < lineLen && ch(i) != '<' && ch(i) != '&') i++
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
        if (blocks.isNotEmpty()) {
            blocks.sortWith(compareBy<CodeBlock> { it.startLine }.thenBy { it.startColumn })
            styles.blocks = blocks
        }
        return styles
    }

    private fun scanEmbeddedScriptToken(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        startCol: Int,
        emit: (Int, Long) -> Unit,
        styleComment: Long,
        styleString: Long,
        styleNumber: Long,
        styleKeyword: Long,
        styleFunction: Long,
        styleOp: Long,
        styleNormal: Long
    ): Int {
        var i = startCol
        val c = text[lineStart + i]
        if (c == '/' && i + 1 < lineLen && text[lineStart + i + 1] == '/') {
            emit(i, styleComment)
            return lineLen
        }
        if (c == '"' || c == '\'' || c == '`') {
            emit(i, styleString)
            i++
            while (i < lineLen) {
                val sc = text[lineStart + i]
                if (sc == '\\') { i += 2; continue }
                if (sc == c) { i++; break }
                i++
            }
            return i
        }
        if (c.isDigit()) {
            emit(i, styleNumber)
            while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '.')) i++
            return i
        }
        if (c.isLetter() || c == '_' || c == '$') {
            val s = i
            while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '_' || text[lineStart + i] == '$')) i++
            val w = text.substring(lineStart + s, lineStart + i)
            val isCall = i < lineLen && text[lineStart + i] == '('
            emit(s, when {
                w in EMBEDDED_JS_KEYWORDS -> styleKeyword
                isCall -> styleFunction
                else -> styleNormal
            })
            return i
        }
        emit(i, if (c in "+-*/%=!<>&|^~?:") styleOp else styleNormal)
        return i + 1
    }

    private fun scanEmbeddedStyleToken(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        startCol: Int,
        emit: (Int, Long) -> Unit,
        styleComment: Long,
        styleString: Long,
        styleNumber: Long,
        styleProp: Long,
        styleSelector: Long,
        styleOp: Long,
        styleNormal: Long
    ): Int {
        var i = startCol
        val c = text[lineStart + i]
        if (c == '/' && i + 1 < lineLen && text[lineStart + i + 1] == '*') {
            emit(i, styleComment)
            val end = findSubstring(text, lineStart, lineLen, i + 2, "*/")
            return if (end >= 0) end + 2 else lineLen
        }
        if (c == '"' || c == '\'') {
            emit(i, styleString)
            i++
            while (i < lineLen) {
                val sc = text[lineStart + i]
                if (sc == '\\') { i += 2; continue }
                if (sc == c) { i++; break }
                i++
            }
            return i
        }
        if (c == '#' && i + 1 < lineLen && isHexChar(text[lineStart + i + 1])) {
            emit(i, styleNumber)
            i++
            while (i < lineLen && isHexChar(text[lineStart + i])) i++
            return i
        }
        if (c.isDigit()) {
            emit(i, styleNumber)
            while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '.' || text[lineStart + i] == '%')) i++
            return i
        }
        if (c.isLetter() || c == '-' || c == '_') {
            val s = i
            while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '-' || text[lineStart + i] == '_')) i++
            val nextColon = i < lineLen && text[lineStart + i] == ':'
            emit(s, if (nextColon) styleProp else styleSelector)
            return i
        }
        emit(i, if (c in ":{};,") styleOp else styleNormal)
        return i + 1
    }

    private fun findSubstring(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        fromCol: Int,
        needle: String
    ): Int {
        val limit = lineLen - needle.length
        var i = fromCol
        while (i <= limit) {
            var ok = true
            for (k in needle.indices) {
                if (text[lineStart + i + k] != needle[k]) {
                    ok = false
                    break
                }
            }
            if (ok) return i
            i++
        }
        return -1
    }

    private fun findEntityEnd(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        ampCol: Int
    ): Int {
        var i = ampCol + 1
        val limit = (ampCol + 12).coerceAtMost(lineLen)
        while (i < limit) {
            val c = text[lineStart + i]
            if (c == ';') return if (i > ampCol + 1) i else -1
            if (!(c.isLetterOrDigit() || c == '#')) return -1
            i++
        }
        return -1
    }

    private fun isXmlNameStart(c: Char): Boolean = c.isLetter() || c == '_' || c == ':'
    private fun isXmlNameChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == ':'
    private fun isHexChar(c: Char): Boolean = c.isDigit() || c in 'a'..'f' || c in 'A'..'F'

    companion object {
        private val HTML_VOID_TAGS = setOf(
            "area", "base", "br", "col", "embed", "hr", "img", "input",
            "link", "meta", "param", "source", "track", "wbr"
        )
        private val EMBEDDED_JS_KEYWORDS = setOf(
            "const", "let", "var", "function", "return", "if", "else", "for",
            "while", "switch", "case", "break", "continue", "async", "await",
            "try", "catch", "finally", "throw", "new", "typeof", "true", "false", "null"
        )
    }
}
