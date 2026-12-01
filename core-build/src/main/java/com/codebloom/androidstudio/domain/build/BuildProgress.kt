package com.codebloom.androidstudio.domain.build


sealed interface BuildProgress {
    data class Step(val name: String, val index: Int, val total: Int) : BuildProgress
    data class Log(val message: String) : BuildProgress
    data class Progress(val percent: Int) : BuildProgress
    data class Finished(val result: BuildResult) : BuildProgress
    data class Failed(val error: String) : BuildProgress
}
