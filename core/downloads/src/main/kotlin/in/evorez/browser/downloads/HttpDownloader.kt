package `in`.evorez.browser.downloads

import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Destination of one download. */
interface DownloadSink {
    /** Bytes already stored from an earlier attempt. */
    fun existingLength(): Long

    /** Opens for writing, appending after the existing bytes or replacing them. */
    fun open(append: Boolean): OutputStream
}

data class TransferRequest(
    val url: String,
    val userAgent: String,
    val referrer: String?,
    /** ETag or Last-Modified of the partially stored file; resuming requires it. */
    val validator: String?,
)

data class ResponseInfo(val totalBytes: Long, val mimeType: String?, val validator: String?, val resumedFrom: Long)

/** Total size and validator, when the server answers Range requests with a 206. */
data class RangeProbe(val totalBytes: Long, val validator: String?)

sealed interface TransferResult {
    data class Completed(val bytes: Long) : TransferResult
    data class Cancelled(val bytes: Long) : TransferResult
    data class Failed(val reason: String, val bytes: Long) : TransferResult
}

/**
 * Minimal, resumable HTTP(S) downloader. Redirects are followed manually so cookies are
 * only ever sent to the origin they belong to, and HTTPS never silently downgrades.
 */
class HttpDownloader(
    private val opener: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val cookies: (String) -> String? = { null },
) {
    fun download(
        request: TransferRequest,
        sink: DownloadSink,
        isCancelled: () -> Boolean,
        onResponse: (ResponseInfo) -> Unit = {},
        onProgress: (bytes: Long, total: Long) -> Unit = { _, _ -> },
    ): TransferResult {
        var received = 0L
        var connection: HttpURLConnection? = null
        return try {
            val resumeFrom = if (request.validator != null) sink.existingLength() else 0L
            val opened = connect(request, if (resumeFrom > 0) "bytes=$resumeFrom-" else null, request.validator.takeIf { resumeFrom > 0 })
            connection = opened
            val code = opened.responseCode
            val contentRange = opened.getHeaderField("Content-Range")
            val append: Boolean
            val total: Long
            when {
                code == HttpURLConnection.HTTP_PARTIAL && resumeFrom > 0 -> {
                    val start = contentRange?.substringAfter("bytes ", "")?.substringBefore('-')?.toLongOrNull()
                    if (start != resumeFrom) return TransferResult.Failed("The server resumed at the wrong position", resumeFrom)
                    append = true
                    total = contentRange.substringAfterLast('/').toLongOrNull() ?: -1L
                }
                code == HttpURLConnection.HTTP_OK -> {
                    append = false
                    total = opened.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                }
                code == 416 && resumeFrom > 0 && contentRange?.substringAfterLast('/')?.toLongOrNull() == resumeFrom ->
                    return TransferResult.Completed(resumeFrom)
                else -> return TransferResult.Failed("Server returned HTTP $code", resumeFrom)
            }
            received = if (append) resumeFrom else 0L
            val validator = opened.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") } ?: opened.getHeaderField("Last-Modified")
            onResponse(ResponseInfo(total, opened.contentType, validator, received))
            opened.inputStream.use { input ->
                sink.open(append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) return TransferResult.Cancelled(received)
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        onProgress(received, total)
                    }
                    output.flush()
                }
            }
            if (total >= 0 && received < total) TransferResult.Failed("The connection ended early", received)
            else TransferResult.Completed(received)
        } catch (e: IOException) {
            if (isCancelled()) TransferResult.Cancelled(received) else TransferResult.Failed(e.message ?: "Network error", received)
        } catch (e: SecurityException) {
            TransferResult.Failed(e.message ?: "Not permitted", received)
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * The total size and validator when the server honours Range requests with a
     * 206 response, else null — chunked downloading then falls back to one stream.
     */
    fun probeRanges(request: TransferRequest): RangeProbe? {
        var connection: HttpURLConnection? = null
        return try {
            val opened = connect(request, "bytes=0-0", null)
            connection = opened
            if (opened.responseCode != HttpURLConnection.HTTP_PARTIAL) return null
            val total = opened.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1L
            if (total <= 0) return null
            val validator = opened.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") } ?: opened.getHeaderField("Last-Modified")
            RangeProbe(total, validator)
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Downloads one byte range into [sink] (its own part file), resuming within the
     * range from whatever the sink already holds. [onProgress] reports the chunk's
     * total stored bytes, including bytes from an earlier attempt.
     */
    fun downloadRange(
        request: TransferRequest,
        sink: DownloadSink,
        start: Long,
        endInclusive: Long,
        isCancelled: () -> Boolean,
        onProgress: (bytesInChunk: Long) -> Unit = {},
    ): TransferResult {
        val chunkSize = endInclusive - start + 1
        var received = sink.existingLength().coerceIn(0L, chunkSize)
        if (received == chunkSize) return TransferResult.Completed(received)
        var connection: HttpURLConnection? = null
        return try {
            val opened = connect(request, "bytes=${start + received}-$endInclusive", request.validator)
            connection = opened
            if (opened.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                return TransferResult.Failed("Server returned HTTP ${opened.responseCode}", received)
            }
            val rangeStart = opened.getHeaderField("Content-Range")?.substringAfter("bytes ", "")?.substringBefore('-')?.toLongOrNull()
            if (rangeStart != start + received) {
                return TransferResult.Failed("The server answered at the wrong position", received)
            }
            onProgress(received)
            opened.inputStream.use { input ->
                sink.open(received > 0).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) return TransferResult.Cancelled(received)
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        onProgress(received)
                    }
                    output.flush()
                }
            }
            if (received < chunkSize) TransferResult.Failed("The connection ended early", received)
            else TransferResult.Completed(received)
        } catch (e: IOException) {
            if (isCancelled()) TransferResult.Cancelled(received) else TransferResult.Failed(e.message ?: "Network error", received)
        } catch (e: SecurityException) {
            TransferResult.Failed(e.message ?: "Not permitted", received)
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * [downloadRange] with per-segment retry (FIX-07): reconnectable failures
     * (I/O, early EOF, wrong 5xx) are retried with exponential backoff+jitter
     * up to [SEGMENT_ATTEMPTS] attempts total within [deadlineMillis], or
     * longer while the user hasn't cancelled. Never writes outside the range:
     * every attempt re-checks the 206/Content-Range position before writing.
     * 4xx (except 408/429) and wrong-position answers fail immediately.
     */
    fun downloadRangeWithRetry(
        request: TransferRequest,
        sink: DownloadSink,
        start: Long,
        endInclusive: Long,
        deadlineMillis: Long,
        isCancelled: () -> Boolean,
        onProgress: (bytesInChunk: Long) -> Unit = {},
    ): TransferResult {
        var attempt = 0
        while (true) {
            val result = downloadRange(request, sink, start, endInclusive, isCancelled, onProgress)
            if (result is TransferResult.Completed || result is TransferResult.Cancelled) return result
            val reason = (result as TransferResult.Failed).reason
            attempt++
            val code = reason.removePrefix("Server returned HTTP ").toIntOrNull()
            val retryable = code == null || code == 408 || code == 429 || code >= 500
            val deadlinePassed = System.currentTimeMillis() >= deadlineMillis
            if (!retryable || attempt >= SEGMENT_ATTEMPTS || deadlinePassed || isCancelled()) return result
            try {
                Thread.sleep(retryDelayMillis(attempt - 1, kotlin.random.Random.nextLong(0, 250)))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return result
            }
        }
    }

    private fun connect(request: TransferRequest, range: String?, ifRange: String?): HttpURLConnection {
        var url = URL(request.url)
        repeat(MAX_REDIRECTS) {
            if (url.protocol != "http" && url.protocol != "https") throw IOException("Unsupported link type: ${url.protocol}")
            val connection = opener(url)
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", request.userAgent)
            connection.setRequestProperty("Accept-Encoding", "identity")
            request.referrer?.let { connection.setRequestProperty("Referer", originAwareReferrer(it, url)) }
            cookies(url.toString())?.let { connection.setRequestProperty("Cookie", it) }
            if (range != null) {
                connection.setRequestProperty("Range", range)
                ifRange?.let { connection.setRequestProperty("If-Range", it) }
            }
            val code = connection.responseCode
            if (code !in REDIRECTS) return connection
            val location = connection.getHeaderField("Location") ?: throw IOException("Redirect without a location")
            connection.disconnect()
            val next = URL(url, location)
            if (url.protocol == "https" && next.protocol == "http") throw IOException("Blocked an insecure redirect from HTTPS to HTTP")
            url = next
        }
        throw IOException("Too many redirects")
    }

    /** strict-origin-when-cross-origin, the default referrer policy of current browsers. */
    private fun originAwareReferrer(referrer: String, target: URL): String {
        val source = runCatching { URL(referrer) }.getOrNull() ?: return referrer
        val sameOrigin = source.protocol == target.protocol && source.host == target.host && source.port == target.port
        if (sameOrigin) return referrer.substringBefore('#')
        if (source.protocol == "https" && target.protocol == "http") return ""
        val port = if (source.port != -1) ":${source.port}" else ""
        return "${source.protocol}://${source.host}$port/"
    }

    private companion object {
        const val MAX_REDIRECTS = 10
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }

    companion object {
        /** Retry budget per segment (FIX-07). */
        const val SEGMENT_ATTEMPTS = 3
        const val RETRY_BASE_MS = 500L
        const val RETRY_MAX_MS = 8_000L

        /** Exponential backoff with jitter in [0, capped]: `min(cap, base shl attempt) + jitter`. */
        fun retryDelayMillis(attempt: Int, jitterMillis: Long): Long {
            val shift = attempt.coerceIn(0, 8)
            val capped = minOf(RETRY_MAX_MS, RETRY_BASE_MS shl shift)
            return capped + jitterMillis.coerceIn(0, 250)
        }
    }
}

/** Smoothed transfer speed over a short window. */
class SpeedMeter(private val windowMillis: Long = 4000) {
    private val samples = ArrayDeque<Pair<Long, Long>>()

    fun sample(timeMillis: Long, totalBytes: Long): Long {
        samples.addLast(timeMillis to totalBytes)
        while (samples.size > 2 && timeMillis - samples.first().first > windowMillis) samples.removeFirst()
        val (startTime, startBytes) = samples.first()
        val elapsed = timeMillis - startTime
        return if (elapsed <= 0) 0 else (totalBytes - startBytes) * 1000 / elapsed
    }
}
