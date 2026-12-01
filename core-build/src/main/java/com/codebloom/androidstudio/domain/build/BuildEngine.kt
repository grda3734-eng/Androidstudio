package com.codebloom.androidstudio.domain.build


import kotlinx.coroutines.flow.Flow

interface BuildEngine {
    fun build(request: BuildRequest): Flow<BuildProgress>
    suspend fun cancel()
}
