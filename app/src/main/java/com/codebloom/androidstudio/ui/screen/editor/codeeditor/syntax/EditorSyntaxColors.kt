package com.codebloom.androidstudio.ui.screen.editor.codeeditor.syntax

import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Semantic color IDs (>= 256 per Sora Editor specification) and
 * Darcula-Dark / IntelliJ-Light theme factory for Java, JS/TS, XML/HTML,
 * Kotlin, JSON, and Properties/ProGuard.
 */
object EditorSyntaxColors {

    // Built-in Sora IDs
    const val KEYWORD = EditorColorScheme.KEYWORD
    const val COMMENT = EditorColorScheme.COMMENT
    const val LITERAL = EditorColorScheme.LITERAL
    const val OPERATOR = EditorColorScheme.OPERATOR
    const val IDENTIFIER = EditorColorScheme.IDENTIFIER_NAME
    const val FUNCTION = EditorColorScheme.FUNCTION_NAME
    const val TEXT_NORMAL = EditorColorScheme.TEXT_NORMAL

    // Custom semantic IDs (>= 256)
    const val ANNOTATION = 256
    const val NUMBER = 257
    const val TYPE = 258
    const val CONSTANT = 259
    const val DOC_COMMENT = 260
    const val DOC_TAG = 261
    const val ESCAPE = 262
    const val XML_TAG = 263
    const val XML_BRACKET = 264
    const val XML_ATTR_NS = 265
    const val XML_ATTR_NAME = 266
    const val XML_ENTITY = 267
    const val XML_RES_REF = 268
    const val XML_CDATA = 269
    const val XML_PROC_INSTR = 270
    const val JS_REGEX = 271
    const val JS_TEMPLATE_EXPR = 272
    const val JSON_KEY = 273
    const val PUNCTUATION = 274

    fun buildColorScheme(dark: Boolean): EditorColorScheme {
        return EditorColorScheme().apply {
            if (dark) {
                // ─── Darcula / JetBrains Dark ───
                setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFF1A1B1E.toInt())
                setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFF1A1B1E.toInt())
                setColor(EditorColorScheme.LINE_NUMBER, 0xFF606366.toInt())
                setColor(EditorColorScheme.CURRENT_LINE, 0xFF2A2D30.toInt())
                setColor(EditorColorScheme.LINE_DIVIDER, 0xFF35373C.toInt())
                setColor(EditorColorScheme.BLOCK_LINE, 0xFF33363B.toInt())
                setColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFF565A64.toInt())
                setColor(EditorColorScheme.SCROLL_BAR_THUMB, 0xFF4A4D52.toInt())
                setColor(EditorColorScheme.SCROLL_BAR_TRACK, 0xFF1E1F22.toInt())

                setColor(TEXT_NORMAL, 0xFFA9B7C6.toInt())
                setColor(IDENTIFIER, 0xFFA9B7C6.toInt())
                setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFA9B7C6.toInt())
                setColor(KEYWORD, 0xFFCC7832.toInt())
                setColor(COMMENT, 0xFF7A7E85.toInt())
                setColor(DOC_COMMENT, 0xFF629755.toInt())
                setColor(DOC_TAG, 0xFF88B878.toInt())
                setColor(LITERAL, 0xFF6A8759.toInt())
                setColor(ESCAPE, 0xFFCC7832.toInt())
                setColor(NUMBER, 0xFF6897BB.toInt())
                setColor(OPERATOR, 0xFFB0BEC5.toInt())
                setColor(PUNCTUATION, 0xFF8C929C.toInt())
                setColor(FUNCTION, 0xFFFFC66D.toInt())
                setColor(TYPE, 0xFF4EC9B0.toInt())
                setColor(ANNOTATION, 0xFFBBB529.toInt())
                setColor(CONSTANT, 0xFF9876AA.toInt())

                setColor(XML_TAG, 0xFFE8BF6A.toInt())
                setColor(XML_BRACKET, 0xFFE8BF6A.toInt())
                setColor(XML_ATTR_NS, 0xFF9876AA.toInt())
                setColor(XML_ATTR_NAME, 0xFF9CDCFE.toInt())
                setColor(XML_ENTITY, 0xFFCC7832.toInt())
                setColor(XML_RES_REF, 0xFF4EC9B0.toInt())
                setColor(XML_CDATA, 0xFF6A8759.toInt())
                setColor(XML_PROC_INSTR, 0xFFE8BF6A.toInt())

                setColor(JS_REGEX, 0xFFD16969.toInt())
                setColor(JS_TEMPLATE_EXPR, 0xFFCC7832.toInt())
                setColor(JSON_KEY, 0xFF9876AA.toInt())
            } else {
                // ─── IntelliJ Light ───
                setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFFFFFFFF.toInt())
                setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFFF5F5F7.toInt())
                setColor(EditorColorScheme.LINE_NUMBER, 0xFF9CA0A8.toInt())
                setColor(EditorColorScheme.CURRENT_LINE, 0xFFF0F4FF.toInt())
                setColor(EditorColorScheme.LINE_DIVIDER, 0xFFE0E0E5.toInt())
                setColor(EditorColorScheme.BLOCK_LINE, 0xFFE2E4EA.toInt())
                setColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFFB4BCD0.toInt())
                setColor(EditorColorScheme.SCROLL_BAR_THUMB, 0xFFB0B0B8.toInt())
                setColor(EditorColorScheme.SCROLL_BAR_TRACK, 0xFFEEEEF2.toInt())

                setColor(TEXT_NORMAL, 0xFF1C1B1F.toInt())
                setColor(IDENTIFIER, 0xFF1C1B1F.toInt())
                setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFF1C1B1F.toInt())
                setColor(KEYWORD, 0xFF0033B3.toInt())
                setColor(COMMENT, 0xFF8C8C8C.toInt())
                setColor(DOC_COMMENT, 0xFF5A7F52.toInt())
                setColor(DOC_TAG, 0xFF3E6B38.toInt())
                setColor(LITERAL, 0xFF067D17.toInt())
                setColor(ESCAPE, 0xFF0037A6.toInt())
                setColor(NUMBER, 0xFF1750EB.toInt())
                setColor(OPERATOR, 0xFF3A3D42.toInt())
                setColor(PUNCTUATION, 0xFF5C6066.toInt())
                setColor(FUNCTION, 0xFF00627A.toInt())
                setColor(TYPE, 0xFF267F99.toInt())
                setColor(ANNOTATION, 0xFF9E880D.toInt())
                setColor(CONSTANT, 0xFF871094.toInt())

                setColor(XML_TAG, 0xFF0033B3.toInt())
                setColor(XML_BRACKET, 0xFF0033B3.toInt())
                setColor(XML_ATTR_NS, 0xFF871094.toInt())
                setColor(XML_ATTR_NAME, 0xFF174AD4.toInt())
                setColor(XML_ENTITY, 0xFF0037A6.toInt())
                setColor(XML_RES_REF, 0xFF00798C.toInt())
                setColor(XML_CDATA, 0xFF067D17.toInt())
                setColor(XML_PROC_INSTR, 0xFF0033B3.toInt())

                setColor(JS_REGEX, 0xFFA31515.toInt())
                setColor(JS_TEMPLATE_EXPR, 0xFF0033B3.toInt())
                setColor(JSON_KEY, 0xFF871094.toInt())
            }
        }
    }
}
