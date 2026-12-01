package com.codebloom.androidstudio.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Global state — updated by AndroidStudioTheme. */
object AppThemeColors {
    internal var dark by mutableStateOf(true)
}

// ═════════════════════════════════════════════════════════
//  Dark palette
// ═════════════════════════════════════════════════════════
val DarkBgDeep       = Color(0xFF1A1B1E)
val DarkBgMain       = Color(0xFF1E1F22)
val DarkBgSurface    = Color(0xFF26282C)
val DarkBgElevated   = Color(0xFF2E3035)
val DarkBgHover      = Color(0xFF35373C)

val DarkTextPrimary  = Color(0xFFE6E6E6)
val DarkTextSecond   = Color(0xFF9CA0A8)
val DarkTextMuted    = Color(0xFF6B6F76)

val DarkAccent       = Color(0xFF4A9EFF)
val DarkAccentDim    = Color(0xFF2E5C99)
val DarkAccentBright = Color(0xFF6BB4FF)

val DarkSuccess      = Color(0xFF4ADE80)
val DarkWarning      = Color(0xFFFBBF24)
val DarkErrorRed     = Color(0xFFF87171)

val DarkDividerLine  = Color(0xFF35373C)
val DarkBorder       = Color(0xFF3C3F44)

// ═════════════════════════════════════════════════════════
//  Light palette
// ═════════════════════════════════════════════════════════
val LightBgDeep       = Color(0xFFF5F5F7)
val LightBgMain       = Color(0xFFFFFFFF)
val LightBgSurface    = Color(0xFFF7F7FA)
val LightBgElevated   = Color(0xFFEEEEF2)
val LightBgHover      = Color(0xFFE3E3E8)

val LightTextPrimary  = Color(0xFF1C1B1F)
val LightTextSecond   = Color(0xFF49454F)
val LightTextMuted    = Color(0xFF79747E)

val LightAccent       = Color(0xFF1A73E8)
val LightAccentDim    = Color(0xFF0D47A1)
val LightAccentBright = Color(0xFF4285F4)

val LightSuccess      = Color(0xFF188038)
val LightWarning      = Color(0xFFEA8600)
val LightErrorRed     = Color(0xFFD93025)

val LightDividerLine  = Color(0xFFDADCE0)
val LightBorder       = Color(0xFFC0C4CC)

// ═════════════════════════════════════════════════════════
// Reactive theme-aware colors (public API
// ═════════════════════════════════════════════════════════
val BgDeep: Color     get() = if (AppThemeColors.dark) DarkBgDeep else LightBgDeep
val BgMain: Color     get() = if (AppThemeColors.dark) DarkBgMain else LightBgMain
val BgSurface: Color  get() = if (AppThemeColors.dark) DarkBgSurface else LightBgSurface
val BgElevated: Color get() = if (AppThemeColors.dark) DarkBgElevated else LightBgElevated
val BgHover: Color    get() = if (AppThemeColors.dark) DarkBgHover else LightBgHover

val TextPrimary: Color get() = if (AppThemeColors.dark) DarkTextPrimary else LightTextPrimary
val TextSecond: Color  get() = if (AppThemeColors.dark) DarkTextSecond else LightTextSecond
val TextMuted: Color   get() = if (AppThemeColors.dark) DarkTextMuted else LightTextMuted

val Accent: Color       get() = if (AppThemeColors.dark) DarkAccent else LightAccent
val AccentDim: Color    get() = if (AppThemeColors.dark) DarkAccentDim else LightAccentDim
val AccentBright: Color get() = if (AppThemeColors.dark) DarkAccentBright else LightAccentBright

val Success: Color  get() = if (AppThemeColors.dark) DarkSuccess else LightSuccess
val Warning: Color  get() = if (AppThemeColors.dark) DarkWarning else LightWarning
val ErrorRed: Color get() = if (AppThemeColors.dark) DarkErrorRed else LightErrorRed

val DividerLine: Color get() = if (AppThemeColors.dark) DarkDividerLine else LightDividerLine
val Border: Color      get() = if (AppThemeColors.dark) DarkBorder else LightBorder

// ═════════════════════════════════════════════════════════
//  File icon colors — static (theme-independent)
// ═════════════════════════════════════════════════════════
val IconJava      = Color(0xFFE8B84B)
val IconKotlin    = Color(0xFFB57BFF)
val IconXml       = Color(0xFF6BB4FF)
val IconGradle    = Color(0xFF4ADE80)
val IconImage     = Color(0xFFFBBF24)
val IconText      = Color(0xFF9CA0A8)
val IconJson      = Color(0xFFEC4899)
val IconMarkdown  = Color(0xFF60A5FA)
val IconFolder    = Color(0xFF7BA7FF)
val IconFolderOpen= Color(0xFF4A9EFF)
val IconDefault   = Color(0xFF8B8E95)
