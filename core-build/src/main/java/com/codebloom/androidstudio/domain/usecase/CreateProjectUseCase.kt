package com.codebloom.androidstudio.domain.usecase

import android.content.Context
import com.codebloom.androidstudio.common.ext.projectsDir
import com.codebloom.androidstudio.data.repository.ProjectRepository
import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.domain.model.JavaVersion
import com.codebloom.androidstudio.domain.model.ProjectTemplate
import com.codebloom.androidstudio.templates.TemplateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class CreateProjectUseCase(
    private val context: Context,
    private val repo: ProjectRepository
) {
    suspend operator fun invoke(
        name: String,
        packageName: String,
        minSdk: Int,
        targetSdk: Int,
        template: ProjectTemplate = ProjectTemplate.EMPTY_ACTIVITY,
        javaVersion: JavaVersion = JavaVersion.DEFAULT
    ): Project = withContext(Dispatchers.IO) {
        val projectDir = File(context.projectsDir, name)
        // FIX04: refuse to overwrite existing project
        if (projectDir.exists()) {
            val existingProject = File(projectDir, ".ide/project.json")
            if (existingProject.exists()) {
                throw IllegalStateException(
                    "Project '$name' already exists. Choose a different name."
                )
            }
            val contents = projectDir.listFiles()
            if (contents != null && contents.isNotEmpty()) {
                throw IllegalStateException(
                    "Folder '$name' already exists and is not empty. " +
                    "Choose a different name or delete the existing folder."
                )
            }
        }
        val createdHere = !projectDir.exists()
        if (createdHere && !projectDir.mkdirs()) {
            throw IllegalStateException("Cannot create project folder: ${projectDir.absolutePath}")
        }
        try {

        val appMain = File(projectDir, "app/src/main")
        val pkgPath = packageName.replace('.', '/')
        val javaDir = File(appMain, "java/$pkgPath").apply { mkdirs() }
        val resDir = File(appMain, "res").apply { mkdirs() }

        // ═══ template ═══
        val replacements = mapOf(
            "PKG_NAME" to packageName,
            "APP_NAME" to name
        )

        // ═══ template asset ═══
        val assetRoot = when (template) {
            ProjectTemplate.EMPTY_ACTIVITY -> "templates/java_empty"
            ProjectTemplate.BASIC_ACTIVITY -> "templates/java_empty"  // fallback
            ProjectTemplate.JAVA_CONSOLE -> "templates/java_empty"  // fallback
        }

        // ═══ assets ═══
        val assets = context.assets

        // 1) AndroidManifest.xml (critical)
        val manifestOk = TemplateManager.copyAssetFile(
            assets = assets,
            assetPath = "$assetRoot/AndroidManifest.xml",
            destFile = File(appMain, "AndroidManifest.xml"),
            replacements = replacements
        )
        if (!manifestOk) {
            throw IllegalStateException(
                "Template file missing: $assetRoot/AndroidManifest.xml"
            )
        }

        // 2) MainActivity.java (critical)
        val codeOk = TemplateManager.copyAssetFile(
            assets = assets,
            assetPath = "$assetRoot/code/MainActivity.java",
            destFile = File(javaDir, "MainActivity.java"),
            replacements = replacements
        )
        if (!codeOk) {
            throw IllegalStateException(
                "Template file missing: $assetRoot/code/MainActivity.java"
            )
        }

        // 2.5) proguard-rules.pro (critical for release builds)
        val proguardFile = File(projectDir, "app/proguard-rules.pro")
        if (!proguardFile.exists()) {
            proguardFile.parentFile?.mkdirs()
            proguardFile.writeText(
                "# Add project specific ProGuard rules here.\n" +
                "# By default, the flags in this file are appended to flags specified\n" +
                "# in the IDE's default proguard rules.\n"
            )
        }

        // 3) res dir (warning only — some optional files may be absent)
        val resFailures = TemplateManager.copyAssetDir(
            assets = assets,
            assetPath = "$assetRoot/res",
            destDir = resDir,
            replacements = replacements
        )
        if (resFailures < 0) {
            throw IllegalStateException(
                "Template res directory missing: $assetRoot/res"
            )
        }
        if (resFailures > 0) {
            com.codebloom.androidstudio.common.logger.FileLogger.log(
                "CreateProjectUseCase: $resFailures res file(s) failed to copy"
            )
        }

        // ═══ ═══
        val project = Project(
            id = "${name}_${System.currentTimeMillis()}",
            name = name,
            packageName = packageName,
            path = projectDir.absolutePath,
            minSdk = minSdk,
            targetSdk = targetSdk,
            javaVersion = javaVersion.name
        )
            repo.save(project)
            project
        } catch (e: Throwable) {
            // P0-ROLLBACK: delete the partial folder we created
            if (createdHere) {
                try { projectDir.deleteRecursively() } catch (_: Exception) { }
            }
            throw e
        }
    }
}
