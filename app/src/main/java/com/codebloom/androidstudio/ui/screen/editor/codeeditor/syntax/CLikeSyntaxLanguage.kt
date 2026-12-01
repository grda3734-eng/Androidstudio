package com.codebloom.androidstudio.ui.screen.editor.codeeditor.syntax

import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle

enum class CLikeDialect {
    JAVA,
    JAVASCRIPT,
    KOTLIN
}

class CLikeSyntaxLanguage(
    private val dialect: CLikeDialect
) : EmptyLanguage() {

    private val manager = CLikeAnalyzeManager(dialect)

    override fun getAnalyzeManager(): AnalyzeManager = manager

    override fun useTab(): Boolean = false

    override fun destroy() {
        manager.destroy()
        super.destroy()
    }
}

private class CLikeAnalyzeManager(
    private val dialect: CLikeDialect
) : SimpleAnalyzeManager<Unit>() {

    private enum class LexState {
        NORMAL,
        BLOCK_COMMENT,
        DOC_COMMENT,
        TEXT_BLOCK,
        TEMPLATE_LITERAL
    }

    private data class OpenBlock(val line: Int, val col: Int)

    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val styles = Styles()
        val colors = MappedSpans.Builder()
        val blocks = ArrayList<CodeBlock>()
        val blockStack = ArrayList<OpenBlock>(64)

        val len = text.length
        var state = LexState.NORMAL
        var commentDepth = 0
        val templateBraceDepths = ArrayList<Int>(8)

        var lineIndex = 0
        var lineStart = 0

        val styleKeyword = TextStyle.makeStyle(EditorSyntaxColors.KEYWORD, 0, true, false, false, false)
        val styleComment = TextStyle.makeStyle(EditorSyntaxColors.COMMENT, 0, false, true, false, false)
        val styleDocComment = TextStyle.makeStyle(EditorSyntaxColors.DOC_COMMENT, 0, false, true, false, false)
        val styleDocTag = TextStyle.makeStyle(EditorSyntaxColors.DOC_TAG, 0, true, true, false, false)
        val styleString = TextStyle.makeStyle(EditorSyntaxColors.LITERAL)
        val styleEscape = TextStyle.makeStyle(EditorSyntaxColors.ESCAPE)
        val styleNumber = TextStyle.makeStyle(EditorSyntaxColors.NUMBER)
        val styleAnnotation = TextStyle.makeStyle(EditorSyntaxColors.ANNOTATION)
        val styleType = TextStyle.makeStyle(EditorSyntaxColors.TYPE)
        val styleFunction = TextStyle.makeStyle(EditorSyntaxColors.FUNCTION)
        val styleConstant = TextStyle.makeStyle(EditorSyntaxColors.CONSTANT)
        val styleOperator = TextStyle.makeStyle(EditorSyntaxColors.OPERATOR)
        val stylePunct = TextStyle.makeStyle(EditorSyntaxColors.PUNCTUATION)
        val styleRegex = TextStyle.makeStyle(EditorSyntaxColors.JS_REGEX)
        val styleTplExpr = TextStyle.makeStyle(EditorSyntaxColors.JS_TEMPLATE_EXPR, 0, true, false, false, false)
        val styleNormal = TextStyle.makeStyle(EditorSyntaxColors.TEXT_NORMAL)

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
                var canStartRegex = true

                fun emit(col: Int, s: Long) {
                    if (col in 0 until lineLen) {
                        colors.addIfNeeded(lineIndex, col, s)
                    }
                }

                fun ch(col: Int): Char = text[lineStart + col]

                while (i < lineLen) {
                    if (state == LexState.BLOCK_COMMENT || state == LexState.DOC_COMMENT) {
                        val cStyle = if (state == LexState.DOC_COMMENT) styleDocComment else styleComment
                        emit(i, cStyle)
                        while (i < lineLen) {
                            val c = ch(i)
                            if (dialect == CLikeDialect.KOTLIN &&
                                c == '/' && i + 1 < lineLen && ch(i + 1) == '*'
                            ) {
                                commentDepth++
                                i += 2
                                continue
                            }
                            if (c == '*' && i + 1 < lineLen && ch(i + 1) == '/') {
                                i += 2
                                if (dialect == CLikeDialect.KOTLIN && commentDepth > 1) {
                                    commentDepth--
                                    continue
                                }
                                commentDepth = 0
                                state = LexState.NORMAL
                                break
                            }
                            if (state == LexState.DOC_COMMENT && c == '@' &&
                                (i == 0 || !ch(i - 1).isLetterOrDigit()) &&
                                i + 1 < lineLen && ch(i + 1).isLetter()
                            ) {
                                val tagStart = i
                                i++
                                while (i < lineLen && (ch(i).isLetterOrDigit() || ch(i) == '_' || ch(i) == '-')) {
                                    i++
                                }
                                emit(tagStart, styleDocTag)
                                if (i < lineLen) emit(i, styleDocComment)
                                continue
                            }
                            i++
                        }
                        continue
                    }

                    if (state == LexState.TEXT_BLOCK) {
                        emit(i, styleString)
                        while (i < lineLen) {
                            val c = ch(i)
                            if (c == '"' && i + 2 < lineLen && ch(i + 1) == '"' && ch(i + 2) == '"') {
                                i += 3
                                state = LexState.NORMAL
                                canStartRegex = false
                                break
                            }
                            if (c == '\\' && i + 1 < lineLen) {
                                emit(i, styleEscape)
                                i += 2
                                if (i < lineLen) emit(i, styleString)
                                continue
                            }
                            if (dialect == CLikeDialect.KOTLIN && c == '$') {
                                val consumed = scanKotlinInterpolation(
                                    text, lineStart, lineLen, i,
                                    ::emit, styleTplExpr, styleString
                                )
                                i = consumed
                                continue
                            }
                            i++
                        }
                        continue
                    }

                    if (state == LexState.TEMPLATE_LITERAL) {
                        emit(i, styleString)
                        while (i < lineLen) {
                            val c = ch(i)
                            if (c == '\\' && i + 1 < lineLen) {
                                emit(i, styleEscape)
                                i += 2
                                if (i < lineLen) emit(i, styleString)
                                continue
                            }
                            if (c == '$' && i + 1 < lineLen && ch(i + 1) == '{') {
                                emit(i, styleTplExpr)
                                i += 2
                                if (templateBraceDepths.isEmpty()) {
                                    templateBraceDepths.add(1)
                                } else {
                                    templateBraceDepths[templateBraceDepths.lastIndex] =
                                        templateBraceDepths.last() + 1
                                }
                                state = LexState.NORMAL
                                canStartRegex = true
                                break
                            }
                            if (c == '`') {
                                i++
                                if (templateBraceDepths.isNotEmpty()) {
                                    templateBraceDepths.removeAt(templateBraceDepths.lastIndex)
                                }
                                state = LexState.NORMAL
                                canStartRegex = false
                                break
                            }
                            i++
                        }
                        continue
                    }

                    // ─── LexState.NORMAL ───
                    val c = ch(i)

                    if (c == ' ' || c == '\t') {
                        emit(i, styleNormal)
                        while (i < lineLen && (ch(i) == ' ' || ch(i) == '\t')) i++
                        continue
                    }

                    // Line comment //
                    if (c == '/' && i + 1 < lineLen && ch(i + 1) == '/') {
                        emit(i, styleComment)
                        i = lineLen
                        break
                    }

                    // Block / Doc comment /* or /**
                    if (c == '/' && i + 1 < lineLen && ch(i + 1) == '*') {
                        val isDoc = i + 2 < lineLen && ch(i + 2) == '*' &&
                            !(i + 3 < lineLen && ch(i + 3) == '/')
                        state = if (isDoc) LexState.DOC_COMMENT else LexState.BLOCK_COMMENT
                        commentDepth = 1
                        emit(i, if (isDoc) styleDocComment else styleComment)
                        i += if (isDoc) 3 else 2
                        continue
                    }

                    // JavaScript Regex literal /pattern/flags
                    if (dialect == CLikeDialect.JAVASCRIPT && c == '/' && canStartRegex) {
                        val regexEnd = scanJsRegex(text, lineStart, lineLen, i)
                        if (regexEnd > i) {
                            emit(i, styleRegex)
                            i = regexEnd
                            canStartRegex = false
                            continue
                        }
                    }

                    // JavaScript Template literal `...`
                    if (dialect == CLikeDialect.JAVASCRIPT && c == '`') {
                        emit(i, styleString)
                        templateBraceDepths.add(0)
                        state = LexState.TEMPLATE_LITERAL
                        i++
                        continue
                    }

                    // Java / Kotlin text block """..."""
                    if ((dialect == CLikeDialect.JAVA || dialect == CLikeDialect.KOTLIN) &&
                        c == '"' && i + 2 < lineLen && ch(i + 1) == '"' && ch(i + 2) == '"'
                    ) {
                        emit(i, styleString)
                        state = LexState.TEXT_BLOCK
                        i += 3
                        continue
                    }

                    // Single-line string "..." or '...'
                    if (c == '"' || c == '\'') {
                        val quote = c
                        emit(i, styleString)
                        i++
                        while (i < lineLen) {
                            val sc = ch(i)
                            if (sc == '\\' && i + 1 < lineLen) {
                                emit(i, styleEscape)
                                i += 2
                                if (i < lineLen) emit(i, styleString)
                                continue
                            }
                            if (dialect == CLikeDialect.KOTLIN && quote == '"' && sc == '$') {
                                i = scanKotlinInterpolation(
                                    text, lineStart, lineLen, i,
                                    ::emit, styleTplExpr, styleString
                                )
                                continue
                            }
                            if (sc == quote) {
                                i++
                                break
                            }
                            i++
                        }
                        canStartRegex = false
                        continue
                    }

                    // Annotations / Decorators @Name
                    if (c == '@' && i + 1 < lineLen && isIdentStart(ch(i + 1))) {
                        emit(i, styleAnnotation)
                        i++
                        while (i < lineLen && isIdentPart(ch(i))) i++
                        canStartRegex = false
                        continue
                    }

                    // Numbers (hex, bin, oct, decimal, float, scientific, BigInt)
                    if (c.isDigit() || (c == '.' && i + 1 < lineLen && ch(i + 1).isDigit())) {
                        emit(i, styleNumber)
                        i = scanNumber(text, lineStart, lineLen, i)
                        canStartRegex = false
                        continue
                    }

                    // Identifiers & Keywords
                    if (isIdentStart(c)) {
                        val start = i
                        i++
                        while (i < lineLen && isIdentPart(ch(i))) i++
                        val word = text.substring(lineStart + start, lineStart + i)

                        // Peek next non-whitespace char to detect function calls
                        var peek = i
                        while (peek < lineLen && (ch(peek) == ' ' || ch(peek) == '\t')) peek++
                        val followedByParen = peek < lineLen && ch(peek) == '('

                        val tokenStyle = classifyWord(
                            word = word,
                            followedByParen = followedByParen,
                            styleKeyword = styleKeyword,
                            styleConstant = styleConstant,
                            styleType = styleType,
                            styleFunction = styleFunction,
                            styleNormal = styleNormal
                        )
                        emit(start, tokenStyle)
                        canStartRegex = word in REGEX_PREFIX_KEYWORDS
                        continue
                    }

                    // Closing brace inside JS template literal ${ ... }
                    if (dialect == CLikeDialect.JAVASCRIPT && c == '}' &&
                        templateBraceDepths.isNotEmpty() && templateBraceDepths.last() > 0
                    ) {
                        val top = templateBraceDepths.last() - 1
                        templateBraceDepths[templateBraceDepths.lastIndex] = top
                        if (top == 0) {
                            emit(i, styleTplExpr)
                            i++
                            state = LexState.TEMPLATE_LITERAL
                            continue
                        }
                    }

                    // CodeBlock tracking for { }
                    if (c == '{') {
                        if (templateBraceDepths.isNotEmpty() && templateBraceDepths.last() > 0) {
                            templateBraceDepths[templateBraceDepths.lastIndex] =
                                templateBraceDepths.last() + 1
                        }
                        if (blockStack.size < 512) {
                            blockStack.add(OpenBlock(lineIndex, i))
                        }
                        emit(i, stylePunct)
                        i++
                        canStartRegex = true
                        continue
                    }
                    if (c == '}') {
                        if (blockStack.isNotEmpty()) {
                            val open = blockStack.removeAt(blockStack.lastIndex)
                            if (lineIndex > open.line) {
                                blocks.add(CodeBlock().apply {
                                    startLine = open.line
                                    startColumn = open.col
                                    endLine = lineIndex
                                    endColumn = i
                                })
                            }
                        }
                        emit(i, stylePunct)
                        i++
                        canStartRegex = false
                        continue
                    }

                    // Punctuation vs Operator
                    if (c == '(' || c == '[' || c == ',' || c == ';' || c == ':') {
                        emit(i, stylePunct)
                        i++
                        canStartRegex = true
                        continue
                    }
                    if (c == ')' || c == ']') {
                        emit(i, stylePunct)
                        i++
                        canStartRegex = false
                        continue
                    }
                    if (c == '.') {
                        emit(i, stylePunct)
                        i++
                        canStartRegex = false
                        continue
                    }

                    // Operators (+, -, *, /, =, !, <, >, &, |, ^, ~, %, ?)
                    emit(i, styleOperator)
                    while (i < lineLen && isOperatorChar(ch(i))) i++
                    canStartRegex = true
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

    private fun scanKotlinInterpolation(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        startCol: Int,
        emit: (Int, Long) -> Unit,
        exprStyle: Long,
        strStyle: Long
    ): Int {
        var i = startCol
        if (i + 1 >= lineLen) return i + 1
        val next = text[lineStart + i + 1]
        if (next == '{') {
            emit(i, exprStyle)
            i += 2
            var depth = 1
            while (i < lineLen && depth > 0) {
                val c = text[lineStart + i]
                if (c == '{') depth++
                else if (c == '}') depth--
                i++
            }
            if (i < lineLen) emit(i, strStyle)
            return i
        }
        if (isIdentStart(next)) {
            emit(i, exprStyle)
            i += 2
            while (i < lineLen && isIdentPart(text[lineStart + i])) i++
            if (i < lineLen) emit(i, strStyle)
            return i
        }
        return i + 1
    }

    private fun scanJsRegex(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        startCol: Int
    ): Int {
        var i = startCol + 1
        if (i >= lineLen) return startCol
        val first = text[lineStart + i]
        if (first == '/' || first == '*' || first == ' ') return startCol
        var inCharClass = false
        while (i < lineLen) {
            val c = text[lineStart + i]
            if (c == '\\') {
                if (i + 1 >= lineLen) return startCol
                i += 2
                continue
            }
            if (c == '[') {
                inCharClass = true
                i++
                continue
            }
            if (c == ']' && inCharClass) {
                inCharClass = false
                i++
                continue
            }
            if (c == '/' && !inCharClass) {
                i++
                while (i < lineLen && text[lineStart + i].isLetter()) i++
                return i
            }
            i++
        }
        return startCol
    }

    private fun scanNumber(
        text: StringBuilder,
        lineStart: Int,
        lineLen: Int,
        startCol: Int
    ): Int {
        var i = startCol
        val first = text[lineStart + i]
        if (first == '0' && i + 1 < lineLen) {
            val next = text[lineStart + i + 1].lowercaseChar()
            if (next == 'x' || next == 'b' || next == 'o') {
                i += 2
                while (i < lineLen) {
                    val c = text[lineStart + i]
                    if (c.isDigit() || c in 'a'..'f' || c in 'A'..'F' || c == '_') i++
                    else break
                }
                if (i < lineLen && text[lineStart + i] in charArrayOf('l', 'L', 'n')) i++
                return i
            }
        }
        while (i < lineLen && (text[lineStart + i].isDigit() || text[lineStart + i] == '_')) i++
        if (i < lineLen && text[lineStart + i] == '.' &&
            i + 1 < lineLen && text[lineStart + i + 1].isDigit()
        ) {
            i++
            while (i < lineLen && (text[lineStart + i].isDigit() || text[lineStart + i] == '_')) i++
        }
        if (i < lineLen && (text[lineStart + i] == 'e' || text[lineStart + i] == 'E')) {
            var exp = i + 1
            if (exp < lineLen && (text[lineStart + exp] == '+' || text[lineStart + exp] == '-')) exp++
            if (exp < lineLen && text[lineStart + exp].isDigit()) {
                i = exp
                while (i < lineLen && (text[lineStart + i].isDigit() || text[lineStart + i] == '_')) i++
            }
        }
        if (i < lineLen && text[lineStart + i] in charArrayOf('f', 'F', 'd', 'D', 'l', 'L', 'n', 'u', 'U')) {
            i++
        }
        return i
    }

    private fun classifyWord(
        word: String,
        followedByParen: Boolean,
        styleKeyword: Long,
        styleConstant: Long,
        styleType: Long,
        styleFunction: Long,
        styleNormal: Long
    ): Long {
        val keywords = when (dialect) {
            CLikeDialect.JAVA -> JAVA_KEYWORDS
            CLikeDialect.JAVASCRIPT -> JS_KEYWORDS
            CLikeDialect.KOTLIN -> KOTLIN_KEYWORDS
        }
        val constants = when (dialect) {
            CLikeDialect.JAVA -> JAVA_CONSTANTS
            CLikeDialect.JAVASCRIPT -> JS_CONSTANTS
            CLikeDialect.KOTLIN -> KOTLIN_CONSTANTS
        }
        val builtins = when (dialect) {
            CLikeDialect.JAVA -> JAVA_BUILTINS
            CLikeDialect.JAVASCRIPT -> JS_BUILTINS
            CLikeDialect.KOTLIN -> KOTLIN_BUILTINS
        }

        if (word in keywords) return styleKeyword
        if (word in constants) return styleConstant
        if (followedByParen) return styleFunction
        if (word in builtins) return styleType
        if (isUpperSnakeCase(word)) return styleConstant
        if (word[0].isUpperCase() && word.any { it.isLowerCase() }) return styleType
        return styleNormal
    }

    private fun isIdentStart(c: Char): Boolean = c.isLetter() || c == '_' || c == '$'
    private fun isIdentPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '$'
    private fun isOperatorChar(c: Char): Boolean = c in "+-*/%=!<>&|^~?"

    private fun isUpperSnakeCase(word: String): Boolean {
        if (word.length < 2) return false
        var hasUpper = false
        for (c in word) {
            if (c.isLowerCase()) return false
            if (c.isUpperCase()) hasUpper = true
        }
        return hasUpper
    }

    companion object {
        private val REGEX_PREFIX_KEYWORDS = setOf(
            "return", "throw", "case", "default", "typeof", "void",
            "delete", "in", "instanceof", "of", "await", "yield", "else", "do", "new"
        )

        private val JAVA_KEYWORDS = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
            "class", "const", "continue", "default", "do", "double", "else", "enum",
            "exports", "extends", "final", "finally", "float", "for", "goto", "if",
            "implements", "import", "instanceof", "int", "interface", "long", "module",
            "native", "new", "non-sealed", "open", "opens", "package", "permits",
            "private", "protected", "provides", "public", "record", "requires", "return",
            "sealed", "short", "static", "strictfp", "super", "switch", "synchronized",
            "this", "throw", "throws", "to", "transient", "transitive", "try", "uses",
            "var", "void", "volatile", "while", "with", "yield"
        )
        private val JAVA_CONSTANTS = setOf("true", "false", "null")
        private val JAVA_BUILTINS = setOf(
            "String", "Object", "Integer", "Long", "Double", "Float", "Boolean", "Byte",
            "Short", "Character", "Void", "Class", "System", "Math", "Thread", "Runnable",
            "Exception", "RuntimeException", "Throwable", "Error", "List", "ArrayList",
            "Map", "HashMap", "Set", "HashSet", "Collections", "Arrays", "Objects",
            "Optional", "Stream", "File", "Context", "Activity", "Fragment", "View",
            "Intent", "Bundle", "Log", "Toast", "Handler", "Looper"
        )

        private val JS_KEYWORDS = setOf(
            "abstract", "as", "async", "await", "break", "case", "catch", "class",
            "const", "continue", "debugger", "declare", "default", "delete", "do",
            "else", "enum", "export", "extends", "finally", "for", "from", "function",
            "get", "if", "implements", "import", "in", "instanceof", "interface", "is",
            "keyof", "let", "module", "namespace", "new", "of", "override", "package",
            "private", "protected", "public", "readonly", "return", "set", "static",
            "super", "switch", "this", "throw", "try", "type", "typeof", "using",
            "var", "void", "while", "with", "yield"
        )
        private val JS_CONSTANTS = setOf(
            "true", "false", "null", "undefined", "NaN", "Infinity", "globalThis"
        )
        private val JS_BUILTINS = setOf(
            "Array", "BigInt", "Boolean", "Date", "Error", "Function", "JSON", "Map",
            "Math", "Number", "Object", "Promise", "Proxy", "Reflect", "RegExp", "Set",
            "String", "Symbol", "WeakMap", "WeakSet", "console", "window", "document",
            "navigator", "fetch", "setTimeout", "clearTimeout", "setInterval", "clearInterval",
            "localStorage", "sessionStorage", "URL", "URLSearchParams", "Headers", "Request",
            "Response", "process", "module", "exports", "require", "Buffer", "any", "string",
            "number", "boolean", "unknown", "never", "bigint", "symbol", "object"
        )

        private val KOTLIN_KEYWORDS = setOf(
            "abstract", "actual", "annotation", "as", "break", "by", "catch", "class",
            "companion", "const", "constructor", "continue", "crossinline", "data", "delegate",
            "do", "dynamic", "else", "enum", "expect", "external", "field", "file",
            "final", "finally", "for", "fun", "get", "if", "import", "in", "infix",
            "init", "inline", "inner", "interface", "internal", "is", "it", "lateinit",
            "noinline", "object", "open", "operator", "out", "override", "package",
            "param", "private", "property", "protected", "public", "receiver", "reified",
            "return", "sealed", "set", "setparam", "super", "suspend", "tailrec",
            "this", "throw", "try", "typealias", "typeof", "val", "var", "vararg",
            "when", "where", "while"
        )
        private val KOTLIN_CONSTANTS = setOf("true", "false", "null")
        private val KOTLIN_BUILTINS = setOf(
            "Any", "Unit", "Nothing", "Int", "Long", "Short", "Byte", "Float", "Double",
            "Boolean", "Char", "String", "CharSequence", "Array", "IntArray", "ByteArray",
            "List", "MutableList", "Map", "MutableMap", "Set", "MutableSet", "Pair", "Triple",
            "Result", "Sequence", "Exception", "Throwable", "File", "Context", "Modifier",
            "Composable", "State", "MutableState", "StateFlow", "MutableStateFlow"
        )
    }
}
