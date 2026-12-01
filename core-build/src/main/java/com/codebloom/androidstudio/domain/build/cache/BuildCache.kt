package com.codebloom.androidstudio.domain.build.cache


import org.json.JSONObject
import java.io.File

class BuildCache(private val projectDir: File) {

    companion object { const val SCHEMA_VERSION = 2 }

    private val cacheDir = File(projectDir, ".ide/build-cache")
    private val metadataFile = File(cacheDir, "cache.json")
    private val outputsDir = File(cacheDir, "outputs")

    // FIX-20: thread-safe (mutated from IO dispatcher)
    private val metadata: MutableMap<String, TaskCacheEntry> = java.util.concurrent.ConcurrentHashMap()

    init {
        cacheDir.mkdirs()
        outputsDir.mkdirs()
        load()
    }

    private fun load() {
        if (!metadataFile.exists()) return
        try {
            val json = JSONObject(metadataFile.readText())
            // [CACHE_V1] schema version guard — invalidate on mismatch
            val storedSchema = json.optInt("_cache_schema", 0)
            if (storedSchema != SCHEMA_VERSION) {
                metadata.clear()
                return
            }
            json.keys().forEach { key ->
                if (key.startsWith("_")) return@forEach
                val obj = json.getJSONObject(key)
                metadata[key] = TaskCacheEntry.fromJson(obj)
            }
        } catch (e: Exception) {
            metadata.clear()
        }
    }

    @Synchronized
    fun save() {
        try {
            val json = JSONObject()
            json.put("_cache_schema", SCHEMA_VERSION)
            metadata.forEach { (key, entry) ->
                json.put(key, entry.toJson())
            }
            val tmp = java.io.File(metadataFile.parentFile, metadataFile.name + ".wip")
            tmp.writeText(json.toString(2))
            if (!tmp.renameTo(metadataFile)) {
                tmp.copyTo(metadataFile, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) { }
    }

    fun isUpToDate(
        taskName: String,
        fingerprint: Fingerprint,
        expectedOutputs: List<File> = emptyList()
    ): Boolean {
        val cached = metadata[taskName] ?: return false
        if (!cached.fingerprint.sameAs(fingerprint)) return false

        cached.outputs.forEach { outputPath ->
            val f = File(outputPath)
            if (!f.exists()) return false
            if (f.isFile && f.length() == 0L) return false
        }
        expectedOutputs.forEach { f ->
            if (!f.exists()) return false
            if (f.isFile && f.length() == 0L) return false
        }
        return true
    }

    fun store(
        taskName: String,
        fingerprint: Fingerprint,
        outputs: List<File>,
        durationMs: Long = 0
    ) {
        metadata[taskName] = TaskCacheEntry(
            taskName = taskName,
            fingerprint = fingerprint,
            outputs = outputs.map { it.absolutePath },
            durationMs = durationMs,
            timestamp = System.currentTimeMillis()
        )
        save()
    }

    fun invalidate(taskName: String) {
        metadata.remove(taskName)
        save()
    }

    fun clearAll() {
        metadata.clear()
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
        outputsDir.mkdirs()
    }

    fun clearAllSafely() {
        try { clearAll() } catch (_: Exception) { }
    }

    fun getOutputsDir(): File {
        outputsDir.mkdirs()
        return outputsDir
    }

    fun stats(): CacheStats {
        return CacheStats(
            taskCount = metadata.size,
            sizeBytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        )
    }
}

data class CacheStats(
    val taskCount: Int,
    val sizeBytes: Long
) {
    fun readableSize(): String {
        return when {
            sizeBytes < 1024 -> "$sizeBytes B"
            sizeBytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", sizeBytes / 1024.0)
            else -> String.format(java.util.Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024))
        }
    }
}

data class TaskCacheEntry(
    val taskName: String,
    val fingerprint: Fingerprint,
    val outputs: List<String>,
    val durationMs: Long,
    val timestamp: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("taskName", taskName)
        put("hash", fingerprint.hash)
        put("fileCount", fingerprint.fileCount)
        put("outputs", outputs.joinToString("|"))
        put("durationMs", durationMs)
        put("timestamp", timestamp)
    }

    companion object {
        fun fromJson(obj: JSONObject): TaskCacheEntry = TaskCacheEntry(
            taskName = obj.optString("taskName"),
            fingerprint = Fingerprint(
                hash = obj.optString("hash"),
                fileCount = obj.optInt("fileCount")
            ),
            outputs = obj.optString("outputs").split("|").filter { it.isNotBlank() },
            durationMs = obj.optLong("durationMs"),
            timestamp = obj.optLong("timestamp")
        )
    }
}
