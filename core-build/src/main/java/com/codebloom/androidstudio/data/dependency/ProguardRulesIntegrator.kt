package com.codebloom.androidstudio.data.dependency


import com.codebloom.androidstudio.common.logger.FileLogger
import java.io.File
import java.util.zip.ZipFile

/**
 * ProguardRulesIntegrator — AGP-style ProGuard rules collector.
 *
 * Sources (in order):
 *   1. Android baseline (safety net for androidx.*)
 *   2. AAR rules: proguard.txt, META-INF/proguard*.pro, consumer-rules.pro
 *   3. JAR embedded rules: META-INF/proguard*.pro (AGP-style NEW)
 *   4. User project rules: app/proguard-rules.pro
 *   5. Manifest auto-generated rules
 *
 * Returns jarsWithEmbeddedRules so DynamicRuleGenerator can skip hardcoded
 * fallback for JARs that already ship their own rules — exactly like AGP.
 *
 * NO dedup: R8 tolerates duplicate rules gracefully; dedup broke sanitizer.
 */
class ProguardRulesIntegrator(
    private val projectDir: File
) {

    companion object {
        private const val OUT_DIR = "build/proguard"
        private const val MERGED_FILE = "merged-rules.pro"

        private val PROGUARD_DIRS = listOf(
            "META-INF/proguard/",
            "META-INF/com.android.tools/proguard/",
            "META-INF/com.android.tools/r8/"
        )
    }

    data class Result(
        val mergedFile: File?,
        val sourcesCount: Int,
        val totalLines: Int,
        val warnings: List<String>,
        val jarsWithEmbeddedRules: Set<File> = emptySet()
    )

    fun integrate(
        aars: List<AarExtractor.ExtractedAar>,
        jars: List<File> = emptyList(),
        extraRules: File? = null
    ): Result {
        val outDir = File(projectDir, OUT_DIR).apply { mkdirs() }
        val warnings = mutableListOf<String>()
        val sources = mutableListOf<Pair<String, String>>()

        // 1) Android baseline
        sources.add("Android Baseline" to ANDROID_BASELINE)

        // 2) AAR rules
        aars.forEach { aar ->
            val ruleFiles = mutableListOf<File>()

            File(aar.extractDir, "proguard.txt")
                .takeIf { it.exists() && it.length() > 0 }
                ?.let { ruleFiles.add(it) }

            File(aar.extractDir, "META-INF/proguard").let { dir ->
                if (dir.exists() && dir.isDirectory) {
                    dir.listFiles { f -> f.isFile && f.extension == "pro" }
                        ?.forEach { ruleFiles.add(it) }
                }
            }

            File(aar.extractDir, "META-INF/com.android.tools/proguard").let { dir ->
                if (dir.exists() && dir.isDirectory) {
                    dir.listFiles { f -> f.isFile && f.extension == "pro" }
                        ?.forEach { ruleFiles.add(it) }
                }
            }

            File(aar.extractDir, "consumer-rules.pro")
                .takeIf { it.exists() && it.length() > 0 }
                ?.let { ruleFiles.add(it) }

            for (pg in ruleFiles) {
                try {
                    val c = pg.readText().trim()
                    if (c.isNotBlank()) sources.add("AAR: ${aar.key}:${pg.name}" to c)
                } catch (e: Exception) {
                    warnings.add("Failed reading ${pg.name} of ${aar.key}: ${e.message}")
                }
            }
        }

        // 3) JAR embedded rules (AGP-style)
        val handledJars = extractRulesFromJars(jars, sources, warnings)
        if (handledJars.isNotEmpty()) {
            FileLogger.log(
                "ProguardIntegrator: ${handledJars.size}/${jars.size} JAR(s) had embedded rules"
            )
        }

        // 4) User rules
        val userRules = findUserRules()
        if (userRules != null) {
            try {
                val c = userRules.readText().trim()
                if (c.isNotBlank()) sources.add("User: ${userRules.name}" to c)
            } catch (e: Exception) {
                warnings.add("Failed reading user rules: ${e.message}")
            }
        }

        // 5) Auto-generated manifest rules
        if (extraRules != null && extraRules.exists()) {
            try {
                val c = extraRules.readText().trim()
                if (c.isNotBlank()) sources.add("Manifest: ${extraRules.name}" to c)
            } catch (e: Exception) {
                warnings.add("Failed reading extra rules: ${e.message}")
            }
        }

        if (sources.isEmpty()) {
            return Result(null, 0, 0, warnings, handledJars)
        }

        val sb = StringBuilder()
        sb.appendLine("# ═══════════════════════════════════════════════════════")
        sb.appendLine("#  Merged ProGuard rules (AGP-style)")
        sb.appendLine("#  DO NOT EDIT — regenerated each build")
        sb.appendLine("# ═══════════════════════════════════════════════════════")
        sb.appendLine()

        var totalLines = 0
        sources.forEach { (name, content) ->
            sb.appendLine("# ─── Source: $name ───")
            sb.append(content)
            if (!content.endsWith("\n")) sb.appendLine()
            sb.appendLine()
            totalLines += content.lines().size
        }

        val mergedFile = File(outDir, MERGED_FILE)
        return try {
            mergedFile.writeText(sb.toString())
            FileLogger.log(
                "ProguardIntegrator: ${sources.size} sources, $totalLines lines → ${mergedFile.name}"
            )
            Result(mergedFile, sources.size, totalLines, warnings, handledJars)
        } catch (e: Exception) {
            FileLogger.logError("ProguardIntegrator write failed", e)
            Result(null, sources.size, totalLines,
                warnings + "Write failed: ${e.message}", handledJars)
        }
    }

    private fun extractRulesFromJars(
        jars: List<File>,
        sources: MutableList<Pair<String, String>>,
        warnings: MutableList<String>
    ): Set<File> {
        if (jars.isEmpty()) return emptySet()
        val handled = mutableSetOf<File>()

        for (jar in jars) {
            if (!jar.exists() || !jar.isFile) continue
            if (jar.length() == 0L) continue
            if (!jar.name.lowercase().endsWith(".jar")) continue

            try {
                ZipFile(jar).use { zip ->
                    val found = mutableListOf<Pair<String, String>>()
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val name = entry.name
                        val matches = PROGUARD_DIRS.any { prefix ->
                            name.startsWith(prefix) && name.endsWith(".pro")
                        }
                        if (!matches) continue
                        try {
                            val c = zip.getInputStream(entry)
                                .bufferedReader(Charsets.UTF_8)
                                .use { it.readText().trim() }
                            if (c.isNotBlank()) found.add(name to c)
                        } catch (e: Exception) {
                            warnings.add("Failed reading $name in ${jar.name}: ${e.message}")
                        }
                    }
                    if (found.isNotEmpty()) {
                        handled.add(jar)
                        found.forEach { (n, c) -> sources.add("JAR: ${jar.name}:$n" to c) }
                        FileLogger.log(
                            "ProguardIntegrator: ${jar.name} → ${found.size} embedded rule(s)"
                        )
                    }
                }
            } catch (e: Exception) {
                warnings.add("Failed opening ${jar.name}: ${e.message}")
                FileLogger.logError("ProguardIntegrator: JAR scan failed ${jar.name}", e)
            }
        }
        return handled
    }

    private fun findUserRules(): File? {
        val candidates = listOf(
            File(projectDir, "app/proguard-rules.pro"),
            File(projectDir, "proguard-rules.pro"),
            File(projectDir, "app/proguard-rules.txt")
        )
        return candidates.firstOrNull { it.exists() && it.length() > 0 }
    }

    private val ANDROID_BASELINE = """
# ─── Android framework ───
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.app.backup.BackupAgentHelper
-keep public class * extends android.preference.Preference
-keep public class com.android.vending.licensing.ILicensingService

-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable${'$'}Creator CREATOR;
}

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepclasseswithmembernames class * {
    native <methods>;
}

-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# ─── Kotlin ───
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**

# ─── Reflection-dependent initializers ───
-keep class androidx.startup.** { *; }
-keep class * implements androidx.startup.Initializer { *; }
-keep class androidx.emoji2.** { *; }
-keep class * implements androidx.emoji2.text.EmojiCompat${'$'}Config { *; }
-keep class androidx.emoji2.text.DefaultEmojiCompatConfig { *; }
-keep class androidx.lifecycle.ProcessLifecycleInitializer { *; }
-keep class androidx.lifecycle.ProcessLifecycleOwner { *; }
-keep class androidx.work.WorkManagerInitializer { *; }
-keep class androidx.work.impl.WorkManagerInitializer { *; }
-keep class androidx.work.impl.background.systemjob.** { *; }
-keep class androidx.work.impl.WorkDatabase { *; }
-keep class androidx.profileinstaller.** { *; }
-keep class androidx.tracing.** { *; }

# ─── Reflection patterns ───
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# ─── Third-party safety net ───
-keep class io.realm.** { *; }
-keep class io.realm.annotations.** { *; }
-keepclasseswithmembers class * {
    @io.realm.annotations.RealmClass <fields>;
}
-keep class * extends io.realm.RealmObject { *; }
-keep class * implements io.realm.RealmModel { *; }
-dontwarn io.realm.**

-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

-keep class kotlinx.serialization.** { *; }
-keepclassmembers class **${'$'}${'$'}serializer { *; }
-dontwarn kotlinx.serialization.**

-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**

-keep class dagger.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.internal.Binding { *; }
-keep class * extends dagger.internal.ModuleAdapter { *; }
-keep class * extends dagger.internal.StaticInjection { *; }
-dontwarn dagger.**

-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.**

-keep class com.bumptech.glide.** { *; }
-dontwarn com.bumptech.glide.**

-keep class com.squareup.picasso.** { *; }
-dontwarn com.squareup.picasso.**

-keep class coil.** { *; }
-dontwarn coil.**

-keep class androidx.compose.runtime.** { *; }
-keep class androidx.compose.ui.** { *; }
-dontwarn androidx.compose.**

-keep class org.koin.** { *; }
-dontwarn org.koin.**

-keep class io.reactivex.** { *; }
-keep class io.reactivex.rxjava3.** { *; }
-dontwarn io.reactivex.**

-keep class org.greenrobot.eventbus.** { *; }

-keep class com.android.volley.** { *; }
-dontwarn com.android.volley.**

-keep class com.parse.** { *; }
-dontwarn com.parse.**

-keep class butterknife.** { *; }
-dontwarn butterknife.**

-dontwarn leakcanary.**
-dontwarn com.squareup.leakcanary.**

-keep class timber.log.** { *; }
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
""".trimIndent()
}
