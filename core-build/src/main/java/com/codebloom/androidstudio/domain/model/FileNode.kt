package com.codebloom.androidstudio.domain.model

import java.io.File

/**
 */
data class FileNode(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val depth: Int,
    val children: List<FileNode> = emptyList()
) {
    val path: String get() = file.absolutePath

    val extension: String get() = file.extension.lowercase()

    val isJava: Boolean get() = extension == "java"
    val isKotlin: Boolean get() = extension == "kt" || extension == "kts"
    val isXml: Boolean get() = extension == "xml"
    val isGradle: Boolean get() = name.startsWith("build.gradle") || name.endsWith(".gradle.kts")
    val isImage: Boolean get() = extension in setOf("png", "jpg", "jpeg", "webp", "gif")
    val isText: Boolean get() = extension in setOf("txt", "md", "properties", "json", "cfg", "ini")

    companion object {

        /**
         */
        private val IGNORED_DIRS = setOf(
            "build", ".gradle", ".git", ".idea",
            ".ide", "node_modules", ".cxx", ".externalNativeBuild",
            "bin", "obj", ".kotlin", "captures"
        )

        /**
         * tree +
         */
        private val HIDDEN_EXTENSIONS = setOf(
            "class", "dex", "apk", "jar", "zip", "so", "o", "a"
        )

        /**
         * —
         */
        fun build(root: File, maxDepth: Int = 12, currentDepth: Int = 0): FileNode {
            val children = if (root.isDirectory && currentDepth < maxDepth) {
                root.listFiles()
                    ?.asSequence()
                    ?.filter { !shouldIgnore(it, currentDepth) }
                    ?.sortedWith(
                        compareByDescending<File> { it.isDirectory }
                            .thenBy { it.name.lowercase() }
                    )
                    // FIX-15: raised cap for large folders
                    ?.take(1000)
                    ?.map { build(it, maxDepth, currentDepth + 1) }
                    ?.toList()
                    ?: emptyList()
            } else emptyList()

            return FileNode(
                file = root,
                name = root.name,
                isDirectory = root.isDirectory,
                depth = currentDepth,
                children = children
            )
        }

        private fun shouldIgnore(file: File, depth: Int): Boolean {
            val name = file.name

            // dot files (
            if (name.startsWith(".")) {
                // ide
                if (name == ".ide") return false
                return true
            }

            if (file.isDirectory && name in IGNORED_DIRS) return true

            // /
            if (file.isFile) {
                val ext = file.extension.lowercase()
                if (ext in HIDDEN_EXTENSIONS) return true
            }

            return false
        }
    }
}

/**
 */
fun List<FileNode>.flatten(expandedPaths: Set<String>): List<FileNode> {
    val result = mutableListOf<FileNode>()
    fun walk(nodes: List<FileNode>) {
        for (node in nodes) {
            result.add(node)
            if (node.isDirectory && node.path in expandedPaths) {
                walk(node.children)
            }
        }
    }
    walk(this)
    return result
}
