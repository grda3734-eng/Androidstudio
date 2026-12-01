package com.codebloom.androidstudio.toolchain.d8

import com.codebloom.androidstudio.common.logger.FileLogger

/**
 * ProguardRuleSanitizer — ProGuard R8
 * ═══ ═══
 * AARproguard.txt R8
 * syntax error middle of file)
 * line-by-line
 * ═══ ═══
 * - #
 * - keep, dontwarn, ...)
 * - /pattern: *
 * →
 */
object ProguardRuleSanitizer {

    data class Result(
        val sanitized: String,
        val originalLines: Int,
        val keptLines: Int,
        val droppedLines: List<String>
    )

    private val KNOWN_DIRECTIVES = setOf(
        "-keep", "-keepclassmembers", "-keepclasseswithmembers",
        "-keepnames", "-keepclassmembernames", "-keepclasseswithmembernames",
        "-dontwarn", "-dontnote", "-dontoptimize", "-dontshrink", "-dontobfuscate",
        "-dontpreverify", "-dontusemixedcaseclassnames", "-dontskipnonpubliclibraryclasses",
        "-dontskipnonpubliclibraryclassmembers",
        "-ignorewarnings", "-printmapping", "-printseeds", "-printusage",
        "-whyareyoukeeping", "-verbose", "-dontcompress", "-keepattributes",
        "-keeppackagenames", "-adaptclassstrings", "-adaptresourcefilecontents",
        "-adaptresourcefilenames", "-renamesourcefileattribute",
        "-flattenpackagehierarchy", "-repackageclasses",
        "-overloadaggressively", "-useuniqueclassmembernames",
        "-allowaccessmodification", "-optimizations", "-optimizationpasses",
        "-assumenosideeffects", "-assumenoexternalsideeffects",
        "-assumenoescapingparameters", "-assumenoexternalreturnvalues",
        "-target", "-injars", "-outjars", "-libraryjars",
        "-if", "-include", "-basedirectory", "-keepdirectories",
        "-dontwarn", "-dontnote", "-applymapping", "-obfuscationdictionary",
        "-classobfuscationdictionary", "-packageobfuscationdictionary",
        "-microedition", "-dontusemixedcaseclassnames", "-dontskipnonpubliclibraryclasses",
        "-dontskipnonpubliclibraryclassmembers", "-dontpreverify",
        "-dontoptimize", "-dontshrink", "-dontobfuscate",
        "-keepparameternames", "-keeppackagenames",
        "-allowaccessmodification", "-optimizationpasses",
        "-dontusemixedcaseclassnames", "-useuniqueclassmembernames",
        "-overloadaggressively", "-repackageclasses",
        "-flattenpackagehierarchy", "-dontwarn", "-ignorewarnings",
        "-keepattributes", "-keepdirectories", "-dontpreverify",
        "-printseeds", "-printusage", "-printmapping"
    )

    fun sanitize(raw: String): Result {
        val lines = raw.lines()
        val kept = mutableListOf<String>()
        val dropped = mutableListOf<String>()
        var inBlock = 0

        for ((idx, rawLine) in lines.withIndex()) {
            val line = rawLine.trimEnd()
            val trimmed = line.trim()

            // →
            if (trimmed.isEmpty()) {
                kept.add(line)
                continue
            }

            if (trimmed.startsWith("#")) {
                kept.add(line)
                continue
            }

            if (trimmed.endsWith("{")) {
                inBlock++
                kept.add(line)
                continue
            }
            if (trimmed == "}") {
                if (inBlock > 0) inBlock--
                kept.add(line)
                continue
            }

            // member pattern
            if (inBlock > 0) {
                // '.' '<' Java
                if (looksLikeMemberPattern(trimmed)) {
                    kept.add(line)
                } else {
                    dropped.add("line ${idx + 1}: $trimmed")
                }
                continue
            }

            if (trimmed.startsWith("-")) {
                val directive = trimmed.split(Regex("\\s+"), limit = 2).first()
                if (directive in KNOWN_DIRECTIVES) {
                    kept.add(line)
                } else {
                    // typo
                    // AAR
                    // R8
                    FileLogger.log("Proguard: unknown directive: $directive")
                    kept.add(line)
                }
                continue
            }

            // = garbage
            // rule
            if (looksLikeRule(trimmed)) {
                kept.add(line)
            } else {
                dropped.add("line ${idx + 1}: $trimmed")
            }
        }

        while (inBlock > 0) {
            kept.add("}")
            inBlock--
            FileLogger.log("Proguard: added missing closing brace")
        }

        return Result(
            sanitized = kept.joinToString("\n"),
            originalLines = lines.size,
            keptLines = kept.size,
            droppedLines = dropped
        )
    }

    private fun looksLikeMemberPattern(s: String): Boolean {
        //   void onCreate(android.os.Bundle);
        //   public static final int VALUE;
        //   <init>(android.content.Context);
        //   java.lang.String name;
        return s.contains('(') || s.contains(';') || s.contains('@') ||
                s.contains("public") || s.contains("private") ||
                s.contains("protected") || s.contains("static") ||
                s.contains("<init>") || s.contains("<clinit>") ||
                s.contains("native") || s.contains("synchronized") ||
                s.contains("volatile") || s.contains("transient") ||
                s.contains("final") || s.contains("abstract") ||
                s.contains('*') || s.contains(".")
    }

    private fun looksLikeRule(s: String): Boolean {
        if (s.startsWith("-dontwarn")) return true
        if (s.startsWith("-keep")) return true
        if (s.startsWith("-printmapping")) return true
        return s.matches(Regex("^[\\w.*<>$]+(\\s+[\\w.*<>$]+)*$"))
    }

    /** Quick check that rules are valid. */
    fun validate(raw: String): String? {
        // null =
        val open = raw.count { it == '{' }
        val close = raw.count { it == '}' }
        if (open != close) {
            return "Mismatched braces: { × $open, } × $close"
        }
        return null
    }
}
