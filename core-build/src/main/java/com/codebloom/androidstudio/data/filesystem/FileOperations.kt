package com.codebloom.androidstudio.data.filesystem

import java.io.File

/**
 * safe exception
 */
object FileOperations {

    data class Result(val success: Boolean, val error: String? = null) {
        companion object {
            val OK = Result(true)
            fun fail(msg: String) = Result(false, msg)
        }
    }

    /** Copy a file or folder into destDir */
    fun copy(src: File, destDir: File): Result {
        return try {
            if (!src.exists()) return Result.fail("Source does not exist")
            if (!destDir.exists() || !destDir.isDirectory)
                return Result.fail("Destination is not a folder")

            val srcPath = src.absolutePath
            val dstPath = destDir.absolutePath
            if (dstPath == srcPath || dstPath.startsWith("$srcPath/")) {
                return Result.fail("Cannot copy into itself")
            }

            val target = File(destDir, src.name)
            if (target.exists()) return Result.fail("Already exists: ${src.name}")

            if (src.isDirectory) {
                src.copyRecursively(target, overwrite = false)
            } else {
                target.parentFile?.mkdirs()
                src.copyTo(target, overwrite = false)
            }
            Result.OK
        } catch (e: Exception) {
            Result.fail(e.message ?: "Copy failed")
        }
    }

    /** Move a file or folder into destDir */
    fun move(src: File, destDir: File): Result {
        return try {
            if (!src.exists()) return Result.fail("Source does not exist")
            if (!destDir.exists() || !destDir.isDirectory)
                return Result.fail("Destination is not a folder")

            val srcPath = src.absolutePath
            val dstPath = destDir.absolutePath
            if (dstPath == srcPath || dstPath.startsWith("$srcPath/")) {
                return Result.fail("Cannot move into itself")
            }

            val target = File(destDir, src.name)
            if (target.exists()) return Result.fail("Already exists: ${src.name}")

            // rename (
            if (src.renameTo(target)) return Result.OK

            // Fallback: copy + delete
            val c = copy(src, destDir)
            if (!c.success) return c
            if (!src.deleteRecursively()) return Result.fail("Moved but could not delete source")
            Result.OK
        } catch (e: Exception) {
            Result.fail(e.message ?: "Move failed")
        }
    }

    /** Recursive delete */
    fun delete(file: File): Result {
        return try {
            if (!file.exists()) return Result.fail("Does not exist")
            if (file.deleteRecursively()) Result.OK
            else Result.fail("Delete failed")
        } catch (e: Exception) {
            Result.fail(e.message ?: "Delete failed")
        }
    }

    /** Rename */
    fun rename(file: File, newName: String): Result {
        return try {
            val trimmed = newName.trim()
            if (trimmed.isBlank()) return Result.fail("Name cannot be empty")
            if (trimmed.contains('/') || trimmed.contains('\\'))
                return Result.fail("Name cannot contain slashes")
            if (trimmed == file.name) return Result.fail("Same name")

            val parent = file.parentFile ?: return Result.fail("No parent folder")
            val target = File(parent, trimmed)
            if (target.exists()) return Result.fail("Already exists: $trimmed")

            if (file.renameTo(target)) Result.OK
            else Result.fail("Rename failed")
        } catch (e: Exception) {
            Result.fail(e.message ?: "Rename failed")
        }
    }
}
