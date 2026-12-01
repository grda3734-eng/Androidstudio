package com.codebloom.androidstudio.ui.screen.settings.appearance

import com.codebloom.androidstudio.common.fonts.FontManager

data class AppearanceState(
    val themeMode: Int = 0,
    val codeFontId: String = "system",
    val codeFontSize: Int = 14,
    val downloadedFonts: Set<String> = emptySet(),
    // FIX-OFFLINE: assets
    val bundledFonts: Set<String> = emptySet(),
    val downloadingFontId: String? = null,
    val error: String? = null,
    val snackbarMessage: String? = null
) {
    val fonts: List<FontManager.FontSpec> get() = FontManager.FONTS
}
