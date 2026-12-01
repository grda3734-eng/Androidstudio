package com.codebloom.androidstudio.toolchain.installer

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.locks.ReentrantLock

/**
 * DiagnosticHistory — N
 * - record diagnostic (packageName)
 * - N
 * - packageName code
 * - 100 ring buffer)
 */
object DiagnosticHistory {

    private const val PREFS = "ide_diag_history"
    private const val KEY = "history"
    private const val MAX_RECORDS = 100

    data class Record(
        val timestamp: Long,
        val packageName: String,
        val code: String,
        val title: String,
        val severity: String,
        val category: String,
        val apkPath: String?
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("ts", timestamp)
            put("pkg", packageName)
            put("code", code)
            put("title", title)
            put("sev", severity)
            put("cat", category)
            put("apk", apkPath ?: "")
        }

        companion object {
            fun fromJson(o: JSONObject): Record = Record(
                timestamp = o.optLong("ts"),
                packageName = o.optString("pkg"),
                code = o.optString("code"),
                title = o.optString("title"),
                severity = o.optString("sev"),
                category = o.optString("cat"),
                apkPath = o.optString("apk").takeIf { it.isNotBlank() }
            )
        }
    }

    private val lock = ReentrantLock()

    fun record(context: Context, d: InstallDiagnostic, packageName: String, apkPath: String? = null) {
        lock.lock()
        try {
            val list = load(context).toMutableList()
            list.add(0, Record(
                timestamp = System.currentTimeMillis(),
                packageName = packageName,
                code = d.code,
                title = d.title,
                severity = d.severity.name,
                category = d.category.name,
                apkPath = apkPath
            ))
            while (list.size > MAX_RECORDS) list.removeAt(list.size - 1)
            save(context, list)
        } catch (e: Exception) {
            FileLogger.logError("DiagnosticHistory.record failed", e)
        } finally {
            lock.unlock()
        }
    }

    fun recent(context: Context, limit: Int = 20): List<Record> {
        lock.lock()
        try {
            return load(context).take(limit)
        } finally {
            lock.unlock()
        }
    }

    fun forPackage(context: Context, packageName: String, limit: Int = 10): List<Record> {
        lock.lock()
        try {
            return load(context).filter { it.packageName == packageName }.take(limit)
        } finally {
            lock.unlock()
        }
    }

    fun byCode(context: Context, code: String, limit: Int = 10): List<Record> {
        lock.lock()
        try {
            return load(context).filter { it.code == code }.take(limit)
        } finally {
            lock.unlock()
        }
    }

    fun clear(context: Context) {
        lock.lock()
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY).apply()
        } catch (_: Exception) { } finally {
            lock.unlock()
        }
    }

    fun stats(context: Context): Map<String, Int> {
        lock.lock()
        try {
            val list = load(context)
            val byCode = mutableMapOf<String, Int>()
            list.forEach { byCode[it.code] = (byCode[it.code] ?: 0) + 1 }
            return byCode.toMap()
        } finally {
            lock.unlock()
        }
    }

    private fun load(context: Context): List<Record> {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY, null) ?: return emptyList()
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull {
                try { Record.fromJson(arr.getJSONObject(it)) } catch (_: Exception) { null }
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun save(context: Context, list: List<Record>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, arr.toString()).apply()
        } catch (e: Exception) {
            FileLogger.logError("DiagnosticHistory.save failed", e)
        }
    }
}
