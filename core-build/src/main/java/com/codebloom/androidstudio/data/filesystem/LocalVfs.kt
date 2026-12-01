package com.codebloom.androidstudio.data.filesystem


import java.io.File

class LocalVfs(private val root: File) {

    fun list(path: String): List<VirtualFile> {
        val dir = File(root, path)
        return dir.listFiles()?.map {
            VirtualFile(it, it.isDirectory, it.name, it.absolutePath)
        } ?: emptyList()
    }

    fun read(path: String): String = File(root, path).readText()

    fun write(path: String, content: String) {
        val f = File(root, path)
        f.parentFile?.mkdirs()
        f.writeText(content)
    }

    fun delete(path: String): Boolean = File(root, path).deleteRecursively()

    fun exists(path: String): Boolean = File(root, path).exists()
}
