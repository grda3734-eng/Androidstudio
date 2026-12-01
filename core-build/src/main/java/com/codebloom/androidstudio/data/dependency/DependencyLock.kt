package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.ResolvedArtifact
import org.json.JSONObject
import java.io.File

/**
 * Dependency Locking — gradle.lockfile
 * ─── ───
 * 1. resolve
 * 2. lock.write(graph.artifacts) → + SHA1
 * 3. build lock.verify(artifact) →
 * 4. → warning + build fail (
 * ─── <project>/.ide/dependencies.lock ───
 *   {
 *     "com.google.code.gson:gson:2.10.1": {
 *       "sha1": "abc123...",
 *       "version": "2.10.1",
 *       "timestamp": 1728000000000
 *     },
 *     ...
 *   }
 */
class DependencyLock(private val projectDir: File) {

    companion object {
        private const val LOCK_FILE = ".ide/dependencies.lock"
        private const val LOCK_VERSION = 1
    }

    data class LockedEntry(
        val groupId: String,
        val artifactId: String,
        val version: String,
        val sha1: String,
        val timestamp: Long
    )

    data class VerifyResult(
        val ok: Boolean,
        val mismatches: List<Mismatch>,
        val missing: List<String>,
        val newArtifacts: List<String>
    )

    data class Mismatch(
        val coordinate: String,
        val expected: String,
        val actual: String
    )

    // ═══════════════════════════════════════════════════════════
    //  Read
    // ═══════════════════════════════════════════════════════════

    private val lockFile: File
        get() = File(projectDir, LOCK_FILE)

    fun exists(): Boolean = lockFile.exists()

    fun read(): Map<String, LockedEntry> {
        if (!lockFile.exists()) return emptyMap()
        return try {
            val json = JSONObject(lockFile.readText())
            val result = mutableMapOf<String, LockedEntry>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                // P0-FIX: skip meta keys (e.g. "_lockVersion") — they hold ints
                if (k.startsWith("_")) continue
                val o = json.optJSONObject(k) ?: continue
                result[k] = LockedEntry(
                    groupId = o.optString("groupId"),
                    artifactId = o.optString("artifactId"),
                    version = o.optString("version"),
                    sha1 = o.optString("sha1"),
                    timestamp = o.optLong("timestamp")
                )
            }
            result
        } catch (e: Exception) {
            FileLogger.logError("Lock read failed", e)
            emptyMap()
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Write
    // ═══════════════════════════════════════════════════════════

    fun write(artifacts: List<ResolvedArtifact>) {
        try {
            lockFile.parentFile?.mkdirs()
            val json = JSONObject()
            json.put("_lockVersion", LOCK_VERSION)

            artifacts.forEach { a ->
                if (a.sha1.isBlank()) return@forEach  // skip empty sha1
                val obj = JSONObject().apply {
                    put("groupId", a.groupId)
                    put("artifactId", a.artifactId)
                    put("version", a.version)
                    put("sha1", a.sha1)
                    put("timestamp", System.currentTimeMillis())
                }
                json.put("${a.groupId}:${a.artifactId}:${a.version}", obj)
            }

            lockFile.writeText(json.toString(2))
            FileLogger.log("Lock written: ${artifacts.size} artifacts")
        } catch (e: Exception) {
            FileLogger.logError("Lock write failed", e)
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  Verify
    // ═══════════════════════════════════════════════════════════

    fun verify(artifacts: List<ResolvedArtifact>): VerifyResult {
        // P0-FIX: only skip verification when the lock file truly doesn't exist.
        // If it exists but parses empty, log and treat as fresh (defensive).
        if (!lockFile.exists()) {
            return VerifyResult(true, emptyList(), emptyList(), emptyList())
        }
        val locked = read()
        if (locked.isEmpty()) {
            FileLogger.log("Lock exists but parsed empty — treating as fresh")
            return VerifyResult(true, emptyList(), emptyList(), emptyList())
        }

        val mismatches = mutableListOf<Mismatch>()
        val missing = mutableListOf<String>()
        val newArtifacts = mutableListOf<String>()

        // artifacts lock build
        val currentKeys = artifacts.map { "${it.groupId}:${it.artifactId}:${it.version}" }.toSet()
        locked.keys.forEach { key ->
            if (key.startsWith("_")) return@forEach
            if (key !in currentKeys) missing.add(key)
        }

        // artifacts build lock
        artifacts.forEach { a ->
            val key = "${a.groupId}:${a.artifactId}:${a.version}"
            val lockedEntry = locked[key]
            if (lockedEntry == null) {
                newArtifacts.add(key)
            } else if (a.sha1.isNotBlank() &&
                !lockedEntry.sha1.equals(a.sha1, ignoreCase = true)) {
                mismatches.add(Mismatch(key, lockedEntry.sha1, a.sha1))
            }
        }

        return VerifyResult(
            ok = mismatches.isEmpty() && missing.isEmpty(),
            mismatches = mismatches,
            missing = missing,
            newArtifacts = newArtifacts
        )
    }

    // ═══════════════════════════════════════════════════════════
    //  Maintenance
    // ═══════════════════════════════════════════════════════════

    fun clear() {
        try { lockFile.delete() } catch (_: Exception) { }
    }

    fun summary(): String {
        val entries = read()
        return "Locked: ${entries.size} artifacts"
    }
}
