package com.codebloom.androidstudio.navigation


object Routes {
    const val DASHBOARD = "dashboard"
    const val NEW_PROJECT = "new_project"
    const val EDITOR = "editor/{projectId}"
    const val SETTINGS = "settings"
    const val PROJECT_SETTINGS = "project_settings/{projectId}"
    const val DEPENDENCIES = "dependencies/{projectId}"
    const val MAPPING_VIEWER = "mapping/{projectId}"
    const val EXPORT_PROJECT = "export_project/{projectPath}"

    // ═══ Settings sub-screens ═══
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val SETTINGS_PERFORMANCE = "settings/performance"
    const val SETTINGS_STORAGE = "settings/storage"
    const val SETTINGS_ABOUT = "settings/about"

    fun projectSettings(projectPath: String): String {
        val encoded = android.net.Uri.encode(projectPath)
        return "project_settings/$encoded"
    }

    fun editor(projectId: String): String {
        val encoded = android.util.Base64.encodeToString(
            projectId.toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
        )
        return "editor/$encoded"
    }

    fun dependencies(projectPath: String): String {
        val encoded = android.net.Uri.encode(projectPath)
        return "dependencies/$encoded"
    }

    fun mappingViewer(projectPath: String): String {
        val encoded = android.net.Uri.encode(projectPath)
        return "mapping/$encoded"
    }

    fun exportProject(projectPath: String): String {
        val encoded = android.net.Uri.encode(projectPath)
        return "export_project/$encoded"
    }
}
