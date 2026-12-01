package com.codebloom.androidstudio.common.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Android 9 → 16
 * - Android 9 (28) READ/WRITE
 * - Android 10 (29): —
 *  - Android 11+ (30+): MANAGE_EXTERNAL_STORAGE (All Files Access)
 * P0-7 FIX: on HyperOS/MIUI/ColorOS, the app-scoped intent
 *   (ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION) silently redirects to
 *   the app-details page where the "All files access" toggle doesn't appear.
 *   We now:
 *     1. Detect the ROM.
 *     2. Verify intents actually resolve via PackageManager.resolveActivity.
 *     3. Prefer the GLOBAL list on problem ROMs.
 *     4. Provide three separate helper functions so the UI can offer
 *        multiple buttons as fallbacks.
 */
object StoragePermission {

    /** Do we need MANAGE_EXTERNAL_STORAGE on this version? */
    fun requiresAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Do we need runtime READ/WRITE on this version? */
    // FIX-API29: Android 10 uses app-specific storage — no runtime WRITE needed
    fun requiresRuntimeReadWrite(): Boolean =
        Build.VERSION.SDK_INT in Build.VERSION_CODES.M..Build.VERSION_CODES.P

    /**
     * P0-7: check whether the *installed* APK actually declares
     * MANAGE_EXTERNAL_STORAGE. If this returns false while the source
     * manifest has it, the user simply needs to rebuild + reinstall.
     */
    fun isManageExternalStorageDeclared(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_PERMISSIONS
            }
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, flags as PackageManager.PackageInfoFlags)
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, flags as Int)
            }
            info.requestedPermissions?.contains(
                Manifest.permission.MANAGE_EXTERNAL_STORAGE
            ) == true
        } catch (_: Exception) { false }
    }

    /** Is the ROM from a family that redirects app-scoped intents? */
    fun isProblematicRom(): Boolean {
        val m = (Build.MANUFACTURER ?: "").lowercase()
        val b = (Build.BRAND ?: "").lowercase()
        return m.contains("xiaomi") || b.contains("xiaomi") ||
               m.contains("redmi") || b.contains("redmi") ||
               m.contains("poco") || b.contains("poco") ||
               m.contains("oneplus") || b.contains("oneplus") ||
               m.contains("realme") || b.contains("realme") ||
               m.contains("oppo") || b.contains("oppo") ||
               m.contains("vivo") || b.contains("vivo") ||
               m.contains("huawei") || b.contains("huawei") ||
               m.contains("honor") || b.contains("honor")
    }

    /**
     * - API <= 22: true
     * - API 23-28 (Android 6-9): WRITE_EXTERNAL_STORAGE
     * - API 29 (Android 10): true (
     * - API 30+ (Android 11+): isExternalStorageManager
     */
    fun hasAccess(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                Environment.isExternalStorageManager()
            }
            // FIX-API29: Android 10 uses app-specific storage — access is implicit
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
                true
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            }
            else -> true
        }
    }

    /** Permissions that must be requested via RequestPermission */
    fun runtimePermissions(): Array<String> {
        return if (requiresRuntimeReadWrite()) {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        } else emptyArray()
    }

    /**
     * P0-7: primary entry point.
     * Cascade with PackageManager.resolveActivity() checks + ROM-aware order.
     */
    fun openSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            openAppDetails(context)
            return
        }

        // On problem ROMs, the app-scoped intent redirects to app-details.
        // Prefer the global list first so the user can find our app there.
        if (isProblematicRom()) {
            if (openAllFilesAccessList(context)) return
            if (openAppSpecificAllFiles(context)) return
            openAppDetails(context)
            return
        }

        // Standard order for well-behaved ROMs
        if (openAppSpecificAllFiles(context)) return
        if (openAllFilesAccessList(context)) return
        openAppDetails(context)
    }

    /** Try the app-scoped "All files access" page. */
    fun openAppSpecificAllFiles(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved == null) return false
            context.startActivity(intent)
            true
        } catch (_: Exception) { false }
    }

    /** Try the global "All files access" list (works on all ROMs). */
    fun openAllFilesAccessList(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved == null) return false
            context.startActivity(intent)
            true
        } catch (_: Exception) { false }
    }

    /** Try app-details (last resort — user navigates manually). */
    fun openAppDetails(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) { false }
    }

    /** Text description for UI display */
    fun description(): String {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                "All-files access is required to manage projects on external storage."
            requiresRuntimeReadWrite() ->
                "Storage read/write permission is required to manage projects."
            else ->
                "Storage access is required."
        }
    }
}
