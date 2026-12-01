package com.codebloom.androidstudio.ui.screen.editor.problems

import com.codebloom.androidstudio.domain.build.BuildError
import com.codebloom.androidstudio.ui.screen.editor.ProblemItem
import com.codebloom.androidstudio.ui.screen.editor.ProblemSeverity
import java.io.File

/**
 * ErrorConsoleV2 — @Deprecated. ErrorConsoleV3
 * shim V2
 * V3 delegate
 */
@Deprecated(
    "Use ErrorConsoleV3 instead — it has 25+ parsers.",
    ReplaceWith("ErrorConsoleV3")
)
object ErrorConsoleV2 {

    @Deprecated("Use ErrorConsoleV3.parse")
    fun parse(line: String, projectRoot: File? = null): ProblemItem? =
        ErrorConsoleV3.parse(line, projectRoot)

    @Deprecated("Use ErrorConsoleV3.parseAll")
    fun parseAll(text: String, projectRoot: File? = null): List<ProblemItem> =
        ErrorConsoleV3.parseAll(text, projectRoot)

    @Deprecated("Use ErrorConsoleV3.dedup")
    fun dedup(problems: List<ProblemItem>): List<ProblemItem> =
        ErrorConsoleV3.dedup(problems)

    @Deprecated("Use ErrorConsoleV3.groupByFile")
    fun groupByFile(problems: List<ProblemItem>): Map<String, List<ProblemItem>> =
        ErrorConsoleV3.groupByFile(problems)

    @Deprecated("Use ErrorConsoleV3.stats")
    fun stats(problems: List<ProblemItem>): ErrorConsoleV3.Stats =
        ErrorConsoleV3.stats(problems)

    @Deprecated("Use ErrorConsoleV3.Stats")
    data class Stats(
        val errors: Int, val warnings: Int, val infos: Int, val filesAffected: Int
    ) {
        fun summary(): String {
            val s = ErrorConsoleV3.Stats(errors, warnings, infos, filesAffected, emptyMap())
            return s.summary()
        }
    }
}
