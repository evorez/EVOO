package `in`.evorez.browser.downloads

import java.io.Closeable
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

    /** Opens for writing at any position, keeping what is stored; null when that isn't possible. */
    fun openAt(): PositionedOutput? = null
}

/** A file that several connections write different parts of at once. */
interface PositionedOutput : Closeable {
    fun write(buffer: ByteArray, count: Int, position: Long)
    fun truncate(size: Long)

    /** Puts what was written on the storage itself. */
    fun sync()
}

/** Remembers which parts of an unfinished file are stored; without it a download starts over. */
interface PartsStore {
    fun load(): String?
    fun save(parts: String)
    fun clear()
}

data class TransferRequest(
    val url: String,
    val userAgent: String,
    val referrer: String?,
    /** ETag or Last-Modified of the partially stored file; resuming requires it. */
    val validator: String?,
    /** How many connections may fetch parts of the file side by side. */
    val connections: Int = 1,
)

data class ResponseInfo(val totalBytes: Long, val mimeType: String?, val validator: String?, val resumedFrom: Long)

sealed interface TransferResult {
    data class Completed(val bytes: Long) : TransferResult
    data class Cancelled(val bytes: Long) : TransferResult
    data class Failed(val reason: String, val bytes: Long) : TransferResult
}

/**
 * Resumable HTTP(S) downloader. Redirects are followed manually so cookies are only ever sent
 * to the origin they belong to, and HTTPS never silently downgrades. With more than one
 * connection allowed, files are fetched in parts side by side wherever the server agrees:
 * see [ParallelTransfer].
 */
class HttpDownloader(
    private val opener: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val cookies: (String) -> String? = { null },
) {
    fun download(
        request: TransferRequest,
        sink: DownloadSink,
        isCancelled: () -> Boolean,
        parts: PartsStore? = null,
        onResponse: (ResponseInfo) -> Unit = {},
        onConnections: (Int) -> Unit = {},
        onProgress: (bytes: Long, total: Long) -> Unit = { _, _ -> },
    ): TransferResult {
        var received = 0L
        var connection: HttpURLConnection? = null
        var output: PositionedOutput? = null
        return try {
            output = if (parts != null) sink.openAt() else null
            val saved = parts?.load()
            val checkpoint = saved?.let(Checkpoint::decode)
            var stored = when {
                request.validator == null -> emptyList()
                // Parts may lie anywhere in the file, so without their list its length means nothing.
                saved != null -> checkpoint?.takeIf { output != null && it.validator == request.validator }?.stored.orEmpty()
                else -> sink.existingLength().let { if (it > 0) listOf(0 until it) else emptyList() }
            }
            val from = SegmentPlan.merge(stored).firstOrNull()?.takeIf { it.first == 0L }?.let { it.last + 1 } ?: 0L
            received = stored.sumOf { it.last - it.first + 1 }
            if (checkpoint != null && from == checkpoint.total && from > 0) return TransferResult.Completed(from)

            val opened = connect(request, request.url, from, null, request.validator)
            connection = opened
            val code = opened.responseCode
            val range = ContentRange.of(opened)
            val total: Long
            when {
                code == HttpURLConnection.HTTP_PARTIAL && from > 0 -> {
                    if (range?.start != from) return TransferResult.Failed("The server resumed at the wrong position", received)
                    total = range.total
                }
                code == HttpURLConnection.HTTP_OK -> {
                    // The file is new, has changed, or can't be fetched from the middle.
                    stored = emptyList()
                    received = 0
                    total = opened.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                }
                code == 416 && from > 0 && opened.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() == from ->
                    return TransferResult.Completed(from)
                else -> return TransferResult.Failed("Server returned HTTP $code", received)
            }
            val validator = opened.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") } ?: opened.getHeaderField("Last-Modified")
            onResponse(ResponseInfo(total, opened.contentType, validator, received))

            if (output != null && parts != null && total > 0) {
                if (stored.isEmpty()) output.truncate(0)
                val plan = SegmentPlan(total, stored)
                val transfer = ParallelTransfer(
                    plan, output, parts, validator, request.connections, isCancelled, onConnections, onProgress,
                    request = { url, start, end -> connect(request, url, start, end, validator) },
                )
                return transfer.run(opened)
            }
            if (code == HttpURLConnection.HTTP_PARTIAL) {
                // Without a size there is only appending, which needs the parts after the first gone.
                output?.truncate(from)
                received = from
            }
            parts?.clear()
            output?.close()
            output = null
            opened.inputStream.use { input ->
                sink.open(append = received > 0).use { out ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        if (isCancelled()) return TransferResult.Cancelled(received)
                        val count = input.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        received += count
                        onProgress(received, total)
                    }
                    out.flush()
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
            runCatching { output?.close() }
        }
    }

    /** Asks for the bytes from [from], up to but not including [to]; all of them when both are absent. */
    private fun connect(request: TransferRequest, address: String, from: Long, to: Long?, validator: String?): HttpURLConnection {
        var url = URL(address)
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
            if (from > 0 || to != null) {
                connection.setRequestProperty("Range", "bytes=$from-${if (to != null) to - 1 else ""}")
                validator?.let { connection.setRequestProperty("If-Range", it) }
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

    internal companion object {
        const val BUFFER = 64 * 1024
        const val MAX_REDIRECTS = 10
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

/** The part of a file that a 206 response carries. */
internal data class ContentRange(val start: Long, val total: Long) {
    companion object {
        fun of(connection: HttpURLConnection): ContentRange? {
            val value = connection.getHeaderField("Content-Range") ?: return null
            val start = value.substringAfter("bytes ", "").substringBefore('-').trim().toLongOrNull() ?: return null
            return ContentRange(start, value.substringAfterLast('/').trim().toLongOrNull() ?: -1L)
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
