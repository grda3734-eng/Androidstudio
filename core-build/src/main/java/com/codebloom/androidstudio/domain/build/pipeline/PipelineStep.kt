package com.codebloom.androidstudio.domain.build.pipeline


interface PipelineStep {
    val name: String
    suspend fun execute(): Boolean
}
