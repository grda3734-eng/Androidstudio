package com.codebloom.androidstudio.domain.usecase.export

import com.codebloom.androidstudio.domain.model.Project

object GradleGenerator {

    fun generateBuildGradle(project: Project): String {
        val deps = project.dependencies.joinToString("\n        ") {
            "implementation(\"${it.coordinate}\")"
        }
        val depsBlock = if (deps.isBlank()) "// No dependencies" else deps

        val javaVer = if (project.javaVersion.contains("11")) "11" else "1.8"
        val coreDesugar = if (javaVer == "11") {
            """
            compileOptions {
                isCoreLibraryDesugaringEnabled = true
                sourceCompatibility = JavaVersion.VERSION_11
                targetCompatibility = JavaVersion.VERSION_11
            }
            """.trimIndent()
        } else {
            """
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_1_8
                targetCompatibility = JavaVersion.VERSION_1_8
            }
            """.trimIndent()
        }

        return """
plugins {
    id("com.android.application")
}

android {
    namespace = "${project.packageName}"
    compileSdk = 34

    defaultConfig {
        applicationId = "${project.packageName}"
        minSdk = ${project.minSdk}
        targetSdk = ${project.targetSdk}
        versionCode = ${project.versionCode}
        versionName = "${project.versionName}"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    $coreDesugar
}

dependencies {
        $depsBlock
        ${if (javaVer == "11") "coreLibraryDesugaring(\"com.android.tools:desugar_jdk_libs:2.1.5\")" else ""}
}
        """.trimIndent()
    }

    fun generateSettingsGradle(project: Project): String {
        return """
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "${project.name}"
include(":app")
        """.trimIndent()
    }

    fun generateGradleProperties(): String {
        return """
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
        """.trimIndent()
    }
}
