package com.codebloom.androidstudio.toolchain

import android.content.Context
import android.os.Build
import java.io.File

/**
 * ToolchainManager — native
 * Android 12+ (API 31+), `_v12`
 * linker
 */
class ToolchainManager(private val context: Context) {

    private val android12Plus: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun aapt2Names(): List<String> = if (android12Plus) {
        listOf("libaapt2_v12.so", "libaapt2.so", "aapt2", "libaapt2")
    } else {
        listOf("libaapt2.so", "aapt2", "libaapt2")
    }

    private fun zipalignNames(): List<String> = if (android12Plus) {
        listOf("libzipalign_v12.so", "libzipalign.so", "zipalign", "libzipalign")
    } else {
        listOf("libzipalign.so", "zipalign", "libzipalign")
    }

    fun getAapt2(): File {
        if (!AbiManager.isReady() && AbiManager.deviceAbi() == "unknown") {
            AbiManager.init(context)
        }

        AbiManager.getAapt2()?.let { cached ->
            if (cached.exists() && cached.length() > 0) return cached
        }

        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        return searchOrFail(nativeDir, aapt2Names(), "aapt2")
    }

    fun getZipalign(): File {
        if (!AbiManager.isReady() && AbiManager.deviceAbi() == "unknown") {
            AbiManager.init(context)
        }

        AbiManager.getZipalign()?.let { cached ->
            if (cached.exists() && cached.length() > 0) return cached
        }

        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        return searchOrFail(nativeDir, zipalignNames(), "zipalign")
    }

    private fun searchOrFail(dir: File, names: List<String>, label: String): File {
        for (name in names) {
            val f = File(dir, name)
            if (f.exists() && f.isFile && f.length() > 0) {
                if (!f.canExecute()) f.setExecutable(true, false)
                return f
            }
        }

        try {
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.length() > 0 &&
                    names.any { n -> f.name.equals(n, ignoreCase = true) }) {
                    if (!f.canExecute()) f.setExecutable(true, false)
                    return f
                }
            }
        } catch (_: Exception) { }

        throw IllegalStateException(buildErrorMessage(label, dir))
    }

    private fun buildErrorMessage(label: String, dir: File): String {
        val abi = AbiManager.deviceAbi()
        val contents = try {
            dir.list()?.joinToString(", ") ?: "(empty)"
        } catch (_: Exception) { "(error)" }

        val expected = when (label) {
            "aapt2" -> aapt2Names().joinToString(", ")
            "zipalign" -> zipalignNames().joinToString(", ")
            else -> ""
        }

        return buildString {
            appendLine("$label not found.")
            appendLine("Device ABI: $abi")
            appendLine("Android 12+: $android12Plus")
            appendLine("Native dir: ${dir.absolutePath}")
            appendLine("Contents: $contents")
            appendLine()
            appendLine("Expected one of: $expected")
            appendLine()
            appendLine("Hint: make sure the .so file exists for this ABI in APK.")
        }.trimEnd()
    }

    fun isAapt2Available(): Boolean =
        AbiManager.hasAapt2() ||
        try { getAapt2().exists() } catch (_: Exception) { false }

    fun isZipalignAvailable(): Boolean =
        AbiManager.hasZipalign() ||
        try { getZipalign().exists() } catch (_: Exception) { false }

    fun deviceAbi(): String = AbiManager.deviceAbi()

    fun verifyAll(): String = AbiManager.statusReport()
}
