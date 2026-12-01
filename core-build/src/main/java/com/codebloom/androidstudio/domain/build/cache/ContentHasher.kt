package com.codebloom.androidstudio.domain.build.cache

import java.io.File
import java.security.MessageDigest

/**
 * ContentHasher — deterministic content-based hashing.
 * Small files (<5MB): full SHA-256.
 * Large files: size + first 1MB + last 1MB.
 */
object ContentHasher {

    private const val FULL_HASH_LIMIT = 5L * 1024 * 1024
    private const val SAMPLE = 1 * 1024 * 1024
    private const val BUF = 64 * 1024

    fun sha256OfFile(file: File): String {
        if (!file.exists() || !file.isFile) return "missing:" + file.name
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            if (file.length() <= FULL_HASH_LIMIT) {
                file.inputStream().use { inp ->
                    val b = ByteArray(BUF); var n: Int
                    while (inp.read(b).also { n = it } != -1) md.update(b, 0, n)
                }
            } else {
                md.update(file.length().toString().toByteArray())
                file.inputStream().use { inp ->
                    val b = ByteArray(SAMPLE)
                    val n = inp.read(b); if (n > 0) md.update(b, 0, n)
                }
                java.io.RandomAccessFile(file, "r").use { raf ->
                    val start = maxOf(0L, raf.length() - SAMPLE)
                    raf.seek(start)
                    val b = ByteArray((raf.length() - start).toInt())
                    raf.readFully(b); md.update(b)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            "err:" + file.name
        }
    }

    fun sha256OfString(s: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(s.toByteArray(Charsets.UTF_8))
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun composite(vararg parts: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it.toByteArray(Charsets.UTF_8)); md.update(0) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun hashOfFiles(files: List<File>): String {
        if (files.isEmpty()) return "empty"
        val sorted = files.filter { it.exists() && it.isFile }.sortedBy { it.absolutePath }
        if (sorted.isEmpty()) return "empty"
        val parts = mutableListOf<String>()
        sorted.forEach { parts.add(it.absolutePath); parts.add(sha256OfFile(it)) }
        return composite(*parts.toTypedArray())
    }
}
