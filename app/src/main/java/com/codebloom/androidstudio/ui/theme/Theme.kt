package com.codebloom.androidstudio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color

private val DarkScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = DarkBgDeep,
    primaryContainer = DarkAccentDim,
    onPrimaryContainer = DarkTextPrimary,
    secondary = DarkAccentBright,
    onSecondary = DarkBgDeep,
    background = DarkBgMain,
    onBackground = DarkTextPrimary,
    surface = DarkBgSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkBgElevated,
    onSurfaceVariant = DarkTextSecond,
    outline = DarkBorder,
    outlineVariant = DarkDividerLine,
    error = DarkErrorRed,
    onError = DarkBgDeep
)

private val LightScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = Color.White,
    primaryContainer = LightAccentDim,
    onPrimaryContainer = Color.White,
    secondary = LightAccentBright,
    onSecondary = Color.White,
    background = LightBgMain,
    onBackground = LightTextPrimary,
    surface = LightBgSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightBgElevated,
    onSurfaceVariant = LightTextSecond,
    outline = LightBorder,
    outlineVariant = LightDividerLine,
    error = LightErrorRed,
    onError = Color.White
)

@Composable
fun AndroidStudioTheme(
    mode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // init App.onCreate()
    SideEffect {
        if (AppThemeColors.dark != isDark) {
            AppThemeColors.dark = isDark
        }
    }

    MaterialTheme(
        colorScheme = if (isDark) DarkScheme else LightScheme,
        typography = AppTypography,
        content = content
    )
}
