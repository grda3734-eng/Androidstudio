package com.codebloom.androidstudio.data.dependency

import android.content.Context
import com.codebloom.androidstudio.domain.dependency.Repository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * repository
 * - Maven CentralGoogle MavenJitPack
 * - //
 * - priority
 * - SharedPreferences
 */
class RepositoryManager(context: Context) {

    private val prefs = context.getSharedPreferences("ide_deps_repos", Context.MODE_PRIVATE)

    private val _repositories = MutableStateFlow<List<Repository>>(emptyList())
    val repositories: StateFlow<List<Repository>> = _repositories.asStateFlow()

    init { load() }

    // ═══════════════════════════════════════════════════════════
    //  Read
    // ═══════════════════════════════════════════════════════════

    // FIX-21: cached sorted list; invalidated on mutation
    @Volatile private var _activeCache: List<Repository>? = null

    /** Active repositories ordered by priority. */
    fun active(): List<Repository> {
        _activeCache?.let { return it }
        val fresh = _repositories.value.filter { it.enabled }.sortedBy { it.priority }
        _activeCache = fresh
        return fresh
    }

    /** All repositories (for UI). */
    fun all(): List<Repository> =
        _repositories.value.sortedBy { it.priority }

    fun get(id: String): Repository? =
        _repositories.value.find { it.id == id }

    // ═══════════════════════════════════════════════════════════
    //  Write
    // ═══════════════════════════════════════════════════════════

    fun add(repo: Repository): Boolean {
        if (_repositories.value.any { it.id == repo.id }) return false
        _repositories.value = _repositories.value + repo
        save()
        return true
    }

    fun addCustom(name: String, url: String): Repository {
        val normalizedUrl = if (url.endsWith("/")) url else "$url/"
        val id = "custom-${System.currentTimeMillis()}"
        val maxPriority = _repositories.value.maxOfOrNull { it.priority } ?: 10
        val repo = Repository(
            id = id,
            name = name.trim(),
            url = normalizedUrl,
            priority = maxPriority + 1,
            enabled = true
        )
        _repositories.value = _repositories.value + repo
        save()
        return repo
    }

    fun remove(id: String): Boolean {
        val repo = get(id) ?: return false
        if (repo.id in DEFAULT_IDS) return false  //
        _repositories.value = _repositories.value.filter { it.id != id }
        save()
        return true
    }

    fun setEnabled(id: String, enabled: Boolean) {
        _repositories.value = _repositories.value.map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        save()
    }

    fun updatePriority(id: String, priority: Int) {
        _repositories.value = _repositories.value.map {
            if (it.id == id) it.copy(priority = priority.coerceAtLeast(1)) else it
        }
        save()
    }

    /** Move in order — swap with neighbor. */
    fun moveUp(id: String) {
        val sorted = all()
        val idx = sorted.indexOfFirst { it.id == id }
        if (idx <= 0) return
        val above = sorted[idx - 1]
        val current = sorted[idx]
        // swap priorities
        val newAboveP = current.priority
        val newCurrentP = above.priority
        _repositories.value = _repositories.value.map {
            when (it.id) {
                above.id -> it.copy(priority = newAboveP)
                current.id -> it.copy(priority = newCurrentP)
                else -> it
            }
        }
        save()
    }

    fun moveDown(id: String) {
        val sorted = all()
        val idx = sorted.indexOfFirst { it.id == id }
        if (idx < 0 || idx >= sorted.size - 1) return
        val below = sorted[idx + 1]
        val current = sorted[idx]
        val newBelowP = current.priority
        val newCurrentP = below.priority
        _repositories.value = _repositories.value.map {
            when (it.id) {
                below.id -> it.copy(priority = newBelowP)
                current.id -> it.copy(priority = newCurrentP)
                else -> it
            }
        }
        save()
    }

    fun resetToDefaults() {
        _repositories.value = Repository.DEFAULTS
        save()
    }

    // ═══════════════════════════════════════════════════════════
    //  Persistence
    // ═══════════════════════════════════════════════════════════

    private fun load() {
        val raw = prefs.getString(KEY_REPOS, null)
        if (raw.isNullOrBlank()) {
            _repositories.value = Repository.DEFAULTS
            save()
            return
        }
        try {
            val arr = JSONArray(raw)
            val list = mutableListOf<Repository>()
            for (i in 0 until arr.length()) {
                list.add(Repository.fromJson(arr.getJSONObject(i)))
            }
            _repositories.value = if (list.isEmpty()) Repository.DEFAULTS else list
        } catch (_: Exception) {
            _repositories.value = Repository.DEFAULTS
        }
    }

    private fun save() {
        _activeCache = null // FIX-21
        try {
            val arr = JSONArray()
            _repositories.value.forEach { arr.put(it.toJson()) }
            prefs.edit().putString(KEY_REPOS, arr.toString()).apply()
        } catch (_: Exception) { }
    }

    companion object {
        private const val KEY_REPOS = "repositories"
        private val DEFAULT_IDS = setOf("maven-central", "google-maven", "jitpack")
    }
}
