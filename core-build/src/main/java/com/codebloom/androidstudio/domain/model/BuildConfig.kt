package com.codebloom.androidstudio.domain.model


data class BuildConfig(
    val minSdk: Int = 24,
    val targetSdk: Int = 34,
    val versionCode: Int = 1,
    val versionName: String = "1.0"
)
