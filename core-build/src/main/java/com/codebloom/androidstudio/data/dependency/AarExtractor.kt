package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.ZipFile

/**
 * AAR
 * AAR (zip)
 *   - AndroidManifest.xml
 * - classes.jar (
 *   - R.txt               (resource IDs)
 * - res/ (layouts, drawables, values)
 * - assets/ (assets)
 * - jni/ (native ABI)
 * - libs/ (JAR
 * - proguard.txt (ProGuard)
 * ═══ ═══
 * 1. aar cache
 * 2. extract()
 * 3. ExtractedAar
 */
object AarExtractor {

    data class ExtractedAar(
        val key: String,
        val originalFile: File,
        val extractDir: File,
        val manifest: File?,
        val classesJar: File?,
        val resDir: File?,
        val assetsDir: File?,
        val jniDir: File?,
        val libsDir: File?,
        val rTxt: File?,
        val nestedJars: List<File> = emptyList()
    ) {
        val hasResources: Boolean
            get() = resDir != null && resDir.exists() &&
                    resDir.listFiles()?.isNotEmpty() == true

        val hasClasses: Boolean
            get() = classesJar != null && classesJar.exists()
    }

    /**
     * @param aarFile aar
     * @param outputDir build/extracted-aars/<key>)
     * @param key
     */
    fun extract(aarFile: File, outputDir: File, key: String): ExtractedAar? {
        if (!aarFile.exists()) {
            FileLogger.log("AAR not found: ${aarFile.absolutePath}")
            return null
        }

        // [CACHE_V1] AAR extraction cache
        val cacheMarker = File(outputDir, ".extracted")
        val aarHash = try {
            com.codebloom.androidstudio.domain.build.cache.ContentHasher.sha256OfFile(aarFile)
        } catch (_: Exception) { null }
        val expectedMarker = if (aarHash != null) "sha256=$aarHash\nsize=${aarFile.length()}" else null

        if (cacheMarker.exists() && expectedMarker != null && outputDir.exists()) {
            try {
                if (cacheMarker.readText().trim() == expectedMarker.trim()) {
                    FileLogger.log("AarExtractor: CACHE HIT $key")
                    return buildResultFromCache(outputDir, key, aarFile)
                }
            } catch (_: Exception) { }
        }
        FileLogger.log("AarExtractor: CACHE MISS $key")

        return try {
            if (outputDir.exists()) outputDir.deleteRecursively()
            outputDir.mkdirs()

            // zip
            ZipFile(aarFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val target = File(outputDir, entry.name)

                    // path traversal
                    val canonicalOut = outputDir.canonicalPath
                    val canonicalTarget = target.canonicalPath
                    val isInside = canonicalTarget == canonicalOut ||
                        canonicalTarget.startsWith(canonicalOut + File.separator)
                    if (!isInside) {
                        FileLogger.log("Blocked suspicious AAR entry: ${entry.name}")
                        continue
                    }

                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { input ->
                            target.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                }
            }

            val manifest = File(outputDir, "AndroidManifest.xml").takeIf { it.exists() }
            val classesJar = File(outputDir, "classes.jar")
                .takeIf { it.exists() && it.length() > 0 }
            val resDir = File(outputDir, "res").takeIf { it.exists() }
            val assetsDir = File(outputDir, "assets").takeIf { it.exists() }
            val jniDir = File(outputDir, "jni").takeIf { it.exists() }
            val libsDir = File(outputDir, "libs").takeIf { it.exists() }
            val rTxt = File(outputDir, "R.txt").takeIf { it.exists() }

            // JAR
            val nestedJars = libsDir?.listFiles()
                ?.filter { it.extension == "jar" }
                ?: emptyList()

            ExtractedAar(
                key = key,
                originalFile = aarFile,
                extractDir = outputDir,
                manifest = manifest,
                classesJar = classesJar,
                resDir = resDir,
                assetsDir = assetsDir,
                jniDir = jniDir,
                libsDir = libsDir,
                rTxt = rTxt,
                nestedJars = nestedJars
            ).also {
                if (expectedMarker != null) {
                    try { cacheMarker.writeText(expectedMarker) } catch (_: Exception) { }
                }
            }
        } catch (e: Exception) {
            FileLogger.logError("AAR extraction failed: $key", e)
            null
        }
    }

    private fun buildResultFromCache(outputDir: File, key: String, aarFile: File): ExtractedAar {
        val manifest = File(outputDir, "AndroidManifest.xml").takeIf { it.exists() }
        val classesJar = File(outputDir, "classes.jar").takeIf { it.exists() && it.length() > 0 }
        val resDir = File(outputDir, "res").takeIf { it.exists() }
        val assetsDir = File(outputDir, "assets").takeIf { it.exists() }
        val jniDir = File(outputDir, "jni").takeIf { it.exists() }
        val libsDir = File(outputDir, "libs").takeIf { it.exists() }
        val rTxt = File(outputDir, "R.txt").takeIf { it.exists() }
        val nestedJars = libsDir?.listFiles()?.filter { it.extension == "jar" } ?: emptyList()
        return ExtractedAar(
            key = key, originalFile = aarFile, extractDir = outputDir,
            manifest = manifest, classesJar = classesJar, resDir = resDir,
            assetsDir = assetsDir, jniDir = jniDir, libsDir = libsDir,
            rTxt = rTxt, nestedJars = nestedJars
        )
    }

    /**
     * classes.jar
     */
    fun extractClassesOnly(aarFile: File, outputFile: File): File? {
        return try {
            ZipFile(aarFile).use { zip ->
                val entry = zip.getEntry("classes.jar") ?: return null
                outputFile.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    outputFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            outputFile.takeIf { it.exists() }
        } catch (e: Exception) {
            FileLogger.logError("Failed to extract classes.jar", e)
            null
        }
    }

    /**
     * R.txt map
     * int attr name 0x7f010001
     */
    fun parseRTxt(rTxt: File): Map<String, Int> {
        if (!rTxt.exists()) return emptyMap()
        val result = mutableMapOf<String, Int>()
        val regex = Regex("""^(int|int\[\])\s+(\S+)\s+(\S+)\s+(0x[0-9a-fA-F]+)$""")
        try {
            rTxt.readLines().forEach { line ->
                val t = line.trim()
                if (t.isEmpty() || t.startsWith("#")) return@forEach
                if (t.startsWith("int[]")) {
                    val arrRegex = Regex("""^int\[\]\s+(\S+)\s+(\S+)\s+\{(.*?)\}""")
                    arrRegex.find(t)?.let { am ->
                        val type = am.groupValues[1]
                        val name = am.groupValues[2]
                        val body = am.groupValues[3].trim()
                        val attrCount = if (body.isEmpty()) 0
                            else body.split(',').count { it.isNotBlank() }
                        result["$type/$name"] = attrCount
                    }
                    return@forEach
                }
                val m = regex.find(t) ?: return@forEach
                val type = m.groupValues[2]
                val name = m.groupValues[3]
                val value = m.groupValues[4].removePrefix("0x").toLongOrNull(16)?.toInt() ?: return@forEach
                result["$type/$name"] = value
            }
        } catch (e: Exception) { FileLogger.logError("parseRTxt failed", e) }
        return result
    }
}
