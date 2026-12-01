package com.codebloom.androidstudio.domain.build


/**
 * BuildError — مدل خطای بیلد با دسته‌بندی.
 *
 * ═══ چرا Category؟ ═══
 *  UI می‌تونه بر اساس category:
 *   - آیکون مناسب نشون بده
 *   - AutoFix پیشنهاد بده
 *   - Priority تعیین کنه
 */
data class BuildError(
    val file: String? = null,
    val line: Int? = null,
    val column: Int? = null,
    val message: String,
    val category: Category = Category.UNKNOWN,
    val severity: Severity = Severity.ERROR,
    val rawLine: String? = null,
    val suggestions: List<String> = emptyList()
) {
    enum class Category {
        SYNTAX,             // ; missing، unclosed string
        SEMANTIC,           // cannot find symbol، type mismatch
        RESOURCE,           // resource not found، duplicate resource
        MANIFEST,           // manifest merger conflict
        DEPENDENCY,         // duplicate class، version conflict
        MEMORY,             // OOM، heap full
        TOOLCHAIN,          // aapt2/zipalign not found
        NETWORK,            // download failed
        SIGNING,            // keystore/key errors
        PROGUARD,           // R8 rules invalid
        UNKNOWN
    }

    enum class Severity { ERROR, WARNING, INFO }

    val isError: Boolean get() = severity == Severity.ERROR
    val hasLocation: Boolean get() = file != null && line != null

    fun oneLine(): String = buildString {
        if (file != null) {
            append(file.substringAfterLast('/'))
            if (line != null) {
                append(':').append(line)
                if (column != null && column > 0) append(':').append(column)
            }
            append(" — ")
        }
        append(message)
    }

    fun pretty(): String = buildString {
        appendLine("[${severity.name}/${category.name}] $message")
        if (file != null) {
            appendLine("  at $file" + (line?.let { ":$it" } ?: ""))
        }
        suggestions.forEach { appendLine("  💡 $it") }
    }.trimEnd()
}

/**
 * خطای وابستگی ساختاریافته — برای گزارش دقیق‌تر در Dependencies Screen.
 */
data class DependencyError(
    val coordinate: String,
    val code: String,
    val message: String,
    val category: Category,
    val suggestion: String? = null
) {
    enum class Category {
        NOT_FOUND, NETWORK, RESOLVE_FAILED, VERSION_CONFLICT,
        POM_MISSING, INVALID_COORDINATE, TRANSIENT, UNKNOWN
    }

    companion object {
        fun fromException(coordinate: String, t: Throwable): DependencyError {
            val msg = t.message ?: "unknown"
            val m = msg.lowercase()
            return when {
                m.contains("unknownhost") || m.contains("connect") || m.contains("timeout") ||
                m.contains("http 5") || m.contains("ssl") ->
                    DependencyError(coordinate, "NETWORK", msg, Category.NETWORK,
                        "Check internet connection and repository URLs.")
                m.contains("404") || m.contains("not found") ->
                    DependencyError(coordinate, "NOT_FOUND", msg, Category.NOT_FOUND,
                        "Artifact may not exist in any configured repository.")
                m.contains("conflict") || m.contains("multiple times") ->
                    DependencyError(coordinate, "VERSION_CONFLICT", msg, Category.VERSION_CONFLICT,
                        "Add exclusion or align versions in Dependencies screen.")
                m.contains("pom") ->
                    DependencyError(coordinate, "POM_MISSING", msg, Category.POM_MISSING,
                        "The .pom file is missing or malformed in the repository.")
                m.contains("invalid") || m.contains("parse") ->
                    DependencyError(coordinate, "INVALID_COORDINATE", msg, Category.INVALID_COORDINATE,
                        "Use format group:artifact:version.")
                else ->
                    DependencyError(coordinate, "UNKNOWN", msg, Category.UNKNOWN)
            }
        }
    }
}
