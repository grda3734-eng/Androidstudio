package com.codebloom.androidstudio.common.logger

import android.content.Context
import android.os.Build
import com.codebloom.androidstudio.ui.screen.editor.BuildStep
import com.codebloom.androidstudio.ui.screen.editor.LogEntry
import com.codebloom.androidstudio.ui.screen.editor.LogLevel
import com.codebloom.androidstudio.ui.screen.editor.ProblemItem
import com.codebloom.androidstudio.ui.screen.editor.ProblemSeverity
import com.codebloom.androidstudio.ui.screen.editor.StepStatus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * BuildLogExporter —
 */
object BuildLogExporter {

    enum class Format { MARKDOWN, PLAIN, HTML, JSON }

    data class Options(
        val format: Format = Format.MARKDOWN,
        val sanitizePaths: Boolean = true,
        val projectRoot: String = "",
        val includeSteps: Boolean = true,
        val includeProblems: Boolean = true,
        val includeEnv: Boolean = true
    )

    data class Report(
        val file: File,
        val sizeBytes: Long,
        val lineCount: Int
    )

    fun export(
        context: Context,
        logs: List<LogEntry>,
        steps: List<BuildStep>,
        problems: List<ProblemItem>,
        projectName: String,
        options: Options = Options()
    ): Report {
        val content = buildString {
            when (options.format) {
                Format.MARKDOWN -> appendMarkdown(this, logs, steps, problems, projectName, options)
                Format.PLAIN -> appendPlain(this, logs, steps, problems, projectName, options)
                Format.HTML -> appendHtml(this, logs, steps, problems, projectName, options)
                Format.JSON -> appendJson(this, logs, steps, problems, projectName, options)
            }
        }

        val outDir = File(context.cacheDir, "build-logs").apply { mkdirs() }
        outDir.listFiles()
            ?.filter { it.lastModified() < System.currentTimeMillis() - 7 * 24 * 3600_000L }
            ?.forEach { it.delete() }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = projectName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(24)
        val ext = when (options.format) {
            Format.MARKDOWN -> "md"
            Format.PLAIN -> "txt"
            Format.HTML -> "html"
            Format.JSON -> "json"
        }
        val file = File(outDir, "build_${safeName}_$timestamp.$ext")
        file.writeText(content)

        return Report(file, file.length(), content.count { it == '\n' })
    }

    private fun appendMarkdown(
        sb: StringBuilder,
        logs: List<LogEntry>,
        steps: List<BuildStep>,
        problems: List<ProblemItem>,
        projectName: String,
        options: Options
    ) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("# Build Log — $projectName")
        sb.appendLine()
        sb.appendLine("**Generated:** $ts")
        sb.appendLine()
        sb.appendLine("**Summary:** ${logs.size} log entries, ${steps.size} steps, " +
                "${problems.count { it.severity == ProblemSeverity.ERROR }} errors")
        sb.appendLine()

        if (options.includeEnv) {
            sb.appendLine("## Environment")
            sb.appendLine()
            sb.appendLine("```")
            sb.appendLine("OS:       Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            sb.appendLine("Device:   ${Build.MANUFACTURER} ${Build.MODEL}")
            sb.appendLine("ABI:      ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            sb.appendLine("```")
            sb.appendLine()
        }

        if (options.includeSteps && steps.isNotEmpty()) {
            sb.appendLine("## Steps")
            sb.appendLine()
            sb.appendLine("| # | Step | Status | Duration |")
            sb.appendLine("|---|------|--------|----------|")
            steps.forEach { s ->
                val status = when (s.status) {
                    StepStatus.DONE -> "✅ DONE"
                    StepStatus.FAILED -> "❌ FAILED"
                    StepStatus.RUNNING -> "⏳ RUNNING"
                    StepStatus.SKIPPED -> "⏭ CACHED"
                    StepStatus.PENDING -> "⏸ PENDING"
                }
                val dur = if (s.durationMs > 0) "${s.durationMs}ms" else "—"
                sb.appendLine("| ${s.index} | ${s.name} | $status | $dur |")
            }
            sb.appendLine()
        }

        if (options.includeProblems && problems.isNotEmpty()) {
            sb.appendLine("## Problems (${problems.size})")
            sb.appendLine()
            problems.take(100).forEach { p ->
                val icon = if (p.severity == ProblemSeverity.ERROR) "❌" else "⚠️"
                val loc = if (p.file.isNotBlank()) {
                    "`${sanitize(p.file, options)}:${p.line}:${p.column}`"
                } else "—"
                sb.appendLine("- $icon $loc — ${p.message}")
            }
            if (problems.size > 100) sb.appendLine()
            if (problems.size > 100) sb.appendLine("_(... and ${problems.size - 100} more)_")
            sb.appendLine()
        }

        sb.appendLine("## Full Log")
        sb.appendLine()
        sb.appendLine("```")
        logs.forEach { e ->
            val lvl = when (e.level) {
                LogLevel.SUCCESS -> "OK  "
                LogLevel.WARNING -> "WARN"
                LogLevel.ERROR -> "ERR "
                LogLevel.INFO -> "INFO"
            }
            sb.appendLine("[${e.time}] [$lvl] ${sanitize(e.message, options)}")
        }
        sb.appendLine("```")
    }

    private fun appendPlain(
        sb: StringBuilder,
        logs: List<LogEntry>,
        steps: List<BuildStep>,
        problems: List<ProblemItem>,
        projectName: String,
        options: Options
    ) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("=== Build Log: $projectName ===")
        sb.appendLine("Generated: $ts")
        sb.appendLine()
        if (options.includeEnv) {
            sb.appendLine("--- ENV ---")
            sb.appendLine("OS: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            sb.appendLine()
        }
        if (options.includeSteps && steps.isNotEmpty()) {
            sb.appendLine("--- STEPS ---")
            steps.forEach { s ->
                sb.appendLine("[${s.status}] ${s.index}/${s.total} ${s.name} (${s.durationMs}ms)")
            }
            sb.appendLine()
        }
        if (options.includeProblems && problems.isNotEmpty()) {
            sb.appendLine("--- PROBLEMS ---")
            problems.forEach { p ->
                val loc = if (p.file.isNotBlank()) "${sanitize(p.file, options)}:${p.line}" else "—"
                sb.appendLine("[${p.severity}] $loc — ${p.message}")
            }
            sb.appendLine()
        }
        sb.appendLine("--- LOG ---")
        logs.forEach { e ->
            sb.appendLine("[${e.time}] [${e.level}] ${sanitize(e.message, options)}")
        }
    }

    private fun appendHtml(
        sb: StringBuilder,
        logs: List<LogEntry>,
        steps: List<BuildStep>,
        problems: List<ProblemItem>,
        projectName: String,
        options: Options
    ) {
        sb.appendLine("<!DOCTYPE html>")
        sb.appendLine("<html><head><meta charset=\"utf-8\">")
        sb.appendLine("<title>Build Log — ${escapeHtml(projectName)}</title>")
        sb.appendLine("<style>")
        sb.appendLine("body{font-family:monospace;background:#1a1b1e;color:#a9b7c6;padding:20px;}")
        sb.appendLine(".ok{color:#4ade80} .warn{color:#fbbf24} .err{color:#f87171} .info{color:#9ca0a8}")
        sb.appendLine("pre{white-space:pre-wrap;word-wrap:break-word;}")
        sb.appendLine("</style></head><body>")
        sb.appendLine("<h1>Build Log — ${escapeHtml(projectName)}</h1>")
        sb.appendLine("<p>Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}</p>")
        if (options.includeSteps && steps.isNotEmpty()) {
            sb.appendLine("<h2>Steps</h2><ul>")
            steps.forEach { s ->
                sb.appendLine("<li>${s.index}/${s.total} ${escapeHtml(s.name)} — ${s.status} (${s.durationMs}ms)</li>")
            }
            sb.appendLine("</ul>")
        }
        if (options.includeProblems && problems.isNotEmpty()) {
            sb.appendLine("<h2>Problems (${problems.size})</h2><ul>")
            problems.forEach { p ->
                val cls = if (p.severity == ProblemSeverity.ERROR) "err" else "warn"
                val loc = if (p.file.isNotBlank()) "${escapeHtml(sanitize(p.file, options))}:${p.line}" else ""
                sb.appendLine("<li class=\"$cls\">$loc — ${escapeHtml(p.message)}</li>")
            }
            sb.appendLine("</ul>")
        }
        sb.appendLine("<h2>Full Log</h2><pre>")
        logs.forEach { e ->
            val cls = when (e.level) {
                LogLevel.SUCCESS -> "ok"
                LogLevel.WARNING -> "warn"
                LogLevel.ERROR -> "err"
                LogLevel.INFO -> "info"
            }
            sb.append("<span class=\"$cls\">[${e.time}] [${e.level}] " +
                    "${escapeHtml(sanitize(e.message, options))}</span>\n")
        }
        sb.appendLine("</pre></body></html>")
    }

    private fun appendJson(
        sb: StringBuilder,
        logs: List<LogEntry>,
        steps: List<BuildStep>,
        problems: List<ProblemItem>,
        projectName: String,
        options: Options
    ) {
        try {
            val root = org.json.JSONObject()
            root.put("project", projectName)
            root.put("generatedAt", System.currentTimeMillis())
            root.put("os", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            root.put("device", "${Build.MANUFACTURER} ${Build.MODEL}")

            val logsArr = org.json.JSONArray()
            logs.forEach { e ->
                logsArr.put(org.json.JSONObject().apply {
                    put("time", e.time)
                    put("level", e.level.name)
                    put("message", sanitize(e.message, options))
                })
            }
            root.put("logs", logsArr)

            // FIX28: respect includeSteps/includeProblems in JSON
            if (options.includeSteps) {
                val stepsArr = org.json.JSONArray()
                steps.forEach { s ->
                    stepsArr.put(org.json.JSONObject().apply {
                        put("index", s.index); put("total", s.total)
                        put("name", s.name); put("status", s.status.name)
                        put("durationMs", s.durationMs)
                    })
                }
                root.put("steps", stepsArr)
            }

            if (options.includeProblems) {
                val probsArr = org.json.JSONArray()
                problems.forEach { p ->
                    probsArr.put(org.json.JSONObject().apply {
                        put("file", sanitize(p.file, options))
                        put("line", p.line); put("column", p.column)
                        put("severity", p.severity.name); put("message", p.message)
                    })
                }
                root.put("problems", probsArr)
            }

            sb.append(root.toString(2))
        } catch (e: Exception) {
            sb.append("""{"error": "JSON generation failed: ${e.message}"}""")
        }
    }

    private fun sanitize(text: String, options: Options): String {
        if (!options.sanitizePaths || options.projectRoot.isBlank()) return text
        var out = text
        try {
            val root = options.projectRoot.trimEnd('/')
            if (root.isNotEmpty()) out = out.replace(root, "<PROJECT>")
            val home = System.getProperty("user.home") ?: ""
            if (home.isNotEmpty()) out = out.replace(home, "~")
        } catch (_: Exception) { }
        return out
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
