package com.codebloom.androidstudio.toolchain.process

import java.io.File
import java.util.concurrent.TimeUnit

class ProcessRunner {

    companion object {
        private const val DEFAULT_TIMEOUT_SEC = 300L
        private const val MIN_TIMEOUT_SEC = 60L
        private const val MAX_TIMEOUT_SEC = 900L
        private const val MAX_OUTPUT_CHARS = 10_000_000

        /**
         * timeout
         * @param itemCount
         * @param baseSec
         * @param perItemSec
         */
        fun computeTimeout(
            itemCount: Int,
            baseSec: Long = 30L,
            perItemSec: Double = 0.3
        ): Long {
            val raw = baseSec + (itemCount * perItemSec).toLong()
            return raw.coerceIn(MIN_TIMEOUT_SEC, MAX_TIMEOUT_SEC)
        }
    }

    fun run(
        exe: File,
        args: List<String>,
        workDir: File? = null,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SEC
    ): ProcessResult {
        return try {
            val pb = ProcessBuilder(listOf(exe.absolutePath) + args)
                .redirectErrorStream(true)
            if (workDir != null && workDir.exists()) {
                pb.directory(workDir)
            }

            val process = pb.start()

            // ─── thread → deadlock ───
            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                try {
                    process.inputStream.bufferedReader().use { reader ->
                        val buf = CharArray(8192)
                        var n: Int
                        while (reader.read(buf).also { n = it } != -1) {
                            synchronized(outputBuilder) {
                                outputBuilder.append(buf, 0, n)
                                if (outputBuilder.length > MAX_OUTPUT_CHARS) {
                                    return@use
                                }
                            }
                        }
                    }
                } catch (_: Exception) { }
            }
            readerThread.isDaemon = true
            readerThread.name = "ProcessReader-" + System.currentTimeMillis()
            readerThread.start()

            // ─── timeout ───
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)

            if (!finished) {
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
                readerThread.interrupt()
                return ProcessResult(
                    -1,
                    "⏱ Process timed out after ${timeoutSeconds}s\n" +
                    "Command: ${exe.name} ${args.joinToString(" ").take(200)}"
                )
            }

            // ─── ───
            readerThread.join(3000)

            val output = synchronized(outputBuilder) { outputBuilder.toString() }
            ProcessResult(process.exitValue(), output.ifBlank { "(no output)" })
        } catch (e: Exception) {
            ProcessResult(-1, "ProcessRunner error: ${e.message}")
        }
    }

    fun runShell(
        command: String,
        workDir: File? = null,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SEC
    ): ProcessResult {
        return try {
            val pb = ProcessBuilder("sh", "-c", command).redirectErrorStream(true)
            if (workDir != null && workDir.exists()) {
                pb.directory(workDir)
            }

            val process = pb.start()

            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                try {
                    process.inputStream.bufferedReader().use { reader ->
                        val buf = CharArray(8192)
                        var n: Int
                        while (reader.read(buf).also { n = it } != -1) {
                            synchronized(outputBuilder) {
                                outputBuilder.append(buf, 0, n)
                                if (outputBuilder.length > MAX_OUTPUT_CHARS) {
                                    return@use
                                }
                            }
                        }
                    }
                } catch (_: Exception) { }
            }
            readerThread.isDaemon = true
            readerThread.start()

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)

            if (!finished) {
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
                readerThread.interrupt()
                return ProcessResult(-1, "⏱ Shell timed out after ${timeoutSeconds}s")
            }

            readerThread.join(3000)
            val output = synchronized(outputBuilder) { outputBuilder.toString() }
            ProcessResult(process.exitValue(), output.ifBlank { "(no output)" })
        } catch (e: Exception) {
            ProcessResult(-1, "Shell error: ${e.message}")
        }
    }
}
