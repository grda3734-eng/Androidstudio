package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * VerificationMetadata — verification-metadata.xml
 * ─── SHA-256 SHA-1───
 * - SHA-1 Maven checksum collision)
 * - Gradle verification SHA-256
 * - SHA-1 MavenSHA-256
 * ─── <project>/.ide/verification-metadata.json ───
 */
class VerificationMetadata(private val projectDir: File) {

    companion object {
        private const val FILE_NAME = ".ide/verification-metadata.json"
        private const val VERSION = 1
        private const val MODE_STRICT = "strict"    // fail on mismatch
        private const val MODE_LENIENT = "lenient"  // warn only
    }

    data class Entry(
        val groupId: String,
        val artifactId: String,
        val version: String,
        val sha1: String?,
        val sha256: String,
        val timestamp: Long,
        val source: String  // repository id
    )

    data class VerifyOutcome(
        val status: Status,
        val message: String
    ) {
        enum class Status { OK, MISMATCH, MISSING, NEW }
    }

    private val file: File
        get() = File(projectDir, FILE_NAME)

    // FIX-BUG17: default was MODE_STRICT which caused every new dependency
    // to be rejected with MISSING unless it was manually added to the JSON.
    // In a mobile IDE without an "Approve" UI, strict mode makes it
    // impossible to add any new library after the first one.
    // Lenient lets new artifacts be auto-recorded while still verifying
    // checksums for anything already recorded.
    private var mode: String = MODE_LENIENT

    // ═══════════════════════════════════════════════════════════
    //  Read
    // ═══════════════════════════════════════════════════════════

    fun read(): Map<String, Entry> {
        if (!file.exists()) return emptyMap()
        return try {
            val root = JSONObject(file.readText())
            mode = root.optString("mode", MODE_LENIENT)
            val arr = root.optJSONArray("components") ?: JSONArray()
            val result = mutableMapOf<String, Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val key = "${o.optString("groupId")}:${o.optString("artifactId")}:${o.optString("version")}"
                result[key] = Entry(
                    groupId = o.optString("groupId"),
                    artifactId = o.optString("artifactId"),
                    version = o.optString("version"),
                    sha1 = o.optString("sha1").takeIf { it.isNotBlank() },
                    sha256 = o.optString("sha256"),
                    timestamp = o.optLong("timestamp"),
                    source = o.optString("source")
                )
            }
            result
        } catch (e: Exception) {
            FileLogger.logError("VerificationMetadata read failed", e)
            emptyMap()
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Verify
    // ═══════════════════════════════════════════════════════════

    fun verify(
        groupId: String,
        artifactId: String,
        version: String,
        data: ByteArray
    ): VerifyOutcome {
        val key = "$groupId:$artifactId:$version"
        val entries = read()

        // → build)
        if (entries.isEmpty()) {
            return VerifyOutcome(VerifyOutcome.Status.NEW, "New metadata - caller will record")
        }

        val entry = entries[key]
            ?: return if (mode == MODE_STRICT) {
                VerifyOutcome(VerifyOutcome.Status.MISSING, "Not in metadata (strict mode)")
            } else {
                VerifyOutcome(VerifyOutcome.Status.NEW, "New artifact (lenient)")
            }

        val actualSha256 = computeSha256(data)
        if (!actualSha256.equals(entry.sha256, ignoreCase = true)) {
            return VerifyOutcome(
                VerifyOutcome.Status.MISMATCH,
                "SHA-256 mismatch for $key\n" +
                "  expected: ${entry.sha256}\n" +
                "  actual:   $actualSha256"
            )
        }

        return VerifyOutcome(VerifyOutcome.Status.OK, "Verified: $key")
    }

    /**
     * FIX-BUG07: streaming overload — accepts a File instead of a ByteArray
     * so the verifier never materialises large AAR/JAR files into the heap.
     * Behavior is identical to the ByteArray variant.
     */
    fun verify(
        groupId: String,
        artifactId: String,
        version: String,
        file: File
    ): VerifyOutcome {
        val key = "$groupId:$artifactId:$version"
        val entries = read()

        if (entries.isEmpty()) {
            return VerifyOutcome(VerifyOutcome.Status.NEW, "New metadata - caller will record")
        }

        val entry = entries[key]
            ?: return if (mode == MODE_STRICT) {
                VerifyOutcome(VerifyOutcome.Status.MISSING, "Not in metadata (strict mode)")
            } else {
                VerifyOutcome(VerifyOutcome.Status.NEW, "New artifact (lenient)")
            }

        val actualSha256 = computeSha256(file)
        if (!actualSha256.equals(entry.sha256, ignoreCase = true)) {
            return VerifyOutcome(
                VerifyOutcome.Status.MISMATCH,
                "SHA-256 mismatch for $key\n" +
                "  expected: ${entry.sha256}\n" +
                "  actual:   $actualSha256"
            )
        }
        return VerifyOutcome(VerifyOutcome.Status.OK, "Verified: $key")
    }

    // ═══════════════════════════════════════════════════════════
    //  Write / Update
    // ═══════════════════════════════════════════════════════════

    // FIX-RACE: serialize all read-modify-write operations.
    // ArtifactDownloader runs up to 4 parallel downloads → concurrent record() calls.
    private val recordLock = Any()

    fun record(
        groupId: String,
        artifactId: String,
        version: String,
        data: ByteArray,
        sha1: String? = null,
        source: String = "unknown"
    ) {
        synchronized(recordLock) {
            try {
                val existing = read().toMutableMap()
                val key = "$groupId:$artifactId:$version"
                existing[key] = Entry(
                    groupId = groupId,
                    artifactId = artifactId,
                    version = version,
                    sha1 = sha1,
                    sha256 = computeSha256(data),
                    timestamp = System.currentTimeMillis(),
                    source = source
                )
                write(existing)
            } catch (e: Exception) {
                FileLogger.logError("VerificationMetadata record failed", e)
            }
        }
    }

    /**
     * FIX-BUG07: streaming record overload — accepts a File so large
     * artifacts are hashed in-place instead of being loaded into a
     * ByteArray first.
     */
    fun record(
        groupId: String,
        artifactId: String,
        version: String,
        file: File,
        sha1: String? = null,
        source: String = "unknown"
    ) {
        synchronized(recordLock) {
            try {
                val existing = read().toMutableMap()
                val key = "$groupId:$artifactId:$version"
                existing[key] = Entry(
                    groupId = groupId,
                    artifactId = artifactId,
                    version = version,
                    sha1 = sha1,
                    sha256 = computeSha256(file),
                    timestamp = System.currentTimeMillis(),
                    source = source
                )
                write(existing)
            } catch (e: Exception) {
                FileLogger.logError("VerificationMetadata record(file) failed", e)
            }
        }
    }

    private fun write(entries: Map<String, Entry>) {
        try {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            entries.values.forEach { e ->
                arr.put(JSONObject().apply {
                    put("groupId", e.groupId)
                    put("artifactId", e.artifactId)
                    put("version", e.version)
                    put("sha1", e.sha1 ?: "")
                    put("sha256", e.sha256)
                    put("timestamp", e.timestamp)
                    put("source", e.source)
                })
            }

            val root = JSONObject().apply {
                put("version", VERSION)
                put("mode", mode)
                put("components", arr)
            }
            // FIX-ATOMIC: write to .wip staging then rename — prevents partial-write corruption.
            // Rename is atomic on the same filesystem (no /tmp involved).
            val staging = File(file.parentFile, "${file.name}.wip")
            staging.writeText(root.toString(2))
            if (!staging.renameTo(file)) {
                try { file.delete() } catch (_: Exception) { }
                if (!staging.renameTo(file)) {
                    staging.copyTo(file, overwrite = true)
                    staging.delete()
                }
            }
        } catch (e: Exception) {
            FileLogger.logError("VerificationMetadata write failed", e)
        }
    }

    // ═══════════════════════════════════════════════════════════

    fun setMode(newMode: String) {
        if (newMode != MODE_STRICT && newMode != MODE_LENIENT) return
        mode = newMode
        write(read())
    }

    fun clear() {
        try { file.delete() } catch (_: Exception) { }
    }

    // ═══════════════════════════════════════════════════════════
    //  Hashing
    // ═══════════════════════════════════════════════════════════

    fun computeSha256(data: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(data).joinToString("") { "%02x".format(it) }
    }

    /** FIX-BUG07: streaming SHA-256 — never loads the file into RAM. */
    fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
