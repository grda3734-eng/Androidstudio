package com.codebloom.androidstudio.domain.build


import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.domain.model.Project

data class BuildRequest(
    val project: Project,
    val variant: BuildVariant = BuildVariant.DEBUG
)
