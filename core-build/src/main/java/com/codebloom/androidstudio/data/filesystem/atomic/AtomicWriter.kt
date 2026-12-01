package com.codebloom.androidstudio.data.filesystem.atomic


import java.io.File

object AtomicWriter {
    fun write(file: File, content: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}
