package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import org.json.JSONArray
import org.json.JSONObject

/**
 * GradleModuleParser — module files (Gradle Metadata)
 * `.module` (JSON)
 * (POM) variant-aware
 * ─── ───
 *   {
 *     "component": { "group": "...", "module": "...", "version": "..." },
 *     "variants": [
 *       {
 *         "name": "releaseApiElements",
 *         "attributes": {
 *           "org.gradle.usage": "java-api",
 *           "org.gradle.jvm.environment": "android"
 *         },
 *         "dependencies": [ ... ],
 *         "files": [ { "name": "lib-release.aar", "url": "..." } ]
 *       }
 *     ]
 *   }
 */
class GradleModuleParser {

    data class ModuleVariant(
        val name: String,
        val attributes: Map<String, String>,
        val dependencies: List<DependencyRequest>,
        val files: List<VariantFile>,
        val availableAt: String?,
        val constraints: List<DependencyRequest> = emptyList(),
        val capabilities: List<String> = emptyList()
    ) {
        fun isAndroidRuntime(): Boolean =
            attributes["org.gradle.jvm.environment"] == "android" &&
            attributes["org.gradle.usage"] == "java-runtime"

        fun isAndroidApi(): Boolean =
            attributes["org.gradle.jvm.environment"] == "android" &&
            attributes["org.gradle.usage"] == "java-api"

        fun isJvm(): Boolean =
            attributes["org.gradle.jvm.environment"] == "standard-jvm"
    }

    data class VariantFile(
        val name: String,
        val url: String,
        val size: Long,
        val sha1: String?,
        val sha256: String?,
        val sha512: String?
    )

    data class ParsedModule(
        val groupId: String,
        val artifactId: String,
        val version: String,
        val variants: List<ModuleVariant>
    ) {
        /** Best variant for Android runtime */
        fun bestAndroidRuntime(): ModuleVariant? =
            variants.firstOrNull { it.isAndroidRuntime() }
                ?: variants.firstOrNull { it.isAndroidApi() }
                ?: variants.firstOrNull { it.isJvm() }

        // FIX-FEATURE10-VARIANT-AWARE: pick variant whose API level fits the project's minSdk.
        // Gradle modules with multi-API-level variants (e.g. androidx.work) declare
        // "org.gradle.jvm.version" per variant. We pick the highest variant whose
        // API level <= project minSdk (never exceed device capability).
        fun bestVariantForSdk(projectMinSdk: Int): ModuleVariant? {
            val api = projectMinSdk.coerceAtLeast(1)

            // Try Android variants filtered by API level
            val androidVariants = variants.filter { it.isAndroidRuntime() || it.isAndroidApi() }
            if (androidVariants.isNotEmpty()) {
                val fitting = androidVariants
                    .filter { v ->
                        val vApi = v.attributes["org.gradle.jvm.version"]?.toIntOrNull() ?: 0
                        vApi == 0 || vApi <= api
                    }
                    .sortedByDescending { v ->
                        v.attributes["org.gradle.jvm.version"]?.toIntOrNull() ?: 0
                    }
                if (fitting.isNotEmpty()) return fitting.first()
                // If none fit, prefer lowest API variant (closest below minSdk)
                return androidVariants.sortedBy { v ->
                    v.attributes["org.gradle.jvm.version"]?.toIntOrNull() ?: Int.MAX_VALUE
                }.firstOrNull()
            }

            return null
        }

        /** All dependencies (deduplicated) */
        fun allDependencies(): List<DependencyRequest> {
            val best = bestAndroidRuntime() ?: return emptyList()
            return best.dependencies
        }
    }

    // ═══════════════════════════════════════════════════════════

    fun parse(json: String, availableAt: String? = null): ParsedModule? = try {
        val root = JSONObject(json)
        val component = root.optJSONObject("component") ?: return null
        val variantsArr = root.optJSONArray("variants") ?: JSONArray()

        val variants = mutableListOf<ModuleVariant>()
        for (i in 0 until variantsArr.length()) {
            val v = variantsArr.getJSONObject(i)
            variants.add(parseVariant(v, availableAt))
        }

        ParsedModule(
            groupId = component.optString("group"),
            artifactId = component.optString("module"),
            version = component.optString("version"),
            variants = variants
        )
    } catch (e: Exception) {
        FileLogger.logError("Module parse failed", e)
        null
    }

    private fun parseVariant(v: JSONObject, availableAt: String?): ModuleVariant {
        val attrs = mutableMapOf<String, String>()
        v.optJSONObject("attributes")?.let { a ->
            val keys = a.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                attrs[k] = a.optString(k)
            }
        }

        val deps = mutableListOf<DependencyRequest>()
        v.optJSONArray("dependencies")?.let { arr ->
            for (i in 0 until arr.length()) {
                val d = arr.getJSONObject(i)
                val versionObj = d.optJSONObject("version")
                val requires = versionObj?.optString("requires")?.takeIf { it.isNotBlank() }
                    ?: d.optString("version").takeIf { it.isNotBlank() }
                val strictly = versionObj?.optString("strictly")?.takeIf { it.isNotBlank() }
                val prefer = versionObj?.optString("prefer")?.takeIf { it.isNotBlank() }
                val rej = mutableListOf<String>()
                versionObj?.optJSONArray("reject")?.let { ra ->
                    for (j in 0 until ra.length()) {
                        ra.optString(j)?.takeIf { it.isNotBlank() }?.let { rej.add(it) }
                    }
                }
                val finalVer = strictly ?: requires ?: prefer
                if (finalVer.isNullOrBlank()) continue
                deps.add(DependencyRequest(
                    groupId = d.optString("group"),
                    artifactId = d.optString("module"),
                    version = finalVer,
                    strictly = strictly,
                    prefer = prefer,
                    reject = rej
                ))
            }
        }

        val constraints = mutableListOf<DependencyRequest>()
        v.optJSONArray("dependencyConstraints")?.let { arr ->
            for (i in 0 until arr.length()) {
                val k = arr.getJSONObject(i)
                val vObj = k.optJSONObject("version")
                val req = vObj?.optString("requires")?.takeIf { it.isNotBlank() }
                val str = vObj?.optString("strictly")?.takeIf { it.isNotBlank() }
                val prf = vObj?.optString("prefer")?.takeIf { it.isNotBlank() }
                val rj = mutableListOf<String>()
                vObj?.optJSONArray("reject")?.let { ra ->
                    for (j in 0 until ra.length()) {
                        ra.optString(j)?.takeIf { it.isNotBlank() }?.let { rj.add(it) }
                    }
                }
                val ver = str ?: req ?: prf
                if (ver.isNullOrBlank()) continue
                constraints.add(DependencyRequest(
                    groupId = k.optString("group"),
                    artifactId = k.optString("module"),
                    version = ver,
                    strictly = str,
                    prefer = prf,
                    reject = rj
                ))
            }
        }

        val caps = mutableListOf<String>()
        v.optJSONArray("capabilities")?.let { arr ->
            for (i in 0 until arr.length()) {
                val cp = arr.getJSONObject(i)
                val g = cp.optString("group")
                val n = cp.optString("name")
                val ver = cp.optString("version")
                if (g.isNotBlank() && n.isNotBlank()) {
                    caps.add("$g:$n" + (if (ver.isNotBlank()) ":$ver" else ""))
                }
            }
        }

        val files = mutableListOf<VariantFile>()
        v.optJSONArray("files")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.getJSONObject(i)
                files.add(VariantFile(
                    name = f.optString("name"),
                    url = f.optString("url"),
                    size = f.optLong("size"),
                    sha1 = f.optString("sha1").takeIf { it.isNotBlank() },
                    sha256 = f.optString("sha256").takeIf { it.isNotBlank() },
                    sha512 = f.optString("sha512").takeIf { it.isNotBlank() }
                ))
            }
        }

        return ModuleVariant(
            name = v.optString("name"),
            attributes = attrs,
            dependencies = deps,
            files = files,
            availableAt = availableAt,
            constraints = constraints,
            capabilities = caps
        )
    }
}
