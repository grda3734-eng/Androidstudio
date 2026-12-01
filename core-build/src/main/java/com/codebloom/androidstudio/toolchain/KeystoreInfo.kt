package com.codebloom.androidstudio.toolchain

import com.codebloom.androidstudio.domain.model.BuildVariant
import java.io.File

/**
 * keystore APK
 * ─── data class ───
 * File alias password
 * variant
 */
data class KeystoreInfo(
    val file: File,
    val alias: String,
    val password: String,
    val variant: BuildVariant
) {
    val isValid: Boolean get() = file.exists() && file.length() > 0
}
