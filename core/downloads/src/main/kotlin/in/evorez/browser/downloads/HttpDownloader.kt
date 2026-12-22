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
            val opened = connect(request, resumeFrom)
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

    private fun connect(request: TransferRequest, resumeFrom: Long): HttpURLConnection {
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
            if (resumeFrom > 0) {
                connection.setRequestProperty("Range", "bytes=$resumeFrom-")
                connection.setRequestProperty("If-Range", request.validator)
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
