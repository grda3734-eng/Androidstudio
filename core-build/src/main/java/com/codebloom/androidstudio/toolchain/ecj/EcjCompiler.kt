package com.codebloom.androidstudio.toolchain.ecj

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.model.JavaVersion
import org.eclipse.jdt.internal.compiler.batch.Main
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * ECJ Compiler v6.1 — Java 8 Java 11
 * ═══ v6.1 ═══
 * 1. bootclasspath Java 9+ (ECJ
 * 2. proceedOnError Java 9+ (class-level)
 * 3. StringConcatFactory stub first run
 * 4. system XDstringConcat=inline (
 * 5. logging
 * ═══ proceedOnError═══
 * ECJ 3.35 Java 9+ invokedynamic
 * StringConcatFactory android.jar SDK < 31
 * -proceedOnError ECJ class
 * D8 bytecode Android runtime concat
 * ═══ StringConcatFactory stub═══
 * log stub
 * StringConcatFactory classpath
 * stub proceedOnError
 */
class EcjCompiler {

    data class Result(
        val success: Boolean,
        val output: String,
        val javaVersion: JavaVersion = JavaVersion.DEFAULT
    )

    fun compile(
        context: Context,
        sources: List<File>,
        androidJar: File,
        libraryJars: List<File> = emptyList(),
        libraryClassesJars: List<File> = emptyList(),
        outputDir: File,
        javaVersion: JavaVersion = JavaVersion.DEFAULT
    ): Result {
        if (sources.isEmpty()) {
            return Result(true, "No Java files found", javaVersion)
        }

        outputDir.mkdirs()

        // ═══ Extract stubs ═══
        val lambdaStubs = extractLambdaStubs(context)
        val java11Stubs = if (javaVersion.isAtLeast11) extractJava11Stubs(context) else null
        // ═══════════ FIX_73_DESUGAR_ECJ ═══════════
        // desugar_jdk_libs_nio.jar Java 11 APIs
        // (Files.readString, Path.of, ...) android.jar
        // jar ECJ classpath
        val desugarJar = if (javaVersion.isAtLeast11) extractDesugarJar(context) else null
        // ═══════════ END FIX_73_HEADER ═══════════

        val stringConcatStub = if (javaVersion.isAtLeast11) {
            getStringConcatStub(context, androidJar)
        } else null

        // ═══ Build classpath ═══
        val bootEntries = mutableListOf<File>()
        bootEntries.add(androidJar)
        lambdaStubs?.takeIf { it.exists() && it.length() > 0 }?.let { bootEntries.add(it) }
        java11Stubs?.takeIf { it.exists() && it.length() > 0 }?.let { bootEntries.add(it) }

        val cpEntries = mutableListOf<File>()
        // desugar — Java 11
        desugarJar?.takeIf { it.exists() && it.length() > 1000 }?.let { cpEntries.add(it) }
        stringConcatStub?.takeIf { it.exists() && it.length() > 0 }?.let { cpEntries.add(it) }
        libraryJars.forEach { if (it.exists()) cpEntries.add(it) }
        libraryClassesJars.forEach { if (it.exists()) cpEntries.add(it) }

        // ═══ Build args ═══
        val args = mutableListOf<String>()
        args.add("-source"); args.add(javaVersion.sourceLevel)
        args.add("-target"); args.add(javaVersion.targetLevel)
        args.add("-encoding"); args.add("UTF-8")
        args.add("-d"); args.add(outputDir.absolutePath)
        args.add("-proc:none")
        args.add("-nowarn")
        args.add("-noExit")

        val isLegacyJava = javaVersion.sourceLevel.startsWith("1.")

        if (isLegacyJava) {
            // ═══ Java 8: bootclasspath + cp ═══
            val bootPath = bootEntries.joinToString(File.pathSeparator) { it.absolutePath }
            val cpPath = cpEntries.joinToString(File.pathSeparator) { it.absolutePath }
            if (bootPath.isNotBlank()) { args.add("-bootclasspath"); args.add(bootPath) }
            if (cpPath.isNotBlank()) { args.add("-cp"); args.add(cpPath) }
        } else {
            // ═══ Java 9+: cp ═══
            val allEntries = (listOfNotNull(desugarJar) + bootEntries + cpEntries).distinctBy { it.absolutePath }
            val cpPath = allEntries.joinToString(File.pathSeparator) { it.absolutePath }
            if (cpPath.isNotBlank()) { args.add("-cp"); args.add(cpPath) }
            // ═══ class-level (StringConcatFactory) ═══
            args.add("-proceedOnError")
        }

        args.addAll(sources.map { it.absolutePath })

        // ═══ Execute ═══
        val sw = StringWriter()
        val pw = PrintWriter(sw)

        FileLogger.log(
            "ECJ v6.1: ${sources.size} sources, " +
            "level=${javaVersion.sourceLevel}→${javaVersion.targetLevel}, " +
            "mode=${if (isLegacyJava) "boot+cp" else "cp-only+proceed"}, " +
            "boot=${bootEntries.size}, cp=${cpEntries.size}, " +
            "concatStub=${stringConcatStub?.length() ?: 0}B"
        )

        // ═══════════ FIX_54_CLASS_CHECK ═══════════
        val ecjReturn = try {
            Main.compile(args.toTypedArray(), pw, pw, null)
        } catch (e: Throwable) {
            pw.println("ECJ exception: " + e.message)
            false
        } finally {
            pw.flush()
        }

        val ecjOutput = sw.toString()

        // class files — proceedOnError ECJ false
        val classFilesProduced = try {
            outputDir.walkTopDown()
                .filter { it.isFile && it.extension == "class" }
                .count()
        } catch (_: Exception) { 0 }

        // ═══ Count real errors from ECJ output ═══
        // ECJ prints errors like:
        //   "1. ERROR in /path/File.java (at line N)"
        // and a summary line:
        //   "1 problem (1 error)"
        // With -proceedOnError, ECJ can emit .class files even when the
        // source has real errors. Those .class files are malformed and
        // cause VerifyError / NoSuchMethodError at runtime.
        // Policy: ANY real error in the source MUST fail the build.
        val numberedErrorCount = Regex("(?m)^\\s*\\d+\\.\\s+ERROR\\b")
            .findAll(ecjOutput).count()
        val summaryErrorCount = Regex("\\(\\s*(\\d+)\\s+error")
            .find(ecjOutput)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val realErrorCount = maxOf(numberedErrorCount, summaryErrorCount)
        val hasRealErrors = realErrorCount > 0
        if (hasRealErrors) {
            FileLogger.log("ECJ: $realErrorCount real error(s) detected — failing build")
        }

        val effectiveSuccess = when {
            hasRealErrors -> false
            ecjReturn -> true
            !ecjReturn && javaVersion.isAtLeast11 && classFilesProduced > 0 -> {
                FileLogger.log("ECJ: $classFilesProduced class file(s), warnings only — proceeding")
                true
            }
            else -> false
        }

        FileLogger.log("ECJ result: return=" + ecjReturn + ", classFiles=" + classFilesProduced + ", effective=" + effectiveSuccess)

        return Result(effectiveSuccess, ecjOutput, javaVersion)
        // ═══════════ END FIX_54 ═══════════
    }

    // ═══════════════════════════════════════════════════════════
    //  StringConcatFactory stub generation
    // ═══════════════════════════════════════════════════════════

    private fun getStringConcatStub(context: Context, androidJar: File): File? {
        val target = File(context.filesDir, "toolchain/string-concat-stub.jar")
        if (target.exists() && target.length() > 100) return target

        // ─── Try assets first ───
        try {
            target.parentFile?.mkdirs()
            context.assets.open("toolchain/string-concat-stub.jar").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            if (target.length() > 100) {
                FileLogger.log("StringConcatStub from assets: ${target.length()}B")
                return target
            }
        } catch (_: Exception) { /* not in assets */ }

        // ─── Generate from source ───
        return generateStringConcatStub(context, androidJar, target)
    }

    private fun generateStringConcatStub(
        context: Context,
        androidJar: File,
        target: File
    ): File? {
        return try {
            val tempDir = File(context.cacheDir, "concat-stub-gen").apply {
                deleteRecursively()
                mkdirs()
            }
            val srcDir = File(tempDir, "src").apply { mkdirs() }
            val outDir = File(tempDir, "out").apply { mkdirs() }

            val srcFile = File(srcDir, "java/lang/invoke/StringConcatFactory.java")
            srcFile.parentFile?.mkdirs()
            srcFile.writeText(STUB_SOURCE)

            val stubArgs = arrayOf(
                "-source", "8",
                "-target", "8",
                "-proc:none",
                "-nowarn",
                "-noExit",
                "-d", outDir.absolutePath,
                "-bootclasspath", androidJar.absolutePath,
                srcFile.absolutePath
            )

            val sw = StringWriter()
            val pw = PrintWriter(sw)

            val ok = try {
                Main.compile(stubArgs, pw, pw, null)
            } catch (e: Throwable) {
                pw.println("gen exception: ${e.message}")
                false
            }
            pw.flush()

            if (!ok) {
                FileLogger.log("Stub generation failed: ${sw.toString().take(500)}")
                return null
            }

            val classFile = File(outDir, "java/lang/invoke/StringConcatFactory.class")
            if (!classFile.exists()) {
                FileLogger.log("Stub class not produced")
                return null
            }

            target.parentFile?.mkdirs()
            ZipOutputStream(target.outputStream()).use { zos ->
                val entry = ZipEntry("java/lang/invoke/StringConcatFactory.class")
                zos.putNextEntry(entry)
                classFile.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }

            FileLogger.log("StringConcatStub generated: ${target.length()}B")
            target
        } catch (e: Exception) {
            FileLogger.logError("generateStringConcatStub failed", e)
            null
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Existing stub extraction
    // ═══════════════════════════════════════════════════════════

    /**
     * desugar_jdk_libs_nio.jar assets filesDir
     * jar Java 11 APIs android.jar
     *   - java.nio.file.Files.readString / writeString (Java 11)
     *   - java.nio.file.Path.of (Java 11)
     *   - java.util.List.copyOf / Set.copyOf / Map.copyOf (Java 10)
     * - APIJava 9-11
     * compile-time stub
     * runtime jar D8
     */
    private fun extractDesugarJar(context: Context): File? {
        // FIX-BUG15: use a version marker (app versionCode) so that after
        // an app update with a newer desugar jar we don't reuse the stale one.
        return try {
            val target = File(context.filesDir, "desugar/desugar_jdk_libs_nio.jar")
            val versionFile = File(context.filesDir, "desugar/desugar_jdk_libs_nio.jar.version")

            val currentVersion = try {
                val pm = context.packageManager
                val pi = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(
                        context.packageName,
                        android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, 0)
                }
                "${pi.longVersionCode}"
            } catch (_: Exception) { "?" }

            val cachedVersion = try {
                if (versionFile.exists()) versionFile.readText().trim() else null
            } catch (_: Exception) { null }

            if (target.exists() && target.length() > 100_000 && cachedVersion == currentVersion) {
                FileLogger.log("Desugar jar cached: ${target.length()}B (v$currentVersion)")
                return target
            }

            target.parentFile?.mkdirs()
            if (target.exists()) target.delete()

            context.assets.open("desugar/desugar_jdk_libs_nio.jar").use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                }
            }

            if (target.length() < 100_000) {
                FileLogger.log("Desugar jar too small: ${target.length()}B — invalid")
                return null
            }

            try { versionFile.writeText(currentVersion) } catch (_: Exception) { }
            FileLogger.log("Desugar jar extracted: ${target.length()}B (v$currentVersion)")
            target
        } catch (e: Exception) {
            FileLogger.log("Desugar jar not available: ${e.message}")
            null
        }
    }
    private fun extractLambdaStubs(context: Context): File? {
        return try {
            val target = File(context.filesDir, "toolchain/core-lambda-stubs.jar")
            if (target.exists() && target.length() > 5000) return target
            target.parentFile?.mkdirs()
            context.assets.open("toolchain/core-lambda-stubs.jar").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            FileLogger.log("Lambda stubs extracted: ${target.length()}B")
            target
        } catch (e: Exception) {
            FileLogger.logError("Failed to extract core-lambda-stubs.jar", e)
            null
        }
    }

    private fun extractJava11Stubs(context: Context): File? {
        return try {
            val target = File(context.filesDir, "toolchain/java11-stubs.jar")
            if (target.exists() && target.length() > 1000) return target
            val hasAsset = try {
                context.assets.list("toolchain")?.any { it == "java11-stubs.jar" } == true
            } catch (_: Exception) { false }
            if (!hasAsset) return null
            target.parentFile?.mkdirs()
            context.assets.open("toolchain/java11-stubs.jar").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            target
        } catch (e: Exception) { null }
    }

    companion object {
        /**
         * stub StringConcatFactory
         * Object String RuntimeException
         * android.jar
         */
        private val STUB_SOURCE = """
package java.lang.invoke;

public final class StringConcatFactory {
    private StringConcatFactory() {}

    public static CallSite makeConcatWithConstants(
            MethodHandles.Lookup lookup, String name, MethodType concatType,
            String recipe, Object... constants) {
        throw new RuntimeException("StringConcatFactory stub (not for runtime)");
    }

    public static CallSite makeConcat(
            MethodHandles.Lookup lookup, String name, MethodType concatType) {
        throw new RuntimeException("StringConcatFactory stub (not for runtime)");
    }
}
        """.trimIndent()
    }
}
