package com.codebloom.androidstudio.ui.screen.editor.problems

import com.codebloom.androidstudio.domain.build.BuildError
import com.codebloom.androidstudio.ui.screen.editor.ProblemItem
import com.codebloom.androidstudio.ui.screen.editor.ProblemSeverity

/**
 * ErrorStatsAggregator — problems
 * - / severity
 * - category
 * - step
 * - top N
 */
object ErrorStatsAggregator {

    data class Snapshot(
        val total: Int,
        val errors: Int,
        val warnings: Int,
        val infos: Int,
        val filesAffected: Int,
        val byCategory: Map<BuildError.Category, Int>,
        val byFile: Map<String, Int>,
        val byStep: Map<String, Int>,
        val topFingerprints: List<FingerprintCount>,
        val hasBlocking: Boolean
    ) {
        fun summaryLine(): String = buildString {
            if (errors > 0) append("$errors error(s)")
            if (warnings > 0) { if (isNotEmpty()) append(" · "); append("$warnings warning(s)") }
            if (filesAffected > 0) append(" in $filesAffected file(s)")
            if (isEmpty()) append("No problems")
        }
    }

    data class FingerprintCount(
        val fingerprint: String,
        val message: String,
        val count: Int,
        val file: String,
        val line: Int
    )

    fun aggregate(
        problems: List<ProblemItem>,
        byStep: Map<ProblemItem, String> = emptyMap()
    ): Snapshot {
        val errors = problems.count { it.severity == ProblemSeverity.ERROR }
        val warnings = problems.count { it.severity == ProblemSeverity.WARNING }
        val infos = problems.count { it.severity == ProblemSeverity.INFO }

        val byCat = mutableMapOf<BuildError.Category, Int>()
        for (p in problems) {
            val c = ErrorCategoryDetector.detect(p.message)
            byCat[c] = (byCat[c] ?: 0) + 1
        }

        val byFile = mutableMapOf<String, Int>()
        for (p in problems) {
            if (p.file.isNotBlank()) {
                val short = p.file.substringAfterLast('/')
                byFile[short] = (byFile[short] ?: 0) + 1
            }
        }

        val byStepMap = mutableMapOf<String, Int>()
        for (p in problems) {
            val s = byStep[p] ?: continue
            byStepMap[s] = (byStepMap[s] ?: 0) + 1
        }

        // top fingerprints
        val counts = ErrorFingerprint.count(problems)
        val top = counts.entries
            .sortedByDescending { it.value }
            .take(10)
            .mapNotNull { (fp, count) ->
                val sample = problems.firstOrNull { ErrorFingerprint.of(it) == fp } ?: return@mapNotNull null
                FingerprintCount(
                    fingerprint = fp,
                    message = sample.message,
                    count = count,
                    file = sample.file,
                    line = sample.line
                )
            }

        return Snapshot(
            total = problems.size,
            errors = errors,
            warnings = warnings,
            infos = infos,
            filesAffected = byFile.size,
            byCategory = byCat.toMap(),
            byFile = byFile.toMap(),
            byStep = byStepMap.toMap(),
            topFingerprints = top,
            hasBlocking = errors > 0
        )
    }

    /**
     * problems UI (per file)
     */
    fun groupForUi(problems: List<ProblemItem>): List<FileGroup> {
        val byFile = mutableMapOf<String, MutableList<ProblemItem>>()
        for (p in problems) {
            val key = p.file.ifBlank { "<unknown>" }
            byFile.getOrPut(key) { mutableListOf() }.add(p)
        }
        return byFile.entries.map { (file, list) ->
            FileGroup(
                file = file,
                problems = list.sortedWith(compareBy(
                    { it.line }, { it.column }, { it.severity.ordinal }
                )),
                errorCount = list.count { it.severity == ProblemSeverity.ERROR },
                warningCount = list.count { it.severity == ProblemSeverity.WARNING }
            )
        }.sortedByDescending { it.errorCount * 10 + it.warningCount }
    }

    data class FileGroup(
        val file: String,
        val problems: List<ProblemItem>,
        val errorCount: Int,
        val warningCount: Int
    ) {
        val shortName: String get() = file.substringAfterLast('/').ifBlank { "<unknown>" }
    }
}
