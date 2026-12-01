package com.codebloom.androidstudio.domain.usecase

import java.io.File

/**
 * strings.xml — multi-module
 * 1. ✅ strings.xml app/src/main)
 * 2. ✅ — no-op
 * 3. ✅ app_name
 */
internal object StringsXmlEditor {

    private val IGNORE_DIRS = setOf(
        "build", ".gradle", ".git", ".idea", ".ide", ".kotlin", "node_modules"
    )

    private val APP_NAME_REGEX = Regex(
        """(<string\s+name\s*=\s*["']app_name["']\s*>)[^<]*(</string>)"""
    )

    fun updateAppName(projectDir: File, newName: String): Result<Unit> = runCatching {
        val stringsFile = findStringsWithAppName(projectDir)

        if (stringsFile == null) {
            return@runCatching
        }

        val content = stringsFile.readText()
        val escaped = escapeXml(newName)

        val updated = if (APP_NAME_REGEX.containsMatchIn(content)) {
            APP_NAME_REGEX.replace(content, "$1$escaped$2")
        } else {
            content.replace(
                "</resources>",
                "    <string name=\"app_name\">$escaped</string>\n</resources>"
            )
        }

        if (updated != content) {
            stringsFile.writeText(updated)
        }
    }

    private fun findStringsWithAppName(projectDir: File): File? {
        return projectDir.walkTopDown()
            .onEnter { dir ->
                dir.absolutePath == projectDir.absolutePath ||
                    dir.name !in IGNORE_DIRS
            }
            .filter { it.isFile && it.name == "strings.xml" }
            .firstOrNull { file ->
                try {
                    file.readText().let {
                        it.contains("name=\"app_name\"") ||
                        it.contains("name='app_name'")
                    }
                } catch (_: Exception) { false }
            }
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
