package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * StyleThemeMerger v2 — SAFE edition.
 * ═══ v2═══
 * <style> tag
 * parser
 * merged_styles.xml → aapt2 fail
 * 1. <style> parses
 * 2. parse
 * 3. parse → mergeValuesDir
 */
object StyleThemeMerger {

    data class StyleEntry(
        val name: String,
        var parent: String?,
        val items: MutableMap<String, String> = mutableMapOf(),
        var source: String = ""
    ) {
        fun toXml(): String {
            val sb = StringBuilder()
            sb.append("<style name=\"").append(escapeAttr(name)).append("\"")
            if (!parent.isNullOrBlank()) {
                sb.append(" parent=\"").append(escapeAttr(parent!!)).append("\"")
            }
            if (items.isEmpty()) {
                sb.append("/>")
            } else {
                sb.append(">")
                items.forEach { (n, v) ->
                    sb.append("<item name=\"").append(escapeAttr(n)).append("\">")
                    sb.append(v)
                    sb.append("</item>")
                }
                sb.append("</style>")
            }
            return sb.toString()
        }

        private fun escapeAttr(s: String): String =
            s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    }

    /**
     * Single regex to find each <style> tag (self-closing or with body).
     * Attributes captured in group[1], body in group[2].
     */
    private val STYLE_PATTERN = Regex(
        """<style\b([^>]*?)(?:/>|>(.*?)</style>)""",
        RegexOption.DOT_MATCHES_ALL
    )

    private val NAME_ATTR = Regex("""\bname\s*=\s*["']([^"']+)["']""")
    private val PARENT_ATTR = Regex("""\bparent\s*=\s*["']([^"']+)["']""")
    private val ITEM_PATTERN = Regex(
        """<item\b([^>]*)>(.*?)</item>""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val ITEM_NAME = Regex("""\bname\s*=\s*["']([^"']+)["']""")

    /**
     * Parse all <style> tags. Return (cleanedXml, parsedStyles).
     * ONLY successfully-parsed tags are removed from cleanedXml.
     * Failed parses stay untouched so ResourceQualifierMerger.mergeValuesDir
     * can still pick them up.
     */
    private fun extractAndRemoveStyles(xml: String): Pair<String, List<StyleEntry>> {
        val styles = mutableListOf<StyleEntry>()
        val sb = StringBuilder(xml.length)
        var lastEnd = 0
        var removedCount = 0
        var totalCount = 0

        STYLE_PATTERN.findAll(xml).forEach { m ->
            totalCount++
            val attrs = m.groupValues[1]
            val body = m.groupValues[2]

            val nameMatch = NAME_ATTR.find(attrs)
            if (nameMatch == null) {
                // Cannot determine name — leave the tag in place
                return@forEach
            }
            val name = nameMatch.groupValues[1]
            if (name.isBlank()) return@forEach

            val parent = PARENT_ATTR.find(attrs)?.groupValues?.get(1)

            val entry = StyleEntry(name = name, parent = parent)
            ITEM_PATTERN.findAll(body).forEach { im ->
                val iAttrs = im.groupValues[1]
                val iBody = im.groupValues[2]
                val iName = ITEM_NAME.find(iAttrs)?.groupValues?.get(1) ?: return@forEach
                if (iName.isNotBlank()) {
                    entry.items[iName] = iBody
                }
            }
            styles.add(entry)

            sb.append(xml, lastEnd, m.range.first)
            lastEnd = m.range.last + 1
            removedCount++
        }
        sb.append(xml, lastEnd, xml.length)

        if (totalCount > 0) {
            FileLogger.log(
                "StyleThemeMerger: parsed $removedCount/$totalCount styles, " +
                "left ${totalCount - removedCount} untouched"
            )
        }

        return sb.toString() to styles
    }

    fun mergeStylesInDir(dir: File): Int {
        if (!dir.exists() || !dir.isDirectory) return 0

        val files = dir.listFiles { f ->
            f.isFile && f.extension == "xml"
                    && f.name != "values_merged_v2.xml"
                    && f.name != "merged_styles.xml"
        }?.sortedBy { it.name } ?: return 0
        if (files.isEmpty()) return 0

        val merged = linkedMapOf<String, StyleEntry>()

        files.forEach { file ->
            try {
                val original = file.readText()
                val (cleaned, parsed) = extractAndRemoveStyles(original)
                parsed.forEach { entry ->
                    val existing = merged[entry.name]
                    if (existing == null) {
                        merged[entry.name] = entry
                    } else {
                        // Merge: first wins for parent, union for items
                        if (existing.parent.isNullOrBlank() && !entry.parent.isNullOrBlank()) {
                            existing.parent = entry.parent
                        } else if (!existing.parent.isNullOrBlank() &&
                                   !entry.parent.isNullOrBlank() &&
                                   existing.parent != entry.parent) {
                            FileLogger.log(
                                "StyleConflictWarning: '${entry.name}' parent " +
                                "'${entry.parent}' vs '${existing.parent}' (keeping first)"
                            )
                        }
                        entry.items.forEach { (n, v) ->
                            if (!existing.items.containsKey(n)) {
                                existing.items[n] = v
                            } else if (existing.items[n] != v) {
                                FileLogger.log(
                                    "StyleConflictWarning: item '$n' in '${entry.name}' differs (keeping first)"
                                )
                            }
                        }
                    }
                }
                if (cleaned != original) {
                    file.writeText(cleaned)
                }
            } catch (e: Exception) {
                FileLogger.log("StyleThemeMerger: parse fail ${file.name}: ${e.message}")
            }
        }

        if (merged.isEmpty()) return 0

        val outFile = File(dir, "merged_styles.xml")
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        sb.appendLine("<resources>")
        merged.values.forEach { sb.append("  ").append(it.toXml()).appendLine() }
        sb.appendLine("</resources>")

        return try {
            outFile.writeText(sb.toString())
            FileLogger.log("StyleThemeMerger: ${dir.name} → ${merged.size} styles written")
            merged.size
        } catch (e: Exception) {
            FileLogger.logError("StyleThemeMerger write failed for ${dir.name}", e)
            0
        }
    }

    fun mergeAll(mergedResDir: File): Int {
        if (!mergedResDir.exists() || !mergedResDir.isDirectory) return 0
        var total = 0
        var dirsProcessed = 0
        mergedResDir.listFiles()
            ?.filter { it.isDirectory && (it.name == "values" || it.name.startsWith("values-")) }
            ?.forEach { dir ->
                try {
                    val n = mergeStylesInDir(dir)
                    if (n > 0) {
                        total += n
                        dirsProcessed++
                    }
                } catch (e: Exception) {
                    FileLogger.log("StyleThemeMerger dir fail ${dir.name}: ${e.message}")
                }
            }
        FileLogger.log("StyleThemeMerger.mergeAll: $total styles in $dirsProcessed dirs")
        return total
    }
}
