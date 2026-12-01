package com.codebloom.androidstudio.toolchain.d8

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.ZipFile

/**
 * DuplicateClassDetector - generic duplicate class detection.
 *
 * Runs before D8. If a .class appears in multiple jars, D8 crashes
 * with "Compilation failed to complete". This detector finds those
 * cases and excludes one of each pair, based on priority rules.
 *
 * Priority rules (higher wins):
 *   1. Non-stub jar beats stub jar
 *   2. Newer version beats older (extracted from filename)
 *   3. Shorter name beats longer
 *   4. Alphabetical (deterministic)
 */
class DuplicateClassDetector(
    private val onWarning: ((String) -> Unit)? = null
) {

    data class DuplicateClass(
        val className: String,
        val jars: List<File>
    )

    data class Report(
        val duplicates: List<DuplicateClass>,
        val excludedJars: Set<File>,
        val excludedClassesByJar: Map<File, Set<String>>,
        val totalClasses: Int,
        val totalJarsScanned: Int
    ) {
        fun summary(): String {
            if (duplicates.isEmpty()) {
                return "No duplicate classes (scanned $totalJarsScanned jars, $totalClasses classes)"
            }
            val totalExcluded = excludedClassesByJar.values.sumOf { it.size }
            return "Found " + duplicates.size + " duplicate classes, " +
                   "filtered " + totalExcluded + " class(es) from " +
                   excludedClassesByJar.size + " jar(s), " +
                   "dropped " + excludedJars.size + " entirely " +
                   "(scanned $totalJarsScanned jars, $totalClasses classes)"
        }
    }

    // =============================================================

    fun detect(jars: List<File>): Report {
        val classToJars = mutableMapOf<String, MutableList<File>>()
        var totalClasses = 0
        var scanned = 0

        for (jar in jars) {
            if (!jar.exists() || !jar.isFile) continue
            if (jar.extension != "jar") continue
            if (jar.length() == 0L) continue

            scanned++
            try {
                ZipFile(jar).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val name = entry.name
                        if (!name.endsWith(".class")) continue
                        if (name.startsWith("META-INF/")) continue

                        totalClasses++
                        classToJars.getOrPut(name) { mutableListOf() }.add(jar)
                    }
                }
            } catch (e: Exception) {
                FileLogger.log("DuplicateClassDetector: skip " + jar.name + ": " + e.message)
            }
        }

        val duplicates = classToJars
            .filter { (_, list) -> list.size > 1 }
            .map { (cls, list) -> DuplicateClass(cls, list.distinct()) }

        val (excludedJars, excludedClassesByJar) = resolve(duplicates)

        return Report(duplicates, excludedJars, excludedClassesByJar, totalClasses, scanned)
    }

    // =============================================================
    //  Auto-resolve: pick winner, exclude others
    // =============================================================

    /**
     * FIX-BUG5: per-class exclusion. For each duplicate class, pick ONE winner
     * jar (highest priority) and exclude ONLY that class from every other jar.
     * A jar is only dropped entirely if EVERY entry in it is a duplicate
     * (avoids empty jars in D8 inputs and preserves unique classes).
     */
    private fun resolve(duplicates: List<DuplicateClass>): Pair<Set<File>, Map<File, Set<String>>> {
        if (duplicates.isEmpty()) return emptySet<File>() to emptyMap()

        val excludedClassesByJar = mutableMapOf<File, MutableSet<String>>()

        for (dup in duplicates) {
            val jars = dup.jars.distinct()
            if (jars.size < 2) continue

            val winner = jars.maxWithOrNull { a, b -> comparePriority(a, b) } ?: continue

            for (jar in jars) {
                if (jar == winner) continue
                excludedClassesByJar.getOrPut(jar) { mutableSetOf() }.add(dup.className)
                onWarning?.invoke("Duplicate class ${dup.className}: excluding from ${jar.name}")
            }
        }

        val finalMap: Map<File, Set<String>> = excludedClassesByJar.mapValues { it.value.toSet() }

        val wholeJars = mutableSetOf<File>()
        finalMap.forEach { (jar, classes) ->
            val total = countNonDirEntries(jar)
            if (total > 0 && total == classes.size) wholeJars.add(jar)
        }
        return wholeJars to finalMap
    }

    private fun comparePriority(a: File, b: File): Int {
        // Positive => a has higher priority (wins)
        val aStub = isStub(a.name)
        val bStub = isStub(b.name)
        if (aStub && !bStub) return -1
        if (bStub && !aStub) return 1

        val aVer = extractVersion(a.name)
        val bVer = extractVersion(b.name)
        if (aVer != null && bVer != null && aVer != bVer) {
            return compareVersions(aVer, bVer)
        }
        if (a.name.length != b.name.length) {
            return b.name.length - a.name.length
        }
        return b.name.compareTo(a.name)
    }

    private fun countNonDirEntries(jar: File): Int = try {
        ZipFile(jar).use { zip ->
            zip.entries().asSequence().count { !it.isDirectory && !it.name.startsWith("META-INF/") }
        }
    } catch (_: Exception) { 0 }

    /**
     * Stub detection - artifacts that are known to be superseded.
     */
    private fun isStub(name: String): Boolean {
        val lower = name.lowercase()

        val stdlibJdk = Regex("""^kotlin-stdlib-jdk[78]-(\d+\.\d+\.\d+)""")
            .find(lower)?.groupValues?.get(1)
        if (stdlibJdk != null) {
            val parts = stdlibJdk.split('.').mapNotNull { it.toIntOrNull() }
            return parts.size >= 2 && (parts[0] > 1 || (parts[0] == 1 && parts[1] >= 8))
        }
        if (lower.startsWith("kotlin-stdlib-common")) return true
        if (Regex("""^[\w.-]+-stub\.jar$""").matches(lower)) return true
        if (lower.startsWith("listenablefuture")) return true

        return false
    }

    private fun extractVersion(fileName: String): String? {
        // e.g. kotlin-stdlib-1.8.22.jar -> 1.8.22
        val base = fileName.removeSuffix(".jar")
        val regex = Regex("""-(\d+(?:\.\d+)+(?:[-.][A-Za-z0-9_]+)*)$""")
        val m = regex.find(base) ?: return null
        return m.groupValues[1]
    }

    private fun compareVersions(a: String, b: String): Int {
        val ap = a.split('.', '-', '_').map { it.toIntOrNull() ?: 0 }
        val bp = b.split('.', '-', '_').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(ap.size, bp.size)) {
            val ai = ap.getOrNull(i) ?: 0
            val bi = bp.getOrNull(i) ?: 0
            if (ai != bi) return ai.compareTo(bi)
        }
        return 0
    }
}
