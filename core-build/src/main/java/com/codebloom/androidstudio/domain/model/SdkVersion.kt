package com.codebloom.androidstudio.domain.model


data class SdkVersion(val apiLevel: Int, val androidVersion: String) {
    val displayName: String get() = "API $apiLevel · Android $androidVersion"

    companion object {
        /** All supported SDKs (Android 5.0 -> 14) */
        val ALL = listOf(
            SdkVersion(21, "5.0"),
            SdkVersion(23, "6.0"),
            SdkVersion(24, "7.0"),
            SdkVersion(26, "8.0"),
            SdkVersion(28, "9.0"),
            SdkVersion(29, "10"),
            SdkVersion(30, "11"),
            SdkVersion(31, "12"),
            SdkVersion(33, "13"),
            SdkVersion(34, "14")
        )

        /** Suggested Min SDKs for new projects */
        val MIN_OPTIONS_ROW1 = listOf(21, 23, 24, 26)
        val MIN_OPTIONS_ROW2 = listOf(28, 29, 30, 31)

        /** Suggested Target SDKs (safe versions only) */
        val TARGET_OPTIONS = listOf(33, 34)

        /** Highest supported SDK */
        const val MAX_SUPPORTED_SDK = 34
    }
}
