package com.codebloom.androidstudio.ui.screen.settings.appearance

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.common.fonts.FontManager
import com.codebloom.androidstudio.di.ServiceLocator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AppearanceViewModel : ViewModel() {

    private val _state = MutableStateFlow(AppearanceState())
    val state: StateFlow<AppearanceState> = _state.asStateFlow()

    private val settings get() = ServiceLocator.settingsRepository
    private val context: Context get() = ServiceLocator.context()

    init {
        _state.update {
            it.copy(
                themeMode = settings.themeMode,
                codeFontId = settings.codeFontId,
                codeFontSize = settings.codeFontSize,
                downloadedFonts = computeDownloaded(),
                bundledFonts = computeBundled()
            )
        }
    }

    private fun computeDownloaded(): Set<String> {
        val set = mutableSetOf("system")
        FontManager.FONTS.forEach { spec ->
            if (spec.url == null) set.add(spec.id)
            else if (FontManager.isDownloaded(context, spec.id)) set.add(spec.id)
        }
        return set
    }

    // FIX-OFFLINE:
    private fun computeBundled(): Set<String> {
        val set = mutableSetOf<String>()
        FontManager.FONTS.forEach { spec ->
            if (spec.url != null && FontManager.isBundledInAssets(context, spec.id)) {
                set.add(spec.id)
            }
        }
        return set
    }

    fun setThemeMode(mode: Int) {
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun selectFont(id: String) {
        val spec = FontManager.findById(id) ?: return
        if (spec.url == null) {
            // System font
            applyFont(id)
            return
        }
        if (FontManager.isDownloaded(context, id)) {
            applyFont(id)
        } else {
            // Download then apply
            downloadAndApply(id)
        }
    }

    private fun applyFont(id: String) {
        settings.codeFontId = id
        _state.update {
            it.copy(
                codeFontId = id,
                snackbarMessage = "Font applied: ${FontManager.findById(id)?.displayName ?: id}"
            )
        }
    }

    fun downloadFont(id: String) {
        val spec = FontManager.findById(id) ?: return
        if (spec.url == null) return
        if (FontManager.isDownloaded(context, id)) {
            _state.update { it.copy(downloadedFonts = computeDownloaded()) }
            return
        }
        if (_state.value.downloadingFontId != null) return

        viewModelScope.launch {
            _state.update { it.copy(downloadingFontId = id, error = null) }
            val result = FontManager.download(context, id)
            result.fold(
                onSuccess = {
                    val downloaded = computeDownloaded()
                    _state.update {
                        it.copy(
                            downloadingFontId = null,
                            downloadedFonts = downloaded,
                            snackbarMessage = "Downloaded: ${spec.displayName}"
                        )
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            downloadingFontId = null,
                            error = "Download failed: ${e.message ?: "unknown"}"
                        )
                    }
                }
            )
        }
    }

    private fun downloadAndApply(id: String) {
        if (_state.value.downloadingFontId != null) return
        viewModelScope.launch {
            _state.update { it.copy(downloadingFontId = id, error = null) }
            val result = FontManager.download(context, id)
            result.fold(
                onSuccess = {
                    settings.codeFontId = id
                    _state.update {
                        it.copy(
                            downloadingFontId = null,
                            codeFontId = id,
                            downloadedFonts = computeDownloaded(),
                            snackbarMessage = "Downloaded & applied"
                        )
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            downloadingFontId = null,
                            error = "Download failed: ${e.message ?: "unknown"}"
                        )
                    }
                }
            )
        }
    }

    fun deleteFont(id: String) {
        val spec = FontManager.findById(id) ?: return
        if (spec.url == null) return
        // FIX-OFFLINE: bundled
        if (FontManager.isBundledInAssets(context, id)) {
            _state.update {
                it.copy(snackbarMessage = "This font is bundled with the app and cannot be deleted")
            }
            return
        }
        // system
        if (_state.value.codeFontId == id) {
            settings.codeFontId = "system"
        }
        FontManager.delete(context, id)
        _state.update {
            it.copy(
                downloadedFonts = computeDownloaded(),
                codeFontId = settings.codeFontId,
                snackbarMessage = "Deleted: ${spec.displayName}"
            )
        }
    }

    fun setFontSize(size: Int) {
        settings.codeFontSize = size
        _state.update { it.copy(codeFontSize = size) }
    }

    fun consumeSnackbar() = _state.update { it.copy(snackbarMessage = null) }
    fun consumeError() = _state.update { it.copy(error = null) }
}
