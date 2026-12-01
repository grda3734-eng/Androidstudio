package com.codebloom.androidstudio.toolchain.aapt2

object Aapt2ErrorParser {

    /**
     * output aapt2
     */
    fun parse(output: String): List<String> {
        if (output.isBlank()) return emptyList()

        val errors = output.lines().filter { line ->
            line.contains("error:", ignoreCase = true) ||
            line.contains("failed:", ignoreCase = true) ||
            line.contains("unknown option", ignoreCase = true) ||
            line.contains("unrecognized", ignoreCase = true) ||
            line.startsWith("Error") ||
            line.startsWith("ERROR") ||
            line.contains("Unsupported", ignoreCase = true)
        }.map { it.trim() }

        // output
        if (errors.isEmpty() && output.isNotBlank()) {
            return output.lines()
                .filter { it.isNotBlank() }
                .take(50)
                .map { it.trim() }
        }

        return errors
    }

    fun hasErrors(output: String): Boolean {
        if (output.isBlank()) return false
        return output.contains("error:", ignoreCase = true) ||
               output.contains("failed:", ignoreCase = true) ||
               output.contains("unknown option", ignoreCase = true)
    }
}
