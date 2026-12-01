package com.codebloom.androidstudio.toolchain


import android.content.Context
import com.codebloom.androidstudio.common.Constants
import java.io.File

object ToolchainPaths {
    fun aapt2(context: Context): File =
        File(context.filesDir, "${Constants.DIR_TOOLCHAIN}/${Constants.FILE_AAPT2}")

    fun androidJar(context: Context, sdk: Int): File =
        File(context.filesDir, "${Constants.DIR_SDK}/${Constants.ASSET_PLATFORMS}/android-$sdk/${Constants.FILE_ANDROID_JAR}")
}
