package com.codebloom.androidstudio.data.filesystem


import java.io.File

data class VirtualFile(
    val file: File,
    val isDirectory: Boolean,
    val name: String,
    val path: String
) {
    val extension: String get() = file.extension
    val isJava: Boolean get() = extension.equals("java", true)
    val isKotlin: Boolean get() = extension.equals("kt", true) || extension.equals("kts", true)
    val isXml: Boolean get() = extension.equals("xml", true)
    val isGradle: Boolean get() = name.startsWith("build.gradle") || name.endsWith(".gradle.kts")
}
