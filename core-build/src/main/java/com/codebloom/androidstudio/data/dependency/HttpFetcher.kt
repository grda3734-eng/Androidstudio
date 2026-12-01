package com.codebloom.androidstudio.data.dependency


import com.codebloom.androidstudio.common.logger.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class HttpFetcher(
    private val userAgent: String = "AndroidStudioIDE/1.0 (Android)"
) {
    data class FetchResult(
        val success: Boolean,
        val data: ByteArray? = null,
        val file: File? = null,
        val error: String? = null,
        val httpCode: Int = -1
    )

    /** Adaptive timeout based on host */
    private fun timeoutFor(url: String): Int = when {
        url.contains("jitpack.io") -> 45_000
        url.contains("dl.google.com") -> 10_000
        url.contains("repo1.maven.org") -> 15_000
        else -> 20_000
    }

    suspend fun fetchBytes(url: String, maxRetries: Int = 2, timeoutMs: Int = -1): FetchResult =
        withContext(Dispatchers.IO) {
            val timeout = if (timeoutMs > 0) timeoutMs else timeoutFor(url)
            var lastError: String? = null
            for (attempt in 0..maxRetries) {
                if (attempt > 0) delay((500L * attempt * attempt)) // exponential backoff
                try {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", userAgent)
                        setRequestProperty("Accept", "*/*")
                        connectTimeout = timeout
                        readTimeout = timeout
                        instanceFollowRedirects = true
                    }
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        conn.disconnect()
                        return@withContext FetchResult(true, data = bytes, httpCode = code)
                    } else if (code == 404) {
                        conn.disconnect()
                        return@withContext FetchResult(false, error = "Not found (404)", httpCode = 404)
                    } else if (code in 500..599) {
                        conn.disconnect()
                        lastError = "HTTP $code (server error)"
                    } else {
                        conn.disconnect()
                        return@withContext FetchResult(false, error = "HTTP $code", httpCode = code)
                    }
                } catch (e: Exception) { lastError = e.message ?: "unknown" }
            }
            FetchResult(false, error = lastError ?: "Failed after retries")
        }

    suspend fun fetchToFile(
        url: String,
        target: File,
        onProgress: ((Long, Long) -> Unit)? = null,
        maxRetries: Int = 2,
        timeoutMs: Int = -1
    ): FetchResult = withContext(Dispatchers.IO) {
        val timeout = if (timeoutMs > 0) timeoutMs else timeoutFor(url) * 2
        var lastError: String? = null
        for (attempt in 0..maxRetries) {
            if (attempt > 0) delay(500L * attempt * attempt)
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    connectTimeout = timeout
                    readTimeout = timeout
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    if (code == 404) return@withContext FetchResult(false, error = "404", httpCode = 404)
                    lastError = "HTTP $code"; continue
                }
                val total = conn.contentLengthLong
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                if (tmp.exists()) tmp.delete()
                var read = 0L
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(16384)
                        var n: Int
                        while (input.read(buf).also { n = it } != -1) {
                            output.write(buf, 0, n); read += n
                            onProgress?.invoke(read, total)
                        }
                    }
                }
                conn.disconnect()
                if (!tmp.renameTo(target)) { tmp.copyTo(target, true); tmp.delete() }
                return@withContext FetchResult(true, file = target, httpCode = code)
            } catch (e: Exception) {
                lastError = e.message ?: "unknown"
                FileLogger.log("Fetch failed ($url): $lastError")
            }
        }
        FetchResult(false, error = lastError ?: "Failed after retries")
    }

    suspend fun fetchBytesFromAny(urls: List<String>, timeoutMs: Int = -1): FetchResult =
        withContext(Dispatchers.IO) {
            var lastErr: String? = null
            for (url in urls) {
                val r = fetchBytes(url, maxRetries = 1, timeoutMs = timeoutMs)
                if (r.success) return@withContext r
                lastErr = r.error
                if (r.httpCode == 404) continue
            }
            FetchResult(false, error = lastErr ?: "Not found in any repository")
        }
}
