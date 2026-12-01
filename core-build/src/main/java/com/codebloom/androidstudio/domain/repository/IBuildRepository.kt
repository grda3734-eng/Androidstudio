package com.codebloom.androidstudio.domain.repository


interface IBuildRepository {
    suspend fun recordSuccess(projectId: String, ms: Long)
    suspend fun recordFailure(projectId: String, msg: String)
}
