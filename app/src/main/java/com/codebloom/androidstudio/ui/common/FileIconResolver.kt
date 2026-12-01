package com.codebloom.androidstudio.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.codebloom.androidstudio.ui.theme.IconDefault
import com.codebloom.androidstudio.ui.theme.IconGradle
import com.codebloom.androidstudio.ui.theme.IconImage
import com.codebloom.androidstudio.ui.theme.IconJava
import com.codebloom.androidstudio.ui.theme.IconJson
import com.codebloom.androidstudio.ui.theme.IconKotlin
import com.codebloom.androidstudio.ui.theme.IconMarkdown
import com.codebloom.androidstudio.ui.theme.IconText
import com.codebloom.androidstudio.ui.theme.IconXml
import com.codebloom.androidstudio.ui.theme.Success

/**
 * FileTree TabBar
 * /
 */
object FileIconResolver {

    private val IMAGE_EXTS = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "svg", "bmp"
    )

    private val AUDIO_EXTS = setOf(
        "mp3", "wav", "ogg", "m4a", "aac", "flac",
        "wma", "opus", "mid", "midi", "amr", "aiff"
    )

    private val VIDEO_EXTS = setOf(
        "mp4", "mkv", "avi", "mov", "wmv", "flv",
        "webm", "m4v", "3gp", "mpeg", "mpg", "ts"
    )

    private val ARCHIVE_EXTS = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2",
        "xz", "iso", "jar", "apk", "aab"
    )

    private val FONT_EXTS = setOf(
        "ttf", "otf", "woff", "woff2", "eot"
    )

    private fun extOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase()

    private fun lnameOf(fileName: String): String = fileName.lowercase()

    /** Returns the appropriate icon for a file based on its name. */
    fun iconFor(fileName: String): ImageVector {
        val ext = extOf(fileName)
        val lname = lnameOf(fileName)
        return when {
            ext == "java" -> Icons.Default.Coffee
            ext == "kt" || ext == "kts" -> Icons.Default.Code
            ext == "xml" -> Icons.Default.DataObject
            ext == "json" -> Icons.Default.DataObject
            ext == "yml" || ext == "yaml" -> Icons.Default.DataObject
            ext == "gradle" ||
                lname == "gradle.properties" ||
                lname.startsWith("settings.gradle") -> Icons.Default.Settings
            ext == "pro" || ext == "properties" -> Icons.Default.Tune
            ext in IMAGE_EXTS -> Icons.Default.Image
            ext == "html" || ext == "htm" -> Icons.Default.Language
            ext == "css" || ext == "scss" -> Icons.Default.Palette
            ext == "js" || ext == "ts" -> Icons.Default.Code
            ext == "md" -> Icons.AutoMirrored.Filled.Article
            ext == "txt" -> Icons.Default.Description
            ext == "sh" || ext == "bat" || ext == "cmd" -> Icons.Default.Terminal
            ext in AUDIO_EXTS -> Icons.Default.MusicNote
            ext in VIDEO_EXTS -> Icons.Default.Movie
            ext in ARCHIVE_EXTS || ext == "caproj" -> Icons.Default.FolderZip
            ext == "pdf" -> Icons.Default.PictureAsPdf
            ext in FONT_EXTS -> Icons.Default.TextFields
            else -> Icons.AutoMirrored.Filled.InsertDriveFile
        }
    }

    /** Returns the appropriate color for a file based on its name. */
    fun colorFor(fileName: String): Color {
        val ext = extOf(fileName)
        val lname = lnameOf(fileName)
        return when {
            ext == "java" -> IconJava
            ext == "kt" || ext == "kts" -> IconKotlin
            ext == "xml" -> IconXml
            ext == "json" -> IconJson
            ext == "yml" || ext == "yaml" -> IconJson
            ext == "gradle" ||
                lname == "gradle.properties" ||
                lname.startsWith("settings.gradle") -> IconGradle
            ext == "pro" || ext == "properties" -> IconGradle
            ext in IMAGE_EXTS -> IconImage
            ext == "html" || ext == "htm" -> Color(0xFFE44D26)
            ext == "css" || ext == "scss" -> Color(0xFF2965F1)
            ext == "js" || ext == "ts" -> Color(0xFFF7DF1E)
            ext == "md" -> IconMarkdown
            ext == "txt" -> IconText
            ext == "sh" || ext == "bat" || ext == "cmd" -> Success
            ext in AUDIO_EXTS -> Color(0xFFE91E63)
            ext in VIDEO_EXTS -> Color(0xFF9C27B0)
            ext in ARCHIVE_EXTS -> Color(0xFFFF9800)
            ext == "pdf" -> Color(0xFFD32F2F)
            ext in FONT_EXTS -> Color(0xFF00BCD4)
            else -> IconDefault
        }
    }
}
