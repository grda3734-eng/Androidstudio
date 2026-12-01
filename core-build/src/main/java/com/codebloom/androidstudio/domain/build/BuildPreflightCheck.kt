package com.codebloom.androidstudio.domain.build


import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.domain.model.Project
import com.codebloom.androidstudio.toolchain.AbiManager
import com.codebloom.androidstudio.toolchain.ReleaseKeystoreManager
import java.io.File

/**
 * BuildPreflightCheck — اعتبارسنجی سریع قبل از build.
 *
 * ⚠️ این تابع باید در Dispatchers.IO اجرا شود (file I/O دارد).
 */
object BuildPreflightCheck {

    data class Result(
        val canProceed: Boolean,
        val errors: List<String>,
        val warnings: List<String>
    )

    fun check(
        context: Context,
        project: Project?,
        variant: BuildVariant
    ): Result {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (project == null) {
            errors.add("Project not found")
            return Result(false, errors, warnings)
        }

        val projectDir = File(project.path)
        if (!projectDir.exists() || !projectDir.isDirectory) {
            errors.add("Project folder missing: ${project.path}")
        }

        val manifest = File(projectDir, "app/src/main/AndroidManifest.xml")
        if (!manifest.exists()) {
            errors.add("AndroidManifest.xml missing")
        }

        val srcDir = File(projectDir, "app/src/main/java")
        if (!srcDir.exists()) {
            errors.add("Source folder missing: app/src/main/java")
        }

        // FIX-BUG16: App.onCreate kicks off AbiManager.init on a background
        // thread, but build preflight runs on the IO dispatcher too — they
        // can race, and preflight may fire before init finishes. We now
        // call init() explicitly (it's thread-safe and idempotent) so the
        // build never fails with "Toolchain not ready" just because of a
        // startup race.
        if (!AbiManager.isReady()) {
            try { AbiManager.init(context) } catch (_: Exception) { }
        }
        if (!AbiManager.isReady()) {
            errors.add("Toolchain not ready: ${AbiManager.shortStatus()}")
        }

        if (project.minSdk > project.targetSdk) {
            errors.add("minSdk > targetSdk")
        }

        if (variant == BuildVariant.RELEASE) {
            try {
                val manager = ReleaseKeystoreManager(context)
                val status = manager.checkStatus()
                if (!status.available) {
                    errors.add(
                        "Release keystore not found.\n" +
                        "     Place at: app/src/main/assets/keystore/release.keystore"
                    )
                } else if (status.alias == null) {
                    warnings.add("Keystore credentials unknown — signer will try at runtime")
                } else {
                    val validUntil = status.validUntil
                    if (validUntil != null && validUntil < System.currentTimeMillis()) {
                        errors.add("Release keystore expired")
                    } else if (validUntil != null &&
                               validUntil < System.currentTimeMillis() + 90L * 24 * 3600 * 1000) {
                        warnings.add("Keystore expires within 90 days")
                    }
                }
            } catch (e: Exception) {
                FileLogger.logError("Preflight keystore check failed", e)
                errors.add("Keystore check failed: ${e.message}")
            }
        }

        return Result(
            canProceed = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }
}
