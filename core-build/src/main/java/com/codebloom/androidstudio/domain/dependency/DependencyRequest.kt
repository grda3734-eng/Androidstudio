package com.codebloom.androidstudio.domain.dependency


import org.json.JSONObject

data class DependencyRequest(
    val groupId: String,
    val artifactId: String,
    val version: String,
    val classifier: String? = null,
    val type: String? = null,
    val scope: Scope = Scope.COMPILE,
    val optional: Boolean = false,
    val exclusions: List<Pair<String, String>> = emptyList(),
    val strictly: String? = null,
    val prefer: String? = null,
    val reject: List<String> = emptyList()
) {
    val key: String get() = "$groupId:$artifactId"
    val classifierKey: String get() =
        if (classifier.isNullOrBlank()) key else "$groupId:$artifactId:$classifier"
    val coordinate: String get() = buildString {
        append(groupId).append(':').append(artifactId).append(':').append(version)
        if (!classifier.isNullOrBlank()) append(':').append(classifier)
        if (!type.isNullOrBlank()) append('@').append(type)
    }
    val fullKey: String get() = classifierKey

    fun toJson(): JSONObject = JSONObject().apply {
        put("groupId", groupId); put("artifactId", artifactId)
        put("version", version); put("classifier", classifier ?: "")
        put("type", type ?: ""); put("scope", scope.name)
        strictly?.let { put("strictly", it) }
        prefer?.let { put("prefer", it) }
        if (reject.isNotEmpty()) {
            val arr = org.json.JSONArray()
            reject.forEach { arr.put(it) }
            put("reject", arr)
        }
    }

    companion object {
        fun fromJson(o: JSONObject): DependencyRequest {
            val rej = mutableListOf<String>()
            o.optJSONArray("reject")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i)?.takeIf { it.isNotBlank() }?.let { rej.add(it) }
                }
            }
            return DependencyRequest(
                groupId = o.optString("groupId"),
                artifactId = o.optString("artifactId"),
                version = o.optString("version"),
                classifier = o.optString("classifier").takeIf { it.isNotBlank() },
                type = o.optString("type").takeIf { it.isNotBlank() },
                scope = try { Scope.valueOf(o.optString("scope", "COMPILE")) }
                        catch (_: Exception) { Scope.COMPILE },
                strictly = o.optString("strictly").takeIf { it.isNotBlank() },
                prefer = o.optString("prefer").takeIf { it.isNotBlank() },
                reject = rej
            )
        }
        fun parse(coordinate: String): DependencyRequest? {
            val t = coordinate.trim()
            if (t.isBlank()) return null
            val atIdx = t.lastIndexOf('@')
            val base = if (atIdx > 0) t.substring(0, atIdx) else t
            val type = if (atIdx > 0) t.substring(atIdx + 1).takeIf { it.isNotBlank() } else null
            val p = base.split(":")
            if (p.size < 3) return null
            val g = p[0].trim(); val a = p[1].trim(); val v = p[2].trim()
            if (g.isBlank() || a.isBlank() || v.isBlank()) return null
            val cls = p.getOrNull(3)?.trim()?.takeIf { it.isNotBlank() }
            return DependencyRequest(g, a, v, cls, type)
        }
    }
}
