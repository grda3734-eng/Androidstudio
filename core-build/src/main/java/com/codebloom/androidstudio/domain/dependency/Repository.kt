package com.codebloom.androidstudio.domain.dependency

import org.json.JSONObject

/**
 * Maven Repository
 * `priority` 1 =
 * artifact repo 1
 */
data class Repository(
    val id: String,
    val name: String,
    val url: String,
    val priority: Int = 10,
    val enabled: Boolean = true,
    val type: RepositoryType = RepositoryType.MAVEN
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        put("priority", priority)
        put("enabled", enabled)
        put("type", type.name)
    }

    companion object {
        fun fromJson(o: JSONObject): Repository = Repository(
            id = o.optString("id"),
            name = o.optString("name"),
            url = o.optString("url").let { if (it.endsWith("/")) it else "$it/" },
            priority = o.optInt("priority", 10),
            enabled = o.optBoolean("enabled", true),
            type = try {
                RepositoryType.valueOf(o.optString("type", "MAVEN"))
            } catch (_: Exception) { RepositoryType.MAVEN }
        )

        // ═══ Repository ═══
        val MAVEN_CENTRAL = Repository(
            id = "maven-central",
            name = "Maven Central",
            url = "https://repo1.maven.org/maven2/",
            priority = 1,
            type = RepositoryType.MAVEN
        )

        val GOOGLE_MAVEN = Repository(
            id = "google-maven",
            name = "Google Maven",
            url = "https://dl.google.com/dl/android/maven2/",
            priority = 2,
            type = RepositoryType.GOOGLE
        )

        val JITPACK = Repository(
            id = "jitpack",
            name = "JitPack",
            url = "https://jitpack.io/",
            priority = 3,
            type = RepositoryType.MAVEN
        )

        val DEFAULTS = listOf(MAVEN_CENTRAL, GOOGLE_MAVEN, JITPACK)
    }
}

enum class RepositoryType {
    MAVEN,
    GOOGLE,  // AAR POM
    CUSTOM
}
