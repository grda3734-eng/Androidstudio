package com.codebloom.androidstudio.toolchain.r8

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.MavenVersion
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DynamicRuleGenerator v2 — VERSION-AWARE FALLBACK
 *
 * Philosophy (v1 → v2):
 *  v1: filename-based hardcoded registry → simple but bloat.
 *  v2: version-aware. If a JAR ships embedded rules AND version >= library's
 *      official embedded-rules threshold, hardcoded fallback is skipped.
 *      Otherwise both are applied (safe-by-default).
 *
 * Decision matrix:
 *  ┌──────────────────┬───────────────┬────────────────────────┐
 *  │ JAR has rules?   │ Version check │ Action                 │
 *  ├──────────────────┼───────────────┼────────────────────────┤
 *  │ ❌ none          │ —             │ FALLBACK (hardcoded)   │
 *  │ ✅ yes           │ v >= threshold│ EMBEDDED_ONLY (skip)   │
 *  │ ✅ yes           │ v < threshold │ FALLBACK (both applied)│
 *  │ ✅ yes           │ unknown / null│ FALLBACK (both, safe)  │
 *  └──────────────────┴───────────────┴────────────────────────┘
 */
object DynamicRuleGenerator {

    private data class RuleSpec(
        val id: String,
        val check: (String) -> Boolean,
        val rules: String,
        val minVersionWithEmbeddedRules: String? = null
    )

    private val RULE_REGISTRY = listOf(
        RuleSpec(
            id = "gson",
            check = { it.contains("gson") && !it.contains("retrofit") },
            rules = """
                -keepattributes Signature
                -keepattributes RuntimeVisibleAnnotations,AnnotationDefault
                -if class com.google.gson.reflect.TypeToken
                -keep,allowobfuscation class com.google.gson.reflect.TypeToken
                -keep,allowobfuscation class * extends com.google.gson.reflect.TypeToken
                -keep,allowobfuscation,allowoptimization @com.google.gson.annotations.JsonAdapter class *
                -keepclassmembers,allowobfuscation class * {
                  @com.google.gson.annotations.Expose <fields>;
                  @com.google.gson.annotations.JsonAdapter <fields>;
                  @com.google.gson.annotations.Since <fields>;
                  @com.google.gson.annotations.Until <fields>;
                }
                -keepclassmembers class * extends com.google.gson.TypeAdapter { <init>(); }
                -keepclassmembers class * implements com.google.gson.TypeAdapterFactory { <init>(); }
                -keepclassmembers class * implements com.google.gson.JsonSerializer { <init>(); }
                -keepclassmembers class * implements com.google.gson.JsonDeserializer { <init>(); }
                -if class *
                -keepclasseswithmembers,allowobfuscation class <1> {
                  @com.google.gson.annotations.SerializedName <fields>;
                }
                -if class * {
                  @com.google.gson.annotations.SerializedName <fields>;
                }
                -keepclassmembers,allowobfuscation,allowoptimization class <1> {
                  <init>();
                }
            """.trimIndent(),
            minVersionWithEmbeddedRules = "2.11.0"
        ),
        RuleSpec(
            id = "retrofit",
            check = { it.contains("retrofit") },
            rules = """
                -keepattributes Signature, InnerClasses, EnclosingMethod
                -keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault
                -keepclassmembers,allowshrinking,allowobfuscation interface * {
                    @retrofit2.http.* <methods>;
                }
                -dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
                -dontwarn javax.annotation.**
                -dontwarn kotlin.Unit
                -dontwarn retrofit2.KotlinExtensions
                -dontwarn retrofit2.KotlinExtensions${'$'}*
                -if interface * { @retrofit2.http.* <methods>; }
                -keep,allowobfuscation interface <1>
                -if interface * { @retrofit2.http.* <methods>; }
                -keep,allowobfuscation interface * extends <1>
                -keep,allowobfuscation interface * extends retrofit2.RetrofitService
                -keep,allowoptimization,allowshrinking,allowobfuscation class kotlin.coroutines.Continuation
                -if interface * { @retrofit2.http.* public *** *(...); }
                -keep,allowoptimization,allowshrinking,allowobfuscation class <3>
                -keep,allowoptimization,allowshrinking,allowobfuscation class retrofit2.Response
            """.trimIndent(),
            minVersionWithEmbeddedRules = "2.9.0"
        ),
        RuleSpec(
            id = "okhttp",
            check = { it.contains("okhttp") },
            rules = """
                -dontwarn javax.annotation.**
                -keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase
                -dontwarn org.codehaus.mojo.animal_sniffer.*
                -dontwarn okhttp3.internal.platform.**
                -dontwarn org.conscrypt.**
                -dontwarn org.bouncycastle.**
                -dontwarn org.openjsse.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = "4.11.0"
        ),
        RuleSpec(
            id = "moshi",
            check = { it.contains("moshi") },
            rules = """
                -dontwarn javax.annotation.**
                -keepclasseswithmembers class * { @com.squareup.moshi.* <methods>; }
                -keep @com.squareup.moshi.JsonQualifier @interface *
                -keepclassmembers @com.squareup.moshi.JsonClass class * extends java.lang.Enum {
                    <fields>;
                    **[] values();
                }
                -keepclassmembers class com.squareup.moshi.internal.Util {
                    private static java.lang.String getKotlinMetadataClassName();
                }
                -keepclassmembers class * {
                  @com.squareup.moshi.FromJson <methods>;
                  @com.squareup.moshi.ToJson <methods>;
                }
            """.trimIndent(),
            minVersionWithEmbeddedRules = "1.7.0"
        ),
        RuleSpec(
            id = "coil",
            check = { it.contains("coil") },
            rules = """
                -keep class coil.** { *; }
                -dontwarn coil.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = "1.0.0"
        ),
        RuleSpec(
            id = "eventbus",
            check = { it.contains("eventbus") },
            rules = """
                -keepclassmembers class * { @org.greenrobot.eventbus.Subscribe <methods>; }
                -keep enum org.greenrobot.eventbus.ThreadMode { *; }
                -keepclassmembers class * extends org.greenrobot.eventbus.util.ThrowableFailureEvent {
                    <init>(java.lang.Throwable);
                }
            """.trimIndent(),
            minVersionWithEmbeddedRules = "3.3.0"
        ),
        RuleSpec(
            id = "glide",
            check = { it.contains("glide") },
            rules = """
                -keep public class * implements com.bumptech.glide.module.GlideModule
                -keep class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }
                -keep public enum com.bumptech.glide.load.ImageHeaderParser${'$'}** {
                  **[] ${'$'}VALUES;
                  public *;
                }
                -keep class com.bumptech.glide.load.data.ParcelFileDescriptorRewinder${'$'}InternalRewinder {
                  *** rewind();
                }
            """.trimIndent(),
            minVersionWithEmbeddedRules = "4.0.0"
        ),
        RuleSpec(
            id = "rxjava2",
            check = { it.contains("rxjava") && it.contains("2.") },
            rules = """
                -keep class io.reactivex.** { *; }
                -dontwarn io.reactivex.**
                -dontwarn java.util.concurrent.Flow*
            """.trimIndent(),
            minVersionWithEmbeddedRules = null
        ),
        RuleSpec(
            id = "rxjava3",
            check = { it.contains("rxjava") && it.contains("3.") },
            rules = """
                -keep class io.reactivex.rxjava3.** { *; }
                -dontwarn io.reactivex.rxjava3.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = null
        ),
        RuleSpec(
            id = "firebase",
            check = { it.contains("firebase") },
            rules = """
                -keep class com.google.firebase.** { *; }
                -dontwarn com.google.firebase.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = null
        ),
        RuleSpec(
            id = "realm",
            check = { it.contains("realm") },
            rules = """
                -keep class io.realm.** { *; }
                -keep @io.realm.annotations.RealmClass class * { *; }
                -keep class * extends io.realm.RealmObject { *; }
                -keep class * implements io.realm.RealmModel { *; }
                -keepclasseswithmembers class * { @io.realm.annotations.RealmClass <fields>; }
                -dontwarn io.realm.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = null
        ),
        RuleSpec(
            id = "dagger_hilt",
            check = { it.contains("dagger") || it.contains("hilt") },
            rules = """
                -keep class dagger.** { *; }
                -keep class javax.inject.** { *; }
                -keep class * extends dagger.internal.Binding { *; }
                -keep class * extends dagger.internal.ModuleAdapter { *; }
                -keep class * extends dagger.internal.StaticInjection { *; }
                -dontwarn dagger.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = null
        ),
        RuleSpec(
            id = "coroutines",
            check = { it.contains("kotlinx-coroutines") },
            rules = """
                -keep class kotlinx.coroutines.** { *; }
                -dontwarn kotlinx.coroutines.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = "1.6.0"
        ),
        RuleSpec(
            id = "timber",
            check = { it.contains("timber") },
            rules = """
                -keep class timber.log.** { *; }
                -dontwarn timber.log.**
            """.trimIndent(),
            minVersionWithEmbeddedRules = null
        )
    )

    fun generateRules(
        pureJarDependencies: List<File>,
        appPackage: String?,
        outputFile: File,
        alreadyHandled: Set<File> = emptySet(),
        reportFile: File? = null
    ): File {
        val sb = StringBuilder()
        sb.appendLine("# ═══ AUTO-GENERATED VERSION-AWARE R8 RULES ═══")
        sb.appendLine("# Generated by DynamicRuleGenerator v2 (AGP-style)")
        sb.appendLine()

        val decisions = mutableListOf<DecisionRecord>()
        var appliedCount = 0
        var skippedCount = 0

        for (spec in RULE_REGISTRY) {
            val matchingJars = pureJarDependencies.filter {
                spec.check(it.name.lowercase())
            }
            if (matchingJars.isEmpty()) continue

            val needFallback = mutableListOf<File>()
            val embeddedOnly = mutableListOf<File>()

            for (jar in matchingJars) {
                val hasEmbedded = jar in alreadyHandled
                val version = extractVersion(jar.name)
                val (decision, reason) = decide(spec, hasEmbedded, version)
                decisions.add(DecisionRecord(spec.id, jar.name, version, decision, reason))
                when (decision) {
                    Decision.FALLBACK -> needFallback.add(jar)
                    Decision.EMBEDDED_ONLY -> embeddedOnly.add(jar)
                }
            }

            if (needFallback.isNotEmpty()) {
                appliedCount++
                sb.appendLine("# ═══ ${spec.id} (fallback applied) ═══")
                needFallback.sortedBy { it.name }.forEach { jar ->
                    val v = extractVersion(jar.name) ?: "?"
                    sb.appendLine("#   → ${jar.name} (v$v)")
                }
                if (embeddedOnly.isNotEmpty()) {
                    sb.appendLine("#   (skipped embedded-only: ${embeddedOnly.size})")
                    embeddedOnly.sortedBy { it.name }.forEach { jar ->
                        sb.appendLine("#     ✓ ${jar.name}")
                    }
                }
                sb.appendLine(spec.rules)
                sb.appendLine()
            } else if (embeddedOnly.isNotEmpty()) {
                skippedCount++
                sb.appendLine("# ═══ ${spec.id} (SKIPPED — embedded rules sufficient) ═══")
                embeddedOnly.sortedBy { it.name }.forEach { jar ->
                    val v = extractVersion(jar.name) ?: "?"
                    sb.appendLine("#   ✓ ${jar.name} (v$v)")
                }
                sb.appendLine()
            }
        }

        if (appPackage != null && appPackage.isNotBlank()) {
            sb.appendLine("# ═══ USER APP MODELS ($appPackage) ═══")
            sb.appendLine("-keep class $appPackage.** { *; }")
            sb.appendLine("-keepclassmembers class $appPackage.** { <fields>; <methods>; }")
            sb.appendLine("-keepnames class $appPackage.** { *; }")
            sb.appendLine()
        }

        sb.appendLine("# ═══ GLOBAL MISSING CLASS SUPPRESSIONS ═══")
        sb.appendLine("-dontwarn javax.naming.**")
        sb.appendLine("-dontwarn java.awt.**")
        sb.appendLine("-dontwarn javax.lang.model.**")
        sb.appendLine("-dontwarn org.slf4j.**")
        sb.appendLine("-dontwarn sun.misc.**")

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(sb.toString())

        if (reportFile != null) writeReport(reportFile, decisions)

        FileLogger.log(
            "DynamicRuleGenerator v2: $appliedCount fallback, $skippedCount skipped (embedded), " +
            "${decisions.size} decision(s)"
        )
        return outputFile
    }

    private fun decide(
        spec: RuleSpec,
        hasEmbedded: Boolean,
        version: String?
    ): Pair<Decision, String> {
        if (!hasEmbedded) {
            return Decision.FALLBACK to "no embedded rules → hardcoded"
        }
        val threshold = spec.minVersionWithEmbeddedRules
        if (threshold == null) {
            return Decision.FALLBACK to "embedded + unknown threshold (safe)"
        }
        if (version == null) {
            return Decision.FALLBACK to "embedded + version undetectable (safe)"
        }
        return try {
            val cmp = MavenVersion.compare(version, threshold)
            if (cmp >= 0) {
                Decision.EMBEDDED_ONLY to "v$version >= $threshold → embedded sufficient"
            } else {
                Decision.FALLBACK to "v$version < $threshold → hardcoded also applied"
            }
        } catch (e: Exception) {
            Decision.FALLBACK to "version compare failed: ${e.message} (safe)"
        }
    }

    private fun extractVersion(jarName: String): String? {
        val base = jarName.removeSuffix(".jar")
        val regex = Regex("""-(\d+(?:\.\d+)+(?:[-.][A-Za-z0-9_]+)*)$""")
        return regex.find(base)?.groupValues?.get(1)
    }

    private fun writeReport(file: File, decisions: List<DecisionRecord>) {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("# ProGuard Decision Report")
        sb.appendLine("# Generated: $now")
        sb.appendLine()
        sb.appendLine("## Legend")
        sb.appendLine("- **EMBEDDED_ONLY** = JAR has rules AND v >= threshold → hardcoded skipped")
        sb.appendLine("- **FALLBACK** = JAR has no rules OR v < threshold → hardcoded applied")
        sb.appendLine()

        decisions.groupBy { it.specId }.forEach { (specId, records) ->
            sb.appendLine("## $specId")
            sb.appendLine()
            sb.appendLine("| Decision | JAR | Version | Reason |")
            sb.appendLine("|---|---|---|---|")
            records.sortedBy { it.jarName }.forEach { r ->
                val icon = if (r.decision == Decision.EMBEDDED_ONLY) "✓" else "✗"
                sb.appendLine("| $icon ${r.decision.name} | ${r.jarName} | ${r.detectedVersion ?: "?"} | ${r.reason} |")
            }
            sb.appendLine()
        }
        file.parentFile?.mkdirs()
        file.writeText(sb.toString())
    }

    private enum class Decision { EMBEDDED_ONLY, FALLBACK }

    private data class DecisionRecord(
        val specId: String,
        val jarName: String,
        val detectedVersion: String?,
        val decision: Decision,
        val reason: String
    )
}
