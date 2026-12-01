package com.codebloom.androidstudio.domain.build.cache


import com.codebloom.androidstudio.domain.build.BuildEnvironment
import java.io.File
import java.security.MessageDigest

/**
 * Smart Clean
 *
 * بجای پاک کردن پوشه‌ی build در هر بیلد, فقط زمانی clean می‌کنیم که:
 *  - AndroidManifest.xml changed باشه
 *  - minSdk یا targetSdk changed باشه
 *  - packageName changed باشه
 */
class SmartClean(private val projectDir: File) {

    private val stateFile = File(projectDir, ".ide/smart-clean.state")

    data class State(
        val manifestHash: String,
        val minSdk: Int,
        val targetSdk: Int,
        val packageName: String,
        val moduleFingerprint: String = "",
        val javaVersion: String = "",
        val proguardHash: String = ""
    ) {
        fun serialize(): String =
            listOf(manifestHash, minSdk.toString(), targetSdk.toString(),
                   packageName, moduleFingerprint, javaVersion, proguardHash)
                .joinToString("||")

        companion object {
            fun deserialize(s: String): State? {
                val p = s.split("||")
                if (p.size < 4) return null
                return State(
                    manifestHash = p[0],
                    minSdk = p[1].toIntOrNull() ?: 0,
                    targetSdk = p[2].toIntOrNull() ?: 0,
                    packageName = p[3],
                    moduleFingerprint = p.getOrNull(4) ?: "",
                    javaVersion = p.getOrNull(5) ?: "",
                    proguardHash = p.getOrNull(6) ?: ""
                )
            }
        }
    }

    fun decide(env: BuildEnvironment): CleanDecision {
        val current = buildState(env)
        val old = readOld()

        if (old == null) {
            saveState(current)
            return CleanDecision.FirstBuild
        }

        val reasons = mutableListOf<String>()
        if (current.manifestHash != old.manifestHash)
            reasons.add("AndroidManifest.xml changed")
        if (current.minSdk != old.minSdk)
            reasons.add("minSdk: ${old.minSdk} → ${current.minSdk}")
        if (current.targetSdk != old.targetSdk)
            reasons.add("targetSdk: ${old.targetSdk} → ${current.targetSdk}")
        if (current.packageName != old.packageName)
            reasons.add("packageName changed")
        if (current.moduleFingerprint != old.moduleFingerprint)
            reasons.add("Module set changed")
        if (current.javaVersion != old.javaVersion)
            reasons.add("JavaVersion: " + old.javaVersion + " → " + current.javaVersion)
        if (current.proguardHash != old.proguardHash)
            reasons.add("ProGuard rules changed")

        saveState(current)

        return if (reasons.isEmpty()) CleanDecision.NotNeeded
        else CleanDecision.Needed(reasons)
    }

    private fun buildState(env: BuildEnvironment): State {
        val manifestHash = try {
            val md = MessageDigest.getInstance("MD5")
            md.update(env.manifest.readBytes())
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) { "err-${System.currentTimeMillis()}" }

        val packageName = try {
            val content = env.manifest.readText()
            val r = Regex("""package\s*=\s*"([^"]+)"""")
            r.find(content)?.groupValues?.get(1) ?: "unknown"
        } catch (e: Exception) { "unknown" }

        // Multi-module removed — no per-module fingerprint needed
        val moduleFp = ""

        val javaVersionStr = try { env.javaVersion.name } catch (_: Exception) { "" }

        val proguardHash = try {
            val files = listOf(
                File(env.projectDir, "app/proguard-rules.pro"),
                File(env.projectDir, "proguard-rules.pro")
            )
            val existing = files.filter { it.exists() && it.isFile && it.length() > 0 }
            if (existing.isEmpty()) ""
            else {
                val md = MessageDigest.getInstance("MD5")
                existing.sortedBy { it.absolutePath }.forEach { f ->
                    md.update(f.readBytes())
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }
        } catch (_: Exception) { "" }

        return State(manifestHash, env.minSdk, env.targetSdk, packageName,
                     moduleFp, javaVersionStr, proguardHash)
    }

    private fun readOld(): State? {
        if (!stateFile.exists()) return null
        return try { State.deserialize(stateFile.readText().trim()) } catch (e: Exception) { null }
    }

    private fun saveState(state: State) {
        try {
            stateFile.parentFile?.mkdirs()
            stateFile.writeText(state.serialize())
        } catch (e: Exception) { }
    }

    fun reset() { stateFile.delete() }
}

sealed class CleanDecision {
    object FirstBuild : CleanDecision()
    object NotNeeded : CleanDecision()
    data class Needed(val reasons: List<String>) : CleanDecision()
}
