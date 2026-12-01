package com.codebloom.androidstudio.ui.screen.settings.storage


data class ProjectStorageInfo(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val fileCount: Int,
    val exists: Boolean
)

data class StorageState(
    val isLoading: Boolean = true,
    val projects: List<ProjectStorageInfo> = emptyList(),
    val cacheSizeBytes: Long = 0L,
    val cacheArtifactCount: Int = 0,
    val fontsSizeBytes: Long = 0L,
    val fontsCount: Int = 0,
    val snackbarMessage: String? = null,
    val error: String? = null
) {
    val totalProjectsBytes: Long get() = projects.sumOf { it.sizeBytes }
    val grandTotalBytes: Long get() = totalProjectsBytes + cacheSizeBytes + fontsSizeBytes
}
