package com.codebloom.androidstudio.domain.build.incremental


import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.toolchain.aapt2.Aapt2Wrapper
import java.io.File
import java.security.MessageDigest

/**
 * IncrementalResourceCompiler — کش کامپایل منابع با fingerprint محتوایی.
 */
class IncrementalResourceCompiler(
    private val aapt2: File,
    private val cacheDir: File
) {
    data class Result(
        val success: Boolean,
        val output: String,
        val compiledZip: File?,
        val fromCache: Boolean,
        val fileCount: Int,
        val durationMs: Long
    )

    private val fingerprintFile = File(cacheDir, "res-fingerprint.txt")
    private val cachedZip = File(cacheDir, "cached-compiled-res.zip")

    companion object {
        private const val FULL_HASH_LIMIT = 64 * 1024L
        private const val CACHE_VERSION = "v2"
    }

    init { cacheDir.mkdirs() }

    fun compile(
        resDir: File,
        targetZip: File,
        aarFingerprint: String = ""
    ): Result {
        val start = System.currentTimeMillis()

        if (!resDir.exists() || !resDir.isDirectory) {
            return Result(true, "No res directory", null, false, 0, 0)
        }

        val fileCount = countFiles(resDir)
        val fingerprint = computeFingerprint(resDir) + "|aar=" + aarFingerprint
        val cachedFp = readFingerprint()

        val canReuse = cachedFp == fingerprint && cachedZip.exists() &&
                cachedZip.length() > 0

        if (canReuse) {
            val ms = System.currentTimeMillis() - start
            FileLogger.log("IncrementalRes: CACHE HIT (fp=${fingerprint.take(12)})")
            try {
                cachedZip.copyTo(targetZip, overwrite = true)
                return Result(true, "Reused from cache", targetZip, true, fileCount, ms)
            } catch (e: Exception) {
                FileLogger.logError("IncrementalRes cache copy failed", e)
            }
        }

        FileLogger.log("IncrementalRes: CACHE MISS (${fileCount} files)")

        val result = Aapt2Wrapper(aapt2).compile(resDir, targetZip)
        val ms = System.currentTimeMillis() - start

        if (result.isSuccess && targetZip.exists() && targetZip.length() > 0) {
            try {
                targetZip.copyTo(cachedZip, overwrite = true)
                writeFingerprint(fingerprint)
            } catch (e: Exception) {
                FileLogger.logError("IncrementalRes cache write failed", e)
            }
        }

        return Result(
            success = result.isSuccess,
            output = result.output,
            compiledZip = targetZip.takeIf { it.exists() },
            fromCache = false,
            fileCount = fileCount,
            durationMs = ms
        )
    }

    fun invalidate() {
        try { fingerprintFile.delete() } catch (_: Exception) { }
        try { cachedZip.delete() } catch (_: Exception) { }
    }

    private fun computeFingerprint(resDir: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(CACHE_VERSION.toByteArray())
        // Fix #10: include aapt2 signature
        try {
            md.update(aapt2.length().toString().toByteArray())
            md.update(aapt2.lastModified().toString().toByteArray())
        } catch (_: Exception) {
            md.update("aapt2-unknown".toByteArray())
        }
        val files = resDir.walkTopDown().filter { it.isFile }
            .sortedBy { it.absolutePath }.toList()
        for (f in files) {
            md.update(f.absolutePath.removePrefix(resDir.absolutePath).toByteArray())
            if (f.length() <= FULL_HASH_LIMIT) {
                try { md.update(f.readBytes()) }
                catch (_: Exception) {
                    md.update(f.length().toString().toByteArray())
                    md.update(f.lastModified().toString().toByteArray())
                }
            } else {
                md.update(f.length().toString().toByteArray())
                md.update(f.lastModified().toString().toByteArray())
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readFingerprint(): String? = try {
        if (fingerprintFile.exists()) fingerprintFile.readText().trim() else null
    } catch (_: Exception) { null }

    private fun writeFingerprint(fp: String) {
        try { fingerprintFile.writeText(fp) } catch (_: Exception) { }
    }

    private fun countFiles(dir: File): Int = try {
        dir.walkTopDown().filter { it.isFile }.count()
    } catch (_: Exception) { 0 }
}
