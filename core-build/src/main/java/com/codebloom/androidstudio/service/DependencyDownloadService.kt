package com.codebloom.androidstudio.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.ResolutionResult
import com.codebloom.androidstudio.domain.dependency.VersionConflict
import kotlinx.coroutines.*
import org.json.JSONArray

/**
 * Foreground Service
 *  1. startForeground → "Resolving dependencies..."
 * 2. updateProgress artifact
 * 3. finish →
 *  4. STOP_FOREGROUND_REMOVE
 */
class DependencyDownloadService : Service() {

    companion object {
        const val ACTION_START = "com.codebloom.androidstudio.DEPS_START"
        const val ACTION_CANCEL = "com.codebloom.androidstudio.DEPS_CANCEL"
        const val EXTRA_PROJECT_PATH = "project_path"
        const val EXTRA_COORDINATES = "coordinates"  // JSON array strings

        fun start(context: Context, projectPath: String, roots: List<String>) {
            val intent = Intent(context, DependencyDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROJECT_PATH, projectPath)
                putStringArrayListExtra(EXTRA_COORDINATES, ArrayList(roots))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context) {
            val intent = Intent(context, DependencyDownloadService::class.java).apply {
                action = ACTION_CANCEL
            }
            // FIX-04: startForegroundService on Android 8+
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) { }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var downloadJob: Job? = null
    private val lock = Any()
    // FIX-BUG24: prevents stopSelf() from killing a freshly-started job
    private val shouldStopSelf = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val projectPath = intent.getStringExtra(EXTRA_PROJECT_PATH) ?: return START_NOT_STICKY
                val coords = intent.getStringArrayListExtra(EXTRA_COORDINATES) ?: arrayListOf()
                startDownload(projectPath, coords)
            }
            ACTION_CANCEL -> {
                // FIX-04: fulfil FGS obligation BEFORE cancelling
                try {
                    val t = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                    ServiceCompat.startForeground(
                        this,
                        NotificationChannels.DEPS_NOTIFICATION_ID,
                        progressNotification("Cancelling", 0, 0),
                        t
                    )
                } catch (_: Exception) { }

                val j = downloadJob
                if (j != null && j.isActive) {
                    j.cancel()
                } else {
                    cancelNotifications()
                    try {
                        ServiceCompat.stopForeground(
                            this,
                            ServiceCompat.STOP_FOREGROUND_REMOVE
                        )
                    } catch (_: Exception) { }
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startDownload(projectPath: String, coords: List<String>) {
        synchronized(lock) {
            shouldStopSelf.set(false)
            if (downloadJob?.isActive == true) return

            // ─── Parse coordinates ───
            val requests = coords.mapNotNull { DependencyRequest.parse(it) }
            if (requests.isEmpty()) {
                // FIX-14: fulfil FGS obligation before stop
                try {
                    val t = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                    ServiceCompat.startForeground(
                        this, NotificationChannels.DEPS_NOTIFICATION_ID,
                        progressNotification("No dependencies", 0, 0), t
                    )
                } catch (_: Exception) { }
                try {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) { }
                stopSelf()
                return
            }

            // ─── Start foreground ───
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0

            try {
                ServiceCompat.startForeground(
                    this,
                    NotificationChannels.DEPS_NOTIFICATION_ID,
                    progressNotification("Preparing...", 0, requests.size),
                    fgsType
                )
            } catch (e: Exception) {
                stopSelf(); return
            }

            // FIX-14: start() inside launch so repeated start() is a no-op
            downloadJob = scope.launch {
                val myJob = coroutineContext[Job]
                DependencyForegroundState.start(coords, projectPath)
                var cancelled = false
                var success = false
                var resolved = 0
                var fromCache = 0
                var errorMsg: String? = null

                try {
                    // FIX-08: unify with build pipeline (GraphResolver + ArtifactDownloader)
                    val strategy = try {
                        val s = ServiceLocator.settingsRepository.conflictStrategy
                        if (s == "NEAREST_FIRST")
                            com.codebloom.androidstudio.data.dependency.GraphResolver.ConflictStrategy.NEAREST_FIRST
                        else
                            com.codebloom.androidstudio.data.dependency.GraphResolver.ConflictStrategy.HIGHEST_WINS
                    } catch (_: Exception) {
                        com.codebloom.androidstudio.data.dependency.GraphResolver.ConflictStrategy.HIGHEST_WINS
                    }
                    val graph = ServiceLocator.graphResolver.resolveGraph(
                        requests,
                        strategy,
                        object : com.codebloom.androidstudio.data.dependency.GraphResolver.Listener {
                            override fun onPhase(phase: String) { updateNotification(phase, 0, 0) }
                            override fun onProgress(current: Int, total: Int, item: String) {}
                            override fun onLog(level: String, message: String) {}
                            override fun onConflict(conflict: VersionConflict) {}
                        }
                    )
                    val downloader = com.codebloom.androidstudio.data.dependency.ArtifactDownloader(
                        ServiceLocator.dependencyCache,
                        ServiceLocator.httpFetcher,
                        ServiceLocator.repositoryManager,
                        ServiceLocator.verificationMetadataFor(java.io.File(projectPath))
                    )
                    // FIX08: wire download progress to state + notification
                    val artifacts = downloader.download(
                        graph.nodes,
                        object : com.codebloom.androidstudio.data.dependency.ArtifactDownloader.Listener {
                            override fun onProgress(current: Int, total: Int, artifact: String) {
                                DependencyForegroundState.updateProgress(current, total, artifact)
                                updateNotification("Downloading: $artifact", current, total)
                            }
                            override fun onLog(level: String, message: String) {
                                val lvl = when (level.uppercase()) {
                                    "SUCCESS" -> DependencyForegroundState.Level.SUCCESS
                                    "WARNING" -> DependencyForegroundState.Level.WARNING
                                    "ERROR" -> DependencyForegroundState.Level.ERROR
                                    else -> DependencyForegroundState.Level.INFO
                                }
                                DependencyForegroundState.appendLog(lvl, message)
                            }
                        }
                    )
                    // FIX-BUG9: verify all expected artifacts were downloaded
                    val expected = graph.nodes
                        .filter {
                            it.packaging != com.codebloom.androidstudio.domain.dependency.ArtifactType.POM &&
                            it.packaging != com.codebloom.androidstudio.domain.dependency.ArtifactType.UNKNOWN
                        }
                        .map { it.request.classifierKey }
                        .toSet()
                    val actual = artifacts.map { it.request.classifierKey }.toSet()
                    val missing = expected - actual
                    if (missing.isNotEmpty()) {
                        errorMsg = "Missing ${missing.size}/${expected.size} artifact(s)"
                        success = false
                        DependencyForegroundState.appendLog(
                            DependencyForegroundState.Level.ERROR,
                            "✗ Download incomplete: $errorMsg"
                        )
                    } else {
                        success = true
                    }
                    resolved = artifacts.size
                    fromCache = artifacts.count { it.fromCache }
                    // FIX-12b: enforce cache size limit after download
                    try { ServiceLocator.dependencyCache.enforceLimit() }
                    catch (_: Exception) { }
                    DependencyForegroundState.appendLog(
                        DependencyForegroundState.Level.SUCCESS,
                        "✓ Resolved $resolved artifacts ($fromCache from cache)"
                    )
                } catch (e: CancellationException) {
                    cancelled = true
                    DependencyForegroundState.appendLog(
                        DependencyForegroundState.Level.WARNING, "Cancelled")
                    // FIX07: finish on cancel so UI stops showing "running"
                    DependencyForegroundState.finish(false, 0, 0, "Cancelled")
                    throw e
                } catch (e: Throwable) {
                    errorMsg = e.message
                    DependencyForegroundState.appendLog(
                        DependencyForegroundState.Level.ERROR, "Fatal: ${e.message}")
                } finally {
                    withContext(NonCancellable) {
                        if (!cancelled) {
                            DependencyForegroundState.finish(success, resolved, fromCache, errorMsg)
                            showResultNotification(success, resolved, errorMsg)
                        }
                        delay(150)
                        try {
                            ServiceCompat.stopForeground(
                                this@DependencyDownloadService,
                                ServiceCompat.STOP_FOREGROUND_REMOVE
                            )
                        } catch (_: Exception) { }
                        // FIX-BUG24: only stopSelf if we're still the current job
                        synchronized(lock) {
                            if (downloadJob === myJob) {
                                downloadJob = null
                                shouldStopSelf.set(true)
                            }
                        }
                        if (shouldStopSelf.get()) {
                            stopSelf()
                        }
                    }
                }
            }
        }
    }

    // P3-FIX: removed unused private listener() (referenced deleted
    // DependencyResolver.Listener)

    // ═══════════════════════════════════════════════════════════
    //  Notifications
    // ═══════════════════════════════════════════════════════════

    private fun contentIntent(): android.app.PendingIntent? {
        val intent = packageManager
            .getLaunchIntentForPackage(packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            ?: return null
        return android.app.PendingIntent.getActivity(
            this, 0, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or
            android.app.PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun progressNotification(label: String, current: Int, total: Int): android.app.Notification {
        val showProgress = total > 0
        val builder = NotificationCompat.Builder(this, NotificationChannels.DEPS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading dependencies")
            .setContentText(label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (showProgress) {
            builder.setProgress(100, (current * 100 / total.coerceAtLeast(1)), false)
            builder.setSubText("$current/$total")
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun updateNotification(label: String, current: Int, total: Int) {
        try {
            val mgr = getSystemService(android.app.NotificationManager::class.java)
            mgr?.notify(
                NotificationChannels.DEPS_NOTIFICATION_ID,
                progressNotification(label, current, total)
            )
        } catch (_: Exception) { }
    }

    private fun showResultNotification(success: Boolean, count: Int, error: String?) {
        try {
            val mgr = getSystemService(android.app.NotificationManager::class.java) ?: return
            mgr.cancel(NotificationChannels.DEPS_RESULT_NOTIFICATION_ID)

            val title = if (success) "Dependencies Ready" else "Dependency Download Failed"
            val text = if (success) "$count artifact(s) cached" else (error ?: "Unknown error")
            val icon = if (success) android.R.drawable.stat_sys_download_done
                       else android.R.drawable.stat_notify_error

            val notif = NotificationCompat.Builder(this, NotificationChannels.DEPS_RESULTS_CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(contentIntent())
                .setPriority(if (success) NotificationCompat.PRIORITY_DEFAULT
                             else NotificationCompat.PRIORITY_HIGH)
                .setCategory(if (success) NotificationCompat.CATEGORY_STATUS
                             else NotificationCompat.CATEGORY_ERROR)
                .build()

            mgr.notify(NotificationChannels.DEPS_RESULT_NOTIFICATION_ID, notif)
        } catch (_: Exception) { }
    }

    private fun cancelNotifications() {
        try {
            val mgr = getSystemService(android.app.NotificationManager::class.java)
            mgr?.cancel(NotificationChannels.DEPS_NOTIFICATION_ID)
            mgr?.cancel(NotificationChannels.DEPS_RESULT_NOTIFICATION_ID)
        } catch (_: Exception) { }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        // FIX-BUG28: same race as BuildService BUG-14. Snapshot running state
        // BEFORE cancel to avoid inconsistency with job's finally/finish.
        val wasRunning = DependencyForegroundState.current().isRunning
        val jobWasActive = downloadJob?.isActive == true
        scope.cancel()
        if (wasRunning && !jobWasActive) {
            DependencyForegroundState.clear()
        }
    }
}
