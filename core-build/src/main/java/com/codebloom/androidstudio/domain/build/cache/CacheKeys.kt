package com.codebloom.androidstudio.domain.build.cache

import java.io.File

object CacheKeys {
    const val CACHE_SCHEMA_VERSION = 6

    fun extractAar(aarFile: File): String =
        ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "ExtractAar",
            ContentHasher.sha256OfFile(aarFile))

    fun resourceMerge(appResDir: File, aarHashes: List<String>): String =
        ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "ResourceMerge",
            ContentHasher.hashOfFiles(walk(appResDir)),
            aarHashes.joinToString("|"))

    fun manifestMerge(appManifest: File, libManifests: List<File>,
                      placeholders: Map<String, String>): String {
        val sorted = placeholders.entries.sortedBy { it.key }
            .joinToString("|") { "${it.key}=${it.value}" }
        return ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "ManifestMerge",
            ContentHasher.sha256OfFile(appManifest),
            ContentHasher.hashOfFiles(libManifests),
            sorted)
    }

    fun aapt2Link(compiledResZip: File, manifest: File, aapt2: File, androidJar: File,
                  minSdk: Int, targetSdk: Int, versionCode: Int, versionName: String,
                  extraPackages: List<String>): String =
        ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "Aapt2Link",
            ContentHasher.sha256OfFile(compiledResZip),
            ContentHasher.sha256OfFile(manifest),
            ContentHasher.sha256OfFile(aapt2),
            ContentHasher.sha256OfFile(androidJar),
            "minSdk=$minSdk", "targetSdk=$targetSdk",
            "versionCode=$versionCode", "versionName=$versionName",
            extraPackages.sorted().joinToString(","))

    fun ecj(sources: List<File>, gen: List<File>, androidJar: File,
            libs: List<File>, javaVer: String): String =
        ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "Ecj",
            ContentHasher.hashOfFiles(sources),
            ContentHasher.hashOfFiles(gen),
            ContentHasher.sha256OfFile(androidJar),
            ContentHasher.hashOfFiles(libs),
            "javaVer=$javaVer")

    fun d8(classes: List<File>, libs: List<File>, rules: File?,
           minApi: Int, release: Boolean,
           desugarJar: File? = null): String =
        ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "D8",
            ContentHasher.hashOfFiles(classes),
            ContentHasher.hashOfFiles(libs),
            rules?.let { ContentHasher.sha256OfFile(it) } ?: "no-rules",
            "minApi=$minApi", "release=$release",
            // FIX-BUG23: desugar jar must be in the key — same code + newer
            // desugar jar = different dex output.
            desugarJar?.let { ContentHasher.sha256OfFile(it) } ?: "no-desugar")

    fun packageApk(
        dex: List<File>,
        base: File,
        assets: File?,
        nativeLibs: File?,
        useLegacyPackaging: Boolean = false
    ): String =
        ContentHasher.composite("v$CACHE_SCHEMA_VERSION", "Package",
            ContentHasher.hashOfFiles(dex),
            ContentHasher.sha256OfFile(base),
            assets?.let { ContentHasher.hashOfFiles(walk(it)) } ?: "no-assets",
            nativeLibs?.let { ContentHasher.hashOfFiles(walk(it)) } ?: "no-native",
            // FIX-BUG16: include useLegacyPackaging — .so compression depends on it
            "legacy=$useLegacyPackaging")

    private fun walk(dir: File): List<File> =
        if (!dir.exists() || !dir.isDirectory) emptyList()
        else dir.walkTopDown().filter { it.isFile }.toList()
}
