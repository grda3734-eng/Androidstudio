package com.codebloom.androidstudio.service


import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationChannels {

    // ─── Build ───
    const val BUILD_CHANNEL_ID = "build_channel"
    const val BUILD_RESULTS_CHANNEL_ID = "build_results_channel"
    const val BUILD_NOTIFICATION_ID = 1001
    const val BUILD_RESULT_NOTIFICATION_ID = 1002

    // ─── Dependencies ───
    const val DEPS_CHANNEL_ID = "deps_channel"
    const val DEPS_RESULTS_CHANNEL_ID = "deps_results_channel"
    const val DEPS_NOTIFICATION_ID = 2001
    const val DEPS_RESULT_NOTIFICATION_ID = 2002

    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return

        // ─── Build ───
        mgr.createNotificationChannel(
            NotificationChannel(BUILD_CHANNEL_ID, "Build Progress",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Live progress while a build is running"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )
        mgr.createNotificationChannel(
            NotificationChannel(BUILD_RESULTS_CHANNEL_ID, "Build Results",
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Notifications when a build finishes"
                setShowBadge(true)
            }
        )

        // ─── Dependencies ───
        mgr.createNotificationChannel(
            NotificationChannel(DEPS_CHANNEL_ID, "Dependency Downloads",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Download progress for libraries"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )
        mgr.createNotificationChannel(
            NotificationChannel(DEPS_RESULTS_CHANNEL_ID, "Dependency Results",
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Notifications when downloads finish"
                setShowBadge(true)
            }
        )
    }
}
