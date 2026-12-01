package com.codebloom.androidstudio.toolchain

import android.content.Context
import android.os.Build
import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File

/**
 * AbiManager — ABI) + Android
 * ═══ v2 (v12) ═══
 * Android 12+ (API 31+), linker
 * aapt2 zipalign 16KB page size ELF loader
 * jniLibs
 * libaapt2.so ← Android < 12
 * libaapt2_v12.so ← Android 12+
 * libzipalign.so ← Android < 12
 * libzipalign_v12.so ← Android 12+
 * startup
 */
object AbiManager {

    // P3-FIX: removed dead saveState (unused SharedPreferences writes)
    private const val ANDROID_12_API = Build.VERSION_CODES.S

    @Volatile private var initialized = false
    @Volatile private var deviceAbi = "unknown"
    @Volatile private var nativeDirPath = ""
    @Volatile private var aapt2File: File? = null
    @Volatile private var zipalignFile: File? = null
    @Volatile private var lastError: String? = null
    @Volatile private var android12Plus = false

    // ─── ───
    private val AAPT2_NAMES_NEW = listOf(
        "libaapt2_v12.so", "libaapt2.so", "aapt2", "libaapt2"
    )
    private val AAPT2_NAMES_OLD = listOf(
        "libaapt2.so", "aapt2", "libaapt2"
    )
    private val ZIPALIGN_NAMES_NEW = listOf(
        "libzipalign_v12.so", "libzipalign.so", "zipalign", "libzipalign"
    )
    private val ZIPALIGN_NAMES_OLD = listOf(
        "libzipalign.so", "zipalign", "libzipalign"
    )

    private fun aapt2Names(): List<String> =
        if (android12Plus) AAPT2_NAMES_NEW else AAPT2_NAMES_OLD

    private fun zipalignNames(): List<String> =
        if (android12Plus) ZIPALIGN_NAMES_NEW else ZIPALIGN_NAMES_OLD

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            try {
                detect(context)
            } catch (e: Throwable) {
                lastError = e.message
                FileLogger.logError("AbiManager.init failed", e)
            }
            initialized = true
        }
    }

    private fun detect(context: Context) {
        deviceAbi = try {
            Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        } catch (_: Exception) { "unknown" }

        android12Plus = Build.VERSION.SDK_INT >= ANDROID_12_API

        val nativeDir = try {
            File(context.applicationInfo.nativeLibraryDir)
        } catch (_: Exception) {
            File("")
        }
        nativeDirPath = nativeDir.absolutePath

        aapt2File = findTool(nativeDir, aapt2Names())
        zipalignFile = findTool(nativeDir, zipalignNames())

        aapt2File?.let { makeExecutable(it) }
        zipalignFile?.let { makeExecutable(it) }

        FileLogger.log(
            "ABI: $deviceAbi | android12+=$android12Plus | " +
            "aapt2=${aapt2File?.name ?: "MISSING"} | " +
            "zipalign=${zipalignFile?.name ?: "MISSING"} | " +
            "ready=${isReady()}"
        )
    }

    private fun findTool(dir: File, names: List<String>): File? {
        if (!dir.exists() || !dir.isDirectory) return null

        // case-sensitive)
        for (name in names) {
            val f = File(dir, name)
            if (f.exists() && f.isFile && f.length() > 0) return f
        }

        // case-insensitive equals (contains!)
        return try {
            dir.listFiles()?.firstOrNull { f ->
                f.isFile && f.length() > 0 &&
                names.any { n -> f.name.equals(n, ignoreCase = true) }
            }
        } catch (_: Exception) { null }
    }

    private fun makeExecutable(file: File) {
        try {
            if (!file.canExecute()) file.setExecutable(true, false)
            if (!file.canRead()) file.setReadable(true, false)
        } catch (_: Exception) { }
    }

    // ═══════════════════════════════════════════════════════════
    //  Public API
    // ═══════════════════════════════════════════════════════════

    fun deviceAbi(): String = deviceAbi
    fun nativeDir(): String = nativeDirPath
    fun getAapt2(): File? = aapt2File
    fun getZipalign(): File? = zipalignFile

    fun hasAapt2(): Boolean =
        aapt2File?.let { it.exists() && it.length() > 0 } == true

    fun hasZipalign(): Boolean =
        zipalignFile?.let { it.exists() && it.length() > 0 } == true

    fun isReady(): Boolean = hasAapt2() && hasZipalign()
    fun lastError(): String? = lastError

    /** Is the device running Android 12+? */
    fun isRunningOnAndroid12Plus(): Boolean = android12Plus

    fun statusReport(): String = buildString {
        appendLine("╔══════════════════════════════════════╗")
        appendLine("║  Toolchain / ABI Status              ║")
        appendLine("╚══════════════════════════════════════╝")
        appendLine()
        appendLine("Device ABI:     $deviceAbi")
        appendLine("Android 12+:    $android12Plus")
        appendLine("Native dir:     $nativeDirPath")
        appendLine()
        appendLine("aapt2:          ${aapt2File?.name ?: "MISSING"}")
        aapt2File?.let { appendLine("                ${it.length() / 1024} KB") }
        appendLine("zipalign:       ${zipalignFile?.name ?: "MISSING"}")
        zipalignFile?.let { appendLine("                ${it.length() / 1024} KB") }
        appendLine()
        appendLine("Overall:        ${if (isReady()) "READY" else "NOT READY"}")
        lastError?.let { appendLine("Last error:     $it") }
    }

    fun shortStatus(): String =
        "$deviceAbi | a12+=$android12Plus | aapt2=${hasAapt2()} | zipalign=${hasZipalign()}"

    fun reset() {
        initialized = false
        aapt2File = null
        zipalignFile = null
        lastError = null
    }
}
