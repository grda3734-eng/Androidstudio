package com.codebloom.androidstudio.domain.usecase


import com.codebloom.androidstudio.domain.build.BuildEngine
import com.codebloom.androidstudio.domain.build.BuildProgress
import com.codebloom.androidstudio.domain.build.BuildRequest
import kotlinx.coroutines.flow.Flow

class BuildProjectUseCase(private val engine: BuildEngine) {
    operator fun invoke(req: BuildRequest): Flow<BuildProgress> = engine.build(req)
}
