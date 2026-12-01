package com.codebloom.androidstudio.domain.dependency


data class VersionConflict(
    val artifactKey: String,
    val requestedVersion: String,
    val selectedVersion: String,
    val winnerReason: String = "highest-wins"
)
