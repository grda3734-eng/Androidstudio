package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class HttpFetcherResilient(
    private val userAgent: String = "AndroidStudioIDE/2.0 (Android)"
) {
    data class FetchResult(
        val success: Boolean,
        val data: ByteArray? = null,
        val file: File? = null,
        val error: String? = null,
        val httpCode: Int = -1,
        val bytesReceived: Long = 0,
        val expectedBytes: Long = 0,
        val sha1: String? = null,
        val resumed: Boolean = false
    )

    private fun timeoutFor(url: String): Int = when {
        url.contains("jitpack.io") -> 45_000
        url.contains("dl.google.com") -> 10_000
        url.contains("repo1.maven.org") -> 15_000
        else -> 20_000
    }

    suspend fun fetchBytes(url: String, maxRetries: Int = 2, timeoutMs: Int = -1): FetchResult =
        withContext(Dispatchers.IO) {
            val timeout = if (timeoutMs > 0) timeoutMs else timeoutFor(url)
            var lastErr: String? = null
            for (a in 0..maxRetries) {
                if (a > 0) { delay((500L * a * a).coerceAtMost(8000L))
                    FileLogger.log("HttpFetcher: retry ${a+1} for $url") }
                try {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", userAgent)
                        setRequestProperty("Accept", "*/*")
                        connectTimeout = timeout; readTimeout = timeout
                        instanceFollowRedirects = true
                    }
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val expected = conn.contentLengthLong
                        val bytes = conn.inputStream.use { it.readBytes() }
                        conn.disconnect()
                        if (expected > 0 && bytes.size.toLong() != expected) {
                            lastErr = "Incomplete: ${bytes.size}/$expected"; continue
                        }
                        return@withContext FetchResult(true, data = bytes, httpCode = code,
                            bytesReceived = bytes.size.toLong(), expectedBytes = expected)
                    } else if (code == 404) {
                        conn.disconnect()
                        return@withContext FetchResult(false, error = "404", httpCode = 404)
                    } else if (code in 500..599) {
                        conn.disconnect(); lastErr = "HTTP $code"
                    } else {
                        conn.disconnect()
                        return@withContext FetchResult(false, error = "HTTP $code", httpCode = code)
                    }
                } catch (e: Exception) { lastErr = e.message ?: "unknown" }
            }
            FetchResult(false, error = lastErr ?: "Failed after retries")
        }

    suspend fun fetchToFile(
        url: String,
        target: File,
        maxRetries: Int = 3,
        timeoutMs: Int = -1,
        expectedSha1: String? = null
    ): FetchResult = withContext(Dispatchers.IO) {
        val timeout = if (timeoutMs > 0) timeoutMs else timeoutFor(url) * 2
        var lastErr: String? = null

        if (target.exists() && target.length() > 0) {
            if (expectedSha1 == null) {
                return@withContext FetchResult(true, file = target,
                    bytesReceived = target.length(), expectedBytes = target.length())
            }
            val actual = try { computeSha1(target) } catch (_: Exception) { null }
            if (actual != null && actual.equals(expectedSha1, true)) {
                return@withContext FetchResult(true, file = target,
                    bytesReceived = target.length(), expectedBytes = target.length(), sha1 = actual)
            }
            try { target.delete() } catch (_: Exception) { }
        }

        for (attempt in 0..maxRetries) {
            if (attempt > 0) { delay((500L * attempt * attempt).coerceAtMost(10000L))
                FileLogger.log("fetchToFile retry ${attempt+1}/${maxRetries+1}: $url") }
            try {
                target.parentFile?.mkdirs()
                val part = File(target.parentFile, "${target.name}.part")
                var resumeFrom = if (part.exists()) part.length() else 0L

                if (part.exists() && expectedSha1 != null && part.length() > 0) {
                    val tmpSha = try { computeSha1(part) } catch (_: Exception) { null }
                    if (tmpSha != null && tmpSha.equals(expectedSha1, true)) {
                        if (!part.renameTo(target)) {
                            part.copyTo(target, overwrite = true); part.delete()
                        }
                        return@withContext FetchResult(true, file = target,
                            bytesReceived = target.length(),
                            expectedBytes = target.length(), sha1 = expectedSha1)
                    }
                    try { part.delete() } catch (_: Exception) { }
                    resumeFrom = 0
                }

                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    connectTimeout = timeout; readTimeout = timeout
                    instanceFollowRedirects = true
                    if (resumeFrom > 0) setRequestProperty("Range", "bytes=$resumeFrom-")
                }
                val code = conn.responseCode
                val resumed = (code == 206)
                if (code !in 200..299) {
                    conn.disconnect()
                    if (code == 404) return@withContext FetchResult(false, error = "404", httpCode = 404)
                    lastErr = "HTTP $code"; continue
                }
                if (resumeFrom > 0 && code == 200) {
                    try { part.delete() } catch (_: Exception) { }
                    resumeFrom = 0
                }
                val expected = if (resumed) resumeFrom + conn.contentLengthLong
                               else conn.contentLengthLong
                val existing = if (part.exists() && resumeFrom > 0) part.length() else 0L

                java.io.RandomAccessFile(part, "rw").use { raf ->
                    if (resumeFrom > 0) raf.seek(resumeFrom) else raf.setLength(0)
                    conn.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024)
                        var n: Int
                        while (input.read(buf).also { n = it } != -1) {
                            raf.write(buf, 0, n)
                        }
                    }
                }
                conn.disconnect()

                val finalLen = part.length()
                if (expected > 0 && finalLen != expected) {
                    lastErr = "Size mismatch: got $finalLen expected $expected"
                    try { part.delete() } catch (_: Exception) { }
                    continue
                }
                if (expectedSha1 != null) {
                    val sha = computeSha1(part)
                    if (!sha.equals(expectedSha1, true)) {
                        lastErr = "SHA1 mismatch: got $sha expected $expectedSha1"
                        try { part.delete() } catch (_: Exception) { }
                        continue
                    }
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true); part.delete()
                }
                return@withContext FetchResult(true, file = target,
                    bytesReceived = target.length(), expectedBytes = expected,
                    sha1 = expectedSha1, resumed = resumed)
            } catch (e: Exception) {
                lastErr = e.message ?: "unknown"
                FileLogger.logError("HttpFetcherResilient", e)
            }
        }
        FetchResult(false, error = lastErr ?: "Failed after retries")
    }

    private fun computeSha1(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024); var n: Int
            while (input.read(buf).also { n = it } != -1) md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
