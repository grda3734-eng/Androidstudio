package com.codebloom.androidstudio

import android.app.Application
import android.os.Build
import android.os.Environment
import com.codebloom.androidstudio.common.Constants
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.usecase.RenameRecovery
import com.codebloom.androidstudio.service.NotificationChannels
import com.codebloom.androidstudio.toolchain.AbiManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import com.codebloom.androidstudio.common.ext.projectsDir
import com.codebloom.androidstudio.domain.usecase.ProjectsDirCleaner
import com.codebloom.androidstudio.domain.usecase.TrashManager

/**
 * FIX-FOREGROUND: Tracks whether any activity is in the foreground.
 * - Auto-install must only run in foreground (Android 10+ blocks background startActivity).
 * - If build succeeds in background, apk/pkg are queued here.
 * - EditorViewModel watches isForegroundFlow to retry install when user opens the app.
 */
object AppState {
    private val _isForegroundFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    // FIX-11: MutableStateFlow<T> implements StateFlow<T> — upcast directly.
    // asStateFlow() is an extension function, cannot be called as a top-level.
    val isForegroundFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _isForegroundFlow

    val isForeground: Boolean get() = _isForegroundFlow.value
    internal fun setForeground(v: Boolean) { _isForegroundFlow.value = v }

    @Volatile var pendingInstallApk: String? = null
    @Volatile var pendingInstallPkg: String? = null

    // FIX-BUG20: pending .caproj import URI (set by MainActivity from intent)
    private val _pendingImportUri = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val pendingImportUriFlow: kotlinx.coroutines.flow.StateFlow<String?> = _pendingImportUri
    fun setPendingImportUri(uri: String?) { _pendingImportUri.value = uri }
}

class App : Application() {
    // FIX-BUG23: shared Application-scoped CoroutineScope. Replaces 6 instances
    // of throwaway CoroutineScope(Dispatchers.IO).launch that leaked their jobs.
    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    override fun onCreate() {
        super.onCreate()

        // FileLogger
        FileLogger.init(this)

        // Recovery rename kill
        runRenameRecovery()

        // ABI native (
        // P1-FIX: moved off main thread — listFiles() can be slow on some devices
        appScope.launch {
            try { AbiManager.init(applicationContext) }
            catch (e: Exception) { FileLogger.logError("AbiManager.init failed", e) }
        }

        // Global Crash Handler
        installCrashHandler()

        // DI NotificationChannels
        ServiceLocator.init(this)
        NotificationChannels.create(this)

        // FIX-FOREGROUND: register lifecycle callbacks for AppState
        // FIX-BUG15: use a counter — during Activity transitions, Activity A's
        // onActivityStopped can run AFTER Activity B's onActivityStarted, so a
        // single boolean would briefly show "background". The counter makes
        // foreground state robust regardless of callback ordering.
        val startedActivityCount = java.util.concurrent.atomic.AtomicInteger(0)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                startedActivityCount.incrementAndGet()
                AppState.setForeground(true)
            }
            override fun onActivityStopped(activity: android.app.Activity) {
                val n = startedActivityCount.decrementAndGet()
                if (n <= 0) AppState.setForeground(false)
            }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })

        // ─── init theme BEFORE UI is drawn (avoids 1-frame flash) ───
        try {
            val mode = com.codebloom.androidstudio.ui.theme.ThemeMode
                .fromInt(ServiceLocator.settingsRepository.themeMode)
            com.codebloom.androidstudio.ui.theme.AppThemeColors.dark = when (mode) {
                com.codebloom.androidstudio.ui.theme.ThemeMode.DARK -> true
                com.codebloom.androidstudio.ui.theme.ThemeMode.LIGHT -> false
                com.codebloom.androidstudio.ui.theme.ThemeMode.SYSTEM -> {
                    val nightMode = resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK
                    nightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
                }
            }
        } catch (_: Exception) { }

        // FIX-09: migrateFromQ is heavy I/O — run off main thread
        appScope.launch {
            try { migrateFromQ() } catch (e: Exception) {
                FileLogger.logError("migrateFromQ async failed", e)
            }
        }

        FileLogger.log("App started")

        // Startup cleanup: stray files + stale trash (background)
        appScope.launch {
            try {
                val dir = projectsDir
                val report = ProjectsDirCleaner.clean(dir)
                if (report.totalRemoved > 0) {
                    FileLogger.log("ProjectsDirCleaner: removed ${report.totalRemoved} stray entries")
                }
                TrashManager.cleanupStaleTrash(dir)
            } catch (e: Exception) {
                FileLogger.logError("Startup cleanup failed", e)
            }
        }

        // ═══════════════════════════════════════════════════════════
        //  Cache health check — heals corrupt cache entries from
        //  previous crashes (incomplete writes, missing markers)
        // ═══════════════════════════════════════════════════════════
        appScope.launch {
            try {
                val cacheRoot = com.codebloom.androidstudio.di.ServiceLocator.buildCacheRoot
                val report = com.codebloom.androidstudio.domain.build.cache.CacheHealth.check(cacheRoot)
                if (report.hasIssues) {
                    val healed = com.codebloom.androidstudio.domain.build.cache.CacheHealth.heal(report)
                    FileLogger.log("CacheHealth: ${report.totalEntries} total, " +
                        "${report.healthyEntries} healthy, ${report.issues.size} corrupt, $healed healed")
                } else if (report.totalEntries > 0) {
                    FileLogger.log("CacheHealth: ${report.totalEntries} healthy entries")
                }
            } catch (e: Exception) {
                FileLogger.logError("CacheHealth startup failed", e)
            }
        }

        // [INIT-READY] Single coordinated readiness signal.
        //   • Gives existing async inits a head-start (delay 150ms)
        //   • Pre-loads projects so Dashboard doesn't hit disk on first render
        //   • Bounded 3s timeout — never blocks SplashScreen indefinitely
        //   • Always marks ready (finally) — even on failure
        appScope.launch {
            try { kotlinx.coroutines.delay(150) } catch (_: Exception) { }
            // FIX-BUG05: withTimeoutOrNull could NOT interrupt loadAll()'s
            // blocking file walk — timeout would fire only after loadAll
            // completed. Now we launch refresh() in a child job and wait
            // at most 3s via join(). If it's still running, markReady()
            // fires anyway and refresh keeps going in the background; the
            // Dashboard picks up results via StateFlow.
            val refreshJob = launch {
                try {
                    ServiceLocator.projectRepository.refresh()
                } catch (e: Exception) {
                    FileLogger.logError("initial project refresh failed", e)
                }
            }
            try {
                kotlinx.coroutines.withTimeoutOrNull(3000L) { refreshJob.join() }
            } catch (_: Exception) { }
            com.codebloom.androidstudio.ui.screen.AppInitState.markReady()
            FileLogger.log("AppInitState: ready signal sent (refresh may continue in background)")
        }
    }

    /**
     * Package Rename
     */
    private fun runRenameRecovery() {
        // BUG-#9-FIX: run recovery off the main thread to avoid ANR at startup
        val appContext = applicationContext
        appScope.launch {
            try {
                val result = RenameRecovery.runIfNeeded(appContext)
                if (result.recovered.isNotEmpty()) {
                    FileLogger.log("✅ Recovered projects: ${result.recovered.joinToString()}")
                }
                if (result.cleanedUp.isNotEmpty()) {
                    FileLogger.log("🧹 Cleaned up markers: ${result.cleanedUp.joinToString()}")
                }
                if (result.failed.isNotEmpty()) {
                    FileLogger.log("❌ Recovery failed for: ${result.failed.joinToString()}")
                }
            } catch (e: Exception) {
                FileLogger.logError("RenameRecovery crashed", e)
            }
        }
    }

    /**
     * FIX26: copy projects from getExternalFilesDir (Android 10) to
     * Environment.getExternalStorageDirectory (Android 11+).
     */
    private fun migrateFromQ() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val oldBase = getExternalFilesDir(null) ?: return
            val oldDir = File(oldBase, Constants.DIR_PROJECTS)
            val newDir = File(Environment.getExternalStorageDirectory(), Constants.DIR_PROJECTS)
            if (!oldDir.exists() || !oldDir.isDirectory) return
            if (oldDir.absolutePath == newDir.absolutePath) return
            val marker = File(newDir, ".migrated_from_q")
            if (marker.exists()) return
            newDir.mkdirs()
            var count = 0
            oldDir.listFiles()?.forEach { src ->
                val dst = File(newDir, src.name)
                if (!dst.exists()) {
                    try {
                        src.copyRecursively(dst, overwrite = false)
                        src.deleteRecursively()
                        count++
                    } catch (e: Exception) {
                        FileLogger.logError("Migration failed: ${src.name}", e)
                    }
                }
            }
            try { marker.writeText("migrated=${System.currentTimeMillis()} count=$count") } catch (_: Exception) { }
            if (count > 0) FileLogger.log("Migrated $count projects from Q to R+")
        } catch (e: Exception) {
            FileLogger.logError("Storage migration failed", e)
        }
    }

    private fun installCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                FileLogger.log("=== UNCAUGHT EXCEPTION ===")
                FileLogger.log("Thread: ${thread.name}")
                FileLogger.log(sw.toString())
                FileLogger.log("=== END CRASH ===")
            } catch (e: Exception) {
                // silent
            }

            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        // FIX-BUG23: cancel appScope on (rare) process terminate
        try { appScope.cancel() } catch (_: Exception) { }
    }
}
