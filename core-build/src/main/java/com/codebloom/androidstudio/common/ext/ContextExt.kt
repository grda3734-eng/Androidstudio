package com.codebloom.androidstudio.common.ext

import android.content.Context
import android.os.Environment
import android.os.Build
import android.widget.Toast
import com.codebloom.androidstudio.common.Constants
import java.io.File

/**
 * FIX-03:
 * API 29 getExternalFilesDir API 30+
 * getExternalStorageDirectory() → upgrade Android 10 11
 * 1. /sdcard/AndroidStudioProjects
 * 2. startupapp-specific)
 */
// FIX-05: run migration only once
private const val PMIG = "ide_migration"
private const val KMIG = "migrated_projects_v1"

val Context.projectsDir: File
    get() {
        // FIX-API29: Android 10 (API 29) cannot access /sdcard directly when
        // targetSdk >= 30 (scoped storage). Use app-specific external dir.
        val base = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                Environment.getExternalStorageDirectory()
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
                getExternalFilesDir(null) ?: filesDir
            else ->
                Environment.getExternalStorageDirectory()
        }
        val dir = File(base, Constants.DIR_PROJECTS)
        if (!dir.exists()) dir.mkdirs()

        // FIX-05: one-shot migration flag — never scan twice
        try {
            val prefs = getSharedPreferences(PMIG, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KMIG, false)) {
                val oldBase = getExternalFilesDir(null) ?: filesDir
                val oldDir = File(oldBase, Constants.DIR_PROJECTS)
                if (oldDir.exists() &&
                    oldDir.absolutePath != dir.absolutePath &&
                    oldDir.listFiles()?.isNotEmpty() == true
                ) {
                    oldDir.listFiles()?.forEach { child ->
                        val target = File(dir, child.name)
                        if (target.exists()) return@forEach
                        try {
                            if (child.isDirectory) {
                                child.copyRecursively(target, overwrite = false)
                            } else {
                                child.copyTo(target, overwrite = false)
                            }
                        } catch (_: Exception) { }
                    }
                    try { oldDir.deleteRecursively() } catch (_: Exception) { }
                }
                prefs.edit().putBoolean(KMIG, true).apply()
            }
        } catch (_: Exception) { }

        return dir
    }

val Context.toolchainDir: File
    get() {
        val dir = File(filesDir, Constants.DIR_TOOLCHAIN)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

val Context.sdkDir: File
    get() {
        val dir = File(filesDir, Constants.DIR_SDK)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

val Context.logsDir: File
    get() {
        val dir = File(filesDir, Constants.DIR_LOGS)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

fun Context.toastShort(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

fun Context.toastLong(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
