package com.codebloom.androidstudio.domain.build


import android.app.ActivityManager
import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger

/**
 * MemoryGuard — نظارت بر حافظه قبل از مراحل سنگین (D8, AAPT2).
 */
object MemoryGuard {

    enum class Level { OK, WARN, CRITICAL, ABORT }

    data class Snapshot(
        val maxHeapBytes: Long,
        val usedHeapBytes: Long,
        val freeHeapBytes: Long,
        val usedPercent: Float,
        val availableDeviceBytes: Long,
        val totalDeviceBytes: Long,
        val lowRamDevice: Boolean,
        val level: Level
    ) {
        fun pretty(): String = buildString {
            append("Heap: ${usedHeapBytes / MB}MB / ${maxHeapBytes / MB}MB ")
            append("(${(usedPercent * 100).toInt()}%)")
            append(" | Device: ${availableDeviceBytes / MB}MB free")
            if (lowRamDevice) append(" [LOW-RAM]")
            append(" → ${level.name}")
        }

        companion object {
            const val MB = 1024L * 1024
        }
    }

    private const val WARN_THRESHOLD = 0.75f
    private const val CRITICAL_THRESHOLD = 0.88f
    private const val ABORT_THRESHOLD = 0.95f
    private const val MIN_DEVICE_FREE_BYTES = 50L * 1024 * 1024

    @Volatile private var lastCleanupAt = 0L
    private const val CLEANUP_COOLDOWN_MS = 15_000L

    fun snapshot(context: Context? = null): Snapshot {
        val rt = Runtime.getRuntime()
        val maxHeap = rt.maxMemory()
        val totalHeap = rt.totalMemory()
        val freeHeap = rt.freeMemory()
        val usedHeap = totalHeap - freeHeap
        val usedPercent = if (maxHeap > 0) usedHeap.toFloat() / maxHeap else 0f

        var availableDevice = 0L
        var totalDevice = 0L
        var lowRam = false

        if (context != null) {
            try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                availableDevice = info.availMem
                totalDevice = info.totalMem
                lowRam = am.isLowRamDevice
            } catch (_: Exception) { }
        }

        val level = computeLevel(usedPercent, availableDevice)
        return Snapshot(
            maxHeapBytes = maxHeap,
            usedHeapBytes = usedHeap,
            freeHeapBytes = freeHeap,
            usedPercent = usedPercent,
            availableDeviceBytes = availableDevice,
            totalDeviceBytes = totalDevice,
            lowRamDevice = lowRam,
            level = level
        )
    }

    private fun computeLevel(usedPercent: Float, deviceFree: Long): Level = when {
        usedPercent >= ABORT_THRESHOLD -> Level.ABORT
        usedPercent >= CRITICAL_THRESHOLD -> Level.CRITICAL
        usedPercent >= WARN_THRESHOLD -> Level.WARN
        deviceFree in 1 until MIN_DEVICE_FREE_BYTES -> Level.WARN
        else -> Level.OK
    }

    fun checkBeforeHeavyStep(
        context: Context,
        stepName: String,
        onWarning: ((Snapshot) -> Unit)? = null
    ): Boolean {
        val snap = snapshot(context)
        FileLogger.log("MemoryGuard [$stepName]: ${snap.pretty()}")

        return when (snap.level) {
            Level.OK -> true
            Level.WARN -> {
                onWarning?.invoke(snap)
                maybeCleanup(aggressive = false)
                true
            }
            Level.CRITICAL -> {
                onWarning?.invoke(snap)
                maybeCleanup(aggressive = true)
                val after = snapshot(context)
                if (after.level == Level.ABORT) {
                    FileLogger.log("MemoryGuard: ABORT after cleanup at $stepName")
                    false
                } else true
            }
            Level.ABORT -> {
                FileLogger.log("MemoryGuard: ABORT before $stepName")
                onWarning?.invoke(snap)
                false
            }
        }
    }

    private fun maybeCleanup(aggressive: Boolean) {
        val now = System.currentTimeMillis()
        if (now - lastCleanupAt < CLEANUP_COOLDOWN_MS) return
        lastCleanupAt = now
        try {
            if (aggressive) {
                System.gc()
                System.runFinalization()
            }
            cleanupTempFiles()
        } catch (e: Exception) {
            FileLogger.logError("MemoryGuard cleanup failed", e)
        }
    }

    private fun cleanupTempFiles() {
        try {
            val tmp = System.getProperty("java.io.tmpdir") ?: return
            val dir = java.io.File(tmp)
            if (!dir.exists()) return
            val cutoff = System.currentTimeMillis() - 60_000L
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoff && f.name.endsWith(".tmp")) {
                    f.delete()
                }
            }
        } catch (_: Exception) { }
    }

    fun recommendations(snap: Snapshot): List<String> {
        val out = mutableListOf<String>()
        if (snap.lowRamDevice) out.add("Device is low-RAM — reduce parallel steps")
        if (snap.usedPercent > WARN_THRESHOLD) out.add("Heap usage high — clear dependency cache")
        if (snap.availableDeviceBytes in 1 until MIN_DEVICE_FREE_BYTES)
            out.add("Device storage low — free up space")
        if (snap.level == Level.CRITICAL || snap.level == Level.ABORT) {
            out.add("Close other apps to free memory")
        }
        return out
    }
}
