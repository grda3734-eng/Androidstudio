package com.codebloom.androidstudio.toolchain.d8

import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.Diagnostic
import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.OutputMode
import com.android.tools.r8.R8
import com.android.tools.r8.R8Command
import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.ZipFile

class D8CompilerV2 {

    data class Result(
        val success: Boolean,
        val output: String,
        val dexFiles: List<File> = emptyList(),
        val mappingFile: File? = null,
        val warnings: List<String> = emptyList()
    )

    data class MethodCountInfo(
        val totalMethods: Int,
        val estimatedDexCount: Int,
        val isNearLimit: Boolean
    )

    private class CollectingHandler : DiagnosticsHandler {
        val messages = StringBuilder()
        override fun error(d: Diagnostic) {
            messages.append("[ERR] ").append(d.diagnosticMessage).append("\n")
        }
        override fun warning(d: Diagnostic) {
            messages.append("[WARN] ").append(d.diagnosticMessage).append("\n")
        }
        override fun info(d: Diagnostic) {
            messages.append("[INFO] ").append(d.diagnosticMessage).append("\n")
        }
    }

    /**
     * FIX-BUG5: filter duplicate classes per-JAR instead of dropping whole JARs.
     */
    private fun filterJars(
        source: List<File>,
        excludedClasses: Map<File, Set<String>>,
        dropJars: Set<File>,
        outputDir: File
    ): List<File> {
        if (excludedClasses.isEmpty() && dropJars.isEmpty()) return source
        val result = mutableListOf<File>()
        val filteredDir = File(outputDir, ".filtered-jars").apply { mkdirs() }
        for (jar in source) {
            if (jar in dropJars) continue
            val toRemove = excludedClasses[jar]
            if (toRemove.isNullOrEmpty()) {
                result.add(jar); continue
            }
            // FIX-BUG03: unique filename per source JAR. Multiple AARs all
            // contribute "classes.jar" — writing to "filtered-classes.jar"
            // would overwrite each other and silently drop classes from one
            // of the inputs. Hash the absolute path to make it unique.
            val unique = try {
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(jar.absolutePath.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                    .take(12)
            } catch (_: Exception) {
                jar.absolutePath.hashCode().toString()
            }
            val filtered = File(filteredDir, "filtered-$unique-${jar.name}")
            try {
                java.util.zip.ZipFile(jar).use { input ->
                    java.util.zip.ZipOutputStream(filtered.outputStream()).use { output ->
                        val entries = input.entries()
                        while (entries.hasMoreElements()) {
                            val entry = entries.nextElement()
                            if (entry.name in toRemove) continue
                            output.putNextEntry(java.util.zip.ZipEntry(entry.name).apply {
                                time = entry.time
                            })
                            if (!entry.isDirectory) {
                                input.getInputStream(entry).use { it.copyTo(output) }
                            }
                            output.closeEntry()
                        }
                    }
                }
                result.add(filtered)
            } catch (e: Exception) {
                FileLogger.logError("filterJars failed for $jar", e)
                result.add(jar)
            }
        }
        return result
    }

    companion object {
        internal val BASELINE_RULES = """
            # ═══ Core Attributes ═══
            -keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable,MethodParameters
            
            # ═══ Android Core ═══
            -keep public class * extends android.app.Activity
            -keep public class * extends android.app.Application
            -keep public class * extends android.app.Service
            -keep public class * extends android.content.BroadcastReceiver
            -keep public class * extends android.content.ContentProvider
            -keepclasseswithmembers class * { public <init>(android.content.Context, android.util.AttributeSet); }
            -keepclassmembers class * implements android.os.Parcelable { public static final android.os.Parcelable${'$'}Creator CREATOR; }
            -keepclassmembers enum * { public static **[] values(); public static ** valueOf(java.lang.String); }
            -keepclasseswithmembernames class * { native <methods>; }
            
            # ═══ Kotlin ═══
            -keep class kotlin.Metadata { *; }
            -dontwarn kotlin.**
        """.trimIndent()
    }

    fun compile(
        classFiles: List<File>,
        libraryJars: List<File>,
        libraryClassesJars: List<File>,
        outputDir: File,
        androidJar: File,
        minApi: Int = 24,
        proguardRules: File? = null,
        extraRules: List<File> = emptyList(),
        releaseMode: Boolean = false,
        mappingOutput: File? = null,
        mainDexList: File? = null,
        desugarConfig: DesugarConfig.Files? = null,
        classpathJars: List<File> = emptyList()
    ): Result {
        outputDir.mkdirs()
        try {
            outputDir.listFiles()?.filter {
                it.isFile && it.name.matches(Regex("classes\\d*\\.dex"))
            }?.forEach { it.delete() }
        } catch (_: Exception) { }

        if (releaseMode) {
            return compileRelease(
                classFiles, libraryJars, libraryClassesJars,
                outputDir, androidJar, minApi, proguardRules,
                mappingOutput, mainDexList, desugarConfig,
                classpathJars, extraRules
            )
        }
        return compileDebug(
            classFiles, libraryJars, libraryClassesJars,
            outputDir, androidJar, minApi, mainDexList, desugarConfig,
            classpathJars, extraRules
        )
    }

    // ═══════════════════════════════════════════════════════════
    //  DEBUG: D8 only, no shrinking
    // ═══════════════════════════════════════════════════════════

    private fun compileDebug(
        classFiles: List<File>,
        libraryJars: List<File>,
        libraryClassesJars: List<File>,
        outputDir: File,
        androidJar: File,
        minApi: Int,
        mainDexList: File?,
        desugarConfig: DesugarConfig.Files?,
        classpathJars: List<File> = emptyList(),
        extraRules: List<File> = emptyList()
    ): Result {
        return try {
            val warnings = mutableListOf<String>()
            val allJars = (libraryJars + libraryClassesJars)
                .filter { it.exists() && it.extension == "jar" && it.length() > 0 }

            val detector = DuplicateClassDetector { msg -> FileLogger.log("D8-WARN: $msg") }
            val report = detector.detect(allJars)
            FileLogger.log("D8: " + report.summary())

            val effectiveLibraryJars = filterJars(
                libraryJars, report.excludedClassesByJar, report.excludedJars, outputDir
            )
            val effectiveAarJars = filterJars(
                libraryClassesJars, report.excludedClassesByJar, report.excludedJars, outputDir
            )

            val handler = CollectingHandler()
            val builder = D8Command.builder(handler)
                .setMinApiLevel(minApi.coerceAtLeast(21))
                .setOutput(outputDir.toPath(), OutputMode.DexIndexed)
                .setDisableDesugaring(false)
                .setIntermediate(false)  // FIX-52-D8-NO-INTERMEDIATE

            for (f in classFiles) {
                if (f.exists() && f.extension == "class") builder.addProgramFiles(f.toPath())
            }
            for (jar in effectiveLibraryJars) builder.addProgramFiles(jar.toPath())
            for (jar in effectiveAarJars) builder.addProgramFiles(jar.toPath())
            // FIX_01: classpathJars ONLY for symbol resolution — NOT for dexing
            for (jar in classpathJars) {
                if (jar.exists() && jar.length() > 0) {
                    builder.addLibraryFiles(jar.toPath())
                }
            }
            if (androidJar.exists()) builder.addLibraryFiles(androidJar.toPath())

            // ═══ Desugar (config ═══
            if (desugarConfig != null && desugarConfig.isValid) {
                try {
                    builder.addLibraryFiles(desugarConfig.runtimeJar.toPath())
                    FileLogger.log("D8: added desugar runtime jar")
                } catch (e: Exception) {
                    FileLogger.logError("D8: add desugar jar failed", e)
                }
                tryApplyDesugaringToD8(builder, desugarConfig)
            }

            if (mainDexList != null && mainDexList.exists()) {
                try { builder.addMainDexListFiles(mainDexList.toPath()) } catch (_: Exception) { }
            }

            FileLogger.log("D8: DEBUG mode")
            D8.run(builder.build())

            val dexFiles = outputDir.listFiles()
                ?.filter { it.isFile && it.name.matches(Regex("classes\\d*\\.dex")) }
                ?.sortedBy { it.name } ?: emptyList()

            if (dexFiles.isEmpty()) {
                Result(false, "D8 completed but no dex produced", warnings = warnings)
            } else {
                Result(true, handler.messages.toString(), dexFiles, null, warnings)
            }
        } catch (e: Throwable) {
            Result(
                false,
                "D8 exception: " + (e.message ?: "unknown") +
                "\n" + (e.stackTraceToString().take(1500))
            )
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  RELEASE: R8 with shrinking
    // ═══════════════════════════════════════════════════════════

    private fun compileRelease(
        classFiles: List<File>,
        libraryJars: List<File>,
        libraryClassesJars: List<File>,
        outputDir: File,
        androidJar: File,
        minApi: Int,
        proguardRules: File?,
        mappingOutput: File?,
        mainDexList: File?,
        desugarConfig: DesugarConfig.Files?,
        classpathJars: List<File> = emptyList(),
        extraRules: List<File> = emptyList()
    ): Result {
        val allJars = (libraryJars + libraryClassesJars)
            .filter { it.exists() && it.extension == "jar" && it.length() > 0 }

        val detector = DuplicateClassDetector { msg -> FileLogger.log("R8-WARN: $msg") }
        val report = detector.detect(allJars)
        FileLogger.log("R8: " + report.summary())

        val effectiveLibraryJars = filterJars(
            libraryJars, report.excludedClassesByJar, report.excludedJars, outputDir
        )
        val effectiveAarJars = filterJars(
            libraryClassesJars, report.excludedClassesByJar, report.excludedJars, outputDir
        )

        val attempt1 = runR8(
            classFiles, effectiveLibraryJars, effectiveAarJars,
            outputDir, androidJar, minApi, proguardRules,
            mappingOutput, mainDexList, desugarConfig,
            useRules = true,
            attemptLabel = "with rules",
            classpathJars = classpathJars,
            extraRules = extraRules
        )
        if (attempt1.success) return attempt1

        val isSyntaxError = attempt1.output.contains("Compilation failed to complete", true) ||
                            attempt1.output.contains("effective-rules.pro", true) ||
                            attempt1.output.contains("syntax", true)
        if (!isSyntaxError) return attempt1

        FileLogger.log("R8: retrying without user/AAR rules (baseline only)")
        val attempt2 = runR8(
            classFiles, effectiveLibraryJars, effectiveAarJars,
            outputDir, androidJar, minApi, null,
            mappingOutput, mainDexList, desugarConfig,
            useRules = false,
            attemptLabel = "baseline only",
            classpathJars = classpathJars,
            extraRules = extraRules
        )
        if (attempt2.success) {
            return attempt2.copy(
                output = attempt2.output +
                    "\n[WARN] R8 succeeded WITHOUT user/AAR rules.\n" +
                    "[WARN] Original error was: " + attempt1.output.take(300)
            )
        }
        return Result(
            false,
            "R8 failed both attempts:\n\n" +
            "─── Attempt 1 ───\n" + attempt1.output.take(1000) + "\n\n" +
            "─── Attempt 2 ───\n" + attempt2.output.take(1000)
        )
    }

    private fun runR8(
        classFiles: List<File>,
        effectiveLibraryJars: List<File>,
        effectiveAarJars: List<File>,
        outputDir: File,
        androidJar: File,
        minApi: Int,
        proguardRules: File?,
        mappingOutput: File?,
        mainDexList: File?,
        desugarConfig: DesugarConfig.Files?,
        useRules: Boolean,
        attemptLabel: String,
        classpathJars: List<File> = emptyList(),
        extraRules: List<File> = emptyList()
    ): Result {
        return try {
            val warnings = mutableListOf<String>()
            val handler = CollectingHandler()
            val builder = R8Command.builder(handler)
                .setMinApiLevel(minApi.coerceAtLeast(21))
                .setOutput(outputDir.toPath(), OutputMode.DexIndexed)
                .setDisableDesugaring(false)

            for (f in classFiles) {
                if (f.exists() && f.extension == "class") builder.addProgramFiles(f.toPath())
            }
            for (jar in effectiveLibraryJars) builder.addProgramFiles(jar.toPath())
            for (jar in effectiveAarJars) builder.addProgramFiles(jar.toPath())
            // FIX_01: classpathJars only for symbol resolution
            for (jar in classpathJars) {
                if (jar.exists() && jar.length() > 0) {
                    builder.addLibraryFiles(jar.toPath())
                }
            }
            if (androidJar.exists()) builder.addLibraryFiles(androidJar.toPath())

            // ═══ Desugar ═══
            if (desugarConfig != null && desugarConfig.isValid) {
                try {
                    builder.addLibraryFiles(desugarConfig.runtimeJar.toPath())
                    FileLogger.log("R8: added desugar runtime jar")
                } catch (e: Exception) {
                    FileLogger.logError("R8: add desugar jar failed", e)
                }
                tryApplyDesugaringToR8(builder, desugarConfig)
            }

            if (mainDexList != null && mainDexList.exists()) {
                try { builder.addMainDexListFiles(mainDexList.toPath()) } catch (_: Exception) { }
            }

            // Rules file
            val effectiveRules = File(outputDir, "effective-rules.pro")
            val rb = StringBuilder()
            rb.appendLine(BASELINE_RULES)
            rb.appendLine()

            if (useRules && proguardRules != null && proguardRules.exists()) {
                rb.appendLine("# Merged user + AAR rules")
                val rawRules = proguardRules.readText()
                val sanitized = ProguardRuleSanitizer.sanitize(rawRules)
                if (sanitized.droppedLines.isNotEmpty()) {
                    FileLogger.log("Proguard sanitize: dropped ${sanitized.droppedLines.size} line(s)")
                }
                val validation = ProguardRuleSanitizer.validate(sanitized.sanitized)
                if (validation != null) {
                    FileLogger.log("Proguard validation: $validation")
                }
                rb.appendLine(sanitized.sanitized)
                rb.appendLine()
            }

            for (ruleFile in extraRules) {
                if (ruleFile.exists() && ruleFile.length() > 0) {
                    rb.appendLine("# Source: ${ruleFile.name}")
                    rb.appendLine(ruleFile.readText())
                    rb.appendLine()
                }
            }

            if (mappingOutput != null) {
                mappingOutput.parentFile?.mkdirs()
                rb.appendLine("-printmapping ${mappingOutput.absolutePath}")
            }

            val rulesContent = rb.toString()
            effectiveRules.writeText(rulesContent)

            FileLogger.log("R8[$attemptLabel]: rules file ${effectiveRules.length()} bytes")

            // R8 SANITY: verify critical rules are present
            run {
                val rulesText = effectiveRules.readText()
                val hasCritical = rulesText.contains("-keep class androidx.startup.**") &&
                                  rulesText.contains("-keep class androidx.emoji2.**")
                if (!hasCritical) {
                    FileLogger.log("R8 SANITY: critical androidx rules MISSING from rules file!")
                } else {
                    FileLogger.log("R8 SANITY: critical androidx rules present")
                }
            }

            builder.addProguardConfigurationFiles(effectiveRules.toPath())

            FileLogger.log("R8[$attemptLabel]: running...")
            R8.run(builder.build())

            val dexFiles = outputDir.listFiles()
                ?.filter { it.isFile && it.name.matches(Regex("classes\\d*\\.dex")) }
                ?.sortedBy { it.name } ?: emptyList()

            if (dexFiles.isEmpty()) {
                Result(false, "R8 completed but no dex ($attemptLabel)", warnings = warnings)
            } else {
                Result(true, handler.messages.toString(), dexFiles,
                    mappingOutput?.takeIf { it.exists() }, warnings)
            }
        } catch (e: Throwable) {
            Result(
                false,
                "R8 exception ($attemptLabel): " + (e.message ?: "unknown") +
                "\n" + (e.stackTraceToString().take(2000))
            )
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Desugar helpers — via reflection (survives R8 API changes)
    // ═══════════════════════════════════════════════════════════

    private fun tryApplyDesugaringToD8(
        builder: D8Command.Builder,
        config: DesugarConfig.Files
    ): Boolean {
        if (!config.isValid) return false
        return try {
            val cfgClass = Class.forName("com.android.tools.r8.DesugaredLibraryConfiguration")
            val cfg = loadDesugarConfig(cfgClass, config.specJson) ?: return false
            val setMethod = builder.javaClass.getMethod(
                "setDesugaredLibraryConfiguration",
                cfgClass
            )
            setMethod.invoke(builder, cfg)
            FileLogger.log("D8: desugar config applied")
            true
        } catch (e: NoSuchMethodException) {
            FileLogger.log("D8: setDesugaredLibraryConfiguration not available")
            false
        } catch (e: ClassNotFoundException) {
            FileLogger.log("D8: DesugaredLibraryConfiguration class not found")
            false
        } catch (e: Throwable) {
            FileLogger.logError("D8: desugar config failed", e)
            false
        }
    }

    private fun tryApplyDesugaringToR8(
        builder: R8Command.Builder,
        config: DesugarConfig.Files
    ): Boolean {
        if (!config.isValid) return false
        return try {
            val cfgClass = Class.forName("com.android.tools.r8.DesugaredLibraryConfiguration")
            val cfg = loadDesugarConfig(cfgClass, config.specJson) ?: return false
            val setMethod = builder.javaClass.getMethod(
                "setDesugaredLibraryConfiguration",
                cfgClass
            )
            setMethod.invoke(builder, cfg)
            FileLogger.log("R8: desugar config applied")
            true
        } catch (e: NoSuchMethodException) {
            FileLogger.log("R8: setDesugaredLibraryConfiguration not available")
            false
        } catch (e: ClassNotFoundException) {
            FileLogger.log("R8: DesugaredLibraryConfiguration class not found")
            false
        } catch (e: Throwable) {
            FileLogger.logError("R8: desugar config failed", e)
            false
        }
    }

    private fun loadDesugarConfig(cfgClass: Class<*>, specJson: File): Any? {
        try {
            val m = cfgClass.getMethod("load", java.io.File::class.java)
            return m.invoke(null, specJson)
        } catch (_: Exception) { }
        try {
            val m = cfgClass.getMethod("load", java.nio.file.Path::class.java)
            return m.invoke(null, specJson.toPath())
        } catch (_: Exception) { }
        try {
            val m = cfgClass.getMethod("fromJson", java.nio.file.Path::class.java)
            return m.invoke(null, specJson.toPath())
        } catch (_: Exception) { }
        try {
            val m = cfgClass.getMethod("fromJsonFile", java.nio.file.Path::class.java)
            return m.invoke(null, specJson.toPath())
        } catch (_: Exception) { }
        FileLogger.log("D8/R8: cannot load DesugaredLibraryConfiguration")
        return null
    }

    private fun estimateMethodCount(
        jars: List<File>,
        classFiles: List<File>
    ): MethodCountInfo {
        var totalClasses = classFiles.size
        for (jar in jars) {
            if (!jar.exists() || !jar.isFile) continue
            try {
                ZipFile(jar).use { zip ->
                    val e = zip.entries()
                    while (e.hasMoreElements()) {
                        val n = e.nextElement().name
                        if (n.endsWith(".class") && !n.startsWith("META-INF/")) totalClasses++
                    }
                }
            } catch (_: Exception) { }
        }
        val m = totalClasses * 15
        return MethodCountInfo(m, (m / 60000) + 1, m > 55000)
    }
}
