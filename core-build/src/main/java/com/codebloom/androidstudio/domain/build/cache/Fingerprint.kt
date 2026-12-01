package com.codebloom.androidstudio.domain.build.cache


import java.io.File
import java.security.MessageDigest

data class Fingerprint(
    val hash: String,
    val fileCount: Int,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun sameAs(other: Fingerprint?): Boolean {
        return other != null && hash == other.hash && fileCount == other.fileCount
    }
}

object FingerprintCalculator {

    private const val FULL_HASH_LIMIT = 5_000_000L  // 5 MB

    fun calculate(files: List<File>): Fingerprint {
        if (files.isEmpty()) return Fingerprint(hash = "empty", fileCount = 0)
        val md = MessageDigest.getInstance("SHA-256")

        files.sortedBy { it.absolutePath }.forEach { file ->
            if (!file.exists() || !file.isFile) return@forEach
            md.update(file.absolutePath.toByteArray())
            md.update(file.length().toString().toByteArray())
            try {
                if (file.length() <= FULL_HASH_LIMIT) {
                    md.update(file.readBytes())
                } else {
                    // larger files: size + first 1MB + last 1MB (avoids full read but detects most changes)
                    file.inputStream().use { input ->
                        val head = ByteArray(1_048_576)
                        val n1 = input.read(head)
                        if (n1 > 0) md.update(head, 0, n1)
                        input.skip(file.length() - 2_097_152L)
                        val tail = ByteArray(1_048_576)
                        val n2 = input.read(tail)
                        if (n2 > 0) md.update(tail, 0, n2)
                    }
                }
            } catch (e: Exception) {
                md.update("READ_FAIL".toByteArray())
                md.update(file.lastModified().toString().toByteArray())
            }
        }
        val hash = md.digest().joinToString("") { "%02x".format(it) }
        return Fingerprint(hash = hash, fileCount = files.size)
    }

    fun calculateFromDirectory(
        dir: File,
        extensions: Set<String>? = null
    ): Fingerprint {
        if (!dir.exists() || !dir.isDirectory) {
            return Fingerprint(hash = "no-dir", fileCount = 0)
        }

        val files = dir.walkTopDown()
            .filter { it.isFile }
            .filter { file ->
                extensions == null ||
                file.extension.lowercase() in extensions
            }
            .toList()

        return calculate(files)
    }
}
