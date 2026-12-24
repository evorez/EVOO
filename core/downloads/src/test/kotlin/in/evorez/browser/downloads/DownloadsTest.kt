package `in`.evorez.browser.downloads

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class MemorySink(initial: ByteArray = ByteArray(0)) : DownloadSink {
    var data = ByteArrayOutputStream().apply { write(initial) }
    override fun existingLength() = data.size().toLong()
    override fun open(append: Boolean): OutputStream {
        if (!append) data = ByteArrayOutputStream()
        return data
    }
}

private data class Reply(val status: String, val headers: Map<String, String>, val body: ByteArray)

/** Single-threaded HTTP/1.1 server that records requests. */
private class TestServer(private val respond: (path: String, headers: Map<String, String>) -> Reply) {
    private val socket = ServerSocket(0)
    val requests = mutableListOf<Map<String, String>>()
    val base = "http://127.0.0.1:${socket.localPort}"

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                client.use {
                    val reader = it.getInputStream().bufferedReader()
                    val path = reader.readLine()?.split(' ')?.getOrNull(1) ?: return@use
                    val headers = generateSequence { reader.readLine()?.takeIf(String::isNotEmpty) }
                        .associate { line -> line.substringBefore(':').trim().lowercase() to line.substringAfter(':').trim() }
                    synchronized(requests) { requests.add(headers) }
                    val reply = respond(path, headers)
                    val out = it.getOutputStream()
                    val head = StringBuilder("HTTP/1.1 ${reply.status}\r\nConnection: close\r\n")
                    reply.headers.forEach { (k, v) -> head.append("$k: $v\r\n") }
                    if ("Content-Length" !in reply.headers) head.append("Content-Length: ${reply.body.size}\r\n")
                    out.write(head.append("\r\n").toString().toByteArray())
                    out.write(reply.body)
                    out.flush()
                }
            }
        }
    }

    fun close() = socket.close()
}

class DownloadsTest {
    private val content = ByteArray(300_000) { (it % 251).toByte() }
    private var server: TestServer? = null

    @After fun tearDown() {
        server?.close()
    }

    private fun serve(respond: (String, Map<String, String>) -> Reply) = TestServer(respond).also { server = it }

    private fun request(url: String, validator: String? = null) = TransferRequest(url, "EVO-test", null, validator)

    @Test fun downloadsAFile() {
        val s = serve { _, _ -> Reply("200 OK", mapOf("ETag" to "\"v1\"", "Content-Type" to "application/pdf"), content) }
        val sink = MemorySink()
        var info: ResponseInfo? = null
        val result = HttpDownloader().download(request("${s.base}/a.pdf"), sink, { false }, onResponse = { info = it })
        assertEquals(TransferResult.Completed(content.size.toLong()), result)
        assertArrayEquals(content, sink.data.toByteArray())
        assertEquals("\"v1\"", info!!.validator)
        assertEquals(content.size.toLong(), info!!.totalBytes)
    }

    @Test fun resumesWithRangeAndValidator() {
        val s = serve { _, headers ->
            val from = headers.getValue("range").removePrefix("bytes=").removeSuffix("-").toInt()
            Reply("206 Partial Content", mapOf("Content-Range" to "bytes $from-${content.size - 1}/${content.size}"), content.copyOfRange(from, content.size))
        }
        val sink = MemorySink(content.copyOfRange(0, 1000))
        val result = HttpDownloader().download(request("${s.base}/f", "\"v1\""), sink, { false })
        assertEquals(TransferResult.Completed(content.size.toLong()), result)
        assertArrayEquals(content, sink.data.toByteArray())
        assertEquals("\"v1\"", s.requests.single()["if-range"])
    }

    @Test fun restartsWhenTheServerIgnoresTheRange() {
        val s = serve { _, _ -> Reply("200 OK", emptyMap(), content) }
        val sink = MemorySink(ByteArray(5000) { 9 })
        HttpDownloader().download(request("${s.base}/f", "\"old\""), sink, { false })
        assertArrayEquals(content, sink.data.toByteArray())
    }

    @Test fun withoutValidatorNeverResumes() {
        val s = serve { _, _ -> Reply("200 OK", emptyMap(), content) }
        HttpDownloader().download(request("${s.base}/f"), MemorySink(ByteArray(10)), { false })
        assertFalse("range" in s.requests.single())
    }

    @Test fun followsRedirectsAndSendsCookiesPerUrl() {
        val s = serve { path, _ ->
            if (path == "/start") Reply("302 Found", mapOf("Location" to "/end"), ByteArray(0))
            else Reply("200 OK", emptyMap(), "ok".toByteArray())
        }
        val sink = MemorySink()
        val downloader = HttpDownloader(cookies = { url -> if (url.endsWith("/start")) "a=1" else "b=2" })
        assertEquals(TransferResult.Completed(2), downloader.download(request("${s.base}/start"), sink, { false }))
        assertEquals("a=1", s.requests[0]["cookie"])
        assertEquals("b=2", s.requests[1]["cookie"])
    }

    @Test fun cancellationStopsTheTransfer() {
        val s = serve { _, _ -> Reply("200 OK", emptyMap(), content) }
        var calls = 0
        val result = HttpDownloader().download(request("${s.base}/f"), MemorySink(), { calls++ > 0 })
        assertTrue(result is TransferResult.Cancelled)
    }

    @Test fun truncatedBodiesAndErrorsFail() {
        val s = serve { path, _ ->
            if (path == "/missing") Reply("404 Not Found", emptyMap(), ByteArray(0))
            else Reply("200 OK", mapOf("Content-Length" to "${content.size + 10}"), content)
        }
        assertTrue(HttpDownloader().download(request("${s.base}/missing"), MemorySink(), { false }) is TransferResult.Failed)
        assertTrue(HttpDownloader().download(request("${s.base}/short"), MemorySink(), { false }) is TransferResult.Failed)
        assertTrue(HttpDownloader().download(request("ftp://example.com/x"), MemorySink(), { false }) is TransferResult.Failed)
    }

    @Test fun fileNames() {
        assertEquals("report.pdf", FileNames.resolve("https://a.com/x", "attachment; filename=\"report.pdf\"", "application/pdf"))
        assertEquals("€ rates.csv", FileNames.resolve("https://a.com/x", "attachment; filename=\"a.csv\"; filename*=UTF-8''%e2%82%ac%20rates.csv", null))
        assertEquals("photo.jpg", FileNames.resolve("https://a.com/img/photo?size=big", null, "image/jpeg"))
        assertEquals("my file.zip", FileNames.resolve("https://a.com/my%20file.zip#frag", null, "application/octet-stream"))
        assertEquals("passwd", FileNames.resolve("https://a.com/x", "attachment; filename=\"../../etc/passwd\"", null))
        assertEquals("download", FileNames.resolve("data:text/plain,hi", null, null))
        assertEquals("download.txt", FileNames.resolve("https://a.com/", null, "text/plain; charset=utf-8"))
        assertEquals("hidden", FileNames.sanitize("...hidden"))
        assertEquals("gnp.exe", FileNames.sanitize("gnp\u202E.exe"))
        assertEquals("photo_gpj.apk", FileNames.sanitize("photo_\u2067gpj.apk\u2069"))
        assertEquals(120, FileNames.sanitize("a".repeat(200) + ".pdf").length)
    }

    @Test fun uniqueNamesAndDangerousTypes() {
        val taken = setOf("a.txt", "a (1).txt", "noext")
        assertEquals("a (2).txt", FileNames.unique("a.txt") { it in taken })
        assertEquals("noext (1)", FileNames.unique("noext") { it in taken })
        assertTrue(DangerousFiles.isDangerous("game.APK", null))
        assertTrue(DangerousFiles.isDangerous("x", "application/vnd.android.package-archive"))
        assertFalse(DangerousFiles.isDangerous("photo.jpg", "image/jpeg"))
    }

    @Test fun speedIsAveragedOverTheWindow() {
        val meter = SpeedMeter(1000)
        meter.sample(0, 0)
        assertEquals(2000, meter.sample(500, 1000))
        assertEquals(1000, meter.sample(2000, 2500))
    }
}
