package com.codebloom.androidstudio.ui.screen.newproject

import com.codebloom.androidstudio.domain.model.JavaVersion
import com.codebloom.androidstudio.domain.model.ProjectTemplate


data class NewProjectState(
    val name: String = "",
    val packageName: String = "com.example.myapp",
    val minSdk: Int = 24,
    val targetSdk: Int = 34,
    val template: ProjectTemplate = ProjectTemplate.EMPTY_ACTIVITY,
    val javaVersion: JavaVersion = JavaVersion.DEFAULT,
    val isCreating: Boolean = false,
    val error: String? = null,
    val success: Boolean = false,
    val createdPath: String? = null
)
