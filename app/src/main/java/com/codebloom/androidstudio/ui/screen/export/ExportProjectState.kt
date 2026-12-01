package com.codebloom.androidstudio.ui.screen.export

import com.codebloom.androidstudio.domain.usecase.export.ExportFormat
import java.io.File

data class ExportProjectState(
    val format: ExportFormat = ExportFormat.GRADLE_PROJECT,
    val author: String = "",
    val description: String = "",
    val bundleDependencies: Boolean = false,
    val isExporting: Boolean = false,
    val error: String? = null,
    val exportedFile: File? = null
)
