package com.codebloom.androidstudio.toolchain.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.cancel
import java.io.File

class ApkInstallerV2(
    private val context: Context,
    private val listener: Listener
) {

    interface Listener {
        suspend fun onLog(level: String, message: String)
        suspend fun onDiagnostic(d: InstallDiagnostic)
        suspend fun onAnalysis(a: ApkAnalyzer.Analysis) {}
        suspend fun onVerify(v: ApkVerificationResult) {}
    }

    data class Result(
        val success: Boolean,
        val diagnostic: InstallDiagnostic,
        val apkPath: String? = null,
        val installedPackage: String? = null
    )

    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** FIX-10: release resources — call from ViewModel.onCleared */
    fun close() {
        try { receiverScope.cancel() } catch (_: Exception) { }
    }

    suspend fun installAndLaunch(
        apk: File,
        packageName: String,
        autoLaunch: Boolean = true
    ): Result {

        listener.onLog("INFO", "-- APK Verification --")
        val verify = withContext(Dispatchers.IO) { ApkVerifier.verify(apk, deep = true) }
        listener.onVerify(verify)
        listener.onLog(if (verify.passed) "SUCCESS" else "ERROR", verify.summary())

        verify.analysis?.let { a ->
            listener.onAnalysis(a)
            listener.onLog("INFO", "Package: ${a.packageName} v${a.versionName} (${a.versionCode})")
            listener.onLog("INFO", "SDK: min=${a.minSdk}, target=${a.targetSdk}")
            listener.onLog("INFO", "Dex: ${a.dexFiles.size}, ABI: ${a.nativeLibs.keys.joinToString(",").ifBlank { "-" }}")
            a.warnings.forEach { w -> listener.onLog("WARNING", "analysis: $w") }
        }

        if (!verify.passed) {
            val d = InstallDiagnostic.PARSE_FAILED.copy(
                description = "Self-verify failed: " + verify.errors.joinToString(),
                rawError = verify.errors.joinToString("\n")
            )
            listener.onDiagnostic(d)
            record(context, d, packageName, apk)
            return Result(false, d)
        }

        // Heuristic security warnings as diagnostics (
        verify.analysis?.let { a ->
            if (a.debuggable) {
                listener.onDiagnostic(InstallDiagnostic.DEBUGGABLE_WARNING)
            }
            if (a.usesCleartextTraffic) {
                listener.onDiagnostic(InstallDiagnostic.CLEARTEXT_TRAFFIC_WARNING)
            }
        }

        if (!canRequestPackageInstalls()) {
            listener.onLog("WARNING", "Install permission not granted")
            val d = InstallDiagnostic.UNKNOWN_SOURCES_DISABLED
            listener.onDiagnostic(d)
            record(context, d, packageName, apk)
            openUnknownSourcesSettings()
            return Result(false, d)
        }
        listener.onLog("SUCCESS", "Install permission granted")

        val a1 = tryMethod1FileProvider(apk, packageName)
        if (a1 != null) {
            record(context, a1.diagnostic, packageName, apk)
            // FIX-BUG8: honor autoLaunch here (correct scope).
            if (a1.success && autoLaunch) launchInstalledApp(packageName)
            return a1
        }

        listener.onLog("WARNING", "Method 1 failed, trying Session")
        val a2 = tryMethod2PackageInstaller(apk, packageName)
        if (a2 != null) {
            record(context, a2.diagnostic, packageName, apk)
            // FIX-BUG8: honor autoLaunch here (correct scope).
            if (a2.success && autoLaunch) launchInstalledApp(packageName)
            return a2
        }

        val fail = InstallDiagnostic.INSTALL_ALL_METHODS_FAILED
        listener.onDiagnostic(fail)
        record(context, fail, packageName, apk)
        return Result(false, fail)
    }

    private fun record(
        context: Context,
        d: InstallDiagnostic,
        pkg: String,
        apk: File
    ) {
        try {
            DiagnosticHistory.record(context, d, pkg, apk.absolutePath)
        } catch (_: Exception) { }
    }

    private suspend fun tryMethod1FileProvider(apk: File, pkg: String): Result? {
        val uri: Uri = try {
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk)
        } catch (e: Exception) {
            listener.onLog("ERROR", "FileProvider URI failed: " + e.message)
            return null
        }

        val holder = registerInstallReceiver(pkg)
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            try {
                withContext(Dispatchers.Main) { context.startActivity(intent) }
                listener.onLog("SUCCESS", "Install dialog opened")
            } catch (e: Exception) {
                listener.onLog("ERROR", "Cannot open install dialog: " + e.message)
                return null
            }
            listener.onLog("INFO", "Waiting for PackageManager response...")
            val r = waitForInstall(holder, 120_000L)  // FIX-BUG16: 180s → 120s
            val d = when (r) {
                InstallResult.SUCCESS_ADDED -> InstallDiagnostic.SUCCESS_ADDED
                InstallResult.SUCCESS_REPLACED -> InstallDiagnostic.SUCCESS_REPLACED
                InstallResult.CANCELLED -> InstallDiagnostic.CANCELLED
                InstallResult.NO_RESPONSE -> InstallDiagnostic.PLAY_PROTECT_BLOCKED
                InstallResult.TIMEOUT -> InstallDiagnostic.TIMEOUT
            }
            listener.onDiagnostic(d)
            if (d.severity == InstallDiagnostic.Severity.SUCCESS) {
                listener.onLog("SUCCESS", d.title)
                // launching is done by installAndLaunch() (parameter scope)
                return Result(true, d, apk.absolutePath, pkg)
            }
            if (d.code == "INSTALL_BLOCKED_PLAY_PROTECT") return Result(false, d, apk.absolutePath, pkg)
            if (d.code == "INSTALL_CANCELLED") return Result(false, d)
            return null
        } finally {
            try { context.unregisterReceiver(holder.receiver) } catch (_: Exception) { }
        }
    }

    private suspend fun tryMethod2PackageInstaller(apk: File, pkg: String): Result? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return null
        // FIX-BUG02 + FIX-BUG11: use try/finally to GUARANTEE both the
        // PackageInstaller.Session is closed AND the BroadcastReceiver is
        // unregistered, regardless of which branch we exit through.
        var sessionRef: PackageInstaller.Session? = null
        var holderRef: Holder? = null
        return try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply { setAppPackageName(pkg) }
            val sid = installer.createSession(params)
            val session = installer.openSession(sid)
            sessionRef = session
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val holder = registerInstallReceiver(pkg)
            holderRef = holder
            val resultIntent = Intent("com.codebloom.androidstudio.INSTALL_RESULT").apply {
                setPackage(context.packageName)
                data = Uri.parse("package:$pkg")
            }
            // FIX-BUG18: Must use FLAG_MUTABLE for PackageInstaller on Android 12+.
            // Using FLAG_IMMUTABLE causes: "The commit() status receiver
            // should come from a mutable PendingIntent".
            val piFlags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
            } else {
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = android.app.PendingIntent.getBroadcast(
                context, sid, resultIntent, piFlags
            )
            session.commit(pi.intentSender)
            // Session can be closed right after commit — commit already
            // handed off to PackageManager. Close now so finally is a no-op.
            try { session.close() } catch (_: Exception) { }
            sessionRef = null
            listener.onLog("INFO", "Session committed, awaiting result...")
            val r = waitForInstall(holder, 120_000L)
            val d = when (r) {
                InstallResult.SUCCESS_ADDED -> InstallDiagnostic.SUCCESS_ADDED
                InstallResult.SUCCESS_REPLACED -> InstallDiagnostic.SUCCESS_REPLACED
                InstallResult.CANCELLED -> InstallDiagnostic.CANCELLED
                InstallResult.NO_RESPONSE -> InstallDiagnostic.PLAY_PROTECT_BLOCKED
                InstallResult.TIMEOUT -> InstallDiagnostic.TIMEOUT
            }
            val enriched = if (holder.statusMessage != null && !d.isSuccess) {
                d.copy(rawError = holder.statusMessage,
                       description = d.description + "\n[system]: " + holder.statusMessage)
            } else d
            listener.onDiagnostic(enriched)
            if (enriched.severity == InstallDiagnostic.Severity.SUCCESS) {
                Result(true, enriched, apk.absolutePath, pkg)
            } else null
        } catch (e: SecurityException) {
            listener.onLog("WARNING", "Session requires system permission")
            null
        } catch (e: Exception) {
            listener.onLog("ERROR", "Session method failed: " + e.message)
            null
        } finally {
            // FIX-BUG11: close session on any non-success path
            try { sessionRef?.close() } catch (_: Exception) { }
            // FIX-BUG02: unregister receiver on any non-success path
            try { holderRef?.let { context.unregisterReceiver(it.receiver) } } catch (_: Exception) { }
        }
    }

    private fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            context.packageManager.canRequestPackageInstalls() else true
    }

    private fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:" + context.packageName)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            } catch (_: Exception) { }
        }
    }

    enum class InstallResult {
        SUCCESS_ADDED, SUCCESS_REPLACED, CANCELLED, TIMEOUT, NO_RESPONSE
    }

    private class Holder(
        val receiver: BroadcastReceiver,
        @Volatile var result: InstallResult? = null,
        @Volatile var statusMessage: String? = null
    )

    private fun registerInstallReceiver(pkg: String): Holder {
        lateinit var holder: Holder
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val p = intent.data?.schemeSpecificPart
                    ?: intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
                    ?: return
                if (p != pkg) return

                // CRITICAL FIX: When UPDATING an existing app, Android fires
                //   ACTION_PACKAGE_REMOVED  (EXTRA_REPLACING = true)
                // BEFORE
                //   ACTION_PACKAGE_ADDED    (EXTRA_REPLACING = true)
                // The old code treated the first as CANCELLED and unregistered
                // immediately — so the real success was never observed.
                val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)

                when (action) {
                    Intent.ACTION_PACKAGE_REMOVED -> {
                        if (isReplacing) return  // part of update — keep waiting
                        holder.result = InstallResult.CANCELLED
                    }
                    Intent.ACTION_PACKAGE_ADDED -> {
                        holder.result = if (isReplacing)
                            InstallResult.SUCCESS_REPLACED
                        else
                            InstallResult.SUCCESS_ADDED
                    }
                    Intent.ACTION_PACKAGE_REPLACED -> {
                        holder.result = InstallResult.SUCCESS_REPLACED
                    }
                    "com.codebloom.androidstudio.INSTALL_RESULT" -> {
                        // FIX-15: capture real status + message
                        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
                        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        holder.statusMessage = msg
                        holder.result = when (status) {
                            PackageInstaller.STATUS_SUCCESS -> InstallResult.SUCCESS_ADDED
                            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallResult.CANCELLED
                            PackageInstaller.STATUS_FAILURE_BLOCKED -> InstallResult.CANCELLED
                            PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallResult.NO_RESPONSE
                            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> InstallResult.NO_RESPONSE
                            PackageInstaller.STATUS_FAILURE_INVALID -> InstallResult.NO_RESPONSE
                            PackageInstaller.STATUS_FAILURE_STORAGE -> InstallResult.NO_RESPONSE
                            else -> InstallResult.NO_RESPONSE
                        }
                    }
                    else -> return
                }
                try { context.unregisterReceiver(this) } catch (_: Exception) { }
            }
        }
        holder = Holder(receiver)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction("com.codebloom.androidstudio.INSTALL_RESULT")
            addDataScheme("package")
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
        } catch (e: Exception) {
            val msg = e.message
            receiverScope.launch { listener.onLog("WARNING", "Receiver registration failed: $msg") }
        }
        return holder
    }

    private suspend fun waitForInstall(holder: Holder, timeoutMs: Long): InstallResult {
        val r = withTimeoutOrNull(timeoutMs) {
            var elapsed = 0L
            while (holder.result == null && elapsed < timeoutMs) {
                delay(250)
                elapsed += 250
            }
            holder.result
        }
        return r ?: InstallResult.TIMEOUT
    }

    fun openPlayProtectSettings() {
        try {
            val i = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.gms")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(i)
        } catch (_: Exception) { }
    }

    // FIX-BUG8: launch installed app after success
    private fun launchInstalledApp(pkg: String) {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            // silently ignore — launching is best-effort
        }
    }
}
