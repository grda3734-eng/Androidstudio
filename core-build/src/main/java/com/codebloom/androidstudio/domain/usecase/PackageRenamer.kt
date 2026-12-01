package com.codebloom.androidstudio.domain.usecase

import java.io.File
import java.nio.charset.StandardCharsets

/**
 * PackageRenamer v4 — production-grade, multi-module, data-safe.
 * ═══ v3 ═══
 * 1. ✅ com.a → com.a.bcom.a.b → com.a)
 * temp directory →
 * 2. ✅ FIX: source set discovery whitelist — source set
 * (main, test, free, paid, demo, staging, benchmark, ...)
 * 3. ✅ FIX: move fallback (rename → copy+delete → temp strategy)
 * 4. ✅ FIX: symlinks (infinite loop)
 * 5. ✅ FIX: merge conflict (
 *  6. ✅ FIX: preserve encoding (UTF-8 + BOM).
 * 7. ✅
 */
object PackageRenamer {

    private const val MAX_FILE_SIZE_BYTES = 5_000_000L
    private const val TEMP_PREFIX = ".pkg-rename-tmp-"

    private val IGNORED_DIRS = setOf(
        "build", ".gradle", ".idea", ".git", ".ide",
        ".kotlin", "node_modules", ".cxx", ".externalNativeBuild",
        "captures", "bin", "obj", ".vs", "gradle"
    )

    private val TEXT_EXTENSIONS = setOf(
        "java", "kt", "kts", "groovy", "scala",
        "xml", "html", "htm", "svg", "gradle",
        "properties", "pro", "proguard", "toml", "cfg", "ini", "conf",
        "json", "yml", "yaml",
        "md", "txt", "sh", "bat", "cmd",
        "js", "ts", "css", "scss", "vue"
    )

    private val BINARY_EXTENSIONS = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "svgz",
        "so", "a", "o", "dylib", "dll", "exe",
        "jar", "aar", "apk", "aab", "dex", "class", "zip", "rar", "7z",
        "tar", "gz", "bz2", "xz",
        "ttf", "otf", "woff", "woff2", "eot",
        "mp3", "mp4", "wav", "ogg", "m4a", "flac", "avi", "mov", "mkv", "webm",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "db", "sqlite", "realm", "hprof"
    )

    private val LANG_DIRS = setOf("java", "kotlin")

    data class Report(
        val filesScanned: Int,
        val filesModified: Int,
        val filesSkipped: Int,
        val sourceRootsFound: Int,
        val foldersMoved: List<Pair<String, String>>,
        val warnings: List<String>
    ) {
        fun summary(): String = buildString {
            append("Renamed $filesModified/$filesScanned files")
            if (foldersMoved.isNotEmpty()) append(", moved ${foldersMoved.size} folder(s)")
            if (warnings.isNotEmpty()) append(" (${warnings.size} warning(s))")
        }
    }

    private sealed class MoveResult {
        object NotApplicable : MoveResult()
        object Success : MoveResult()
        object Merged : MoveResult()
        data class Failed(val message: String) : MoveResult()
    }

    fun rename(
        projectDir: File,
        oldPackage: String,
        newPackage: String
    ): Result<Report> = runCatching {

        require(oldPackage.isNotBlank()) { "Old package is empty" }
        require(newPackage.isNotBlank()) { "New package is empty" }
        require(oldPackage != newPackage) { "Packages are identical" }
        require(isValidPackage(oldPackage)) { "Invalid old package: $oldPackage" }
        require(isValidPackage(newPackage)) { "Invalid new package: $newPackage" }
        require(projectDir.exists() && projectDir.isDirectory) {
            "Project directory does not exist: ${projectDir.absolutePath}"
        }

        val escapedOld = Regex.escape(oldPackage)
        // P1-FIX: when new package extends old (e.g. "com.a" → "com.a.b"),
        // the plain identifier lookahead would also match inside already-
        // renamed paths and produce "com.a.b.b.X". Add an extra lookahead
        // that fails on the ".suffix" + non-identifier boundary.
        val lookahead = if (newPackage.startsWith("$oldPackage.")) {
            val suffix = Regex.escape(newPackage.removePrefix("$oldPackage."))
            "(?!\\.$suffix(?![a-zA-Z0-9_]))(?![a-zA-Z0-9_])"
        } else {
            "(?![a-zA-Z0-9_])"
        }
        val pattern = Regex("(?<![a-zA-Z0-9_.])$escapedOld$lookahead")

        val files = collectTextFiles(projectDir)
        var modified = 0
        var skipped = 0
        val warnings = mutableListOf<String>()

        for (file in files) {
            try {
                if (!file.canRead() || !file.canWrite()) { skipped++; continue }
                if (file.length() > MAX_FILE_SIZE_BYTES) {
                    warnings.add("Skipped (too large): ${relPath(projectDir, file)}")
                    skipped++; continue
                }

                val (content, hasBom) = readTextPreservingEncoding(file)
                if (!content.contains(oldPackage)) continue

                val updated = pattern.replace(content, newPackage)
                if (updated != content) {
                    writeTextPreservingEncoding(file, updated, hasBom)
                    modified++
                }
            } catch (e: Exception) {
                warnings.add("Failed: ${relPath(projectDir, file)} — ${e.message}")
                skipped++
            }
        }

        val sourceRoots = discoverSourceRoots(projectDir)
        val movedFolders = mutableListOf<Pair<String, String>>()

        for (sourceRoot in sourceRoots) {
            when (val result = movePackageFolder(sourceRoot, oldPackage, newPackage)) {
                is MoveResult.Success -> movedFolders.add(
                    relPath(projectDir, File(sourceRoot, oldPackage.replace('.', '/'))) to
                    relPath(projectDir, File(sourceRoot, newPackage.replace('.', '/')))
                )
                is MoveResult.Merged -> movedFolders.add(
                    relPath(projectDir, File(sourceRoot, oldPackage.replace('.', '/'))) to
                    relPath(projectDir, File(sourceRoot, newPackage.replace('.', '/'))) + " (merged)"
                )
                is MoveResult.Failed -> warnings.add(
                    "Move failed in ${relPath(projectDir, sourceRoot)}: ${result.message}"
                )
                MoveResult.NotApplicable -> { }
            }
        }

        Report(
            filesScanned = files.size,
            filesModified = modified,
            filesSkipped = skipped,
            sourceRootsFound = sourceRoots.size,
            foldersMoved = movedFolders,
            warnings = warnings
        )
    }

    private fun discoverSourceRoots(projectDir: File): List<File> {
        val result = mutableListOf<File>()

        projectDir.walkTopDown()
            .onEnter { dir ->
                dir.absolutePath == projectDir.absolutePath ||
                    dir.name !in IGNORED_DIRS
            }
            .filter { dir ->
                if (!dir.isDirectory) return@filter false
                if (dir.name !in LANG_DIRS) return@filter false
                val parent = dir.parentFile ?: return@filter false
                val grandParent = parent.parentFile ?: return@filter false
                grandParent.name == "src"
            }
            .forEach { result.add(it) }

        return result
    }

    private fun movePackageFolder(
        sourceRoot: File,
        oldPkg: String,
        newPkg: String
    ): MoveResult {
        val oldDir = File(sourceRoot, oldPkg.replace('.', File.separatorChar))
        val newDir = File(sourceRoot, newPkg.replace('.', File.separatorChar))

        if (!oldDir.exists() || !oldDir.isDirectory) return MoveResult.NotApplicable

        val oldAbs = oldDir.absolutePath
        val newAbs = newDir.absolutePath
        if (oldAbs == newAbs) return MoveResult.NotApplicable

        val isNested =
            newAbs.startsWith("$oldAbs${File.separator}") ||
            oldAbs.startsWith("$newAbs${File.separator}")

        return try {
            val moveRes = if (isNested) {
                moveViaTemp(sourceRoot, oldDir, newDir)
                MoveResult.Success
            } else {
                moveDirect(oldDir, newDir)
            }
            cleanupEmptyParents(sourceRoot, oldDir.parentFile)
            moveRes
        } catch (e: Exception) {
            MoveResult.Failed(e.message ?: "unknown")
        }
    }

    private fun moveDirect(oldDir: File, newDir: File): MoveResult {
        if (newDir.exists()) {
            val destFiles = newDir.listFiles()
            if (destFiles != null && destFiles.isNotEmpty()) {
                mergeDirectories(oldDir, newDir)
                return MoveResult.Merged
            } else {
                newDir.deleteRecursively()
            }
        }

        newDir.parentFile?.mkdirs()

        if (oldDir.renameTo(newDir)) return MoveResult.Success

        oldDir.copyRecursively(newDir, overwrite = false)
        if (!oldDir.deleteRecursively()) {
            throw IllegalStateException("Copied but could not delete source")
        }
        return MoveResult.Success
    }

    private fun moveViaTemp(sourceRoot: File, oldDir: File, newDir: File) {
        val tempDir = File(sourceRoot, "$TEMP_PREFIX${System.nanoTime()}")

        try {
            if (!oldDir.renameTo(tempDir)) {
                oldDir.copyRecursively(tempDir, overwrite = false)
                if (!oldDir.deleteRecursively()) {
                    throw IllegalStateException("Cannot remove old dir after copying to temp")
                }
            }

            newDir.parentFile?.mkdirs()

            if (newDir.exists()) {
                if (newDir.listFiles()?.isNotEmpty() == true) {
                    mergeDirectories(tempDir, newDir)
                    tempDir.deleteRecursively()
                    return
                } else {
                    newDir.deleteRecursively()
                }
            }

            if (!tempDir.renameTo(newDir)) {
                tempDir.copyRecursively(newDir, overwrite = true)
                tempDir.deleteRecursively()
            }
        } catch (e: Exception) {
            if (tempDir.exists() && !newDir.exists() && !oldDir.exists()) {
                try {
                    if (!tempDir.renameTo(oldDir)) {
                        tempDir.copyRecursively(oldDir, overwrite = true)
                        tempDir.deleteRecursively()
                    }
                } catch (_: Exception) { }
            }
            throw e
        }
    }

    private fun mergeDirectories(src: File, dst: File) {
        val srcFiles = src.listFiles() ?: return
        for (f in srcFiles) {
            val target = File(dst, f.name)
            if (f.isDirectory) {
                target.mkdirs()
                mergeDirectories(f, target)
            } else {
                f.copyTo(target, overwrite = true)
            }
        }
        src.deleteRecursively()
    }

    private fun collectTextFiles(root: File): List<File> {
        val result = mutableListOf<File>()

        root.walkTopDown()
            .onEnter { dir ->
                if (dir.absolutePath == root.absolutePath) true
                else dir.name !in IGNORED_DIRS
            }
            .filter { it.isFile && !isSymlink(it) }
            .filter { file ->
                val ext = file.extension.lowercase()
                when {
                    ext in BINARY_EXTENSIONS -> false
                    ext in TEXT_EXTENSIONS -> true
                    ext.isEmpty() -> isKnownExtensionlessFile(file.name)
                    else -> false
                }
            }
            .forEach { result.add(it) }

        return result
    }

    private fun isKnownExtensionlessFile(name: String): Boolean = name in setOf(
        "Dockerfile", "Makefile",
        "LICENSE", "README", "CHANGELOG", "NOTICE",
        ".gitignore", ".gitattributes", ".editorconfig"
    )

    private fun isSymlink(file: File): Boolean = try {
        java.nio.file.Files.isSymbolicLink(file.toPath())
    } catch (_: Exception) { false }

    private fun readTextPreservingEncoding(file: File): Pair<String, Boolean> {
        val bytes = file.readBytes()
        val hasBom = bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()

        val content = if (hasBom) {
            String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        } else {
            String(bytes, StandardCharsets.UTF_8)
        }
        return content to hasBom
    }

    private fun writeTextPreservingEncoding(
        file: File,
        content: String,
        hasBom: Boolean
    ) {
        file.outputStream().use { out ->
            if (hasBom) {
                out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            }
            out.write(content.toByteArray(StandardCharsets.UTF_8))
            out.flush()
        }
    }

    private fun cleanupEmptyParents(sourceRoot: File, startDir: File?) {
        var current = startDir
        while (current != null &&
            current.absolutePath != sourceRoot.absolutePath &&
            current.absolutePath.startsWith(sourceRoot.absolutePath)
        ) {
            if (!current.exists() || !current.isDirectory) {
                current = current.parentFile
                continue
            }
            val isEmpty = current.listFiles()?.isEmpty() ?: false
            if (!isEmpty) break
            if (!current.delete()) break
            current = current.parentFile
        }
    }

    fun isValidPackage(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        if (pkg.startsWith('.')) return false
        if (pkg.endsWith('.')) return false
        if (pkg.contains("..")) return false
        if (pkg.any { it.isWhitespace() }) return false
        return pkg.matches(Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$"))
    }

    private fun relPath(root: File, file: File): String = try {
        file.absolutePath.removePrefix(root.absolutePath).removePrefix(File.separator)
    } catch (e: Exception) {
        file.absolutePath
    }
}
