package com.codebloom.androidstudio.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
/**
 * Build
 * ─── ───
 * 1. startForeground(1001, progress) →
 * 2. updateProgress(label, pct) →
 * 3. showBuildResult(success, name, apk) → 1002)
 * 4. stopForeground(REMOVE) → 1001)
 * 5. 1002)
 */
class BuildNotificationManager(private val context: Context) {

    private val manager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /**
     * Resolves the app's launcher activity via PackageManager.
     * This avoids a direct class dependency on :app (MainActivity),
     * which would break the :core-build -> :app direction.
     * Returns null if no launch intent is available (system will
     * still show the notification without a tap target).
     */
    private fun contentIntent(): PendingIntent? {
        val intent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            ?: return null
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ═══════════════════════════════════════════════════════
    // id = 1001)
    // ═══════════════════════════════════════════════════════

    fun buildProgressNotification(label: String, progressPercent: Int): Notification {
        val clamped = progressPercent.coerceIn(0, 100)
        return NotificationCompat.Builder(context, NotificationChannels.BUILD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Building project...")
            .setContentText(label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, clamped, false)
            .setContentIntent(contentIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun updateProgress(label: String, progressPercent: Int) {
        try {
            manager.notify(
                NotificationChannels.BUILD_NOTIFICATION_ID,
                buildProgressNotification(label, progressPercent)
            )
        } catch (_: Exception) { }
    }

    fun cancelProgress() {
        try { manager.cancel(NotificationChannels.BUILD_NOTIFICATION_ID) } catch (_: Exception) { }
    }

    // ═══════════════════════════════════════════════════════
    // id = 1002)
    // ═══════════════════════════════════════════════════════

    fun showBuildResult(
        success: Boolean,
        projectName: String,
        apkPath: String?,
        isRelease: Boolean = false
    ) {
        cancelResult()

        // NOTIFICATION_VARIANT_FIX
        val title = if (success) "Build Success" else "Build Failed"
        val text = if (success) {
            if (apkPath != null) "$projectName • APK ready" else "$projectName • completed"
        } else {
            "$projectName • check console for errors"
        }
        val icon = if (success)
            android.R.drawable.stat_sys_download_done
        else
            android.R.drawable.stat_notify_error

        val notif = NotificationCompat.Builder(
            context,
            NotificationChannels.BUILD_RESULTS_CHANNEL_ID
        )
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(contentIntent())
            .setPriority(
                if (success) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_HIGH
            )
            .setCategory(
                if (success) NotificationCompat.CATEGORY_STATUS
                else NotificationCompat.CATEGORY_ERROR
            )
            .build()

        try {
            manager.notify(NotificationChannels.BUILD_RESULT_NOTIFICATION_ID, notif)
        } catch (_: Exception) { }
    }

    fun cancelResult() {
        try { manager.cancel(NotificationChannels.BUILD_RESULT_NOTIFICATION_ID) } catch (_: Exception) { }
    }

    // ═══════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════

    fun clearAll() {
        cancelProgress()
        cancelResult()
    }
}
