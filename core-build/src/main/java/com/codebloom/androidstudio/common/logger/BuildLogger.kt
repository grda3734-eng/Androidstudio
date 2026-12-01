package com.codebloom.androidstudio.common.logger


import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BuildLogger {
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val _logs = MutableSharedFlow<String>(replay = 200, extraBufferCapacity = 500)
    val logs: SharedFlow<String> = _logs.asSharedFlow()

    private val buffer = StringBuilder()

    private suspend fun emit(prefix: String, msg: String) {
        val line = "[${fmt.format(Date())}] $prefix$msg"
        buffer.appendLine(line)
        _logs.emit(line)
    }

    suspend fun info(msg: String) = emit("", msg)
    suspend fun success(msg: String) = emit("✓ ", msg)
    suspend fun warning(msg: String) = emit("⚠ ", msg)
    suspend fun error(msg: String) = emit("✗ ", msg)

    fun getAll(): String = buffer.toString()
    fun clear() { buffer.clear() }
}
