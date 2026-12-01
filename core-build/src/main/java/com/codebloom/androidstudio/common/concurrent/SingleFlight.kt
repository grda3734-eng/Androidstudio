package com.codebloom.androidstudio.common.concurrent

import com.codebloom.androidstudio.common.logger.FileLogger
import kotlinx.coroutines.CompletableDeferred

class SingleFlight {
    private val inFlight =
        java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> run(key: String, block: suspend () -> T): T {
        val mine = CompletableDeferred<Any?>()
        val existing = inFlight.putIfAbsent(key, mine)
        if (existing != null) {
            FileLogger.log("SINGLE-FLIGHT follower: $key")
            return existing.await() as T
        }
        try {
            val r = block(); mine.complete(r); return r
        } catch (e: Throwable) {
            mine.completeExceptionally(e); throw e
        } finally {
            inFlight.remove(key, mine)
        }
    }
    fun inflightCount(): Int = inFlight.size
}
