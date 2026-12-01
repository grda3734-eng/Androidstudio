package com.codebloom.androidstudio.domain.dependency

/**
 * Maven dependency scope —
 * - COMPILE → APK
 * - RUNTIME → APK
 * - TEST →
 * - PROVIDED → android.jar)
 * - SYSTEM →
 *  - POM_IMPORT→ BOM import (scope=import + type=pom)
 */
enum class Scope {
    COMPILE, RUNTIME, TEST, PROVIDED, SYSTEM, POM_IMPORT;

    /** Is this scope included in the final build? */
    val isIncludedInBuild: Boolean
        get() = this == COMPILE || this == RUNTIME

    /** Is this a BOM import? (key to resolving Material Design) */
    val isBomImport: Boolean
        get() = this == POM_IMPORT

    companion object {
        fun parse(s: String?): Scope = when (s?.lowercase()) {
            "runtime"  -> RUNTIME
            "test"     -> TEST
            "provided" -> PROVIDED
            "system"   -> SYSTEM
            // FIX20: import only becomes POM_IMPORT when type=pom
            // (checked explicitly in PomParser.parseDeps)
            else       -> COMPILE
        }
    }
}
