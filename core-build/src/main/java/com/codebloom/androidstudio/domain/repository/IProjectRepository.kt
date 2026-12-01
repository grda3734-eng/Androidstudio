package com.codebloom.androidstudio.domain.repository


import com.codebloom.androidstudio.domain.model.Project
import kotlinx.coroutines.flow.StateFlow

interface IProjectRepository {
    val projects: StateFlow<List<Project>>
    suspend fun refresh()
    suspend fun save(project: Project)
    suspend fun delete(project: Project)
}
