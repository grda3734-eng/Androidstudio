package com.codebloom.androidstudio.toolchain.installer

import android.content.Context
import android.os.Build
import com.codebloom.androidstudio.common.logger.FileLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DiagnosticExporter
 * MARKDOWN, JSON, PLAIN
 */
object DiagnosticExporter {

    enum class Format { MARKDOWN, JSON, PLAIN }

    data class Input(
        val diagnostic: InstallDiagnostic?,
        val verification: ApkVerificationResult?,
        val analysis: ApkAnalyzer.Analysis?,
        val history: List<DiagnosticHistory.Record> = emptyList(),
        val packageName: String = ""
    )

    data class Report(
        val file: File,
        val sizeBytes: Long,
        val lineCount: Int
    )

    fun export(
        context: Context,
        input: Input,
        format: Format = Format.MARKDOWN
    ): Report {
        val content = when (format) {
            Format.MARKDOWN -> buildMarkdown(input)
            Format.JSON -> buildJson(input)
            Format.PLAIN -> buildPlain(input)
        }

        val outDir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
        outDir.listFiles()?.filter {
            it.lastModified() < System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        }?.forEach { it.delete() }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = input.packageName.ifBlank { "unknown" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_").take(40)
        val ext = when (format) {
            Format.MARKDOWN -> "md"
            Format.JSON -> "json"
            Format.PLAIN -> "txt"
        }
        val file = File(outDir, "diagnostic_${safe}_$stamp.$ext")
        file.writeText(content)

        FileLogger.log("DiagnosticExporter: $format → ${file.name}")
        return Report(file, file.length(), content.count { it == '\n' })
    }

    // ═══════════════════════════════════════════════════════════
    //  MARKDOWN
    // ═══════════════════════════════════════════════════════════

    private fun buildMarkdown(input: Input): String = buildString {
        appendLine("# Install Diagnostic Report")
        appendLine()
        appendLine("**Generated:** ${nowStr()}")
        appendLine()
        appendLine("## Environment")
        appendLine()
        appendLine("```")
        appendLine("OS:      Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Device:  ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("ABIs:    ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        appendLine("```")
        appendLine()

        input.diagnostic?.let { d ->
            appendLine("## Diagnostic")
            appendLine()
            appendLine("| Field | Value |")
            appendLine("|---|---|")
            appendLine("| Code | `${d.code}` |")
            appendLine("| Severity | **${d.severity}** |")
            appendLine("| Category | ${d.category} |")
            appendLine("| Title | ${d.title} |")
            appendLine()
            appendLine("**Description:** ${d.description}")
            d.suggestion?.let {
                appendLine()
                appendLine("**Suggestion:** $it")
            }
            if (d.actions.isNotEmpty()) {
                appendLine()
                appendLine("**Actions:**")
                d.actions.forEach { appendLine("- ${it.title} (`${it.label}`)") }
            }
            appendLine()
        }

        input.analysis?.let { a ->
            appendLine("## APK Details")
            appendLine()
            appendLine("| Key | Value |")
            appendLine("|---|---|")
            appendLine("| File | ${a.file.name} |")
            appendLine("| Size | ${a.sizeBytes / 1024} KB |")
            appendLine("| Package | `${a.packageName}` |")
            appendLine("| Version | ${a.versionName} (${a.versionCode}) |")
            appendLine("| Min SDK | ${a.minSdk} |")
            appendLine("| Target SDK | ${a.targetSdk} |")
            appendLine("| Signature | ${a.signature.scheme} |")
            appendLine("| Dex files | ${a.dexFiles.size} |")
            appendLine("| Native ABI | ${a.nativeLibs.keys.joinToString(", ").ifBlank { "—" }} |")
            appendLine("| Debuggable | ${a.debuggable} |")
            appendLine("| Cleartext | ${a.usesCleartextTraffic} |")
            appendLine()

            if (a.permissions.isNotEmpty()) {
                appendLine("### Permissions (${a.permissions.size})")
                appendLine()
                a.permissions.take(30).forEach { appendLine("- `$it`") }
                if (a.permissions.size > 30) appendLine("- _(+ ${a.permissions.size - 30} more)_")
                appendLine()
            }

            if (a.activities.isNotEmpty()) {
                appendLine("### Activities (${a.activities.size})")
                appendLine()
                a.activities.take(15).forEach { appendLine("- `$it`") }
                if (a.activities.size > 15) appendLine("- _(+ ${a.activities.size - 15} more)_")
                appendLine()
            }

            if (a.signature.fingerprints.isNotEmpty()) {
                appendLine("### Signer Fingerprints (SHA-256)")
                appendLine()
                a.signature.fingerprints.forEach { appendLine("```\n$it\n```") }
                appendLine()
            }
        }

        input.verification?.let { v ->
            appendLine("## Verification")
            appendLine()
            appendLine("- Passed: **${v.passed}**")
            appendLine("- Manifest: ${v.hasManifest}")
            appendLine("- Signature: ${v.signatureScheme}")
            appendLine("- Multi-dex: ${v.isMultiDex}")
            if (v.errors.isNotEmpty()) {
                appendLine()
                appendLine("### Errors")
                appendLine()
                v.errors.forEach { appendLine("- ${it}") }
            }
            if (v.warnings.isNotEmpty()) {
                appendLine()
                appendLine("### Warnings")
                appendLine()
                v.warnings.forEach { appendLine("- ${it}") }
            }
            appendLine()
        }

        if (input.history.isNotEmpty()) {
            appendLine("## History (last ${input.history.size})")
            appendLine()
            appendLine("| Time | Package | Code | Severity |")
            appendLine("|---|---|---|---|")
            input.history.forEach { r ->
                val t = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(r.timestamp))
                appendLine("| $t | ${r.packageName} | `${r.code}` | ${r.severity} |")
            }
            appendLine()
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  JSON
    // ═══════════════════════════════════════════════════════════

    private fun buildJson(input: Input): String {
        return try {
            val root = JSONObject()
            root.put("generatedAt", System.currentTimeMillis())
            root.put("os", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            root.put("device", "${Build.MANUFACTURER} ${Build.MODEL}")

            input.diagnostic?.let { d ->
                root.put("diagnostic", JSONObject().apply {
                    put("code", d.code)
                    put("title", d.title)
                    put("description", d.description)
                    put("suggestion", d.suggestion ?: "")
                    put("severity", d.severity.name)
                    put("category", d.category.name)
                })
            }

            input.analysis?.let { a ->
                root.put("apk", JSONObject().apply {
                    put("file", a.file.name)
                    put("size", a.sizeBytes)
                    put("packageName", a.packageName)
                    put("versionCode", a.versionCode)
                    put("versionName", a.versionName)
                    put("minSdk", a.minSdk)
                    put("targetSdk", a.targetSdk)
                    put("debuggable", a.debuggable)
                    put("allowBackup", a.allowBackup)
                    put("cleartext", a.usesCleartextTraffic)
                    put("signature", a.signature.scheme.name)
                    put("dexCount", a.dexFiles.size)
                    put("nativeAbis", a.nativeLibs.keys.toList())
                    put("permissions", JSONArray(a.permissions))
                    put("activities", JSONArray(a.activities))
                    put("services", JSONArray(a.services))
                    put("receivers", JSONArray(a.receivers))
                    put("providers", JSONArray(a.providers))
                })
            }

            input.verification?.let { v ->
                root.put("verification", JSONObject().apply {
                    put("passed", v.passed)
                    put("errors", JSONArray(v.errors))
                    put("warnings", JSONArray(v.warnings))
                })
            }

            if (input.history.isNotEmpty()) {
                val arr = JSONArray()
                input.history.forEach { r ->
                    arr.put(JSONObject().apply {
                        put("ts", r.timestamp)
                        put("pkg", r.packageName)
                        put("code", r.code)
                        put("severity", r.severity)
                    })
                }
                root.put("history", arr)
            }

            root.toString(2)
        } catch (e: Exception) {
            """{"error": "${e.message}"}"""
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  PLAIN
    // ═══════════════════════════════════════════════════════════

    private fun buildPlain(input: Input): String = buildString {
        appendLine("=== Install Diagnostic ===")
        appendLine("Generated: ${nowStr()}")
        appendLine()
        input.diagnostic?.let {
            appendLine("Code:    ${it.code}")
            appendLine("Title:   ${it.title}")
            appendLine("Desc:    ${it.description}")
            it.suggestion?.let { s -> appendLine("Fix:     $s") }
            appendLine()
        }
        input.analysis?.let {
            appendLine("--- APK ---")
            appendLine(it.summary())
            appendLine()
        }
        input.verification?.let {
            appendLine("--- Verify ---")
            appendLine(it.summary())
        }
    }

    private fun nowStr(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
}
