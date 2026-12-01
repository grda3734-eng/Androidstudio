package com.codebloom.androidstudio.domain.build.cache

import com.codebloom.androidstudio.common.concurrent.SingleFlight
import com.codebloom.androidstudio.common.logger.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class CacheSource { MEMORY, DISK, FRESH }
data class CachedResult<T>(val value: T, val source: CacheSource)

interface BuildCacheStore<T : Any> {
    val id: String
    val schema: String
    fun serialize(value: T, outputDir: File): File
    fun deserialize(outputDir: File): T?
    fun validate(outputDir: File): Boolean
}

class CachedTask<T : Any>(
    private val store: BuildCacheStore<T>,
    private val rootDir: File,
    private val singleFlight: SingleFlight = SingleFlight(),
    private val maxMemoryEntries: Int = 32
) {
    private val memoryCache = java.util.concurrent.ConcurrentHashMap<String, T>()
    private val memLock = Any()

    suspend fun execute(keyInput: String, block: suspend () -> T): CachedResult<T> {
        val fullKey = ContentHasher.composite(store.schema, keyInput)
        return singleFlight.run("${store.id}:$fullKey") { doExecute(fullKey, block) }
    }

    private suspend fun doExecute(
        fullKey: String,
        block: suspend () -> T
    ): CachedResult<T> = withContext(Dispatchers.IO) {
        synchronized(memLock) {
            memoryCache[fullKey]?.let {
                FileLogger.log("CACHE MEM HIT ${store.id} ${fullKey.take(12)}")
                return@withContext CachedResult(it, CacheSource.MEMORY)
            }
        }
        val entryDir = File(rootDir, "${store.id}/$fullKey")
        if (entryDir.exists()) {
            try {
                if (store.validate(entryDir)) {
                    val loaded = store.deserialize(entryDir)
                    if (loaded != null) {
                        FileLogger.log("CACHE DISK HIT ${store.id} ${fullKey.take(12)}")
                        putMemory(fullKey, loaded)
                        return@withContext CachedResult(loaded, CacheSource.DISK)
                    }
                }
                FileLogger.log("CACHE CORRUPT ${store.id} ${fullKey.take(12)} — evicting")
            } catch (e: Exception) {
                FileLogger.logError("CACHE READ FAIL ${store.id}", e)
            }
            try { entryDir.deleteRecursively() } catch (_: Exception) { }
        }
        FileLogger.log("CACHE MISS ${store.id} ${fullKey.take(12)}")
        val value = block()
        val tmpDir = File(rootDir, "${store.id}/.tmp-${fullKey.take(8)}-${System.nanoTime()}")
        tmpDir.mkdirs()
        try {
            store.serialize(value, tmpDir)
            File(tmpDir, ".schema").writeText(store.schema)
            File(tmpDir, ".complete").writeText(System.currentTimeMillis().toString())
            entryDir.parentFile?.mkdirs()
            if (entryDir.exists()) entryDir.deleteRecursively()
            if (!tmpDir.renameTo(entryDir)) {
                throw IllegalStateException("Cannot publish ${store.id}/$fullKey")
            }
            putMemory(fullKey, value)
            CachedResult(value, CacheSource.FRESH)
        } catch (e: Throwable) {
            try { tmpDir.deleteRecursively() } catch (_: Exception) { }
            throw e
        }
    }

    private fun putMemory(key: String, value: T) {
        synchronized(memLock) {
            if (memoryCache.size >= maxMemoryEntries && !memoryCache.containsKey(key)) {
                memoryCache.keys.firstOrNull()?.let { memoryCache.remove(it) }
            }
            memoryCache[key] = value
        }
    }
    fun clearMemory() = synchronized(memLock) { memoryCache.clear() }
    fun clearDisk(): Int = try {
        val dir = File(rootDir, store.id)
        val n = dir.listFiles()?.size ?: 0
        if (dir.exists()) dir.deleteRecursively()
        dir.mkdirs(); n
    } catch (_: Exception) { 0 }
}
