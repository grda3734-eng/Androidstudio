package com.codebloom.androidstudio.domain.dependency


sealed interface ResolutionResult {
    data class Success(val graph: ResolutionGraph) : ResolutionResult
    data class Failure(
        val message: String,
        val partialGraph: ResolutionGraph? = null
    ) : ResolutionResult
}
