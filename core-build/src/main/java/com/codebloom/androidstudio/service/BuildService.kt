package com.codebloom.androidstudio.service

import android.app.Service
import java.util.concurrent.atomic.AtomicBoolean
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.build.BuildEnvironment
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.data.repository.BuildRecord
import com.codebloom.androidstudio.domain.build.pipeline.BuildPipelineV2 as BuildPipeline
import com.codebloom.androidstudio.ui.screen.editor.*
import com.codebloom.androidstudio.ui.screen.editor.problems.ErrorConsoleV3
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Foreground Service build
 * ─── ───
 * 1. → id=1001)
 * 2. → updateProgress
 * 3.
 * - → "Build Success" (id=1002)
 * - → "Build Failed" (id=1002)
 * 4. STOP_FOREGROUND_REMOVE → 1001)
 * 5. 1002)
 * 6. Cancel →
 */
class BuildService : Service() {

    companion object {
        const val ACTION_START = "com.codebloom.androidstudio.BUILD_START"
        const val ACTION_CANCEL = "com.codebloom.androidstudio.BUILD_CANCEL"
        const val EXTRA_PROJECT_PATH = "project_path"
        const val EXTRA_PROJECT_NAME = "project_name"
        const val EXTRA_VARIANT = "variant"

        fun start(
            context: Context,
            projectPath: String,
            projectName: String,
            variant: BuildVariant = BuildVariant.DEBUG
        ) {
            val i = Intent(context, BuildService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROJECT_PATH, projectPath)
                putExtra(EXTRA_PROJECT_NAME, projectName)
                putExtra(EXTRA_VARIANT, variant.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(i)
            } else {
                context.startService(i)
            }
        }

        fun cancel(context: Context) {
            val i = Intent(context, BuildService::class.java).apply {
                action = ACTION_CANCEL
            }
            try { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i) } catch (_: Exception) { }  // FIX-03
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var buildJob: Job? = null
    private val buildLock = Any()
    /** STOPSELF_RACE_FIX — Whether the service should stop itself after finish. */
    private val shouldStopSelf = AtomicBoolean(false)
    private lateinit var notif: BuildNotificationManager

    override fun onCreate() {
        super.onCreate()
        notif = BuildNotificationManager(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val path = intent.getStringExtra(EXTRA_PROJECT_PATH)
                if (path.isNullOrBlank()) {  // FIX-03
                    try {
                        val t = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                        ServiceCompat.startForeground(this, NotificationChannels.BUILD_NOTIFICATION_ID,
                            notif.buildProgressNotification("Invalid request", 0), t)
                    } catch (_: Exception) { }
                    notif.clearAll()
                    stopSelf()
                    return START_NOT_STICKY
                }
                val name = intent.getStringExtra(EXTRA_PROJECT_NAME) ?: "Project"
                val variantName = intent.getStringExtra(EXTRA_VARIANT) ?: "DEBUG"
                val variant = try {
                    BuildVariant.valueOf(variantName)
                } catch (_: Exception) { BuildVariant.DEBUG }
                startBuild(path, name, variant)
            }
            ACTION_CANCEL -> {
                // FIX-04: running
                // 5 startForeground → ANR
                // FGS obligation
                try {
                    val t = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
                    ServiceCompat.startForeground(
                        this,
                        NotificationChannels.BUILD_NOTIFICATION_ID,
                        notif.buildProgressNotification("Cancelling", 0),
                        t
                    )
                } catch (_: Exception) { }

                val job = buildJob
                if (job != null && job.isActive) {
                    job.cancel()
                    // finally block stopForeground + stopSelf
                } else {
                    // job →
                    notif.clearAll()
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

    private fun startBuild(projectPath: String, projectName: String, variant: BuildVariant = BuildVariant.DEBUG) {
        synchronized(buildLock) {
            shouldStopSelf.set(false)
        if (buildJob?.isActive == true) return

        // ═══ 1. ═══
        notif.cancelResult()

        // ═══ 2. Foreground ═══
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0

        try {
            ServiceCompat.startForeground(
                this,
                NotificationChannels.BUILD_NOTIFICATION_ID,
                notif.buildProgressNotification("Preparing...", 0),
                fgsType
            )
        } catch (e: Exception) {
            android.util.Log.e("BuildService", "startForeground failed: ${e.message}")
            notif.clearAll()
            stopSelf()
            return
        }

        // ═══ 3. Job ═══
        buildJob = scope.launch {
            val myJob = coroutineContext[Job]
            var wasCancelled = false

            try {
                val pkgName = readPackageName(projectPath) ?: ""
                BuildForegroundState.start(projectPath, projectName, pkgName, variant)
                runBuild(projectPath, projectName, pkgName, variant)
            } catch (e: CancellationException) {
                wasCancelled = true
                BuildForegroundState.appendLog(LogLevel.WARNING, "Build cancelled")
                BuildForegroundState.finish(false, null, "Cancelled")
                throw e
            } catch (e: Throwable) {
                BuildForegroundState.appendLog(LogLevel.ERROR, "Fatal: ${e.message}")
                BuildForegroundState.finish(false, null, e.message ?: "Unknown error")
            } finally {
                withContext(NonCancellable) {
                    if (!wasCancelled) {
                        val finalState = BuildForegroundState.current()
                        val isSuccess = finalState.phase == BuildPhase.DONE
                        notif.showBuildResult(
                            success = isSuccess,
                            projectName = projectName,
                            apkPath = finalState.apkPath
                        )
                    }

                    // NotificationManager
                    delay(150)

                    try {
                        ServiceCompat.stopForeground(
                            this@BuildService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE
                        )
                    } catch (_: Exception) { }

                    // job
                    synchronized(buildLock) {
                        if (buildJob === myJob) {
                            buildJob = null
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

    private suspend fun runBuild(projectPath: String, projectName: String, packageName: String, variant: BuildVariant = BuildVariant.DEBUG) {
        val projectDir = File(projectPath)

        BuildForegroundState.appendLog(LogLevel.INFO, "=== BUILD START ===")
        BuildForegroundState.appendLog(LogLevel.INFO, "Project: $projectName")
        BuildForegroundState.appendLog(LogLevel.INFO, "--- Extracting tools ---")
        val variantTag = if (variant == BuildVariant.RELEASE) "[R] " else "[D] "
        notif.updateProgress(variantTag + "Extracting tools...", 3)

        // ═══════════ FIX_46_LOAD_ALL ═══════════
        // StateFlow
        var project = ServiceLocator.projectRepository.projects.value
            .find { it.path == projectPath }
        if (project == null) {
            project = try {
                ServiceLocator.projectRepository.loadAll()
                    .find { it.path == projectPath }
            } catch (_: Exception) {
                null
            }
        }
        // ═══════════ END FIX_46 ═══════════
        val targetSdk = (project?.targetSdk ?: 34).coerceAtMost(34)
        val minSdk = project?.minSdk ?: 24
        val versionCode = project?.versionCode ?: 1
        val versionName = project?.versionName ?: "1.0"
        val javaVersion = try {
            com.codebloom.androidstudio.domain.model.JavaVersion.fromString(project?.javaVersion)
        } catch (_: Exception) {
            com.codebloom.androidstudio.domain.model.JavaVersion.DEFAULT
        }

        val aapt2 = withContext(Dispatchers.IO) { ServiceLocator.toolchainManager.getAapt2() }
        val androidJar = withContext(Dispatchers.IO) { ServiceLocator.androidJarExtractor.extract(targetSdk) }
        val keystoreInfo = withContext(Dispatchers.IO) {
            ServiceLocator.keystoreExtractor.getKeystore(variant)
        }

        BuildForegroundState.appendLog(LogLevel.SUCCESS, "aapt2 ready")
        BuildForegroundState.appendLog(LogLevel.SUCCESS, "android.jar ready")
        BuildForegroundState.appendLog(LogLevel.SUCCESS, "keystore ready")

        // FIX-FEATURE10-VARIANT-AWARE: propagate minSdk for variant-aware AAR selection
        try {
            ServiceLocator.pomParser.targetMinSdk = minSdk
        } catch (_: Exception) { }

        val env = BuildEnvironment.create(
            projectDir, aapt2, androidJar,
            keystoreInfo.file, minSdk, targetSdk,
            variant = variant,
            keystoreAlias = keystoreInfo.alias,
            keystorePassword = keystoreInfo.password,
            javaVersion = javaVersion,
            versionCode = versionCode,
            versionName = versionName,
            useLegacyPackaging = project?.useLegacyPackaging ?: false,  // FIX-55-LEGACY-PACKAGING-CALL
            viewBindingEnabled = project?.viewBindingEnabled ?: false
        )

        val pipeline = BuildPipeline(env, object : BuildPipeline.BuildListener {

            override fun onStep(step: Int, total: Int, label: String) {
                val current = BuildForegroundState.current()
                val updated = current.steps.map { s ->
                    if (s.index < step && s.status == StepStatus.RUNNING)
                        s.copy(status = StepStatus.DONE)
                    else s
                }.toMutableList()

                val idx = updated.indexOfFirst { it.index == step }
                val newStep = BuildStep(step, total, label, StepStatus.RUNNING)
                if (idx >= 0) updated[idx] = newStep else updated.add(newStep)

                BuildForegroundState.update {
                    it.copy(
                        stepLabel = "[$step/$total] $label",
                        steps = updated.sortedBy { s -> s.index }
                    )
                }
                BuildForegroundState.appendLog(LogLevel.INFO, "[$step/$total] $label")

                val pct = (step * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)
                notif.updateProgress(label, pct)
            }

            override fun onProgress(progress: Float) {
                BuildForegroundState.update {
                    it.copy(
                        progress = progress,
                        phase = when {
                            progress < 0.10f -> BuildPhase.PREPARING
                            progress < 0.25f -> BuildPhase.COMPILING_RES
                            progress < 0.45f -> BuildPhase.COMPILING_JAVA
                            progress < 0.70f -> BuildPhase.DEXING
                            progress < 0.82f -> BuildPhase.PACKAGING
                            progress < 0.92f -> BuildPhase.ALIGNING
                            progress < 1.00f -> BuildPhase.SIGNING
                            else -> BuildPhase.DONE
                        }
                    )
                }
            }

            override fun onLog(level: String, message: String) {
                val logLevel = when (level.uppercase()) {
                    "SUCCESS" -> LogLevel.SUCCESS
                    "WARNING" -> LogLevel.WARNING
                    "ERROR" -> LogLevel.ERROR
                    else -> LogLevel.INFO
                }
                BuildForegroundState.appendLog(logLevel, message)
                // FIX-BUG01-EXT: use parseAll for full multi-line ECJ messages
                // (header + "cannot find symbol" + context lines). Line-by-line
                // parse() only captured the header, losing the actual message.
                val probs = ErrorConsoleV3.parseAll(message, projectDir)
                BuildForegroundState.appendProblems(probs)
            }
        })

        when (val result = pipeline.execute()) {
            is BuildPipeline.BuildResult.Success -> {
                val cur = BuildForegroundState.current()
                val finalSteps = cur.steps.map {
                    if (it.status == StepStatus.RUNNING) it.copy(status = StepStatus.DONE) else it
                }
                BuildForegroundState.update { it.copy(steps = finalSteps) }
                BuildForegroundState.appendLog(LogLevel.SUCCESS, "=== BUILD SUCCESS ===")
                BuildForegroundState.appendLog(LogLevel.SUCCESS, "APK: ${result.apkPath}")
                BuildForegroundState.finish(true, result.apkPath, null)
                try {
                    ServiceLocator.buildHistoryRepository.record(
                        BuildRecord(
                            projectId = projectPath,
                            success = true,
                            message = "Build succeeded",
                            timestamp = System.currentTimeMillis(),
                            variant = variant
                        )
                    )
                } catch (_: Exception) { }
                // ⚠️ finally
            }
            is BuildPipeline.BuildResult.Failure -> {
                val cur = BuildForegroundState.current()
                val finalSteps = cur.steps.map {
                    if (it.status == StepStatus.RUNNING) it.copy(status = StepStatus.FAILED) else it
                }
                BuildForegroundState.update { it.copy(steps = finalSteps) }
                BuildForegroundState.appendLog(LogLevel.ERROR, "=== BUILD FAILED ===")
                BuildForegroundState.appendLog(LogLevel.ERROR, "Step: ${result.step}")
                BuildForegroundState.appendLog(LogLevel.ERROR, result.message.take(2000))
                // FIX-ERROR-REPORTING: parse the failure message so the
                // Problems tab is populated. Previously only
                // listener.onLog() lines were parsed — the final failure
                // message (which contains the actual ECJ errors) bypassed
                // ErrorConsoleV3 entirely, leaving Problems empty even
                // when the console clearly showed an error.
                try {
                    val failureProbs = ErrorConsoleV3.parseAll(result.message, projectDir)
                    if (failureProbs.isNotEmpty()) {
                        BuildForegroundState.appendProblems(failureProbs)
                    }
                } catch (_: Exception) { }
                BuildForegroundState.finish(false, null, result.message)
                try {
                    ServiceLocator.buildHistoryRepository.record(
                        BuildRecord(
                            projectId = projectPath,
                            success = false,
                            message = result.message.take(500),
                            timestamp = System.currentTimeMillis(),
                            variant = variant
                        )
                    )
                } catch (_: Exception) { }
                // ⚠️ finally
            }
        }
    }

    private fun readPackageName(projectPath: String): String? {
        return try {
            // FIX-BUG21: removed dead `val project = loadAll()...` — was doing
            // a full disk scan on every call for no reason (the variable was
            // never read; app module is always "app").
            val appRel = "app"
            val manifest = File(projectPath, "$appRel/src/main/AndroidManifest.xml")
            if (!manifest.exists()) return null
            val content = manifest.readText()
            val regex = Regex("""package\s*=\s*"([^"]+)"""")
            regex.find(content)?.groupValues?.get(1)
        } catch (_: Exception) { null }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        // FIX-BUG14: avoid race with job's catch/finally which also mutates
        // BuildForegroundState. Snapshot BEFORE cancel, then decide based on
        // BOTH the state flag and whether a job is actually active.
        val wasRunning = BuildForegroundState.current().isRunning
        val jobWasActive = buildJob?.isActive == true
        scope.cancel()
        // Only clear truly stale state: state says running but job is dead.
        // If job WAS active, its catch(CancellationException) will call
        // finish(false, "Cancelled") which is more informative than clearing.
        if (wasRunning && !jobWasActive) {
            BuildForegroundState.clear()
        }
    }
}
