package com.codebloom.androidstudio.ui.screen.imports

import com.codebloom.androidstudio.domain.usecase.export.ImportProjectUseCase

data class ImportProjectState(
    val isSheetOpen: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isImporting: Boolean = false,
    val metadata: ImportProjectUseCase.ImportMetadata? = null,
    val error: String? = null,
    val importedProjectPath: String? = null
)
