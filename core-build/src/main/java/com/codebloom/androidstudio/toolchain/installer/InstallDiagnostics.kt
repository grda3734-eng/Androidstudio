package com.codebloom.androidstudio.toolchain.installer

/**
 * InstallDiagnostic —
 * diagnostic
 * - code:
 * - title:
 * - description
 * - suggestion:
 *  - severity:    INFO/WARNING/ERROR/SUCCESS
 * - category:
 * - actions: UI
 * - relatedCodes:
 */
data class InstallDiagnostic(
    val code: String,
    val title: String,
    val description: String,
    val suggestion: String? = null,
    val severity: Severity = Severity.ERROR,
    val category: Category = Category.UNKNOWN,
    val rawError: String? = null,
    val actions: List<DiagnosticAction> = emptyList(),
    val relatedCodes: List<String> = emptyList()
) {
    enum class Severity { INFO, WARNING, ERROR, SUCCESS }

    enum class Category {
        PERMISSION,      // Install / access permission
        SIGNING,         // Signing
        STORAGE,         // Storage
        COMPATIBILITY,   // SDK/ABI
        PACKAGE_CONFLICT,// Version conflict
        SECURITY,        // Security / Play Protect
        INTEGRITY,       // APK corruption
        POLICY,          // Device policy / MDM
        NETWORK,         // Network
        SYSTEM,          // System error
        SUCCESS,
        UNKNOWN
    }

    val isBlocking: Boolean get() = severity == Severity.ERROR
    val isSuccess: Boolean get() = severity == Severity.SUCCESS
    val hasActions: Boolean get() = actions.isNotEmpty()

    fun oneLine(): String = "[$code] $title"

    fun pretty(): String = buildString {
        appendLine("─ [${category.name}/${severity.name}] $code")
        appendLine("  $title")
        appendLine("  $description")
        if (!suggestion.isNullOrBlank()) appendLine("  → $suggestion")
        if (actions.isNotEmpty()) {
            appendLine("  Actions:")
            actions.forEach { appendLine("    • ${it.label}") }
        }
        if (!rawError.isNullOrBlank()) appendLine("  raw: $rawError")
    }.trimEnd()

    companion object {
        // ═══════════════════════════════════════════════════════════
        //  PERMISSION / POLICY
        // ═══════════════════════════════════════════════════════════

        val UNKNOWN_SOURCES_DISABLED = InstallDiagnostic(
            code = "INSTALL_BLOCKED_UNKNOWN_SOURCES",
            title = "Install from unknown sources is disabled",
            description = "Android does not allow this app to install other apps.",
            suggestion = "Settings → Apps → Android Studio → Install unknown apps → Allow",
            severity = Severity.ERROR,
            category = Category.PERMISSION,
            actions = listOf(
                DiagnosticAction(DiagnosticAction.Label.OPEN_UNKNOWN_SOURCES_SETTINGS, "Open Settings"),
                DiagnosticAction(DiagnosticAction.Label.RETRY, "Retry")
            )
        )

        val BLOCKED_BY_ADMIN = InstallDiagnostic(
            code = "INSTALL_BLOCKED_BY_ADMIN",
            title = "Install blocked by device administrator",
            description = "A Device Admin or MDM policy is blocking installation.",
            suggestion = "Contact your device administrator or use a personal profile.",
            severity = Severity.ERROR,
            category = Category.POLICY
        )

        val USER_RESTRICTED = InstallDiagnostic(
            code = "INSTALL_FAILED_USER_RESTRICTED",
            title = "Install restricted by user",
            description = "The user has restricted installation in Developer Options.",
            suggestion = "Developer Options -> Install via USB / Verify apps over USB -> enable.",
            severity = Severity.ERROR,
            category = Category.POLICY
        )

        val WORK_PROFILE_BLOCKED = InstallDiagnostic(
            code = "INSTALL_WORK_PROFILE_BLOCKED",
            title = "Work profile does not allow installation",
            description = "In a Work Profile only approved apps can be installed.",
            suggestion = "Install from your personal profile or contact your IT admin.",
            severity = Severity.ERROR,
            category = Category.POLICY
        )

        // ═══════════════════════════════════════════════════════════
        //  SECURITY
        // ═══════════════════════════════════════════════════════════

        val PLAY_PROTECT_BLOCKED = InstallDiagnostic(
            code = "INSTALL_BLOCKED_PLAY_PROTECT",
            title = "Play Protect blocked installation",
            description = "The APK is signed with a debug key; Play Protect treats it as suspicious.",
            suggestion = "Play Store -> Menu -> Play Protect -> Settings -> temporarily disable scanning",
            severity = Severity.WARNING,
            category = Category.SECURITY,
            actions = listOf(
                DiagnosticAction(DiagnosticAction.Label.OPEN_PLAY_PROTECT, "Open Play Protect"),
                DiagnosticAction(DiagnosticAction.Label.RETRY, "Retry")
            )
        )

        val DEBUG_KEY_WARNING = InstallDiagnostic(
            code = "APK_SIGNED_WITH_DEBUG_KEY",
            title = "APK signed with debug key",
            description = "This APK is not suitable for Play Store publishing. For device testing it is fine.",
            suggestion = "For publishing, sign with a real (release) keystore.",
            severity = Severity.WARNING,
            category = Category.SIGNING
        )

        val DEBUGGABLE_WARNING = InstallDiagnostic(
            code = "APK_DEBUGGABLE",
            title = "APK is debuggable",
            description = "Release builds should not have `android:debuggable=\"true\"`.",
            suggestion = "Remove debuggable or set it to false in AndroidManifest.xml.",
            severity = Severity.WARNING,
            category = Category.SECURITY
        )

        val CLEARTEXT_TRAFFIC_WARNING = InstallDiagnostic(
            code = "APK_ALLOWS_CLEARTEXT",
            title = "APK allows cleartext (non-TLS) traffic",
            description = "Using cleartextTraffic=true lowers security.",
            suggestion = "Instead of cleartextTraffic, use network_security_config with explicit domains.",
            severity = Severity.WARNING,
            category = Category.SECURITY
        )

        val EXPORTED_COMPONENT_WARNING = InstallDiagnostic(
            code = "APK_HAS_EXPORTED_COMPONENTS",
            title = "APK has exported components without permission",
            description = "activity/service/receiver with android:exported=\"true\" and no permission.",
            suggestion = "Add an android:permission to exported components.",
            severity = Severity.WARNING,
            category = Category.SECURITY
        )

        // ═══════════════════════════════════════════════════════════
        //  INTEGRITY / PARSING
        // ═══════════════════════════════════════════════════════════

        val PARSE_FAILED = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED",
            title = "Package Parser rejected the APK",
            description = "APK is corrupt, signature is wrong, or manifest is invalid.",
            suggestion = "Run self-verify, then rebuild.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val PARSE_FAILED_NOT_APK = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED_NOT_APK",
            title = "File is not an APK",
            description = "Extension or content is not an APK.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val PARSE_FAILED_BAD_MANIFEST = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED_BAD_MANIFEST",
            title = "AndroidManifest.xml is corrupt",
            description = "The manifest could not be parsed.",
            suggestion = "Open the manifest in the editor and check XML syntax.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val PARSE_FAILED_MANIFEST_MALFORMED = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED_MANIFEST_MALFORMED",
            title = "Manifest is incomplete or malformed",
            description = "An invalid tag or attribute in the manifest.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val NO_CERTIFICATES = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED_NO_CERTIFICATES",
            title = "APK is not signed",
            description = "There is no signature on the APK.",
            suggestion = "Check the signing step in the pipeline.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        val INCONSISTENT_CERTIFICATES = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES",
            title = "Inconsistent signatures in APK",
            description = "Different parts of the APK are signed with different keys.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        val CERTIFICATE_ENCODING_ERROR = InstallDiagnostic(
            code = "INSTALL_PARSE_FAILED_CERTIFICATE_ENCODING",
            title = "Certificate encoding error",
            description = "The signing certificate could not be read in the correct format.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        val BAD_DEXOPT = InstallDiagnostic(
            code = "INSTALL_FAILED_DEXOPT",
            title = "DEX optimization failed",
            description = "dexopt failed for one of the dex files.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val DEXOPT_FAILED = InstallDiagnostic(
            code = "INSTALL_FAILED_BAD_DEXOPT",
            title = "dexopt failed",
            description = "Error generating OAT/VDEX for the app.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        // ═══════════════════════════════════════════════════════════
        //  COMPATIBILITY
        // ═══════════════════════════════════════════════════════════

        val INCOMPATIBLE = InstallDiagnostic(
            code = "INSTALL_FAILED_INCOMPATIBLE",
            title = "APK is incompatible with the device",
            description = "minSdk, targetSdk, or ABI is incompatible.",
            suggestion = "Lower minSdk or add the missing ABI to jniLibs.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        val NO_MATCHING_ABIS = InstallDiagnostic(
            code = "INSTALL_FAILED_NO_MATCHING_ABIS",
            title = "No matching ABI found",
            description = "The APK has no native libs for the device ABI.",
            suggestion = "Place the correct ABI (arm64-v8a) in jniLibs.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        val ABI_MISMATCH = InstallDiagnostic(
            code = "INSTALL_FAILED_ABI_MISMATCH",
            title = "ABI mismatch",
            description = "Native libs for unsupported architectures.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        val SDK_MISMATCH = InstallDiagnostic(
            code = "INSTALL_FAILED_SDK_MISMATCH",
            title = "SDK mismatch",
            description = "minSdk is higher than the device SDK.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        val TARGET_SANDBOX_VERSION_DOWNGRADE = InstallDiagnostic(
            code = "INSTALL_FAILED_TARGET_SANDBOX_VERSION_DOWNGRADE",
            title = "Target sandbox version downgrade",
            description = "targetSdkVersion is lower than the previous install.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        val MISSING_SHARED_LIBRARY = InstallDiagnostic(
            code = "INSTALL_FAILED_MISSING_SHARED_LIBRARY",
            title = "Missing shared library",
            description = "The APK needs a uses-library that is not installed.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        // ═══════════════════════════════════════════════════════════
        //  PACKAGE CONFLICT
        // ═══════════════════════════════════════════════════════════

        val ALREADY_EXISTS = InstallDiagnostic(
            code = "INSTALL_FAILED_ALREADY_EXISTS",
            title = "Another version is already installed",
            description = "The installed app is signed with a different key.",
            suggestion = "Uninstall the old app first.",
            severity = Severity.WARNING,
            category = Category.PACKAGE_CONFLICT,
            actions = listOf(
                DiagnosticAction(DiagnosticAction.Label.UNINSTALL_EXISTING, "Uninstall old version"),
                DiagnosticAction(DiagnosticAction.Label.RETRY, "Retry")
            )
        )

        val UPDATE_INCOMPATIBLE = InstallDiagnostic(
            code = "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
            title = "Existing version cannot be updated",
            description = "Signature or sharedUserId has changed.",
            suggestion = "Uninstall the old app.",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT,
            actions = listOf(DiagnosticAction(DiagnosticAction.Label.UNINSTALL_EXISTING, "Uninstall old version"))
        )

        val VERSION_DOWNGRADE = InstallDiagnostic(
            code = "INSTALL_FAILED_VERSION_DOWNGRADE",
            title = "Version downgrade is not allowed",
            description = "versionCode is lower than the installed version.",
            suggestion = "Increase versionCode in AndroidManifest.xml.",
            severity = Severity.WARNING,
            category = Category.PACKAGE_CONFLICT
        )

        val VERSION_NEWER_INSTALLED = InstallDiagnostic(
            code = "INSTALL_FAILED_VERSION_NEWER_INSTALLED",
            title = "A newer version is installed",
            description = "A higher version is installed on the device.",
            suggestion = "Uninstall the installed version or increase versionCode.",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT
        )

        val DUPLICATE_PACKAGE = InstallDiagnostic(
            code = "INSTALL_FAILED_DUPLICATE_PACKAGE",
            title = "A package with the same name exists",
            description = "Two APKs with the same packageName.",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT
        )

        val CONFLICTING_PROVIDER = InstallDiagnostic(
            code = "INSTALL_FAILED_CONFLICTING_PROVIDER",
            title = "ContentProvider conflict",
            description = "A provider with the same authority is installed on the device.",
            suggestion = "Make the authority unique (e.g. prefixed with applicationId).",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT
        )

        val DUPLICATE_PERMISSION = InstallDiagnostic(
            code = "INSTALL_FAILED_DUPLICATE_PERMISSION",
            title = "Duplicate declared permission",
            description = "A permission with the same name and a different signature.",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT
        )

        val SHARED_USER_INCOMPATIBLE = InstallDiagnostic(
            code = "INSTALL_FAILED_SHARED_USER_INCOMPATIBLE",
            title = "Incompatible sharedUserId",
            description = "A shared user exists with a different signature.",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT
        )

        val PERMISSION_MODEL_DOWNGRADE = InstallDiagnostic(
            code = "INSTALL_FAILED_PERMISSION_MODEL_DOWNGRADE",
            title = "Permission model downgrade",
            description = "targetSdk has been lowered below 23.",
            severity = Severity.ERROR,
            category = Category.PACKAGE_CONFLICT
        )

        // ═══════════════════════════════════════════════════════════
        //  STORAGE
        // ═══════════════════════════════════════════════════════════

        val INSUFFICIENT_STORAGE = InstallDiagnostic(
            code = "INSTALL_FAILED_INSUFFICIENT_STORAGE",
            title = "Insufficient storage",
            description = "The device does not have enough storage for installation.",
            suggestion = "Remove some apps or files, then try again.",
            severity = Severity.ERROR,
            category = Category.STORAGE
        )

        val MEDIA_UNAVAILABLE = InstallDiagnostic(
            code = "INSTALL_FAILED_MEDIA_UNAVAILABLE",
            title = "Internal storage unavailable",
            description = "The /data partition is not writable.",
            severity = Severity.ERROR,
            category = Category.STORAGE
        )

        val CONTAINER_ERROR = InstallDiagnostic(
            code = "INSTALL_FAILED_CONTAINER_ERROR",
            title = "Container error",
            description = "Could not create an ASEC container for installation on the SD card.",
            severity = Severity.ERROR,
            category = Category.STORAGE
        )

        val INVALID_INSTALL_LOCATION = InstallDiagnostic(
            code = "INSTALL_FAILED_INVALID_INSTALL_LOCATION",
            title = "Invalid install location",
            description = "The install location in the manifest is invalid.",
            severity = Severity.ERROR,
            category = Category.STORAGE
        )

        // ═══════════════════════════════════════════════════════════
        //  SIGNING
        // ═══════════════════════════════════════════════════════════

        val SIGNATURE_INVALID = InstallDiagnostic(
            code = "INSTALL_FAILED_SIGNATURE_INVALID",
            title = "Invalid signature",
            description = "The system rejected the APK signature.",
            suggestion = "Re-sign with a valid keystore.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        val SIGNATURE_31_INVALID = InstallDiagnostic(
            code = "INSTALL_FAILED_SIGNATURE_31_INVALID",
            title = "Invalid v3.1 signature",
            description = "The rotated signing key is incompatible with the previous one.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        val VERIFICATION_FAILURE = InstallDiagnostic(
            code = "INSTALL_FAILED_VERIFICATION_FAILURE",
            title = "APK verification failed",
            description = "The system did not verify APK integrity.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        val VERIFICATION_TIMEOUT = InstallDiagnostic(
            code = "INSTALL_FAILED_VERIFICATION_TIMEOUT",
            title = "verify APK timeout",
            description = "The system did not verify integrity in time.",
            severity = Severity.WARNING,
            category = Category.NETWORK
        )

        val VALIDATE_APP_FAILED = InstallDiagnostic(
            code = "INSTALL_FAILED_VALIDATE_APP",
            title = "APK validation failed",
            description = "The pre-install validation step failed.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val VERIFY_APP_PK_FAILED = InstallDiagnostic(
            code = "INSTALL_FAILED_VERIFY_APP_PK",
            title = "Public key validation failed",
            description = "Error while checking the signature PK.",
            severity = Severity.ERROR,
            category = Category.SIGNING
        )

        // ═══════════════════════════════════════════════════════════
        //  SYSTEM / SESSION
        // ═══════════════════════════════════════════════════════════

        val SESSION_INVALID = InstallDiagnostic(
            code = "INSTALL_FAILED_SESSION_INVALID",
            title = "Invalid install session",
            description = "PackageInstaller.Session expired or was invalidated.",
            suggestion = "Retry with a new session.",
            severity = Severity.ERROR,
            category = Category.SYSTEM
        )

        val INTERNAL_ERROR = InstallDiagnostic(
            code = "INSTALL_FAILED_INTERNAL_ERROR",
            title = "Internal system error",
            description = "PackageManager failed for internal reasons.",
            suggestion = "Restart the device or clear Package Manager cache.",
            severity = Severity.ERROR,
            category = Category.SYSTEM
        )

        val PACKAGE_CHANGED = InstallDiagnostic(
            code = "INSTALL_FAILED_PACKAGE_CHANGED",
            title = "Package changed during install",
            description = "The APK file was modified or overwritten during installation.",
            severity = Severity.ERROR,
            category = Category.SYSTEM
        )

        val ABORTED = InstallDiagnostic(
            code = "INSTALL_FAILED_ABORTED",
            title = "Install aborted",
            description = "Installation was stopped by the system or the user.",
            severity = Severity.INFO,
            category = Category.SYSTEM
        )

        val TIMEOUT = InstallDiagnostic(
            code = "INSTALL_TIMEOUT",
            title = "Install timed out",
            description = "PackageManager did not respond within the timeout.",
            suggestion = "Check whether the install dialog is still open, then retry.",
            severity = Severity.WARNING,
            category = Category.SYSTEM,
            actions = listOf(DiagnosticAction(DiagnosticAction.Label.RETRY, "Retry"))
        )

        val CANCELLED = InstallDiagnostic(
            code = "INSTALL_CANCELLED",
            title = "Install aborted",
            description = "The user or the system cancelled installation.",
            severity = Severity.INFO,
            category = Category.SYSTEM
        )

        val MISSING_SPLIT = InstallDiagnostic(
            code = "INSTALL_FAILED_MISSING_SPLIT",
            title = "Missing split APK",
            description = "Additional splits are required for installation.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val TEST_ONLY = InstallDiagnostic(
            code = "INSTALL_FAILED_TEST_ONLY",
            title = "APK is test-only",
            description = "android:testOnly=true in the manifest.",
            suggestion = "Remove testOnly for release in the pipeline.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val MISSING_PACKAGE = InstallDiagnostic(
            code = "INSTALL_FAILED_MISSING_PACKAGE",
            title = "Package not found",
            description = "Target package not found for install.",
            severity = Severity.ERROR,
            category = Category.INTEGRITY
        )

        val INVALID_URI = InstallDiagnostic(
            code = "INSTALL_FAILED_INVALID_URI",
            title = "Invalid URI",
            description = "The APK file URI could not be read.",
            severity = Severity.ERROR,
            category = Category.SYSTEM
        )

        val EPHEMERAL_FAILURE = InstallDiagnostic(
            code = "INSTALL_FAILED_EPHEMERAL",
            title = "Ephemeral app install failed",
            description = "Ephemeral app feature has a problem on this version.",
            severity = Severity.ERROR,
            category = Category.COMPATIBILITY
        )

        // ═══════════════════════════════════════════════════════════
        //  SUCCESS
        // ═══════════════════════════════════════════════════════════

        val SUCCESS_ADDED = InstallDiagnostic(
            code = "INSTALL_OK_ADDED",
            title = "App installed successfully",
            description = "Package was added for the first time.",
            severity = Severity.SUCCESS,
            category = Category.SUCCESS
        )

        val SUCCESS_REPLACED = InstallDiagnostic(
            code = "INSTALL_OK_REPLACED",
            title = "App updated",
            description = "The previous version was replaced by the new one.",
            severity = Severity.SUCCESS,
            category = Category.SUCCESS
        )

        val INSTALL_ALL_METHODS_FAILED = InstallDiagnostic(
            code = "INSTALL_ALL_METHODS_FAILED",
            title = "All install methods failed",
            description = "Neither FileProvider nor Session succeeded.",
            suggestion = "Make sure the device is not in a Work Profile and has enough storage.",
            severity = Severity.ERROR,
            category = Category.SYSTEM
        )
    }
}

/**
 */
data class DiagnosticAction(
    val label: Label,
    val title: String
) {
    enum class Label {
        RETRY,
        UNINSTALL_EXISTING,
        OPEN_UNKNOWN_SOURCES_SETTINGS,
        OPEN_PLAY_PROTECT,
        OPEN_APP_SETTINGS,
        OPEN_STORAGE_SETTINGS,
        OPEN_DEVELOPER_OPTIONS,
        COPY,
        SHARE,
        VIEW_DETAILS
    }
}

/**
 * exception diagnostic
 */
object InstallDiagnostics {
    fun fromException(t: Throwable): InstallDiagnostic {
        val msg = (t.message ?: "").lowercase()
        return when {
            "unknown sources" in msg || "unknown_sources" in msg ->
                InstallDiagnostic.UNKNOWN_SOURCES_DISABLED
            "blocked by admin" in msg || "user_restricted" in msg ->
                InstallDiagnostic.BLOCKED_BY_ADMIN
            "play protect" in msg || "blocked" in msg ->
                InstallDiagnostic.PLAY_PROTECT_BLOCKED
            "parse" in msg && "fail" in msg ->
                InstallDiagnostic.PARSE_FAILED
            "incompatible" in msg ->
                InstallDiagnostic.INCOMPATIBLE
            "already exists" in msg ->
                InstallDiagnostic.ALREADY_EXISTS
            "downgrade" in msg ->
                InstallDiagnostic.VERSION_DOWNGRADE
            "insufficient" in msg && "storage" in msg ->
                InstallDiagnostic.INSUFFICIENT_STORAGE
            "no matching abi" in msg ->
                InstallDiagnostic.NO_MATCHING_ABIS
            "no certificates" in msg ->
                InstallDiagnostic.NO_CERTIFICATES
            "test only" in msg ->
                InstallDiagnostic.TEST_ONLY
            else -> InstallDiagnostic(
                code = "INSTALL_UNKNOWN",
                title = "Install failed",
                description = t.message ?: "Unknown error",
                severity = InstallDiagnostic.Severity.ERROR,
                category = InstallDiagnostic.Category.UNKNOWN,
                rawError = t.stackTraceToString().take(600)
            )
        }
    }

    fun parseFromLog(log: String): InstallDiagnostic? {
        if (log.isBlank()) return null
        val lower = log.lowercase()
        return when {
            "install_failed_already_exists" in lower -> InstallDiagnostic.ALREADY_EXISTS
            "install_failed_version_downgrade" in lower -> InstallDiagnostic.VERSION_DOWNGRADE
            "install_failed_incompatible" in lower -> InstallDiagnostic.INCOMPATIBLE
            "install_failed_no_matching_abis" in lower -> InstallDiagnostic.NO_MATCHING_ABIS
            "install_parse_failed" in lower -> InstallDiagnostic.PARSE_FAILED
            "install_failed_insufficient_storage" in lower -> InstallDiagnostic.INSUFFICIENT_STORAGE
            "install_failed_blocked" in lower -> InstallDiagnostic.PLAY_PROTECT_BLOCKED
            "install_failed_test_only" in lower -> InstallDiagnostic.TEST_ONLY
            "install_failed_user_restricted" in lower -> InstallDiagnostic.USER_RESTRICTED
            "install_failed_duplicate_permission" in lower -> InstallDiagnostic.DUPLICATE_PERMISSION
            "install_failed_conflicting_provider" in lower -> InstallDiagnostic.CONFLICTING_PROVIDER
            "install_failed_update_incompatible" in lower -> InstallDiagnostic.UPDATE_INCOMPATIBLE
            else -> null
        }
    }
}
