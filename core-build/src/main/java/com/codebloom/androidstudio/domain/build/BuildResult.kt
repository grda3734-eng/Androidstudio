package com.codebloom.androidstudio.domain.build


data class BuildResult(
    val success: Boolean,
    val apkPath: String? = null,
    val errorMessage: String? = null,
    val durationMs: Long = 0
)
