package com.codebloom.androidstudio.ui.screen.editor.problems

import com.codebloom.androidstudio.domain.build.BuildError
import com.codebloom.androidstudio.ui.screen.editor.ProblemItem
import com.codebloom.androidstudio.ui.screen.editor.ProblemSeverity
import java.io.File

/**
 * ErrorConsoleV3 — 25+
 * ProblemItem
 * ECJ, aapt2, D8, R8, Kotlin, KAPT, Maven, Gradle
 * zipalign, apksigner, ProGuard, manifest merger, packaging
 */
object ErrorConsoleV3 {

    // ═══════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════

    /** ECJ / Javac: path/File.java:LINE: [COL:] error|warning: MSG */
    private val JAVAC = Regex(
        """^\s*(.+?\.java):(\d+):(?:\s*(\d+):)?\s*(error|warning|note):\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** Kotlin: e: file:///.../File.kt:LINE:COL MESSAGE */
    private val KOTLIN = Regex(
        """^\s*[ew]:\s*file://(.+?\.kt):(\d+):(\d+)\s+(.+)$"""
    )

    /** AAPT2 compile: path/File.xml:LINE: error: MSG */
    private val AAPT2_COMPILE = Regex(
        """^\s*(.+?\.xml):(\d+):\s*error:\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** AAPT2 link: error: MSG (no file) */
    private val AAPT2_LINK = Regex(
        """^\s*error:\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** Manifest merger: path/AndroidManifest.xml:LINE:COL Error: MSG */
    private val MANIFEST = Regex(
        """^\s*(.+?AndroidManifest\.xml):(\d+):(\d+)\s+(?:Error|error):\s*(.+)$"""
    )

    /** D8 / R8: Compilation failed to complete ... */
    private val D8 = Regex(
        """^\s*(.+?):\s*(.+) is defined multiple times""",
        RegexOption.IGNORE_CASE
    )

    /** R8 ProGuard rule errors: Error: ... */
    private val R8_RULE = Regex(
        """^\s*(?:Error|error):\s*(?:.+?)rule\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** Java exception in tool output */
    private val EXCEPTION = Regex(
        """^\s*(?:[A-Za-z_$][\w$]*\.)+([A-Za-z_$][\w$]*(?:Exception|Error)):\s*(.*)$"""
    )

    /** Maven / Gradle resolution: Could not resolve X.Y.Z */
    private val MAVEN_RESOLVE = Regex(
        """^\s*Could not (?:resolve|find|download)\s+(.+?)(?:\s+required by\s+(.+))?$""",
        RegexOption.IGNORE_CASE
    )

    /** Network errors */
    private val NETWORK = Regex(
        """^\s*(?:HTTP|Connection|Timeout|Network|UnknownHost|SocketTimeout|SSL).*?:\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** zipalign errors */
    private val ZIPALIGN = Regex(
        """^\s*(?:zipalign|ZipAlignment)\b.*?error[:\s]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** apksigner errors */
    private val APKSIGNER = Regex(
        """^\s*(?:apksigner|Signer)\b.*?(?:error|Exception)[:\s]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** Generic Kotlin warning: w: file:///... */
    private val KOTLIN_WARN = Regex(
        """^\s*w:\s*file://(.+?):(\d+):(\d+)\s+(.+)$"""
    )

    /** Resource not found pattern (aapt2) */
    private val RESOURCE_MISS = Regex(
        """^\s*(?:.*?)resource\s+(string|color|drawable|layout|id|style|attr|mipmap)/(\w+).*?not found""",
        RegexOption.IGNORE_CASE
    )

    /** SDK version mismatch */
    /** Java 17 feature not supported (record/sealed/permits) */
    private val JAVA17_FEATURE = Regex(
        """^\\s*(?:record|sealed|permits).*?(?:error|not supported)""",
        RegexOption.IGNORE_CASE
    )

    private val SDK_MISMATCH = Regex(
        """^\s*(?:.+?)\s+requires\s+(?:minSdkVersion|compileSdk)\s+(\d+).*?current\s+(\d+)""",
        RegexOption.IGNORE_CASE
    )

    /** Memory / OOM */
    private val OOM = Regex(
        """^\s*(?:OutOfMemoryError|GC overhead limit|Java heap space|Metaspace)\s*:?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )

    /** Duplicate class */
    private val DUPLICATE_CLASS = Regex(
        """^\s*(?:Duplicate|duplicate)\s+class\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** Timeout */
    private val TIMEOUT = Regex(
        """^\s*(?:Process timed out|Shell timed out|Read timed out|connect timed out).*$""",
        RegexOption.IGNORE_CASE
    )

    /** File IO error */
    private val FILE_IO = Regex(
        """^\s*(?:FileNotFoundException|NoSuchFileException|AccessDeniedException|Permission denied)\s*:?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )

    /** Generic Gradle BUILD FAILED: ... */
    private val GRADLE_FAIL = Regex(
        """^\s*(?:BUILD FAILED|Execution failed for task).*?[:\s]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** Caused by: chain */
    private val CAUSED_BY = Regex(
        """^\s*Caused by:\s*(.+)$"""
    )

    /** at package.Class.method (stack frames) */
    private val STACK_FRAME = Regex(
        """^\s*at\s+([\w.$]+)\((.+?)(?::(\d+))?\)$"""
    )

    /** FIX-BUG01: ECJ header format: "1. ERROR in /path/File.java (at line 10)" */
    private val ECJ_HEADER = Regex(
        """^\s*(\d+)\.\s+(ERROR|WARNING)\s+in\s+(.+?)\s+\(at\s+line\s+(\d+)\)\s*$"""
    )

    /**
     * Warning (text): "Warning: msg" OR bracketed: "[WARN] msg" / "[ERR] msg"
     * (CollectingHandler). FIX-BUG15: capture the bracket tag in its own
     * group so we can pick the right severity — [INFO]/[DEBUG]/[TRACE] are
     * NOT warnings, and previously they polluted the Problems / Stats
     * counters as WARNING.
     */
    private val GENERIC_WARNING = Regex(
        """^\s*(?:(\[(?:ERR|WARN|ERROR|INFO|DEBUG|TRACE)\])|(Warning|warning|WARN|W/))[\s:]+(.+)$"""
    )

    // ═══════════════════════════════════════════════════════════
    //  Parse
    // ═══════════════════════════════════════════════════════════

    fun parse(line: String, projectRoot: File? = null): ProblemItem? {
        if (line.isBlank()) return null
        // FIX-16: pre-filter — skip non-error lines before running 20 regexes
        val lc = line.lowercase()
        val mightMatch = lc.contains("error") || lc.contains("warn") ||
                         lc.contains("fail") || lc.contains("cannot") ||
                         lc.contains("duplicate") || lc.contains("exception") ||
                         lc.contains("caused by") || lc.contains("not found") ||
                         lc.contains("aapt2") || lc.contains("r8") ||
                         lc.contains("sdk mismatch") || lc.contains("timeout")
        if (!mightMatch) return null
        val t = line.trim()

        // ─── FIX-BUG01b: ECJ header line (single-line fast path) ───
        ECJ_HEADER.find(t)?.let { m ->
            val sev = if (m.groupValues[2].equals("ERROR", true))
                ProblemSeverity.ERROR else ProblemSeverity.WARNING
            return ProblemItem(
                file = normalizePath(m.groupValues[3].trim(), projectRoot),
                line = m.groupValues[4].toIntOrNull() ?: 0,
                column = 0,
                message = "ECJ ${m.groupValues[2].lowercase()} at line ${m.groupValues[4]} (see console)",
                severity = sev
            )
        }

        // ─── Exact matches first ───

        KOTLIN.find(t)?.let { m ->
            val sev = if (t.startsWith("e:")) ProblemSeverity.ERROR else ProblemSeverity.WARNING
            return build(m.groupValues[1], m.groupValues[2].toIntOrNull() ?: 0,
                m.groupValues[3].toIntOrNull() ?: 0, sev, m.groupValues[4].trim(), projectRoot)
        }

        JAVAC.find(t)?.let { m ->
            return build(m.groupValues[1], m.groupValues[2].toIntOrNull() ?: 0,
                m.groupValues[3].toIntOrNull() ?: 0,
                severityFrom(m.groupValues[4]), m.groupValues[5].trim(), projectRoot)
        }

        MANIFEST.find(t)?.let { m ->
            return build(m.groupValues[1], m.groupValues[2].toIntOrNull() ?: 0,
                m.groupValues[3].toIntOrNull() ?: 0,
                ProblemSeverity.ERROR, m.groupValues[4].trim(), projectRoot)
        }

        AAPT2_COMPILE.find(t)?.let { m ->
            return build(m.groupValues[1], m.groupValues[2].toIntOrNull() ?: 0,
                0, ProblemSeverity.ERROR, m.groupValues[3].trim(), projectRoot)
        }

        D8.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "Duplicate class: ${m.groupValues[2]}",
                severity = ProblemSeverity.ERROR
            )
        }

        OOM.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "Out of memory: ${m.groupValues[1]}",
                severity = ProblemSeverity.ERROR
            )
        }

        DUPLICATE_CLASS.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "Duplicate class: ${m.groupValues[1]}",
                severity = ProblemSeverity.ERROR
            )
        }

        SDK_MISMATCH.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "SDK mismatch: requires ${m.groupValues[1]}, project has ${m.groupValues[2]}",
                severity = ProblemSeverity.ERROR
            )
        }

        TIMEOUT.find(t)?.let {
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "Timeout: ${t.take(200)}",
                severity = ProblemSeverity.ERROR
            )
        }

        FILE_IO.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "File IO: ${m.groupValues[1].ifBlank { t }}",
                severity = ProblemSeverity.ERROR
            )
        }

        AAPT2_LINK.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "aapt2: ${m.groupValues[1]}",
                severity = ProblemSeverity.ERROR
            )
        }

        CAUSED_BY.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "Caused by: ${m.groupValues[1]}",
                severity = ProblemSeverity.ERROR
            )
        }

        EXCEPTION.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "${m.groupValues[1]}: ${m.groupValues[2]}",
                severity = ProblemSeverity.ERROR
            )
        }

        MAVEN_RESOLVE.find(t)?.let { m ->
            return ProblemItem(
                file = "", line = 0, column = 0,
                message = "Could not resolve: ${m.groupValues[1]}",
                severity = ProblemSeverity.ERROR
            )
        }

        if (t.startsWith("Error:", true) || t.startsWith("error:", true)) {
            val msg = t.substringAfter(":").trim()
            if (msg.isNotBlank()) {
                return ProblemItem("", 0, 0, msg, ProblemSeverity.ERROR)
            }
        }

        GENERIC_WARNING.find(t)?.let { m ->
            val bracketTag = m.groupValues[1]   // "[ERR]" / "[WARN]" / … or empty
            val msg = m.groupValues[3].trim()
            if (msg.isNotBlank()) {
                val sev = when (bracketTag) {
                    "[ERR]", "[ERROR]" -> ProblemSeverity.ERROR
                    "[WARN]" -> ProblemSeverity.WARNING
                    "[INFO]", "[DEBUG]", "[TRACE]" -> ProblemSeverity.INFO
                    // Text form ("Warning:" / "warning:" / "WARN:" / "W/:")
                    else -> ProblemSeverity.WARNING
                }
                return ProblemItem("", 0, 0, msg, sev)
            }
        }

        return null
    }

    fun parseAll(text: String, projectRoot: File? = null): List<ProblemItem> {
        // FIX-BUG01: full multi-line ECJ support. The block:
        //   1. ERROR in /path/File.java (at line 10)
        //       cannot find symbol
        //       ^^^^^^^^^^^
        //       symbol:   variable x
        // Previously, line-by-line parse() ignored the message line entirely
        // because the ECJ header format ("File.java (at line N)") was never
        // recognized. Now we detect the header and grab the next real text line.
        val lines = text.lines()
        val result = mutableListOf<ProblemItem>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val ecjMatch = ECJ_HEADER.find(line.trim())
            if (ecjMatch != null) {
                val sev = if (ecjMatch.groupValues[2].equals("ERROR", true))
                    ProblemSeverity.ERROR else ProblemSeverity.WARNING
                val file = ecjMatch.groupValues[3].trim()
                val lineNum = ecjMatch.groupValues[4].toIntOrNull() ?: 0
                var msg = ""
                var j = i + 1
                while (j < lines.size) {
                    val trimmed = lines[j].trim()
                    if (trimmed.isEmpty()) break
                    if (trimmed.startsWith("^")) break
                    if (trimmed.startsWith("symbol:")) break
                    if (trimmed.startsWith("location:")) break
                    if (msg.isEmpty()) msg = trimmed
                    j++
                }
                if (msg.isEmpty()) msg = "ECJ ${ecjMatch.groupValues[2].lowercase()} at line $lineNum"
                result.add(ProblemItem(
                    file = normalizePath(file, projectRoot),
                    line = lineNum,
                    column = 0,
                    message = msg,
                    severity = sev
                ))
                i = j
                continue
            }
            parse(line, projectRoot)?.let { result.add(it) }
            i++
        }
        return result.filter { it.message.isNotBlank() }
    }

    fun dedup(problems: List<ProblemItem>): List<ProblemItem> {
        val seen = mutableSetOf<String>()
        return problems.filter { p ->
            seen.add("${p.file}:${p.line}:${p.column}:${p.message}")
        }
    }

    fun groupByFile(problems: List<ProblemItem>): Map<String, List<ProblemItem>> =
        problems.filter { it.file.isNotBlank() }
            .groupBy { it.file }.toSortedMap()

    // ═══════════════════════════════════════════════════════════
    //  Stats
    // ═══════════════════════════════════════════════════════════

    data class Stats(
        val errors: Int, val warnings: Int, val infos: Int,
        val filesAffected: Int,
        val byCategory: Map<BuildError.Category, Int>
    ) {
        fun summary(): String = buildString {
            if (errors > 0) append("$errors error(s)")
            if (warnings > 0) { if (isNotEmpty()) append(", "); append("$warnings warning(s)") }
            if (filesAffected > 0) append(" in $filesAffected file(s)")
            if (isEmpty()) append("No problems")
        }
    }

    fun stats(problems: List<ProblemItem>): Stats {
        val byCat = mutableMapOf<BuildError.Category, Int>()
        for (p in problems) {
            val c = ErrorCategoryDetector.detect(p.message)
            byCat[c] = (byCat[c] ?: 0) + 1
        }
        return Stats(
            errors = problems.count { it.severity == ProblemSeverity.ERROR },
            warnings = problems.count { it.severity == ProblemSeverity.WARNING },
            infos = problems.count { it.severity == ProblemSeverity.INFO },
            filesAffected = problems.map { it.file }.filter { it.isNotBlank() }.distinct().size,
            byCategory = byCat
        )
    }

    // ═══════════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════════

    private fun severityFrom(s: String): ProblemSeverity = when (s.lowercase()) {
        "error" -> ProblemSeverity.ERROR
        "warning" -> ProblemSeverity.WARNING
        else -> ProblemSeverity.INFO
    }

    private fun build(
        file: String, line: Int, col: Int,
        severity: ProblemSeverity, message: String, projectRoot: File?
    ): ProblemItem = ProblemItem(
        file = normalizePath(file, projectRoot),
        line = line, column = col,
        message = message, severity = severity
    )

    private fun normalizePath(path: String, projectRoot: File?): String {
        if (path.isBlank()) return ""
        val f = File(path)
        if (f.isAbsolute) return path
        if (projectRoot == null) return path
        val candidates = listOf(
            File(projectRoot, path),
            File(projectRoot, "app/$path"),
            File(projectRoot, "app/src/main/$path"),
            File(projectRoot, "app/src/main/java/$path")
        )
        return candidates.firstOrNull { it.exists() }?.absolutePath ?: path
    }
}

/**
 */
object ErrorCategoryDetector {

    fun detect(message: String): BuildError.Category {
        val m = message.lowercase()
        return when {
            m.contains("';' expected") ||
            m.contains("unclosed string") ||
            m.contains("illegal start of expression") ||
            m.contains("reached end of file") ||
            m.contains("syntax error") -> BuildError.Category.SYNTAX

            m.contains("cannot find symbol") ||
            m.contains("cannot resolve") ||
            m.contains("incompatible types") ||
            m.contains("method does not override") ||
            m.contains("is not abstract") -> BuildError.Category.SEMANTIC

            m.contains("resource") && (m.contains("not found") || m.contains("duplicate")) ||
            m.contains("no resource found") ||
            m.contains("aapt2") -> BuildError.Category.RESOURCE

            m.contains("manifest merger") ||
            m.contains("androidmanifest") && m.contains("conflict") -> BuildError.Category.MANIFEST

            m.contains("defined multiple times") ||
            m.contains("duplicate class") ||
            m.contains("version conflict") -> BuildError.Category.DEPENDENCY

            m.contains("outofmemory") ||
            m.contains("heap") && m.contains("full") ||
            m.contains("gc overhead") -> BuildError.Category.MEMORY

            m.contains("aapt2 not found") ||
            m.contains("zipalign not found") ||
            m.contains("not found in native") -> BuildError.Category.TOOLCHAIN

            m.contains("download") && m.contains("fail") ||
            m.contains("connection") ||
            m.contains("http ") -> BuildError.Category.NETWORK

            m.contains("keystore") ||
            m.contains("sign") && m.contains("fail") ||
            m.contains("mac invalid") -> BuildError.Category.SIGNING

            m.contains("proguard") ||
            m.contains("r8") && m.contains("rules") -> BuildError.Category.PROGUARD

            else -> BuildError.Category.UNKNOWN
        }
    }

    fun suggestionsFor(category: BuildError.Category): List<String> = when (category) {
        BuildError.Category.SYNTAX -> listOf("Check for missing semicolons, brackets, or quotes")
        BuildError.Category.SEMANTIC -> listOf(
            "Verify all imports",
            "Check method signatures",
            "Ensure dependencies are added"
        )
        BuildError.Category.RESOURCE -> listOf("Define missing resource", "Check spelling")
        BuildError.Category.MANIFEST -> listOf("Add tools:replace to override library values")
        BuildError.Category.DEPENDENCY -> listOf("Exclude duplicate dependency", "Check version alignment")
        BuildError.Category.MEMORY -> listOf("Close other apps", "Clear dependency cache")
        BuildError.Category.TOOLCHAIN -> listOf("Reinstall app to restore native binaries")
        BuildError.Category.NETWORK -> listOf("Check internet connection", "Verify repository URLs")
        BuildError.Category.SIGNING -> listOf("Verify keystore credentials in Settings")
        BuildError.Category.PROGUARD -> listOf("Check proguard-rules.pro for syntax errors")
        else -> emptyList()
    }
}
