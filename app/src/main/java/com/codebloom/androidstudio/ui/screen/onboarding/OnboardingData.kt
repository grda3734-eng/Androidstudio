package com.codebloom.androidstudio.ui.screen.onboarding

data class OnboardingPage(
    val title: String,
    val subtitle: String,
    val type: OnboardingType
)

enum class OnboardingType {
    EDITOR, DEPENDENCIES, JAVA, CACHE, PERMISSIONS
}

val ONBOARDING_PAGES = listOf(
    OnboardingPage(
        title = "Real APK builder on Android",
        subtitle = "Write, navigate, and build Android & Java projects end to end, no laptop required.",
        type = OnboardingType.EDITOR
    ),
    OnboardingPage(
        title = "Powerful dependency system",
        subtitle = "Maven Central, Google Maven, JitPack. Real transitive resolution with no shortcuts.",
        type = OnboardingType.DEPENDENCIES
    ),
    OnboardingPage(
        title = "Full Java 8 & 11 support",
        subtitle = "ECJ compiler with full desugaring. Stable, modern runtime right on your device.",
        type = OnboardingType.JAVA
    ),
    OnboardingPage(
        title = "Advanced cache system",
        subtitle = "Smart incremental builds. Fingerprint-based caching for lightning fast compiles.",
        type = OnboardingType.CACHE
    ),
    OnboardingPage(
        title = "Permissions required",
        subtitle = "We need a few permissions to build and launch your apps.",
        type = OnboardingType.PERMISSIONS
    )
)
