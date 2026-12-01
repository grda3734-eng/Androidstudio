package com.codebloom.androidstudio.ui.screen.editor.problems


import com.codebloom.androidstudio.domain.build.BuildError

/** KnownErrors — catalog of common build errors with suggested fixes. */
object KnownErrors {

    data class Entry(
        val id: String,
        val pattern: Regex,
        val category: BuildError.Category,
        val title: String,
        val cause: String,
        val fixes: List<String>,
        val docUrl: String? = null
    )

    private val DB: List<Entry> = listOf(
        Entry(
            id = "kotlin-stdlib-duplicate",
            pattern = Regex("""(defined multiple times|duplicate class).*kotlin[-/]stdlib""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.DEPENDENCY,
            title = "Duplicate kotlin-stdlib",
            cause = "Multiple versions or jdk7/jdk8 variants are present in the classpath.",
            fixes = listOf(
                "The resolver detects this automatically (CapabilityResolver).",
                "Check that jdk7/jdk8 variants are not declared explicitly in build.gradle.kts.",
                "If needed, force the kotlin-stdlib group in GraphResolver."
            )
        ),
        Entry(
            id = "guava-duplicate",
            pattern = Regex("""duplicate class.*(com\\.google\\.common|com\\.google\\.guava)""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.DEPENDENCY,
            title = "Duplicate Guava or subclasses",
            cause = "guava-android and guava + listenablefuture are both present.",
            fixes = listOf(
                "The resolver will merge these entries (CapabilityResolver).",
                "If needed, add an exclusion in the POM entry."
            )
        ),
        Entry(
            id = "resource-not-found",
            pattern = Regex("""resource\\s+\\w+/\\w+\\s+not found|no resource found""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.RESOURCE,
            title = "Missing resource",
            cause = "The referenced resource does not exist or the name is misspelled.",
            fixes = listOf(
                "Define the resource in res/values/ *.xml.",
                "Verify it is registered in R.java or R.txt."
            )
        ),
        Entry(
            id = "manifest-merger-conflict",
            pattern = Regex("""manifest merger|attribute.+conflict|tools:replace""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.MANIFEST,
            title = "Manifest conflict",
            cause = "Two libraries declare the same attribute with different values.",
            fixes = listOf(
                "Use tools:replace=\"android:attrName\" in the app manifest.",
                "Use tools:node=\"remove\" to drop unwanted classes."
            )
        ),
        Entry(
            id = "min-sdk-mismatch",
            pattern = Regex("""requires\\s+minSdk(?:Version)?\\s+(\\d+).+?current\\s+(\\d+)""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.RESOURCE,
            title = "Incompatible minSdk",
            cause = "A library requires a higher minSdk than the project has.",
            fixes = listOf(
                "Increase minSdk in Project Settings to the requested value.",
                "Or downgrade the library to a compatible version."
            )
        ),
        Entry(
            id = "out-of-memory",
            pattern = Regex("""OutOfMemoryError|Java heap space|GC overhead""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.MEMORY,
            title = "Out of memory",
            cause = "The project exceeds the available heap.",
            fixes = listOf(
                "Close other apps.",
                "Clear the dependency cache (Settings -> Clear dependency cache).",
                "Reduce parallel build steps."
            )
        ),
        Entry(
            id = "no-matching-abi",
            pattern = Regex("""no matching (?:native|ABI)|INSTALL_FAILED_NO_MATCHING_ABIS""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.DEPENDENCY,
            title = "ABI mismatch",
            cause = "Native libraries are not available for the device architecture.",
            fixes = listOf(
                "Enable the correct ABI (e.g. arm64-v8a) in Project Settings.",
                "The AAR may be missing jni/<abi>/ entries for this device."
            )
        ),
        Entry(
            id = "aapt2-error",
            pattern = Regex("""aapt2.*?(error|failed)""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.RESOURCE,
            title = "AAPT2 error",
            cause = "Resource compilation or linking failed.",
            fixes = listOf(
                "Inspect the detailed AAPT2 error in the console.",
                "Fix the offending XML file."
            )
        ),
        Entry(
            id = "proguard-syntax",
            pattern = Regex("""proguard.*?(syntax|invalid|unknown option)""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.PROGUARD,
            title = "ProGuard rule error",
            cause = "Unknown directive or invalid syntax in rules.",
            fixes = listOf(
                "Open proguard-rules.pro and fix the syntax errors.",
                "If the rule comes from an AAR, ProguardRuleSanitizer will strip unknown lines."
            )
        ),
        Entry(
            id = "keystore-load-fail",
            pattern = Regex("""keystore|Cannot load keystore|alias not found""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.SIGNING,
            title = "Keystore error",
            cause = "Incorrect password or alias.",
            fixes = listOf(
                "Check release signing credentials in Settings.",
                "Verify the keystore exists at assets/keystore/release.keystore."
            )
        ),
        Entry(
            id = "network-fail",
            pattern = Regex("""UnknownHost|Connection refused|connect timed out|SSL""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.NETWORK,
            title = "Network error",
            cause = "The Maven repository is unreachable.",
            fixes = listOf(
                "Check your internet connection.",
                "Verify repository URLs in Dependencies -> Repositories.",
                "Use a mirror if the network is restricted."
            )
        ),
        Entry(
            id = "dex-format",
            pattern = Regex("""Cannot fit requested classes in a single dex|too many method""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.DEPENDENCY,
            title = "Exceeded the 64K method limit",
            cause = "The project has more methods than a single dex can hold.",
            fixes = listOf(
                "Enable MultiDex.",
                "Remove unused libraries."
            )
        ),
        Entry(
            id = "compose-compiler-mismatch",
            pattern = Regex("""compose compiler.*version|Compose Runtime""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.DEPENDENCY,
            title = "Compose compiler version mismatch",
            cause = "The Kotlin plugin and Compose compiler versions are incompatible.",
            fixes = listOf(
                "Use org.jetbrains.kotlin.plugin.compose with the same version as Kotlin."
            )
        ),
        Entry(
            id = "file-io-error",
            pattern = Regex("""Permission denied|AccessDenied|Read-only file system""", RegexOption.IGNORE_CASE),
            category = BuildError.Category.TOOLCHAIN,
            title = "File access error",
            cause = "The build folder is read-only or permissions are restricted.",
            fixes = listOf(
                "Verify Storage Permission in app Settings.",
                "Move the project to a writable location."
            )
        )
    )

    fun match(message: String): Entry? = DB.firstOrNull { it.pattern.containsMatchIn(message) }
    fun matchAll(message: String): List<Entry> = DB.filter { it.pattern.containsMatchIn(message) }
    fun all(): List<Entry> = DB
}
