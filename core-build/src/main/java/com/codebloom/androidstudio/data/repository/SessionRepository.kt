package com.codebloom.androidstudio.data.repository

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * +
 */
data class ProjectSession(
    val openFiles: List<String> = emptyList(),
    val activeFile: String? = null
)

/**
 * SharedPreferences
 * - MAX_OPEN_FILES
 * -
 */
class SessionRepository(context: Context) {

    companion object {
        /** Maximum saved open tabs. Beyond this causes slowdown. */
        const val MAX_OPEN_FILES = 20

        private const val PREFS_NAME = "ide_project_sessions"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(projectPath: String): ProjectSession {
        return try {
            var raw = prefs.getString(key(projectPath), null)
            if (raw == null) {
                // FIX-BUG09 migration: read old hashCode-keyed session and
                // migrate to the new SHA-256 key so users don't lose their tabs.
                val old = prefs.getString(legacyKey(projectPath), null)
                if (old != null) {
                    try {
                        prefs.edit()
                            .putString(key(projectPath), old)
                            .remove(legacyKey(projectPath))
                            .apply()
                        raw = old
                    } catch (_: Exception) { }
                }
            }
            if (raw == null) return ProjectSession()
            val obj = JSONObject(raw)

            val filesArr = obj.optJSONArray("openFiles") ?: JSONArray()
            val files = mutableListOf<String>()
            for (i in 0 until filesArr.length()) {
                val p = filesArr.optString(i)
                if (p.isNotBlank()) files.add(p)
                if (files.size >= MAX_OPEN_FILES) break  // ← limit
            }

            val active = obj.optString("activeFile").takeIf { it.isNotBlank() }

            ProjectSession(openFiles = files, activeFile = active)
        } catch (e: Exception) {
            ProjectSession()
        }
    }

    fun save(projectPath: String, session: ProjectSession) {
        try {
            // ─── limit ───
            val files = session.openFiles.take(MAX_OPEN_FILES)

            val active = session.activeFile?.let { a ->
                if (a in files) a else files.firstOrNull()
            } ?: files.firstOrNull()

            val obj = JSONObject().apply {
                put("openFiles", JSONArray(files))
                put("activeFile", active ?: "")
                put("updatedAt", System.currentTimeMillis())
            }
            prefs.edit()
                .putString(key(projectPath), obj.toString())
                .apply()
        } catch (e: Exception) { /* silent */ }
    }

    fun clear(projectPath: String) {
        try {
            prefs.edit().remove(key(projectPath)).apply()
        } catch (e: Exception) { /* silent */ }
    }

    /**
     * orphan (
     */
    // FIX-BUG30: atomic throttle — prevents multiple concurrent refresh()
    // calls from all passing the throttle check before any writes the marker.
    private val pruneLock = Any()

    fun pruneOrphans(existingProjectPaths: List<String>) {
        synchronized(pruneLock) {
            try {
                val now = System.currentTimeMillis()
                val last = prefs.getLong("last_prune_ms", 0L)
                if (now - last < 24L * 3600 * 1000) return
                prefs.edit().putLong("last_prune_ms", now).apply()
            } catch (_: Exception) { }
        }
        try {
            val existing = existingProjectPaths.toSet()
            val all = prefs.all
            val editor = prefs.edit()
            var removed = 0

            val prefixes = HashSet<String>(existing.size * 2)
            for (projPath in existing) prefixes.add("$projPath/")

            for ((k, _) in all) {
                if (!k.startsWith("session_")) continue

                val raw = prefs.getString(k, null) ?: continue
                try {
                    val obj = JSONObject(raw)
                    val files = obj.optJSONArray("openFiles") ?: continue

                    var anyExists = false
                    for (i in 0 until files.length()) {
                        val p = files.optString(i)
                        if (p.isBlank()) continue
                        // FIX02: proper prefix match (p was mistakenly compared directly to prefixes)
                        if (p in existing || prefixes.any { p.startsWith(it) }) {
                            anyExists = true; break
                        }
                    }

                    if (!anyExists) {
                        editor.remove(k)
                        removed++
                    }
                } catch (e: Exception) { /* skip */ }
            }

            if (removed > 0) editor.apply()
        } catch (e: Exception) { /* silent */ }
    }

    // FIX-BUG09: use SHA-256 instead of String.hashCode(). The old 32-bit
    // hashCode collided easily ("Aa" == "BB"), silently mixing sessions
    // between two unrelated projects.
    private fun key(projectPath: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val hash = md.digest(projectPath.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "session_${hash.take(32)}"
    }

    private fun legacyKey(projectPath: String): String =
        "session_${projectPath.hashCode()}"
}
