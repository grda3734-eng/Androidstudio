package com.codebloom.androidstudio.common.logger

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 */
object FileLogger {

    // FIX-02: ThreadLocal — SimpleDateFormat is not thread-safe
    private const val MAX_LOG_BYTES = 2L * 1024 * 1024
    private val fmtTL: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
    private val fmt: SimpleDateFormat get() = fmtTL.get()!!
    private var logFile: File? = null

    fun init(context: Context) {
        logFile = File(context.filesDir, "logs/build_crash.log")
        logFile?.parentFile?.mkdirs()
        // FIX30: preserve previous crash log (rename instead of wipe)
        try {
            val f = logFile
            if (f != null && f.exists() && f.length() > 0) {
                val prev = File(f.parentFile, f.name + ".prev")
                try { prev.delete() } catch (_: Exception) { }
                f.renameTo(prev)
            }
        } catch (_: Exception) { }
        logFile?.writeText("")
        log("=== BUILD SESSION START ===")
    }

    private val logLock = Any()

    fun log(message: String) {
        // FIX-13: serialize writes — SimpleDateFormat + appendText need atomicity
        synchronized(logLock) {
            val file = logFile ?: return
            try {
                val line = "[${fmt.format(Date())}] $message\n"
                // FIX-22: rotate if log exceeds 2 MB
                try {
                    if (file.length() > MAX_LOG_BYTES) {
                        val r = File(file.parentFile, file.name + ".old")
                        if (r.exists()) r.delete()
                        file.renameTo(r)
                        file.writeText("")
                    }
                } catch (_: Exception) { }
                file.appendText(line)
            } catch (e: Exception) { }
        }
    }

    fun logError(message: String, t: Throwable? = null) {
        log("ERROR: $message")
        t?.let { log("STACK: ${it.stackTraceToString().take(2000)}") }
    }

    fun read(): String = logFile?.readText() ?: "(no log)"
}
