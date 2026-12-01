package com.codebloom.androidstudio.ui.screen.projectsettings

import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.domain.model.JavaVersion
import com.codebloom.androidstudio.domain.usecase.PackageRenamer

data class ProjectSettingsState(
    val isLoading: Boolean = true,
    val project: Project? = null,

    // ─── ───
    val name: String = "",
    val packageName: String = "",
    val versionCode: Int = 1,
    val versionName: String = "1.0",
    val minSdk: Int = 24,
    val targetSdk: Int = 34,
    val javaVersion: JavaVersion = JavaVersion.DEFAULT,
    val viewBindingEnabled: Boolean = false,

    // ─── ───
    val originalName: String = "",
    val originalPackage: String = "",
    val originalVersionCode: Int = 1,
    val originalVersionName: String = "1.0",
    val originalMinSdk: Int = 24,
    val originalTargetSdk: Int = 34,
    val originalJavaVersion: JavaVersion = JavaVersion.DEFAULT,
    val originalViewBinding: Boolean = false,

    // ─── save ───
    val isSaving: Boolean = false,
    val saveSuccess: Boolean = false,
    val error: String? = null,
    val wasPackageChanged: Boolean = false,

    // ─── ───
    val lastReport: PackageRenamer.Report? = null
) {
    val hasChanges: Boolean
        get() = name.trim() != originalName ||
                packageName.trim() != originalPackage ||
                versionCode != originalVersionCode ||
                versionName.trim() != originalVersionName ||
                minSdk != originalMinSdk ||
                targetSdk != originalTargetSdk ||
                javaVersion != originalJavaVersion ||
                viewBindingEnabled != originalViewBinding

    val willChangePackage: Boolean
        get() = packageName.trim() != originalPackage
}
