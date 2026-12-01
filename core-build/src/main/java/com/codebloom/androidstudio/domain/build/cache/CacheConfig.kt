package com.codebloom.androidstudio.domain.build.cache

/**
 * CacheConfig — feature flags.
 * Signing and Zipalign are intentionally NEVER cached.
 */
data class CacheConfig(
    val enabled: Boolean = true,
    val extractAar: Boolean = true,
    val resourceMerge: Boolean = true,
    val manifestMerge: Boolean = true,
    val aapt2Compile: Boolean = true,
    val aapt2Link: Boolean = true,
    val ecj: Boolean = true,
    val d8: Boolean = true,
    val packaging: Boolean = true
) {
    companion object {
        val DEFAULT: CacheConfig = CacheConfig()
        val ALL_OFF: CacheConfig = CacheConfig(
            enabled = false, extractAar = false, resourceMerge = false,
            manifestMerge = false, aapt2Compile = false, aapt2Link = false,
            ecj = false, d8 = false, packaging = false
        )
    }
}
