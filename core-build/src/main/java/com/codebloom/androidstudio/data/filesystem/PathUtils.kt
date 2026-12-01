package com.codebloom.androidstudio.data.filesystem


object PathUtils {
    fun join(vararg parts: String): String = parts.joinToString("/")
}
