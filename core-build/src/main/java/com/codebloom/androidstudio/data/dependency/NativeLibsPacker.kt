package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * so jni/<abi>/ AAR lib/<abi>/ APK
 * ─── Fix #1: dedup entry names ───
 * ZipOutputStream.putNextEntry ZipException
 * AAR so libc++_shared.so)
 * crash build Set
 * ─── Fix #2: STORED method for .so ───
 * Android 30+ (extractNativeLibs=false)so STORED
 * dlopen mmap so baseApk STORED
 * STORED
 */
object NativeLibsPacker {
    data class Result(val added: Int, val byAbi: Map<String, Int>)

    fun addNativeLibs(
        baseApk: File,
        aars: List<AarExtractor.ExtractedAar>,
        outputApk: File
    ): Result {
        val temp = File(outputApk.parentFile, "${outputApk.name}.tmp")
        val byAbi = mutableMapOf<String, Int>()
        var added = 0
        var skippedDup = 0

        try {
            ZipFile(baseApk).use { input ->
                ZipOutputStream(temp.outputStream().buffered()).use { out ->
                    val seenEntries = mutableSetOf<String>()

                    val entries = input.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        seenEntries.add(e.name)

                        val newEntry = ZipEntry(e.name).apply {
                            if (!e.isDirectory) {
                                time = e.time
                                // FixArscCompression: Preserve STORED for .so, resources.arsc, and .dex
                                if (e.name == "resources.arsc" || e.name.endsWith(".dex") ||
                                    (e.name.startsWith("lib/") && e.name.endsWith(".so"))) {
                                    method = ZipEntry.STORED
                                    size = e.size
                                    compressedSize = e.size
                                    crc = e.crc
                                }
                            }
                        }
                        out.putNextEntry(newEntry)
                        if (!e.isDirectory) {
                            input.getInputStream(e).use { it.copyTo(out) }
                        }
                        out.closeEntry()
                    }

                    for (aar in aars) {
                        val jniDir = aar.jniDir ?: continue
                        if (!jniDir.exists()) continue

                        jniDir.listFiles()?.forEach { abiDir ->
                            if (!abiDir.isDirectory) return@forEach
                            val abi = abiDir.name

                            abiDir.listFiles()?.forEach { soFile ->
                                if (!soFile.isFile) return@forEach
                                val entryName = "lib/$abi/${soFile.name}"

                                // Fix #1: skip duplicates
                                if (!seenEntries.add(entryName)) {
                                    skippedDup++
                                    return@forEach
                                }

                                val crc32 = computeCrc32(soFile)
                                val len = soFile.length()

                                // Fix #2: STORED for .so
                                out.putNextEntry(ZipEntry(entryName).apply {
                                    time = soFile.lastModified()
                                    method = ZipEntry.STORED
                                    size = len
                                    compressedSize = len
                                    crc = crc32
                                })
                                soFile.inputStream().use { it.copyTo(out) }
                                out.closeEntry()

                                added++
                                byAbi[abi] = (byAbi[abi] ?: 0) + 1
                            }
                        }
                    }
                }
            }

            if (!temp.renameTo(outputApk)) {
                temp.copyTo(outputApk, overwrite = true)
                temp.delete()
            }
            FileLogger.log(
                "NativeLibsPacker: added $added .so files ($byAbi), skipped $skippedDup duplicates"
            )
            return Result(added, byAbi)
        } catch (e: Exception) {
            FileLogger.logError("NativeLibsPacker failed", e)
            temp.delete()
            return Result(0, emptyMap())
        }
    }

    private fun computeCrc32(file: File): Long {
        val crc = CRC32()
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                crc.update(buf, 0, n)
            }
        }
        return crc.value
    }
}
