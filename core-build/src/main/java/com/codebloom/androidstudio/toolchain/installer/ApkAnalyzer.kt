package com.codebloom.androidstudio.toolchain.installer

import com.codebloom.androidstudio.common.logger.FileLogger
import net.dongliu.apk.parser.ApkFile
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * ApkAnalyzer — APK
 * apk-parser manifest
 * reflection APIoptional apk-parser
 * features, activities, debuggable, ...)
 */
object ApkAnalyzer {

    data class DexInfo(val name: String, val sizeBytes: Long)

    data class SignatureInfo(
        val scheme: ApkVerificationResult.SignatureScheme,
        val signers: List<String>,
        val fingerprints: List<String>
    )

    data class Analysis(
        val file: File,
        val sizeBytes: Long,

        val packageName: String,
        val versionCode: Long,
        val versionName: String,
        val minSdk: Int,
        val targetSdk: Int,

        val permissions: List<String>,
        val features: List<String>,
        val activities: List<String>,
        val services: List<String>,
        val receivers: List<String>,
        val providers: List<String>,

        val debuggable: Boolean,
        val allowBackup: Boolean,
        val usesCleartextTraffic: Boolean,
        val testOnly: Boolean,

        val dexFiles: List<DexInfo>,
        val nativeLibs: Map<String, Int>,
        val resourcesCount: Int,
        val assetsCount: Int,

        val signature: SignatureInfo,

        val warnings: List<String>,
        val errors: List<String>
    ) {
        val isMultiDex: Boolean get() = dexFiles.size > 1
        val hasNativeLibs: Boolean get() = nativeLibs.isNotEmpty()
        val isDebug: Boolean get() = debuggable || testOnly
        val totalDexBytes: Long get() = dexFiles.sumOf { it.sizeBytes }

        fun summary(): String = buildString {
            appendLine("Package:   $packageName")
            appendLine("Version:   $versionName ($versionCode)")
            appendLine("SDK:       min=$minSdk target=$targetSdk")
            appendLine("Dex:       ${dexFiles.size} files, ${totalDexBytes / 1024} KB")
            if (hasNativeLibs) {
                appendLine("Native:    ${nativeLibs.entries.joinToString { "${it.key}(${it.value})" }}")
            }
            appendLine("Signature: ${signature.scheme}")
            appendLine("Flags:     debug=$debuggable backup=$allowBackup cleartext=$usesCleartextTraffic testOnly=$testOnly")
        }.trimEnd()
    }

    fun analyze(apk: File): Analysis? {
        if (!apk.exists() || !apk.isFile) {
            FileLogger.log("ApkAnalyzer: file not found")
            return null
        }
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        // ─── Phase 1: apk-parser (manifest) ───
        var packageName = ""
        var versionCode = 0L
        var versionName = ""
        var minSdk = 0
        var targetSdk = 0
        val permissions = mutableListOf<String>()
        val features = mutableListOf<String>()
        val activities = mutableListOf<String>()
        val services = mutableListOf<String>()
        val receivers = mutableListOf<String>()
        val providers = mutableListOf<String>()
        var debuggable = false
        var allowBackup = false
        var usesCleartextTraffic = false
        var testOnly = false

        try {
            ApkFile(apk).use { apkFile ->
                val meta = apkFile.apkMeta

                packageName = safeString(meta, "getPackageName").orEmpty()

                // versionCode — String Long
                versionCode = try {
                    val raw = callAny(meta, "getVersionCode")
                    when (raw) {
                        null -> 0L
                        is Number -> raw.toLong()
                        else -> raw.toString().toLongOrNull() ?: 0L
                    }
                } catch (_: Exception) { 0L }

                versionName = safeString(meta, "getVersionName").orEmpty()

                minSdk = try {
                    val raw = callAny(meta, "getMinSdkVersion")
                    when (raw) {
                        null -> 0
                        is Number -> raw.toInt()
                        else -> raw.toString().toIntOrNull() ?: 0
                    }
                } catch (_: Exception) { 0 }

                targetSdk = try {
                    val raw = callAny(meta, "getTargetSdkVersion")
                    when (raw) {
                        null -> 0
                        is Number -> raw.toInt()
                        else -> raw.toString().toIntOrNull() ?: 0
                    }
                } catch (_: Exception) { 0 }

                // Permissions
                try {
                    val m = meta.javaClass.getMethod("getUsesPermissions")
                    @Suppress("UNCHECKED_CAST")
                    (m.invoke(meta) as? List<Any>)?.forEach { p ->
                        p.toString().let { if (it.isNotBlank()) permissions.add(it) }
                    }
                } catch (_: Exception) { }

                // Features
                extractComponentNames(meta, "getUsesFeatures", features)
                // Activities
                extractComponentNames(meta, "getActivities", activities)
                // Services
                extractComponentNames(meta, "getServices", services)
                // Receivers
                extractComponentNames(meta, "getReceivers", receivers)
                // Providers
                extractComponentNames(meta, "getProviders", providers)

                // Booleans via reflection (isDebuggable / isAllowBackup)
                debuggable = readBoolean(meta, "isDebuggable", false)
                allowBackup = readBoolean(meta, "isAllowBackup", false)
                testOnly = readBoolean(meta, "isTestOnly", false)

                // cleartext (may not exist)
                usesCleartextTraffic = readBoolean(meta, "isUsesCleartextTraffic", false)
            }
        } catch (e: Throwable) {
            errors.add("apk-parser: ${e.message}")
            FileLogger.logError("ApkAnalyzer parse failed", e)
        }

        // ─── Phase 2: ZIP inspection ───
        val dexFiles = mutableListOf<DexInfo>()
        val nativeLibs = mutableMapOf<String, Int>()
        var resourcesCount = 0
        var assetsCount = 0
        var hasV1Sig = false

        try {
            ZipFile(apk).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val name = e.name
                    when {
                        name.startsWith("classes") && name.endsWith(".dex") ->
                            dexFiles.add(DexInfo(name, e.size.coerceAtLeast(0)))
                        name.startsWith("lib/") -> {
                            val parts = name.split("/")
                            if (parts.size >= 3) {
                                val abi = parts[1]
                                nativeLibs[abi] = (nativeLibs[abi] ?: 0) + 1
                            }
                        }
                        name.startsWith("res/") && !e.isDirectory -> resourcesCount++
                        name.startsWith("assets/") && !e.isDirectory -> assetsCount++
                        name.startsWith("META-INF/") && (
                            name.endsWith(".SF") || name.endsWith(".RSA") ||
                            name.endsWith(".DSA") || name.endsWith(".EC")
                        ) -> hasV1Sig = true
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("ZIP: ${e.message}")
        }

        // ─── Phase 3: Signature detection ───
        val hasV2Sig = ApkVerifier.detectV2Signature(apk)
        val scheme = when {
            hasV1Sig && hasV2Sig -> ApkVerificationResult.SignatureScheme.V1_V2
            hasV2Sig -> ApkVerificationResult.SignatureScheme.V2_ONLY
            hasV1Sig -> ApkVerificationResult.SignatureScheme.V1_ONLY
            else -> ApkVerificationResult.SignatureScheme.NONE
        }
        val fingerprints = extractFingerprints(apk)

        // ─── Heuristic warnings ───
        if (minSdk == 0) warnings.add("minSdkVersion missing from manifest")
        if (targetSdk == 0) warnings.add("targetSdkVersion missing from manifest")
        if (targetSdk > 0 && targetSdk < 31) {
            warnings.add("targetSdk=$targetSdk is outdated (Play Store requires 33+)")
        }
        if (debuggable) warnings.add("APK is debuggable")
        if (usesCleartextTraffic) warnings.add("cleartextTraffic is allowed")
        // [MM_V1_APK_ANALYZER_EXPORTED]
        if (targetSdk >= 31) {
            warnings.add("targetSdk=$targetSdk — ensure every component with " +
                "an intent-filter declares android:exported")
        }
        if (dexFiles.isEmpty()) errors.add("classes.dex is missing")
        if (scheme == ApkVerificationResult.SignatureScheme.NONE) errors.add("APK is not signed")

        return Analysis(
            file = apk,
            sizeBytes = apk.length(),
            packageName = packageName,
            versionCode = versionCode,
            versionName = versionName,
            minSdk = minSdk,
            targetSdk = targetSdk,
            permissions = permissions,
            features = features,
            activities = activities,
            services = services,
            receivers = receivers,
            providers = providers,
            debuggable = debuggable,
            allowBackup = allowBackup,
            usesCleartextTraffic = usesCleartextTraffic,
            testOnly = testOnly,
            dexFiles = dexFiles.sortedBy { it.name },
            nativeLibs = nativeLibs.toMap(),
            resourcesCount = resourcesCount,
            assetsCount = assetsCount,
            signature = SignatureInfo(scheme, emptyList(), fingerprints),
            warnings = warnings,
            errors = errors
        )
    }

    // ═══════════════════════════════════════════════════════════
    //  Reflection helpers (survives apk-parser API changes)
    // ═══════════════════════════════════════════════════════════

    private fun safeString(target: Any, getter: String): String? = try {
        val m = target.javaClass.getMethod(getter)
        m.invoke(target)?.toString()
    } catch (_: Exception) { null }

    private fun callAny(target: Any, getter: String): Any? = try {
        val m = target.javaClass.getMethod(getter)
        m.invoke(target)
    } catch (_: Exception) { null }

    private fun readBoolean(target: Any, getter: String, default: Boolean): Boolean = try {
        val m = target.javaClass.getMethod(getter)
        m.invoke(target) as? Boolean ?: default
    } catch (_: Exception) { default }

    /**
     * list getter
     * apk-parser shape activities/services/
     */
    private fun extractComponentNames(
        meta: Any,
        listGetter: String,
        target: MutableList<String>
    ) {
        try {
            val getter = meta.javaClass.getMethod(listGetter)
            @Suppress("UNCHECKED_CAST")
            val list = getter.invoke(meta) as? List<*> ?: return

            for (item in list) {
                if (item == null) continue
                // getName()
                val name = try {
                    val m = item.javaClass.getMethod("getName")
                    m.invoke(item) as? String
                } catch (_: Exception) {
                    // getName toString
                    try {
                        item.javaClass.getMethod("toString").invoke(item) as? String
                    } catch (_: Exception) { null }
                }
                if (!name.isNullOrBlank() && name != "null") {
                    target.add(name)
                }
            }
        } catch (_: Exception) { }
    }

    // ═══════════════════════════════════════════════════════════
    //  Signature fingerprints
    // ═══════════════════════════════════════════════════════════

    private fun extractFingerprints(apk: File): List<String> {
        return try {
            val verifier = com.android.apksig.ApkVerifier.Builder(apk).build()
            val result = verifier.verify() ?: return emptyList()

            // result.signers — reflection
            val signers = try {
                val m = result.javaClass.getMethod("getSigners")
                @Suppress("UNCHECKED_CAST")
                m.invoke(result) as? List<Any> ?: emptyList()
            } catch (_: Exception) { emptyList() }

            val certs = mutableListOf<java.security.cert.X509Certificate>()
            for (signer in signers) {
                try {
                    val m = signer.javaClass.getMethod("getCertificates")
                    @Suppress("UNCHECKED_CAST")
                    val list = m.invoke(signer) as? List<Any> ?: continue
                    for (c in list) {
                        if (c is java.security.cert.X509Certificate) certs.add(c)
                    }
                } catch (_: Exception) { }
            }

            certs.map { cert ->
                val md = MessageDigest.getInstance("SHA-256")
                md.digest(cert.encoded).joinToString(":") { "%02X".format(it) }
            }
        } catch (_: Throwable) { emptyList() }
    }
}
