package com.codebloom.androidstudio.domain.usecase


import com.codebloom.androidstudio.data.repository.ProjectRepository
import com.codebloom.androidstudio.domain.model.Project

class DeleteProjectUseCase(private val repo: ProjectRepository) {
    suspend operator fun invoke(project: Project) = repo.delete(project)
}
