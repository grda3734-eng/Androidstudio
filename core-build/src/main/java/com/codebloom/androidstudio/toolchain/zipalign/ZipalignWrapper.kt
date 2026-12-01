package com.codebloom.androidstudio.toolchain.zipalign

import android.content.Context
import com.codebloom.androidstudio.toolchain.process.ProcessResult
import com.codebloom.androidstudio.toolchain.process.ProcessRunner
import java.io.File

class ZipalignWrapper(private val context: Context) {

    private val runner = ProcessRunner()

    /**
     * zipalign nativeLibraryDir (SELinux filesDir
     */
    fun getBinary(): File {
        // Attempt 1: AbiManager (picks v12 on Android 12+)
        try {
            com.codebloom.androidstudio.toolchain.AbiManager.init(context)
            val cached = com.codebloom.androidstudio.toolchain.AbiManager.getZipalign()
            if (cached != null && cached.exists() && cached.length() > 0) {
                if (!cached.canExecute()) cached.setExecutable(true, false)
                return cached
            }
        } catch (_: Throwable) { }

        val nativeDir = File(context.applicationInfo.nativeLibraryDir)

        val isA12Plus = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        val names = if (isA12Plus) {
            listOf("libzipalign_v12.so", "libzipalign.so", "zipalign", "libzipalign")
        } else {
            listOf("libzipalign.so", "zipalign", "libzipalign")
        }
        for (name in names) {
            val file = File(nativeDir, name)
            if (file.exists()) {
                if (!file.canExecute()) file.setExecutable(true, false)
                return file
            }
        }

        val found = nativeDir.listFiles()?.firstOrNull {
            it.name.contains("zipalign", ignoreCase = true)
        }
        if (found != null) {
            if (!found.canExecute()) found.setExecutable(true, false)
            return found
        }

        throw IllegalStateException(
            "zipalign not found in nativeLibraryDir.\n" +
            "Path: ${nativeDir.absolutePath}\n" +
            "Contents: ${nativeDir.list()?.joinToString() ?: "empty"}"
        )
    }

    fun align(inputApk: File, outputApk: File): ProcessResult {
        val binary = try {
            getBinary()
        } catch (e: Exception) {
            return ProcessResult(-1, "zipalign not found: ${e.message}")
        }

        if (!inputApk.exists()) {
            return ProcessResult(-1, "Input APK does not exist: ${inputApk.absolutePath}")
        }

        outputApk.parentFile?.mkdirs()
        if (outputApk.exists()) outputApk.delete()

        // FIX-16KB: use device page size (4KB/16KB/64KB) for proper .so alignment
        val alignment = detectPageSizeAlignment()
        val args = listOf(
            "-f",
            "-p", alignment.toString(),
            inputApk.absolutePath,
            outputApk.absolutePath
        )

        // ═══ Timeout APK ═══
        val apkSizeMb = (inputApk.length() / 1024 / 1024).toInt()
        val timeout = ProcessRunner.computeTimeout(
            itemCount = apkSizeMb.coerceAtLeast(10),
            baseSec = 30L,
            perItemSec = 2.0
        )

        return runner.run(binary, args, timeoutSeconds = timeout)
    }

    /**
     * verify alignment — `zipalign -c -p 4`
     */
    fun verify(apk: File): ProcessResult {
        val binary = try { getBinary() } catch (e: Exception) {
            return ProcessResult(-1, "zipalign not found: ${e.message}")
        }
        if (!apk.exists()) {
            return ProcessResult(-1, "APK does not exist: ${apk.absolutePath}")
        }
        // FIX-16KB: verify against device page size
        val args = listOf("-c", "-p", detectPageSizeAlignment().toString(), apk.absolutePath)
        val sizeMb = (apk.length() / 1024 / 1024).toInt()
        val timeout = ProcessRunner.computeTimeout(
            itemCount = sizeMb.coerceAtLeast(10),
            baseSec = 15L,
            perItemSec = 1.0
        )
        return runner.run(binary, args, timeoutSeconds = timeout)
    }

    fun isAvailable(): Boolean = try { getBinary().exists() } catch (e: Exception) { false }

    /**
     * FIX-16KB: return the device's page size in bytes as the alignment.
     * - 4KB  devices (most): 4096
     * - 16KB devices (Android 15+): 16384
     * - 64KB devices (rare): 65536
     */
    private fun detectPageSizeAlignment(): Int {
        return try {
            // Os.sysconf returns Long — compare with Long literals, cast result to Int.
            val page = android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)
            when {
                page <= 4096L  -> 4096
                page <= 16384L -> 16384
                page <= 65536L -> 65536
                else           -> page.toInt()
            }
        } catch (_: Throwable) { 4096 }
    }
}
