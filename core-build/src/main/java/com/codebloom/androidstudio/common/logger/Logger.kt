package com.codebloom.androidstudio.common.logger


import android.util.Log
import com.codebloom.androidstudio.common.Constants

object Logger {
    fun d(message: String, tag: String = Constants.LOG_TAG) = Log.d(tag, message)
    fun i(message: String, tag: String = Constants.LOG_TAG) = Log.i(tag, message)
    fun w(message: String, tag: String = Constants.LOG_TAG) = Log.w(tag, message)
    fun e(message: String, t: Throwable? = null, tag: String = Constants.LOG_TAG) =
        Log.e(tag, message, t)
}
