package com.codebloom.androidstudio.domain.usecase


import android.widget.Toast
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.di.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * DeletionExecutor — runs trash-folder cleanup outside any ViewModel scope.
 *
 * Why app-wide scope?
 *   The background delete can take 30-60 s. If we used viewModelScope, then
 *   navigating away from the Dashboard would cancel the whole operation and
 *   leave orphaned files in .trash. An app-wide SupervisorJob scope survives
 *   navigation and completes cleanup in the background.
 */
object DeletionExecutor {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Clean up [trashDir] in the background, then optionally show a toast.
     *
     * @param projectName human-readable name for the toast
     * @param trashDir    location returned by TrashManager.moveToTrash()
     * @param showToast   if true, show "Project 'X' deleted" when done
     * @param onComplete  optional callback on the main thread after completion
     */
    fun submit(
        projectName: String,
        trashDir: File,
        showToast: Boolean = true,
        onComplete: (() -> Unit)? = null
    ) {
        scope.launch {
            try {
                TrashManager.progressiveDelete(trashDir)
            } catch (e: Exception) {
                FileLogger.logError("DeletionExecutor: progressiveDelete failed", e)
            }
            withContext(Dispatchers.Main) {
                if (showToast) {
                    try {
                        Toast.makeText(
                            ServiceLocator.context(),
                            "Project \"$projectName\" deleted",
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (_: Exception) { }
                }
                onComplete?.invoke()
            }
        }
    }
}
