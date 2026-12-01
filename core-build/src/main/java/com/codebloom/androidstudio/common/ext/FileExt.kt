package com.codebloom.androidstudio.common.ext


import java.io.File

val File.nameWithoutExtension: String
    get() = name.substringBeforeLast('.', name)

fun File.writeTextAtomic(text: String) {
    val parent = parentFile ?: return
    if (!parent.exists()) parent.mkdirs()
    val tmp = File(parent, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        tmp.copyTo(this, overwrite = true)
        tmp.delete()
    }
}

fun File.ensureDirectory(): File {
    if (!exists()) mkdirs()
    return this
}

fun File.listSorted(): List<File> =
    listFiles()?.sortedWith(
        compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
    ) ?: emptyList()

fun File.readTextSafe(): String? = try {
    if (exists() && canRead()) readText() else null
} catch (e: Exception) { null }
