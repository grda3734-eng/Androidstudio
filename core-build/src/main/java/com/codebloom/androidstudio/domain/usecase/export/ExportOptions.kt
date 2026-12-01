package com.codebloom.androidstudio.domain.usecase.export

data class ExportOptions(
    val format: ExportFormat = ExportFormat.GRADLE_PROJECT,
    val author: String = "",
    val description: String = "",
    val bundleDependencies: Boolean = false
)
