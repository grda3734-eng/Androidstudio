package com.codebloom.androidstudio.ui.theme


enum class ThemeMode(val storageValue: Int, val displayName: String) {
    SYSTEM(0, "Follow System"),
    LIGHT(1, "Light"),
    DARK(2, "Dark");

    companion object {
        fun fromInt(v: Int): ThemeMode = when (v) {
            1 -> LIGHT
            2 -> DARK
            else -> SYSTEM
        }
    }
}
