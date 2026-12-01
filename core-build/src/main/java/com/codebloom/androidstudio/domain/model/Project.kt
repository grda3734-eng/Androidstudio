package com.codebloom.androidstudio.domain.model

import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.Repository
import org.json.JSONArray
import org.json.JSONObject

/**
 * Project
 *
 * ⚠️ multi-module
 * - app "app"
 * - modules primaryModuleId
 */
data class Project(
    val id: String,
    val name: String,
    val packageName: String,
    val path: String,
    val language: String = "java",
    val javaVersion: String = JavaVersion.DEFAULT.name,
    val minSdk: Int = 24,
    val targetSdk: Int = 34,
    val versionCode: Int = 1,
    val versionName: String = "1.0",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),

    val dependencies: List<DependencyRequest> = emptyList(),
    val customRepositories: List<Repository> = emptyList(),
    val useLegacyPackaging: Boolean = false,

    // ═══ Build Features ═══
    val viewBindingEnabled: Boolean = false
) {
    /** Path to the app module — always fixed */
    val appModuleRelativePath: String get() = "app"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("packageName", packageName)
        put("path", path)
        put("language", language)
        put("javaVersion", javaVersion)
        put("minSdk", minSdk)
        put("targetSdk", targetSdk)
        put("versionCode", versionCode)
        put("versionName", versionName)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)

        val depsArr = JSONArray()
        dependencies.forEach { depsArr.put(it.toJson()) }
        put("dependencies", depsArr)

        val reposArr = JSONArray()
        customRepositories.forEach { reposArr.put(it.toJson()) }
        put("customRepositories", reposArr)
        put("useLegacyPackaging", useLegacyPackaging)
        put("viewBindingEnabled", viewBindingEnabled)
    }

    companion object {
        fun fromJson(o: JSONObject): Project {
            val depsList = mutableListOf<DependencyRequest>()
            o.optJSONArray("dependencies")?.let { arr ->
                for (i in 0 until arr.length()) {
                    try { depsList.add(DependencyRequest.fromJson(arr.getJSONObject(i))) }
                    catch (_: Exception) { }
                }
            }
            val reposList = mutableListOf<Repository>()
            o.optJSONArray("customRepositories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    try { reposList.add(Repository.fromJson(arr.getJSONObject(i))) }
                    catch (_: Exception) { }
                }
            }
            return Project(
                id = o.optString("id"),
                name = o.optString("name"),
                packageName = o.optString("packageName"),
                path = o.optString("path"),
                language = o.optString("language", "java"),
                javaVersion = o.optString("javaVersion", JavaVersion.DEFAULT.name),
                minSdk = o.optInt("minSdk", 24),
                targetSdk = o.optInt("targetSdk", 34),
                versionCode = o.optInt("versionCode", 1),
                versionName = o.optString("versionName", "1.0").ifBlank { "1.0" },
                createdAt = o.optLong("createdAt", 0),
                updatedAt = o.optLong("updatedAt", 0),
                dependencies = depsList,
                customRepositories = reposList,
                useLegacyPackaging = o.optBoolean("useLegacyPackaging", false),
                viewBindingEnabled = o.optBoolean("viewBindingEnabled", false)
            )
        }
    }
}
