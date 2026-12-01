package com.codebloom.androidstudio.domain.model

/**
 * JavaVersion — Java
 * ═══ enum ═══
 * - ECJ source/target level "1.8" "11"
 * - D8 desugaring > 8
 * - UI displayName
 * ═══ Android ═══
 * - Java 8: desugar
 * - Java 11: desugar APIList.of, String.isBlank, ...)
 * - Java 17: dex format)
 * - Java 21:
 */
enum class JavaVersion(
    val displayName: String,
    val sourceLevel: String,
    val targetLevel: String,
    val requiresDesugaring: Boolean,
    val minSdkForDirectUse: Int
) {
    JAVA_8(
        displayName = "Java 8",
        sourceLevel = "1.8",
        targetLevel = "1.8",
        requiresDesugaring = false,
        minSdkForDirectUse = 1
    ),

    JAVA_11(
        displayName = "Java 11",
        sourceLevel = "11",
        targetLevel = "11",
        requiresDesugaring = true,
        minSdkForDirectUse = 33
    ),

    JAVA_17(
        displayName = "Java 17",
        sourceLevel = "17",
        targetLevel = "17",
        requiresDesugaring = true,
        minSdkForDirectUse = 34
    );

    val isAtLeast11: Boolean
        get() = ordinal >= JAVA_11.ordinal

    val isAtLeast17: Boolean
        get() = ordinal >= JAVA_17.ordinal

    companion object {
        val DEFAULT: JavaVersion = JAVA_8

        /** All supported versions (for UI) */
        val SUPPORTED: List<JavaVersion> = listOf(JAVA_8, JAVA_11, JAVA_17)

        /**
         * Parse — "java"/"kotlin"
         */
        fun fromString(s: String?): JavaVersion = when (s?.trim()?.uppercase()) {
            "8", "1.8", "JAVA8", "JAVA_8", "JAVA-8" -> JAVA_8
            "11", "JAVA11", "JAVA_11", "JAVA-11" -> JAVA_11
            "17", "JAVA17", "JAVA_17", "JAVA-17" -> JAVA_17
            else -> DEFAULT
        }

        /**
         * minSdk
         * - minSdk >= 33 → Java 11 desugar (API
         * - minSdk < 33 → Java 11 desugar
         * - Java 8
         */
        fun recommendedFor(minSdk: Int): JavaVersion = when {
            minSdk >= 33 -> JAVA_11
            else -> JAVA_11  // desugar
        }

        /**
         * desugar
         */
        fun needsDesugaring(version: JavaVersion, minSdk: Int): Boolean {
            if (!version.requiresDesugaring) return false
            return minSdk < version.minSdkForDirectUse
        }
    }
}

/**
 * Exception
 */
class UnsupportedJavaVersionException(version: String) :
    IllegalArgumentException("Java version not supported: $version")
