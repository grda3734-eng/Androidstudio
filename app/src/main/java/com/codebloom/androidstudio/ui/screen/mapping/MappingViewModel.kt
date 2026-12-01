package com.codebloom.androidstudio.ui.screen.mapping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.toolchain.mapping.MappingParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class MappingState(
    val isLoading: Boolean = true,
    val projectPath: String = "",
    val projectName: String = "",

    // ─── mapping info ───
    val mappingFile: File? = null,
    val mappingAvailable: Boolean = false,
    val totalClasses: Int = 0,
    val totalMethods: Int = 0,
    val error: String? = null,

    // ─── Query ───
    val query: String = "",
    val searchResult: MappingParser.ClassEntry? = null,
    val searchNotFound: Boolean = false,

    // ─── Stack trace deobfuscator ───
    val stacktraceInput: String = "",
    val stacktraceOutput: String = "",
    val showDeobfuscator: Boolean = false
) {
    val hasMapping: Boolean get() = mappingAvailable && mappingFile != null
    val canDeobfuscate: Boolean get() = hasMapping && stacktraceInput.isNotBlank()
}

class MappingViewModel : ViewModel() {

    private val _state = MutableStateFlow(MappingState())
    val state: StateFlow<MappingState> = _state.asStateFlow()

    private var parsed: MappingParser.ParsedMapping? = null

    fun load(projectPath: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    projectPath = projectPath,
                    error = null
                )
            }

            val projectDir = File(projectPath)
            val projectName = projectDir.name

            // mapping-*.txt build/outputs/mapping/
            val mappingDir = File(projectDir, "build/outputs/mapping")
            val candidates = listOf(
                File(mappingDir, "mapping-release.txt"),
                File(mappingDir, "mapping-debug.txt")
            )

            val found = candidates.firstOrNull { it.exists() && it.length() > 0 }

            if (found == null) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        projectName = projectName,
                        mappingAvailable = false,
                        error = "No mapping file found.\n" +
                                "Build a Release APK first — mapping is generated automatically."
                    )
                }
                return@launch
            }

            val result = withContext(Dispatchers.IO) {
                MappingParser.parse(found)
            }

            if (result == null) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        projectName = projectName,
                        mappingFile = found,
                        mappingAvailable = false,
                        error = "Failed to parse mapping file"
                    )
                }
                return@launch
            }

            parsed = result
            _state.update {
                it.copy(
                    isLoading = false,
                    projectName = projectName,
                    mappingFile = found,
                    mappingAvailable = true,
                    totalClasses = result.totalClasses,
                    totalMethods = result.totalMethods
                )
            }
        }
    }

    fun updateQuery(q: String) {
        _state.update {
            it.copy(
                query = q,
                searchResult = null,
                searchNotFound = false
            )
        }
        if (q.isBlank()) return
        performSearch(q)
    }

    private fun performSearch(q: String) {
        val mapping = parsed ?: return
        val result = mapping.lookupClassByOriginal(q)
            ?: mapping.lookupClass(q)
        _state.update {
            it.copy(
                searchResult = result,
                searchNotFound = result == null && q.isNotBlank()
            )
        }
    }

    fun toggleDeobfuscator() {
        _state.update { it.copy(showDeobfuscator = !it.showDeobfuscator) }
    }

    fun updateStacktraceInput(text: String) {
        _state.update { it.copy(stacktraceInput = text) }
    }

    fun deobfuscate() {
        val mapping = parsed ?: return
        val input = _state.value.stacktraceInput
        if (input.isBlank()) return
        val output = mapping.translateStacktrace(input)
        _state.update { it.copy(stacktraceOutput = output) }
    }

    fun clearStacktrace() {
        _state.update {
            it.copy(stacktraceInput = "", stacktraceOutput = "")
        }
    }
}
