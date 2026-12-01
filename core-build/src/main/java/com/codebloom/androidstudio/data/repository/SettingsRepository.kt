package com.codebloom.androidstudio.data.repository

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SettingsRepository — + + + ...)
 * getter/setter + StateFlow)
 * Compose
 */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("ide_settings", Context.MODE_PRIVATE)

    // ═════════════════════════════════════════════════════════
    //  Theme
    // ═════════════════════════════════════════════════════════

    private val _themeModeFlow = MutableStateFlow(prefs.getInt("theme_mode", 0))
    val themeModeFlow: StateFlow<Int> = _themeModeFlow.asStateFlow()

    var themeMode: Int
        get() = prefs.getInt("theme_mode", 0)
        set(v) {
            prefs.edit().putInt("theme_mode", v).apply()
            _themeModeFlow.value = v
        }

    // ═════════════════════════════════════════════════════════
    //  Code Font
    // ═════════════════════════════════════════════════════════

    private val _codeFontIdFlow = MutableStateFlow(
        prefs.getString("code_font_id", "system") ?: "system"
    )
    val codeFontIdFlow: StateFlow<String> = _codeFontIdFlow.asStateFlow()

    var codeFontId: String
        get() = prefs.getString("code_font_id", "system") ?: "system"
        set(v) {
            prefs.edit().putString("code_font_id", v).apply()
            _codeFontIdFlow.value = v
        }

    private val _codeFontSizeFlow = MutableStateFlow(prefs.getInt("code_font_size", 14))
    val codeFontSizeFlow: StateFlow<Int> = _codeFontSizeFlow.asStateFlow()

    var codeFontSize: Int
        get() = prefs.getInt("code_font_size", 14).coerceIn(10, 28)
        set(v) {
            val clamped = v.coerceIn(10, 28)
            prefs.edit().putInt("code_font_size", clamped).apply()
            _codeFontSizeFlow.value = clamped
        }

    // ═════════════════════════════════════════════════════════
    //  Dependency conflict strategy
    // ═════════════════════════════════════════════════════════

    var conflictStrategy: String
        get() = prefs.getString("conflict_strategy", "HIGHEST_WINS") ?: "HIGHEST_WINS"
        set(v) {
            val valid = if (v == "NEAREST_FIRST") v else "HIGHEST_WINS"
            prefs.edit().putString("conflict_strategy", valid).apply()
        }

    var useLegacyPackaging: Boolean
        get() = prefs.getBoolean("use_legacy_packaging", false)
        set(v) { prefs.edit().putBoolean("use_legacy_packaging", v).apply() }

    // ═════════════════════════════════════════════════════════
    // Legacy (
    // ═════════════════════════════════════════════════════════

    // [CACHE_V1] build cache flags
    var buildCacheEnabled: Boolean
        get() = prefs.getBoolean("build_cache_enabled", true)
        set(v) { prefs.edit().putBoolean("build_cache_enabled", v).apply() }

    var forceCleanBuild: Boolean
        get() = prefs.getBoolean("force_clean_build", false)
        set(v) { prefs.edit().putBoolean("force_clean_build", v).apply() }

    var autoSave: Boolean
        get() = prefs.getBoolean("auto_save", true)
        set(v) { prefs.edit().putBoolean("auto_save", v).apply() }

    var fontSize: Int
        get() = prefs.getInt("font_size", 14)
        set(v) { prefs.edit().putInt("font_size", v).apply() }

    // ═════════════════════════════════════════════════════════
    //  Onboarding
    // ═════════════════════════════════════════════════════════

    private val _onboardingCompletedFlow = MutableStateFlow(prefs.getBoolean("onboarding_completed", false))
    val onboardingCompletedFlow: StateFlow<Boolean> = _onboardingCompletedFlow.asStateFlow()

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean("onboarding_completed", false)
        set(v) {
            prefs.edit().putBoolean("onboarding_completed", v).apply()
            _onboardingCompletedFlow.value = v
        }
}
