package com.codebloom.androidstudio.toolchain.mapping

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * MappingParser — mapping.txt R8
 * ─── mapping.txt ───
 *   com.example.MainActivity -> a.b.c:
 *       void onCreate(android.os.Bundle) -> a
 *       java.lang.String name -> b
 *   com.example.Foo -> x.y.z:
 *       com.example.Bar bar -> a
 * ─── ───
 * Stack trace release APK
 *      at a.b.c.a(SourceFile:42)
 * parser
 *      at com.example.MainActivity.onCreate(MainActivity.java:42)
 */
object MappingParser {

    data class ClassEntry(
        val originalName: String,
        val obfuscatedName: String,
        val methods: Map<String, String> = emptyMap(),  // obf -> original
        val fields: Map<String, String> = emptyMap()
    )

    data class ParsedMapping(
        val classesByOriginal: Map<String, ClassEntry>,
        val classesByObfuscated: Map<String, ClassEntry>,
        val totalClasses: Int,
        val totalMethods: Int
    ) {
        /**
         * stack line
         * `at a.b.c.a(SourceFile:42)` → `at com.example.Foo.bar(SourceFile:42)`
         */
        fun translateLine(line: String): String {
            // "at <obfclass>.<method>(<file>:<line>)"
            val regex = Regex("""^(\s*at\s+)([a-zA-Z_][\w.$]*?)\.([\w$<>]+)(\(.*)$""")
            val match = regex.find(line) ?: return line
            val (prefix, cls, method, suffix) = match.destructured

            val classEntry = classesByObfuscated[cls] ?: return line
            val originalMethod = classEntry.methods[method] ?: method
            return "$prefix${classEntry.originalName}.$originalMethod$suffix"
        }

        fun translateStacktrace(stacktrace: String): String {
            return stacktrace.lines().joinToString("\n") { translateLine(it) }
        }

        fun lookupClass(obfuscated: String): ClassEntry? = classesByObfuscated[obfuscated]
        fun lookupClassByOriginal(original: String): ClassEntry? = classesByOriginal[original]
    }

    /**
     * mapping.txt
     */
    fun parse(file: File): ParsedMapping? {
        if (!file.exists() || file.length() == 0L) return null
        return try {
            val classesByOrig = mutableMapOf<String, ClassEntry>()
            val classesByObf = mutableMapOf<String, ClassEntry>()
            var totalMethods = 0

            var currentOrig: String? = null
            var currentObf: String? = null
            val currentMethods = mutableMapOf<String, String>()
            val currentFields = mutableMapOf<String, String>()

            fun flush() {
                val orig = currentOrig ?: return
                val obf = currentObf ?: return
                val entry = ClassEntry(orig, obf, currentMethods.toMap(), currentFields.toMap())
                classesByOrig[orig] = entry
                classesByObf[obf] = entry
                totalMethods += currentMethods.size
                currentMethods.clear()
                currentFields.clear()
            }

            // class line: "com.a.b.C -> x.y.z:"
            val classRegex = Regex("""^(\S+)\s+->\s+(\S+):$""")
            // member line: " returnType methodName(args) -> obfName" " fieldType fieldName -> obfName"
            val memberRegex = Regex("""^\s+\S+\s+([\w$<>]+)(\(.*\))?\s+->\s+([\w$]+)$""")

            file.bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    if (raw.isBlank() || raw.startsWith("#")) return@forEach

                    val classMatch = classRegex.find(raw)
                    if (classMatch != null) {
                        flush()
                        currentOrig = classMatch.groupValues[1]
                        currentObf = classMatch.groupValues[2]
                        return@forEach
                    }

                    if (currentOrig == null) return@forEach

                    val memberMatch = memberRegex.find(raw) ?: return@forEach
                    val memberName = memberMatch.groupValues[1]
                    val isMethod = memberMatch.groupValues[2].isNotEmpty()
                    val obfName = memberMatch.groupValues[3]

                    if (isMethod) {
                        // overload = "methodName:obfName"
                        // stack trace obfName
                        currentMethods[obfName] = memberName
                    } else {
                        currentFields[obfName] = memberName
                    }
                }
            }
            flush()

            FileLogger.log("MappingParser: ${classesByOrig.size} classes, $totalMethods methods")

            ParsedMapping(
                classesByOriginal = classesByOrig,
                classesByObfuscated = classesByObf,
                totalClasses = classesByOrig.size,
                totalMethods = totalMethods
            )
        } catch (e: Exception) {
            FileLogger.logError("MappingParser failed", e)
            null
        }
    }
}
