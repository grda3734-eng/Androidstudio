package com.codebloom.androidstudio.toolchain.packaging


import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * ApkPackager - FIX-30
 *
 * Android 11+ (targetSdk >= 30) REQUIRES resources.arsc to be stored
 * UNCOMPRESSED (STORED method) in the APK. Otherwise PackageManager
 * rejects install with:
 *   "Targeting R+ requires resources.arsc of installed APKs to be
 *    stored uncompressed and aligned on a 4-byte boundary"
 *
 * Same requirement for *.so files (extractNativeLibs=false on API 23+).
 *
 * Previous implementation used zip4j with DEFLATE for all entries.
 * Now we use plain ZipOutputStream and force STORED for:
 *   - resources.arsc
 *   - lib/ ** or *.so
 */
class ApkPackager {

    data class Result(val success: Boolean, val output: String)

    fun addDexFiles(baseApk: File, dexFiles: List<File>, outputApk: File): Result =
        addFiles(baseApk, dexFiles, outputApk, null, null)

    fun addFiles(
        baseApk: File,
        dexFiles: List<File>,
        outputApk: File,
        assetsDir: File? = null,
        nativeLibsDir: File? = null,
        useLegacyPackaging: Boolean = false
    ): Result {
        return try {
            if (!baseApk.exists()) return Result(false, "base.apk missing")
            if (dexFiles.isEmpty()) return Result(false, "no dex files")

            if (outputApk.exists()) outputApk.delete()
            outputApk.parentFile?.mkdirs()

            val seenEntries = HashSet<String>()
            var arscFound = false
            var arscForcedStored = false

            ZipFile(baseApk).use { input ->
                ZipOutputStream(outputApk.outputStream().buffered()).use { out ->

                    val entries = input.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (!seenEntries.add(entry.name)) continue

                        val name = entry.name
                        val isArsc = (name == "resources.arsc")
                        if (isArsc) arscFound = true

                        if (entry.isDirectory) {
                            val newEntry = ZipEntry(name)
                            newEntry.time = entry.time
                            out.putNextEntry(newEntry)
                            out.closeEntry()
                            continue
                        }

                        // FIX-OOM: stream instead of readBytes()
                        val newEntry = ZipEntry(name)
                        newEntry.time = entry.time

                        if (shouldStoreUncompressed(name, useLegacyPackaging)) {
                            // STORED needs size + CRC before writing → two-pass stream
                            var size = 0L
                            val crc = CRC32()
                            input.getInputStream(entry).use { ins ->
                                val buf = ByteArray(64 * 1024)
                                var n: Int
                                while (ins.read(buf).also { n = it } != -1) {
                                    crc.update(buf, 0, n); size += n
                                }
                            }
                            newEntry.method = ZipEntry.STORED
                            newEntry.size = size
                            newEntry.compressedSize = size
                            newEntry.crc = crc.value
                            if (isArsc) arscForcedStored = true
                            out.putNextEntry(newEntry)
                            input.getInputStream(entry).use { it.copyTo(out, 64 * 1024) }
                        } else {
                            out.putNextEntry(newEntry)
                            input.getInputStream(entry).use { it.copyTo(out, 64 * 1024) }
                        }
                        out.closeEntry()
                    }

                    dexFiles.forEach { dex ->
                        if (!seenEntries.add(dex.name)) return@forEach
                        // FIX-OOM: stream dex
                        val entry = ZipEntry(dex.name).apply {
                            time = dex.lastModified()
                        }
                        out.putNextEntry(entry)
                        dex.inputStream().use { it.copyTo(out, 64 * 1024) }
                        out.closeEntry()
                    }

                    assetsDir?.let { dir ->
                        if (dir.exists() && dir.isDirectory) {
                            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                                val rel = f.absolutePath
                                    .removePrefix(dir.absolutePath)
                                    .removePrefix(File.separator)
                                    .replace('\\', '/')
                                val zipName = "assets/" + rel
                                if (!seenEntries.add(zipName)) return@forEach
                                // FIX-OOM: stream asset
                                val entry = ZipEntry(zipName).apply {
                                    time = f.lastModified()
                                }
                                out.putNextEntry(entry)
                                f.inputStream().use { it.copyTo(out, 64 * 1024) }
                                out.closeEntry()
                            }
                        }
                    }

                    nativeLibsDir?.let { dir ->
                        if (dir.exists() && dir.isDirectory) {
                            dir.listFiles()?.forEach { abi ->
                                if (!abi.isDirectory) return@forEach
                                abi.listFiles()?.forEach { so ->
                                    if (!so.isFile) return@forEach
                                    val zipName = "lib/" + abi.name + "/" + so.name
                                    if (!seenEntries.add(zipName)) return@forEach
                                    // FIX-OOM: stream .so — two passes for STORED
                                    var size = 0L
                                    val crc = CRC32()
                                    so.inputStream().use { ins ->
                                        val buf = ByteArray(64 * 1024)
                                        var n: Int
                                        while (ins.read(buf).also { n = it } != -1) {
                                            crc.update(buf, 0, n); size += n
                                        }
                                    }
                                    val entry = ZipEntry(zipName).apply {
                                        method = ZipEntry.STORED
                                        this.size = size
                                        compressedSize = size
                                        this.crc = crc.value
                                        time = so.lastModified()
                                    }
                                    out.putNextEntry(entry)
                                    so.inputStream().use { it.copyTo(out, 64 * 1024) }
                                    out.closeEntry()
                                }
                            }
                        }
                    }
                }
            }

            val msg = buildString {
                append("APK packaged")
                if (arscFound) {
                    if (arscForcedStored) append(" - resources.arsc STORED (FIX-30)")
                    else append(" - resources.arsc present but not forced")
                } else {
                    append(" - resources.arsc not in base.apk")
                }
            }
            FileLogger.log(msg)
            Result(true, msg)
        } catch (e: Exception) {
            FileLogger.logError("ApkPackager failed", e)
            Result(false, "Packaging error: " + (e.message ?: "unknown"))
        }
    }

    private fun shouldStoreUncompressed(name: String, useLegacyPackaging: Boolean): Boolean {
        if (name == "resources.arsc") return true
        if (name.endsWith(".dex")) return true
        // .so handling depends on useLegacyPackaging:
        //   false (default): must be STORED (extractNativeLibs=false, API 23+)
        //   true: can be DEFLATED (older behavior)
        if (name.endsWith(".so") || name.startsWith("lib/")) {
            return !useLegacyPackaging
        }
        return false
    }

    fun addClassesDex(baseApk: File, classesDex: File, outputApk: File): Result =
        addDexFiles(baseApk, listOf(classesDex), outputApk)
}
