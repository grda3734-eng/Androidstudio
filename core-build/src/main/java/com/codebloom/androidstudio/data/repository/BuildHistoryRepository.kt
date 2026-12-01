package com.codebloom.androidstudio.data.repository


import android.content.Context
import com.codebloom.androidstudio.common.Constants
import com.codebloom.androidstudio.domain.model.BuildVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BuildRecord(
    val projectId: String,
    val success: Boolean,
    val message: String,
    val timestamp: Long,
    val variant: BuildVariant = BuildVariant.DEBUG
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("projectId", projectId)
        put("success", success)
        put("message", message)
        put("timestamp", timestamp)
        put("variant", variant.name)
    }

    companion object {
        fun fromJson(o: JSONObject): BuildRecord = BuildRecord(
            projectId = o.optString("projectId"),
            success = o.optBoolean("success"),
            message = o.optString("message"),
            timestamp = o.optLong("timestamp"),
            variant = try {
                BuildVariant.valueOf(o.optString("variant", "DEBUG"))
            } catch (_: Exception) { BuildVariant.DEBUG }
        )
    }
}

class BuildHistoryRepository(private val context: Context) {

    private val file: File
        get() = File(context.filesDir, Constants.FILE_RECENT_BUILDS)

    private val _records = MutableStateFlow<List<BuildRecord>>(emptyList())
    val records: StateFlow<List<BuildRecord>> = _records.asStateFlow()

    init { load() }

    private fun load() {
        try {
            if (!file.exists()) { _records.value = emptyList(); return }
            val arr = JSONArray(file.readText())
            val list = mutableListOf<BuildRecord>()
            for (i in 0 until arr.length()) list.add(BuildRecord.fromJson(arr.getJSONObject(i)))
            _records.value = list.sortedByDescending { it.timestamp }.take(20)
        } catch (e: Exception) { _records.value = emptyList() }
    }

    private fun pruneOld() {
        try {
            val cutoff = System.currentTimeMillis() - 7L * 24 * 3600_000
            val pruned = _records.value.filter { it.timestamp >= cutoff }
            if (pruned.size != _records.value.size) _records.value = pruned
        } catch (_: Exception) { }
    }

    suspend fun record(record: BuildRecord) = withContext(Dispatchers.IO) {
        // FIX-25: prune entries older than 7 days
        pruneOld()
        val list = (_records.value + record).sortedByDescending { it.timestamp }.take(20)
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        writeAtomic(file, arr.toString())
        _records.value = list
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        _records.value = emptyList()
    }

    /**
     * P0-FIX: atomic file write — writes to .tmp then renames.
     * Prevents data corruption if the process is killed mid-write.
     */
    private fun writeAtomic(target: java.io.File, content: String) {
        val tmp = java.io.File(target.parentFile, target.name + ".tmp")
        try {
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            try { tmp.delete() } catch (_: Exception) { }
            throw e
        }
    }
}
