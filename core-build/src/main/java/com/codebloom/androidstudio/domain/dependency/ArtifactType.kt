package com.codebloom.androidstudio.domain.dependency

enum class ArtifactType {
    JAR,
    AAR,  // + res + manifest
    POM,  // metadata (BOM, parent)
    UNKNOWN
}
