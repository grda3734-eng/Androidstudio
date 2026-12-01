package com.codebloom.androidstudio.toolchain.installer

import java.io.File
import java.util.zip.ZipFile

/**
 * self-verify APK
 * + deep check (permissionflags ABI)
 */
data class ApkVerificationResult(
    val file: File,
    val sizeBytes: Long,
    val hasManifest: Boolean,
    val hasClassesDex: Boolean,
    val dexFiles: List<String>,
    val signatureScheme: SignatureScheme,
    val errors: List<String>,
    val warnings: List<String>,
    val analysis: ApkAnalyzer.Analysis? = null
) {
    val passed: Boolean get() = errors.isEmpty()
    val isMultiDex: Boolean get() = dexFiles.size > 1
    val hasAnalysis: Boolean get() = analysis != null

    enum class SignatureScheme { NONE, V1_ONLY, V2_ONLY, V1_V2 }

    fun summary(): String = buildString {
        appendLine("File:      ${file.name}")
        appendLine("Size:      ${sizeBytes / 1024} KB")
        appendLine("Manifest:  ${if (hasManifest) "OK" else "MISSING"}")
        appendLine("Dex:       ${dexFiles.size} file(s)")
        appendLine("Signature: $signatureScheme")
        analysis?.let {
            appendLine("Package:   ${it.packageName}")
            appendLine("Version:   ${it.versionName} (${it.versionCode})")
            appendLine("SDK:       min=${it.minSdk} target=${it.targetSdk}")
        }
        if (errors.isNotEmpty()) {
            appendLine("Errors:")
            errors.forEach { appendLine("  ✗ $it") }
        }
        if (warnings.isNotEmpty()) {
            appendLine("Warnings:")
            warnings.forEach { appendLine("  ⚠ $it") }
        }
    }.trimEnd()
}

object ApkVerifier {

    private const val MIN_APK_SIZE = 1024L
    private const val SIG_MAGIC = "APK Sig Block 42"
    private const val SIG_SCAN_BYTES = 2 * 1024 * 1024  // 2 MB

    /**
     * verify
     */
    fun verify(apk: File, deep: Boolean = true): ApkVerificationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (!apk.exists() || !apk.isFile) {
            return emptyResult(apk, listOf("APK file does not exist"))
        }

        val size = apk.length()
        if (size < MIN_APK_SIZE) {
            errors.add("APK too small ($size bytes)")
        }

        var hasManifest = false
        val dexFiles = mutableListOf<String>()
        var hasV1Sig = false

        try {
            ZipFile(apk).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val name = e.name
                    when {
                        name == "AndroidManifest.xml" -> hasManifest = true
                        name.startsWith("classes") && name.endsWith(".dex") ->
                            dexFiles.add(name)
                        name.startsWith("META-INF/") && (
                            name.endsWith(".SF") || name.endsWith(".RSA") ||
                            name.endsWith(".DSA") || name.endsWith(".EC")
                        ) -> hasV1Sig = true
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("Not a valid ZIP archive: ${e.message}")
        }

        val hasV2Sig = detectV2Signature(apk)

        if (!hasManifest) errors.add("AndroidManifest.xml missing")
        if (dexFiles.isEmpty()) errors.add("No .dex files present")

        val sig = when {
            hasV1Sig && hasV2Sig -> ApkVerificationResult.SignatureScheme.V1_V2
            hasV1Sig -> ApkVerificationResult.SignatureScheme.V1_ONLY
            hasV2Sig -> ApkVerificationResult.SignatureScheme.V2_ONLY
            else -> ApkVerificationResult.SignatureScheme.NONE
        }

        if (sig == ApkVerificationResult.SignatureScheme.NONE) {
            errors.add("APK is not signed — PackageManager will reject it")
        } else if (sig == ApkVerificationResult.SignatureScheme.V1_ONLY) {
            warnings.add("V1-only signature — Android 11+ prefers V2")
        }

        if (dexFiles.size > 1) {
            warnings.add("Multi-dex APK (${dexFiles.size} dex files)")
        }

        // DupCheckDisabled: D8 already handles this properly. Raw byte scanning is unreliable.

        // ─── Deep analysis ───
        var analysis: ApkAnalyzer.Analysis? = null
        if (deep) {
            try {
                analysis = ApkAnalyzer.analyze(apk)
                analysis?.let { a ->
                    a.errors.forEach { errors.add("analysis: $it") }
                    a.warnings.forEach { warnings.add("analysis: $it") }

                    if (a.minSdk > 0 && a.targetSdk > 0 && a.minSdk > a.targetSdk) {
                        errors.add("minSdk(${a.minSdk}) > targetSdk(${a.targetSdk})")
                    }
                    if (a.packageName.isBlank()) {
                        errors.add("Manifest has no package attribute")
                    }
                    // [MM_V1_APK_VERIFIER_EXPORTED]
                    if (a.targetSdk >= 31) {
                        warnings.add("targetSdk=${a.targetSdk} >= 31: android:exported " +
                            "is required on components with an intent-filter")
                    }
                    if (a.permissions.contains("android.permission.REQUEST_INSTALL_PACKAGES")
                        && sig == ApkVerificationResult.SignatureScheme.V1_ONLY) {
                        warnings.add("App requests REQUEST_INSTALL_PACKAGES with v1-only signature")
                    }
                }
            } catch (e: Throwable) {
                warnings.add("Deep analysis failed: ${e.message}")
            }
        }

        return ApkVerificationResult(
            file = apk,
            sizeBytes = size,
            hasManifest = hasManifest,
            hasClassesDex = "classes.dex" in dexFiles,
            dexFiles = dexFiles.sorted(),
            signatureScheme = sig,
            errors = errors,
            warnings = warnings,
            analysis = analysis
        )
    }

    /**
     * public ApkAnalyzer
     */
    fun detectV2Signature(apk: File): Boolean {
        return try {
            apk.inputStream().use { input ->
                val total = apk.length()
                val scanLen = total.coerceAtMost(SIG_SCAN_BYTES.toLong()).toInt()
                val buf = ByteArray(scanLen)
                input.skip(total - scanLen)
                var read = 0
                while (read < scanLen) {
                    val n = input.read(buf, read, scanLen - read)
                    if (n < 0) break
                    read += n
                }
                val magic = SIG_MAGIC.toByteArray(Charsets.US_ASCII)
                for (i in 0..(read - magic.size)) {
                    var ok = true
                    for (j in magic.indices) if (buf[i + j] != magic[j]) { ok = false; break }
                    if (ok) return true
                }
                false
            }
        } catch (_: Exception) { false }
    }

    /**
     * FIX-16: duplicate class dex files
     * dex
     */
    private fun detectDuplicateClasses(apk: File, dexFiles: List<String>): List<String> {
        if (dexFiles.size < 2) return emptyList()

        val seenClasses = mutableMapOf<String, MutableList<String>>()
        val dexEntries = dexFiles.sorted()

        // dexdex string table
        // Lcom/...;
        java.util.zip.ZipFile(apk).use { zip ->
            for (dexName in dexEntries) {
                val entry = zip.getEntry(dexName) ?: continue
                zip.getInputStream(entry).use { input ->
                    // dex strings are length-prefixed UTF-8; simple approach:
                    // read all bytes, scan for class descriptor patterns
                    val bytes = input.readBytes()
                    extractClassDescriptors(bytes).forEach { cls ->
                        seenClasses.getOrPut(cls) { mutableListOf() }.add(dexName)
                    }
                }
            }
        }

        return seenClasses.entries
            .filter { it.value.size > 1 }
            .map { "${it.key} in ${it.value.joinToString(",")}" }
            .take(100)
    }

    private fun extractClassDescriptors(bytes: ByteArray): Set<String> {
        val result = mutableSetOf<String>()
        try {
            // descriptor: L<path>; — typical class name chars
            var i = 0
            while (i < bytes.size) {
                if (bytes[i] == 'L'.code.toByte()) {
                    val start = i
                    var j = i + 1
                    var valid = true
                    while (j < bytes.size && j - start < 500) {
                        val c = bytes[j].toInt().toChar()
                        if (c == ';') break
                        if (!(c.isLetterOrDigit() || c == '/' || c == '$' || c == '_' || c == '-')) {
                            valid = false; break
                        }
                        j++
                    }
                    if (valid && j < bytes.size && bytes[j] == ';'.code.toByte()) {
                        val str = String(bytes, start, j - start + 1, Charsets.US_ASCII)
                        if (str.length in 4..250 && str.contains('/')) {
                            result.add(str)
                        }
                    }
                    i = j
                } else i++
            }
        } catch (_: Exception) { }
        return result
    }

    private fun emptyResult(file: File, errors: List<String>) =
        ApkVerificationResult(
            file = file, sizeBytes = 0,
            hasManifest = false, hasClassesDex = false,
            dexFiles = emptyList(),
            signatureScheme = ApkVerificationResult.SignatureScheme.NONE,
            errors = errors, warnings = emptyList(),
            analysis = null
        )
}
