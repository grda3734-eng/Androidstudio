# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile
# ═════════════════════════════════════════════════════════════
#  CodeBloom ProGuard Rules
# ═════════════════════════════════════════════════════════════

# حیاتی: javax.lang.model stubs (ECJ از Reflection استفاده می‌کند)
-keep class javax.lang.model.** { *; }
-dontwarn javax.lang.model.**

# حیاتی: ECJ Compiler
-keep class org.eclipse.jdt.** { *; }
-dontwarn org.eclipse.jdt.**

# حیاتی: R8 / D8 (کتابخانه‌ی خودِ IDE)
-keep class com.android.tools.r8.** { *; }
-dontwarn com.android.tools.r8.**

# حیاتی: apksig
-keep class com.android.apksig.** { *; }
-keep class com.android.tools.build.apksig.** { *; }
-dontwarn com.android.tools.build.apksig.**

# BouncyCastle (برای امضا و keystore)
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# Sora Editor (Event system + Reflection)
-keep class io.github.rosemoe.sora.** { *; }
-dontwarn io.github.rosemoe.sora.**

# JSON
-keep class org.json.** { *; }

# مدل‌های data class (JSONObject serialization)
-keep class com.codebloom.androidstudio.domain.model.** { *; }
-keep class com.codebloom.androidstudio.data.repository.BuildRecord { *; }
-keep class com.codebloom.androidstudio.domain.build.cache.TaskCacheEntry { *; }

# ViewModel (constructor با reflection توسط Compose)
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Compose
-dontwarn androidx.compose.**
