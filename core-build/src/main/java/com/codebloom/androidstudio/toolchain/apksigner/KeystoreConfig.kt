package com.codebloom.androidstudio.toolchain.apksigner


data class KeystoreConfig(
    val path: String,
    val alias: String,
    val storePassword: String,
    val keyPassword: String
)
