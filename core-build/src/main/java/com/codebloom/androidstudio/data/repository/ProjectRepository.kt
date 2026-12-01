package com.codebloom.androidstudio.data.repository


import android.content.Context
import com.codebloom.androidstudio.common.Constants
import com.codebloom.androidstudio.common.ext.projectsDir
import com.codebloom.androidstudio.domain.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

class ProjectRepository(private val context: Context) {

    private val sessionRepo = SessionRepository(context)

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val loaded = loadAll()
        _projects.value = loaded
        // FIX-BUG30: don't block refresh() on pruneOrphans — it iterates ALL
        // SharedPreferences entries and can take 100ms+ for users with many
        // projects. Move it off the critical path so Dashboard updates instantly.
        try {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                try { sessionRepo.pruneOrphans(loaded.map { it.path }) } catch (_: Exception) { }
            }
        } catch (_: Exception) { }
    }

    fun loadAll(): List<Project> {
        val root = context.projectsDir
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { readProject(it) }
            ?.sortedByDescending { it.updatedAt }
            ?: emptyList()
    }

    suspend fun save(project: Project) = withContext(Dispatchers.IO) {
        val dir = File(project.path)
        if (!dir.exists()) dir.mkdirs()
        val ideDir = File(dir, Constants.DIR_IDE_META).apply { mkdirs() }
        val file = File(ideDir, Constants.FILE_PROJECT_JSON)
        writeAtomic(file, project.toJson().toString())
        val updated = _projects.value.toMutableList()
        val idx = updated.indexOfFirst { it.id == project.id }
        if (idx >= 0) updated[idx] = project else updated.add(project)
        _projects.value = updated.sortedByDescending { it.updatedAt }
    }

    suspend fun delete(project: Project) = withContext(Dispatchers.IO) {
        try { sessionRepo.clear(project.path) } catch (_: Exception) { }
        File(project.path).deleteRecursively()
        refresh()
    }

    suspend fun rename(project: Project, newName: String) = withContext(Dispatchers.IO) {
        val oldDir = File(project.path)
        val newDir = File(context.projectsDir, newName)
        if (!oldDir.renameTo(newDir)) {
            throw IllegalStateException(
                "Failed to rename project folder: ${oldDir.name} -> ${newDir.name}"
            )
        }
        val oldPath = project.path
        val newPath = newDir.absolutePath
        try {
            val oldSession = sessionRepo.load(oldPath)
            if (oldSession.openFiles.isNotEmpty()) {
                val migrated = oldSession.openFiles.map { p ->
                    if (p.startsWith(oldPath)) newPath + p.removePrefix(oldPath) else p
                }
                val migratedActive = oldSession.activeFile?.let { p ->
                    if (p.startsWith(oldPath)) newPath + p.removePrefix(oldPath) else p
                }
                sessionRepo.save(newPath, ProjectSession(migrated, migratedActive))
            }
            sessionRepo.clear(oldPath)
        } catch (_: Exception) { }

        val updated = project.copy(
            name = newName,
            path = newPath,
            updatedAt = System.currentTimeMillis()
        )
        save(updated)
        refresh()
    }

    private fun readProject(dir: File): Project? {
        val file = File(dir, "${Constants.DIR_IDE_META}/${Constants.FILE_PROJECT_JSON}")
        if (!file.exists()) return null
        return try {
            val loaded = Project.fromJson(JSONObject(file.readText()))
            if (loaded.path != dir.absolutePath) loaded.copy(path = dir.absolutePath) else loaded
        } catch (_: Exception) { null }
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
