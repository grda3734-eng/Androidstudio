package com.codebloom.androidstudio.toolchain.process


data class ProcessResult(
    val exitCode: Int,
    val output: String
) {
    /** Original name */
    val isSuccess: Boolean get() = exitCode == 0

    /** Alias for compatibility */
    val success: Boolean get() = exitCode == 0

    fun requireSuccess(): ProcessResult {
        if (!isSuccess) {
            throw RuntimeException("Process failed (exit $exitCode):\n$output")
        }
        return this
    }
}
