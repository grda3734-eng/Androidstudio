package com.codebloom.androidstudio.ui.screen.editor.problems

import com.codebloom.androidstudio.ui.screen.editor.ProblemItem
import java.security.MessageDigest

/**
 * ErrorFingerprint — ProblemItem
 * -
 * - UI
 * - auto-dismiss
 */
object ErrorFingerprint {

    /**
     * fingerprint 8
     */
    fun of(p: ProblemItem): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(normalizeMessage(p.message).toByteArray())
        md.update(p.severity.name.toByteArray())
        md.update(p.file.substringAfterLast('.').toByteArray())
        val digest = md.digest()
        return digest.joinToString("") { "%02x".format(it) }.take(12)
    }

    /**
     * fingerprint 24
     */
    fun ofFull(p: ProblemItem): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(p.file.toByteArray())
        md.update(p.line.toString().toByteArray())
        md.update(p.column.toString().toByteArray())
        md.update(normalizeMessage(p.message).toByteArray())
        md.update(p.severity.name.toByteArray())
        val digest = md.digest()
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /**
     * URL—
     */
    private fun normalizeMessage(msg: String): String {
        var s = msg
        s = s.replace(Regex("""\b\d+\b"""), "#")
        s = s.replace(Regex("""/[\w\-./]+"""), "/PATH")
        // hex
        s = s.replace(Regex("""\b[a-fA-F0-9]{8,}\b"""), "HASH")
        // whitespace
        s = s.replace(Regex("""\s+"""), " ").trim()
        // lowercase
        return s.lowercase()
    }

    /**
     * fingerprint
     */
    fun groupBy(problems: List<ProblemItem>): Map<String, List<ProblemItem>> =
        problems.groupBy { of(it) }

    /**
     * fingerprint
     */
    fun dedup(problems: List<ProblemItem>): List<ProblemItem> {
        val seen = mutableSetOf<String>()
        return problems.filter { p ->
            seen.add(of(p))
        }
    }

    /**
     */
    fun count(problems: List<ProblemItem>): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        for (p in problems) {
            val k = of(p)
            counts[k] = (counts[k] ?: 0) + 1
        }
        return counts
    }
}
